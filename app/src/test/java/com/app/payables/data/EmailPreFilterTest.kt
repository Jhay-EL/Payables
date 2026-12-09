package com.app.payables.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailPreFilterTest {

    @Test
    fun `stripHtmlToPlainText removes scripts styles tags and tracking links`() {
        val html = """
            <html>
              <head><style>body { color: red; }</style></head>
              <body>
                <script>alert('x')</script>
                <p>Thanks for your <b>Netflix</b> renewal.</p>
                <div>Amount charged: &euro;13.99</div>
                <a href="https://track.example.com/abc">Manage https://netflix.com/account</a>
              </body>
            </html>
        """.trimIndent()

        val plain = EmailPreFilter.stripHtmlToPlainText(html)
        assertFalse(plain.contains("alert"))
        assertFalse(plain.contains("color: red"))
        assertFalse(plain.contains("https://netflix.com"))
        assertTrue(plain.contains("Thanks for your Netflix renewal."))
        assertTrue(plain.contains("Amount charged: €13.99"))
    }

    @Test
    fun `redactPii masks card numbers IBANs and OTP codes`() {
        val text = "Charged card 4532 1234 5678 9012, IBAN DE89370400440532013000, verification code: 482910"
        val redacted = EmailPreFilter.redactPii(text)

        assertFalse(redacted.contains("4532 1234 5678"))
        assertTrue(redacted.contains("****-****-9012"))
        assertFalse(redacted.contains("DE89370400440532013000"))
        assertTrue(redacted.contains("[REDACTED_IBAN]"))
        assertFalse(redacted.contains("482910"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `isBillingCandidate accepts subscription receipts and rejects OTP or shipping emails`() {
        assertTrue(
            EmailPreFilter.isBillingCandidate(
                subject = "Your Spotify Premium receipt",
                sender = "billing@spotify.com",
                plainBody = "Total charged: €10.99 for Monthly plan.",
            ),
        )
        assertFalse(
            EmailPreFilter.isBillingCandidate(
                subject = "Your verification code is 123456",
                sender = "no-reply@accounts.google.com",
                plainBody = "Use 123456 to sign in.",
            ),
        )
        assertFalse(
            EmailPreFilter.isBillingCandidate(
                subject = "Your order has shipped",
                sender = "shipment@amazon.com",
                plainBody = "Arriving tomorrow.",
            ),
        )
    }

    @Test
    fun `prepareSnippet truncates long bodies to maxLength`() {
        val longText = "Invoice line ".repeat(300)
        val snippet = EmailPreFilter.prepareSnippet(longText, isHtml = false, maxLength = 200)
        assertTrue(snippet.length <= 201)
        assertTrue(snippet.endsWith("…"))
    }

    @Test
    fun `deduplicateCandidates removes same-day duplicate sender and subject`() {
        val m1 = FilteredEmailMessage("1", "a@test.com", "Spotify <no-reply@spotify.com>", "Your receipt", "2026-11-01", "€10.99")
        val m2 = FilteredEmailMessage("2", "a@test.com", "no-reply@spotify.com", "Re: Your receipt", "2026-11-01", "€10.99")
        val m3 = FilteredEmailMessage("3", "a@test.com", "no-reply@spotify.com", "Your receipt", "2026-12-01", "€10.99")

        val result = EmailPreFilter.deduplicateCandidates(listOf(m1, m2, m3))
        assertEquals(2, result.size)
        assertEquals("1", result[0].messageId)
        assertEquals("3", result[1].messageId)
    }
}
