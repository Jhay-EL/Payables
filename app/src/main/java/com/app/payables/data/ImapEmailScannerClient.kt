package com.app.payables.data

import com.app.payables.util.SettingsManager
import jakarta.mail.AuthenticationFailedException
import jakarta.mail.FetchProfile
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Store
import jakarta.mail.internet.InternetAddress
import jakarta.mail.search.AndTerm
import jakarta.mail.search.ComparisonTerm
import jakarta.mail.search.OrTerm
import jakarta.mail.search.ReceivedDateTerm
import jakarta.mail.search.SearchTerm
import jakarta.mail.search.SubjectTerm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Properties

sealed class ImapConnectionResult {
    data class Success(val inboxMessageCount: Int) : ImapConnectionResult()
    data class AuthenticationFailed(val message: String) : ImapConnectionResult()
    data class ConnectionError(val message: String) : ImapConnectionResult()
}

sealed class ImapFetchResult {
    data class Success(val messages: List<FilteredEmailMessage>) : ImapFetchResult()
    data class Error(val message: String) : ImapFetchResult()
}

/**
 * Persists and loads configured [EmailAccountConfig] items via [SettingsManager] (EncryptedSharedPreferences).
 */
object EmailAccountStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadAccounts(settingsManager: SettingsManager): List<EmailAccountConfig> {
        val raw = settingsManager.getEmailAccountsJson()
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString(ListSerializer(EmailAccountConfig.serializer()), raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAccounts(settingsManager: SettingsManager, accounts: List<EmailAccountConfig>) {
        if (accounts.isEmpty()) {
            settingsManager.setEmailAccountsJson("")
        } else {
            val encoded = json.encodeToString(ListSerializer(EmailAccountConfig.serializer()), accounts)
            settingsManager.setEmailAccountsJson(encoded)
        }
    }
}

/**
 * On-device IMAP-over-SSL client that searches for recent billing emails,
 * strips HTML, redacts PII, and returns compact [FilteredEmailMessage] candidates.
 */
class ImapEmailScannerClient {

    companion object {
        private const val CONNECT_TIMEOUT_MS = "15000"
        private const val READ_TIMEOUT_MS = "25000"
        private const val DEFAULT_MAX_CANDIDATES = 100

        // Focused server-side IMAP subject keywords so we avoid downloading unrelated mail
        private val SERVER_SEARCH_SUBJECT_TERMS = listOf(
            "subscription",
            "receipt",
            "invoice",
            "renewal",
            "billing",
            "payment",
            "membership",
            "charged",
            "plan",
            "abbonamento",
            "fattura",
            "ricevuta",
        )
    }

    /**
     * Tests IMAP SSL login and opens INBOX read-only.
     */
    suspend fun testConnection(account: EmailAccountConfig): ImapConnectionResult =
        withContext(Dispatchers.IO) {
            val host = account.effectiveHost
            if (host.isBlank()) {
                return@withContext ImapConnectionResult.ConnectionError("IMAP host is required.")
            }
            if (account.email.isBlank() || account.password.isBlank()) {
                return@withContext ImapConnectionResult.AuthenticationFailed("Email and app password are required.")
            }

            var store: Store? = null
            var inbox: Folder? = null
            try {
                store = openStore(account)
                inbox = store.getFolder("INBOX")
                inbox.open(Folder.READ_ONLY)
                ImapConnectionResult.Success(inbox.messageCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthenticationFailedException) {
                val raw = e.message.orEmpty()
                val friendly = if (raw.contains("No login methods supported", ignoreCase = true) ||
                    (account.provider == EmailProvider.OUTLOOK)
                ) {
                    "Microsoft no longer supports IMAP App Passwords for Outlook/Hotmail (OAuth 2.0 is required). Remove this account and connect via \"Continue with Microsoft\" instead."
                } else {
                    raw.takeIf { it.isNotBlank() }
                        ?: "Authentication failed. Verify your email and App Password."
                }
                ImapConnectionResult.AuthenticationFailed(friendly)
            } catch (e: Exception) {
                ImapConnectionResult.ConnectionError(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Could not connect to $host:${account.effectivePort}.",
                )
            } finally {
                closeQuietly(inbox, store)
            }
        }

    /**
     * Searches INBOX for billing/subscription emails within the last [windowMonths] months,
     * pre-filters and redacts PII locally, and returns deduplicated [FilteredEmailMessage] items.
     */
    suspend fun fetchBillingCandidates(
        account: EmailAccountConfig,
        windowMonths: Int,
        maxCandidates: Int = DEFAULT_MAX_CANDIDATES,
        onMatchedProgress: (Int) -> Unit = {},
    ): ImapFetchResult = withContext(Dispatchers.IO) {
        var store: Store? = null
        var inbox: Folder? = null
        try {
            store = openStore(account)
            inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)

            val cutoffLocalDate = LocalDate.now().minusMonths(windowMonths.coerceIn(1, 24).toLong())
            val cutoffDate = Date.from(cutoffLocalDate.atStartOfDay(ZoneId.systemDefault()).toInstant())

            val dateTerm = ReceivedDateTerm(ComparisonTerm.GE, cutoffDate)
            val subjectTerms: Array<SearchTerm> = SERVER_SEARCH_SUBJECT_TERMS
                .map { SubjectTerm(it) }
                .toTypedArray()
            val combinedTerm = AndTerm(dateTerm, OrTerm(subjectTerms))

            val matchedMessages = try {
                inbox.search(combinedTerm)
            } catch (_: Exception) {
                // Some strict IMAP servers reject complex OrTerm; fall back to date-only search
                inbox.search(dateTerm)
            }

            if (matchedMessages.isEmpty()) {
                return@withContext ImapFetchResult.Success(emptyList())
            }

            // Bulk-fetch envelopes first so header inspection is fast
            val fetchProfile = FetchProfile().apply {
                add(FetchProfile.Item.ENVELOPE)
            }
            inbox.fetch(matchedMessages, fetchProfile)

            // Process newest first and cap at maxCandidates
            val candidates = mutableListOf<FilteredEmailMessage>()
            val reversed = matchedMessages.reversed()
            var inspectedCount = 0

            for (msg in reversed) {
                coroutineContext.ensureActive()
                if (candidates.size >= maxCandidates) break
                inspectedCount++

                val subject = msg.subject?.trim().orEmpty()
                val sender = extractSenderString(msg)
                val dateIso = extractDateIso(msg)

                // Quick header check before downloading body
                val lowerSubject = subject.lowercase()
                val hasKeywordInHeader = EmailPreFilter.BILLING_KEYWORDS.any {
                    lowerSubject.contains(it) || sender.lowercase().contains(it)
                }
                if (!hasKeywordInHeader && inspectedCount > 250) {
                    continue
                }

                val (rawBody, isHtml) = extractBodyText(msg)
                val plainForCheck = if (isHtml) EmailPreFilter.stripHtmlToPlainText(rawBody) else rawBody

                if (!EmailPreFilter.isBillingCandidate(subject, sender, plainForCheck)) {
                    continue
                }

                val snippet = EmailPreFilter.prepareSnippet(rawBody = rawBody, isHtml = isHtml)
                if (snippet.isBlank() && subject.isBlank()) continue

                val msgId = runCatching {
                    msg.getHeader("Message-ID")?.firstOrNull()
                }.getOrNull().orEmpty().ifBlank { "${account.id}_${msg.messageNumber}" }

                candidates.add(
                    FilteredEmailMessage(
                        messageId = msgId,
                        accountEmail = account.email,
                        sender = sender,
                        subject = subject,
                        dateIso = dateIso,
                        bodySnippet = snippet,
                    ),
                )
                onMatchedProgress(candidates.size)
            }

            val deduplicated = EmailPreFilter.deduplicateCandidates(candidates)
            ImapFetchResult.Success(deduplicated)
        } catch (e: CancellationException) {
            throw e
        } catch (_: AuthenticationFailedException) {
            ImapFetchResult.Error("Authentication failed for ${account.displayLabel}. Check your App Password.")
        } catch (e: Exception) {
            ImapFetchResult.Error(
                e.message?.takeIf { it.isNotBlank() }
                    ?: "Failed to scan ${account.displayLabel}.",
            )
        } finally {
            closeQuietly(inbox, store)
        }
    }

    private fun openStore(account: EmailAccountConfig): Store {
        val props = Properties().apply {
            put("mail.store.protocol", "imaps")
            put("mail.imaps.host", account.effectiveHost)
            put("mail.imaps.port", account.effectivePort.toString())
            put("mail.imaps.ssl.enable", "true")
            put("mail.imaps.ssl.protocols", "TLSv1.2 TLSv1.3")
            put("mail.imaps.connectiontimeout", CONNECT_TIMEOUT_MS)
            put("mail.imaps.timeout", READ_TIMEOUT_MS)
            put("mail.imaps.writetimeout", CONNECT_TIMEOUT_MS)
        }
        val session = Session.getInstance(props)
        val store = session.getStore("imaps")
        store.connect(
            account.effectiveHost,
            account.effectivePort,
            account.email.trim(),
            account.password,
        )
        return store
    }

    private fun extractSenderString(message: Message): String {
        val from = runCatching { message.from?.firstOrNull() }.getOrNull() ?: return ""
        return if (from is InternetAddress) {
            val personal = from.personal?.trim().orEmpty()
            val address = from.address?.trim().orEmpty()
            if (personal.isNotEmpty() && address.isNotEmpty()) "$personal <$address>" else address.ifEmpty { personal }
        } else {
            from.toString().trim()
        }
    }

    private fun extractDateIso(message: Message): String {
        val date = runCatching { message.receivedDate ?: message.sentDate }.getOrNull()
        return if (date != null) {
            Instant.ofEpochMilli(date.time)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        } else {
            LocalDate.now().toString()
        }
    }

    /**
     * Extracts text/plain (preferred) or text/html content from a [Part], skipping binary attachments.
     * Returns Pair(body, isHtml).
     */
    private fun extractBodyText(part: Part, depth: Int = 0): Pair<String, Boolean> {
        if (depth > 4) return "" to false
        return try {
            when {
                part.isMimeType("text/plain") -> {
                    val content = part.content as? String ?: ""
                    content to false
                }
                part.isMimeType("text/html") -> {
                    val content = part.content as? String ?: ""
                    content to true
                }
                part.isMimeType("multipart/*") -> {
                    val multipart = part.content as? Multipart ?: return "" to false
                    var htmlFallback: String? = null
                    for (i in 0 until multipart.count) {
                        val bodyPart = multipart.getBodyPart(i)
                        val disposition = runCatching { bodyPart.disposition }.getOrNull()
                        if (Part.ATTACHMENT.equals(disposition, ignoreCase = true)) continue

                        val (text, isHtml) = extractBodyText(bodyPart, depth + 1)
                        if (text.isNotBlank()) {
                            if (!isHtml) return text to false
                            if (htmlFallback == null) htmlFallback = text
                        }
                    }
                    if (htmlFallback != null) htmlFallback to true else "" to false
                }
                else -> "" to false
            }
        } catch (_: Exception) {
            "" to false
        }
    }

    private fun closeQuietly(folder: Folder?, store: Store?) {
        runCatching {
            if (folder?.isOpen == true) folder.close(false)
        }
        runCatching {
            if (store?.isConnected == true) store.close()
        }
    }
}
