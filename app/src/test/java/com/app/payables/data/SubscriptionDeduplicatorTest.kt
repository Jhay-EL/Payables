package com.app.payables.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SubscriptionDeduplicatorTest {

    @Test
    fun `consolidateReceipts merges multiple monthly receipts and keeps latest amount`() {
        val receipts = listOf(
            DetectedSubscription(
                title = "Netflix",
                amount = "12.99",
                currency = "EUR",
                billingCycle = "Monthly",
                billingDate = "2026-09-05",
                isRecurring = false,
                confidence = 0.80,
            ),
            DetectedSubscription(
                title = "Netflix Subscription",
                amount = "13.99",
                currency = "EUR",
                billingCycle = "Monthly",
                billingDate = "2026-10-05",
                isRecurring = true,
                confidence = 0.92,
                website = "netflix.com",
            ),
            DetectedSubscription(
                title = "Netflix",
                amount = "13.99",
                currency = "EUR",
                billingCycle = "Monthly",
                billingDate = "2026-11-05",
                isRecurring = true,
                confidence = 0.95,
            ),
        )

        val consolidated = SubscriptionDeduplicator.consolidateReceipts(receipts)
        assertEquals(1, consolidated.size)
        val merged = consolidated.first()
        assertEquals("13.99", merged.amount)
        assertEquals("2026-11-05", merged.billingDate)
        assertEquals("Monthly", merged.billingCycle)
        assertTrue(merged.isRecurring)
        assertEquals(3, merged.receiptCount)
        assertEquals("netflix.com", merged.website)
    }

    @Test
    fun `consolidateAndClassify flags NEW, PRICE_CHANGED, and ALREADY_TRACKED correctly`() {
        val existing = listOf(
            Payable.create(
                id = "p-spotify",
                title = "Spotify",
                amount = "10.99",
                currency = "EUR",
                billingDate = LocalDate.of(2026, 1, 10),
                website = "spotify.com",
            ),
            Payable.create(
                id = "p-discord",
                title = "Discord",
                amount = "3.79",
                currency = "EUR",
                billingDate = LocalDate.of(2026, 2, 10),
                website = "discord.com",
            ),
        )

        val detected = listOf(
            DetectedSubscription(
                title = "Spotify",
                amount = "10.99",
                currency = "EUR",
                billingDate = "2026-12-10",
            ),
            DetectedSubscription(
                title = "Discord Nitro",
                amount = "4.99",
                currency = "EUR",
                billingDate = "2026-12-10",
                website = "discord.com",
            ),
            DetectedSubscription(
                title = "iCloud+",
                amount = "2.99",
                currency = "EUR",
                billingDate = "2026-12-01",
                website = "icloud.com",
            ),
        )

        val results = SubscriptionDeduplicator.consolidateAndClassify(detected, existing)
        assertEquals(3, results.size)

        // Sorted NEW -> PRICE_CHANGED -> ALREADY_TRACKED
        assertEquals(SubscriptionMatchStatus.NEW, results[0].status)
        assertEquals("iCloud+", results[0].detected.title)
        assertTrue(results[0].selected)

        assertEquals(SubscriptionMatchStatus.PRICE_CHANGED, results[1].status)
        assertEquals("p-discord", results[1].matchedPayableId)
        assertEquals("3.79", results[1].matchedPayableAmount)
        assertFalse(results[1].selected)

        assertEquals(SubscriptionMatchStatus.ALREADY_TRACKED, results[2].status)
        assertEquals("p-spotify", results[2].matchedPayableId)
        assertFalse(results[2].selected)
    }
}
