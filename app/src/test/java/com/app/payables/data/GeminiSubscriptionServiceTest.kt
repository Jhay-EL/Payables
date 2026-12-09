package com.app.payables.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiSubscriptionServiceTest {

    @Test
    fun `sanitizeApiKey strips whitespace and newlines`() {
        assertEquals("AIzaTestKey123", GeminiSubscriptionService.sanitizeApiKey("  AIzaTest\nKey 123\t"))
        assertEquals("", GeminiSubscriptionService.sanitizeApiKey(null))
    }

    @Test
    fun `normalizeAmount handles currency symbols and European decimal commas`() {
        assertEquals("12.99", GeminiSubscriptionService.normalizeAmount("€12,99"))
        assertEquals("1234.56", GeminiSubscriptionService.normalizeAmount("1.234,56 EUR"))
        assertEquals("9.99", GeminiSubscriptionService.normalizeAmount("$9.99"))
        assertNull(GeminiSubscriptionService.normalizeAmount("0.00"))
        assertNull(GeminiSubscriptionService.normalizeAmount("free"))
    }

    @Test
    fun `parseExtractionJson parses valid payload and constrains category to existing names`() {
        val raw = """
            ```json
            {
              "subscriptions": [
                {
                  "title": "Netflix",
                  "description": "Standard Plan",
                  "amount": "13,99",
                  "currency": "€",
                  "billingCycle": "monthly",
                  "billingDate": "2026-12-01",
                  "isRecurring": true,
                  "suggestedCategory": "streaming",
                  "website": "https://netflix.com/",
                  "confidence": 0.94,
                  "sourceSubject": "Your Netflix invoice",
                  "sourceSender": "info@account.netflix.com",
                  "sourceDate": "2026-12-01"
                },
                {
                  "title": "Unknown Service",
                  "amount": "5.00",
                  "currency": "USD",
                  "billingCycle": "annual",
                  "billingDate": "2026-11-15",
                  "isRecurring": true,
                  "suggestedCategory": "NonExistentCategory"
                },
                {
                  "title": "Invalid Zero Charge",
                  "amount": "0",
                  "currency": "EUR",
                  "billingCycle": "Monthly",
                  "billingDate": "2026-12-01",
                  "isRecurring": true
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = GeminiSubscriptionService.parseExtractionJson(
            rawJson = raw,
            existingCategoryNames = listOf("Streaming", "Software & Productivity"),
            defaultCurrency = "EUR",
        )

        assertEquals(2, parsed.size)

        val netflix = parsed[0]
        assertEquals("Netflix", netflix.title)
        assertEquals("13.99", netflix.amount)
        assertEquals("EUR", netflix.currency)
        assertEquals("Monthly", netflix.billingCycle)
        assertEquals("Streaming", netflix.suggestedCategory)
        assertEquals("netflix.com", netflix.website)

        val unknown = parsed[1]
        assertEquals("Yearly", unknown.billingCycle)
        assertEquals("Not set", unknown.suggestedCategory)
    }
}
