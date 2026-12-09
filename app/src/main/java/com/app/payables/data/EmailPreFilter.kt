package com.app.payables.data

import java.util.Locale

/**
 * Pure Kotlin local pre-filter, HTML sanitizer, and PII redactor for billing emails.
 * Ensures only relevant, compact, and redacted snippets are ever sent to Gemini.
 */
object EmailPreFilter {

    const val MAX_SNIPPET_LENGTH = 1_500

    /**
     * Keywords used both for IMAP server-side search and local candidate scoring.
     */
    val BILLING_KEYWORDS: List<String> = listOf(
        "subscription",
        "receipt",
        "invoice",
        "renewal",
        "renewed",
        "auto-renew",
        "billing",
        "payment received",
        "payment confirmation",
        "monthly plan",
        "annual plan",
        "yearly plan",
        "membership",
        "your order",
        "charged",
        "statement",
        "bill",
        "plan renewed",
        "upcoming charge",
        "trial ending",
        "abbonamento",
        "fattura",
        "ricevuta",
        "rinnovo",
    )

    /**
     * Strong negative signals for non-subscription noise (OTPs, shipping, password resets).
     */
    private val NOISE_SUBJECT_PATTERNS = listOf(
        "verification code",
        "security code",
        "one-time password",
        "reset your password",
        "password reset",
        "sign-in attempt",
        "login alert",
        "new sign-in",
        "confirm your email",
        "verify your email",
        "has shipped",
        "out for delivery",
        "delivered:",
    )

    private val CURRENCY_OR_AMOUNT_REGEX = Regex(
        """(?:€|\$|£|¥|₱|₹|CHF|EUR|USD|GBP|CAD|AUD|PHP|JPY)\s*\d[\d,.]*|\d[\d,.]*\s*(?:€|\$|£|EUR|USD|GBP|PHP|CHF)""",
        RegexOption.IGNORE_CASE,
    )

    private val SCRIPT_STYLE_REGEX = Regex(
        """<(script|style|head|noscript)[^>]*>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_BREAK_REGEX = Regex("""<(?:br|p|div|tr|li|h[1-6])[^>]*>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val MULTI_WHITESPACE_REGEX = Regex("""[ \t\f\r]+""")
    private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

    // PII redaction patterns
    // Full 13-19 digit card numbers (with optional spaces or hyphens), preserving last 4 digits
    private val CARD_NUMBER_REGEX = Regex("""\b(?:\d[ -]?){9,15}(\d{4})\b""")
    // IBANs (2 letters + 2 digits + 11..30 alphanumerics)
    private val IBAN_REGEX = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9 ]{11,30}\b""")
    // OTP / security codes near keywords
    private val OTP_REGEX = Regex(
        """(?i)\b(code|otp|pin|passcode|verification)\s*(?:is|:|#)?\s*\d{4,8}\b""",
    )

    /**
     * Returns true if the email looks like a billing/subscription receipt or invoice.
     */
    fun isBillingCandidate(subject: String, sender: String, plainBody: String): Boolean {
        val lowerSubject = subject.lowercase(Locale.ROOT)
        if (NOISE_SUBJECT_PATTERNS.any { lowerSubject.contains(it) }) {
            return false
        }

        val combinedHeader = "$lowerSubject ${sender.lowercase(Locale.ROOT)}"
        val hasHeaderKeyword = BILLING_KEYWORDS.any { combinedHeader.contains(it) }
        val hasAmount = CURRENCY_OR_AMOUNT_REGEX.containsMatchIn(subject) ||
            CURRENCY_OR_AMOUNT_REGEX.containsMatchIn(plainBody)

        if (hasHeaderKeyword && hasAmount) return true
        if (hasHeaderKeyword && plainBody.length >= 20) return true

        // Fallback: body has both a billing keyword and an explicit currency amount
        val lowerBody = plainBody.lowercase(Locale.ROOT)
        val hasBodyKeyword = BILLING_KEYWORDS.any { lowerBody.contains(it) }
        return hasBodyKeyword && hasAmount
    }

    /**
     * Strips HTML, CSS, tracking URLs, and excess whitespace from an email body.
     */
    fun stripHtmlToPlainText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = SCRIPT_STYLE_REGEX.replace(raw, " ")
        text = HTML_BREAK_REGEX.replace(text, "\n")
        text = HTML_TAG_REGEX.replace(text, " ")
        text = decodeBasicHtmlEntities(text)
        text = URL_REGEX.replace(text, "[link]")
        text = MULTI_WHITESPACE_REGEX.replace(text, " ")
        text = text.lines().joinToString("\n") { it.trim() }
        text = MULTI_NEWLINE_REGEX.replace(text, "\n\n")
        return text.trim()
    }

    /**
     * Masks sensitive financial identifiers (card numbers, IBANs, OTP codes) before LLM upload.
     */
    fun redactPii(text: String): String {
        if (text.isBlank()) return ""
        var redacted = CARD_NUMBER_REGEX.replace(text) { match ->
            "****-****-${match.groupValues[1]}"
        }
        redacted = IBAN_REGEX.replace(redacted, "[REDACTED_IBAN]")
        redacted = OTP_REGEX.replace(redacted) { match ->
            "${match.groupValues[1]}: [REDACTED]"
        }
        return redacted
    }

    /**
     * Cleans, redacts, and truncates an email body to [maxLength] characters.
     */
    fun prepareSnippet(rawBody: String, isHtml: Boolean, maxLength: Int = MAX_SNIPPET_LENGTH): String {
        val plain = if (isHtml) stripHtmlToPlainText(rawBody) else {
            URL_REGEX.replace(rawBody, "[link]")
                .replace(MULTI_WHITESPACE_REGEX, " ")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }
        val redacted = redactPii(plain)
        return if (redacted.length <= maxLength) {
            redacted
        } else {
            redacted.take(maxLength).trimEnd() + "…"
        }
    }

    /**
     * Deduplicates near-identical emails (e.g., same sender domain + normalized subject on the same date)
     * before sending batches to Gemini.
     */
    fun deduplicateCandidates(messages: List<FilteredEmailMessage>): List<FilteredEmailMessage> {
        val seen = LinkedHashSet<String>()
        return messages.filter { msg ->
            val senderKey = extractDomainOrSender(msg.sender)
            val subjectKey = msg.subject
                .lowercase(Locale.ROOT)
                .replace(Regex("""^(re|fwd|fw):\s*"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val key = "$senderKey|$subjectKey|${msg.dateIso}"
            seen.add(key)
        }
    }

    internal fun extractDomainOrSender(sender: String): String {
        val emailMatch = Regex("""[\w.+-]+@([\w.-]+)""").find(sender)
        return (emailMatch?.groupValues?.getOrNull(1) ?: sender)
            .lowercase(Locale.ROOT)
            .trim()
    }

    private fun decodeBasicHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&euro;", "€")
            .replace("&pound;", "£")
            .replace("&yen;", "¥")
    }
}
