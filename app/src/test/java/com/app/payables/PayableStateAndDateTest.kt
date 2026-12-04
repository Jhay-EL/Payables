package com.app.payables

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payment
import androidx.compose.ui.graphics.Color
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.ui.PayableItemData
import com.app.payables.ui.calculatePaymentDates
import com.app.payables.ui.calculateTotalPaid
import com.app.payables.ui.formatNextBillingDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class PayableStateAndDateTest {

    @Test
    fun resolveDisplayDueDate_respectsOneTimeDueTodayAndEndDate() {
        val today = LocalDate.of(2026, 12, 2)

        // One-time past date does not advance
        val oneTimePast = LocalDate.of(2026, 11, 20)
        assertEquals(
            oneTimePast,
            Payable.resolveDisplayDueDate(oneTimePast, "Monthly", isRecurring = false, today = today)
        )

        // Recurring due today stays today
        assertEquals(
            today,
            Payable.resolveDisplayDueDate(today, "Monthly", isRecurring = true, today = today)
        )

        // Recurring past endDate stops at the final cycle on or before endDate
        val start = LocalDate.of(2024, 12, 5)
        val ended = LocalDate.of(2026, 11, 5)
        assertEquals(
            LocalDate.of(2026, 11, 5),
            Payable.resolveDisplayDueDate(
                billingDate = start,
                cycle = "Monthly",
                isRecurring = true,
                endDate = ended,
                today = today
            )
        )

        // Recurring with future endDate advances to next occurrence (Dec 5, 2026)
        assertEquals(
            LocalDate.of(2026, 12, 5),
            Payable.resolveDisplayDueDate(
                billingDate = start,
                cycle = "Monthly",
                isRecurring = true,
                endDate = LocalDate.of(2026, 12, 5),
                today = today
            )
        )
    }

    @Test
    fun toEnrichedPayableItemData_preservesRawDescriptionAndCrossConverts() {
        val payable = Payable.create(
            id = "p-edit",
            title = "Cloud Storage",
            amount = "100.00",
            description = "",
            billingDate = LocalDate.of(2026, 12, 5),
            currency = "USD",
            iconName = "Cloud",
            savedMainCurrency = "EUR",
            savedExchangeRate = 0.9,
            savedConvertedPrice = 90.0
        )

        val base = payable.toPayableItemData()
        assertEquals("", base.rawDescription)
        assertEquals("Monthly", base.planType)
        assertEquals("Cloud", base.iconName)

        // Cross-rate conversion when cached base is GBP instead of mainCurrency EUR
        val gbpRates = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L),
            "EUR" to ExchangeRate("EUR", rate = 1.15, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )
        val crossConverted = payable.toEnrichedPayableItemData("EUR", gbpRates)
        assertEquals(92.0, crossConverted.convertedPrice ?: 0.0, 0.0001)
        assertEquals(0.92, crossConverted.exchangeRate ?: 0.0, 0.0001)
        assertEquals("EUR", crossConverted.mainCurrency)

        // Stale saved conversion from EUR is cleared when mainCurrency changes to GBP with no rates
        val offlineMismatch = payable.toEnrichedPayableItemData("GBP", emptyMap())
        assertNull(offlineMismatch.convertedPrice)
        assertNull(offlineMismatch.exchangeRate)
        assertEquals("GBP", offlineMismatch.mainCurrency)

        // Same currency clears conversion
        val sameCurrency = payable.toEnrichedPayableItemData("USD", gbpRates)
        assertNull(sameCurrency.convertedPrice)
        assertNull(sameCurrency.exchangeRate)
        assertEquals("USD", sameCurrency.mainCurrency)
    }

    @Test
    fun viewPayableDateAndTotalPaidHelpers_matchExpectedRules() {
        val today = LocalDate.of(2026, 12, 2)

        // Active monthly recurring from Dec 5, 2024 to Dec 5, 2026 -> 24 paid cycles as of Dec 2, 2026
        val activeRecurring = sampleItem(
            price = "45.19",
            billingStartDate = "December 05, 2024",
            endDate = "December 05, 2026",
            isRecurring = true
        )
        assertEquals("December 05, 2026", formatNextBillingDate(activeRecurring, today))
        assertEquals("€1,084.56", calculateTotalPaid(activeRecurring, today, ZoneOffset.UTC, Locale.US))
        assertEquals("1.084,56\u00A0€", calculateTotalPaid(activeRecurring, today, ZoneOffset.UTC, Locale.GERMANY))

        // Due today stays today
        val dueToday = sampleItem(
            billingStartDate = "November 02, 2026",
            isRecurring = true
        )
        assertEquals("December 02, 2026", formatNextBillingDate(dueToday, today))

        // Future start date has €0.00 paid
        val futureStart = sampleItem(
            price = "20.00",
            billingStartDate = "December 10, 2026",
            isRecurring = true
        )
        assertEquals("€0.00", calculateTotalPaid(futureStart, today, ZoneOffset.UTC, Locale.US))

        // Past endDate stops counting and stops advancing next billing date
        val expiredRecurring = sampleItem(
            price = "10.00",
            billingStartDate = "January 01, 2026",
            endDate = "March 01, 2026",
            isRecurring = true
        )
        assertEquals("March 01, 2026", formatNextBillingDate(expiredRecurring, today))
        assertEquals("€30.00", calculateTotalPaid(expiredRecurring, today, ZoneOffset.UTC, Locale.US))

        // One-time past payable counts once and keeps billing date
        val oneTimePast = sampleItem(
            price = "50.00",
            billingStartDate = "September 15, 2026",
            isRecurring = false
        )
        assertEquals("September 15, 2026", formatNextBillingDate(oneTimePast, today))
        assertEquals("€50.00", calculateTotalPaid(oneTimePast, today, ZoneOffset.UTC, Locale.US))
        val oneTimeHistory = calculatePaymentDates(oneTimePast, today, ZoneOffset.UTC, Locale.US)
        assertEquals(1, oneTimeHistory.size)
        assertEquals("Paid", oneTimeHistory.first().status)
        assertEquals("€50.00", oneTimeHistory.first().formattedAmount)
    }

    @Test
    fun priceHistory_spotifyTwoYearIncrease_preservesOldDatesAndTotalPaid() {
        val start = LocalDate.of(2024, 12, 5)
        val startMillis = start.toEpochDay() * Payable.MILLIS_PER_DAY
        val history = Payable.applyPriceChange(
            existingBillingDateMillis = startMillis,
            existingAmount = "9.99",
            existingCurrency = "EUR",
            existingSavedMainCurrency = null,
            existingSavedExchangeRate = null,
            existingSavedConvertedPrice = null,
            existingPriceHistory = emptyList(),
            newAmount = "11.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = LocalDate.of(2026, 12, 5)
        )

        val spotify = Payable.create(
            id = "spotify",
            title = "Spotify",
            amount = "11.99",
            billingDate = start,
            billingCycle = "Monthly",
            currency = "EUR",
            priceHistory = history
        ).toPayableItemData()

        // Before Dec 5, 2026 billing date: 24 paid cycles all at €9.99
        val dec4 = LocalDate.of(2026, 12, 4)
        assertEquals("€239.76", calculateTotalPaid(spotify, dec4, ZoneOffset.UTC, Locale.US))
        val historyOnDec4 = calculatePaymentDates(spotify, dec4, ZoneOffset.UTC, Locale.US)
        assertEquals(24, historyOnDec4.size)
        assertEquals("€9.99", historyOnDec4.first().formattedAmount)
        assertEquals("€9.99", historyOnDec4.last().formattedAmount)

        // After Dec 5, 2026 billing date: 24 * €9.99 + 1 * €11.99 = €251.75
        val dec6 = LocalDate.of(2026, 12, 6)
        assertEquals("€251.75", calculateTotalPaid(spotify, dec6, ZoneOffset.UTC, Locale.US))
        val historyOnDec6 = calculatePaymentDates(spotify, dec6, ZoneOffset.UTC, Locale.US)
        assertEquals(25, historyOnDec6.size)
        // Newest first (reversed): Dec 5, 2026 is €11.99 · Paid, Nov 5, 2026 is €9.99 · Paid
        assertEquals("December 05, 2026", historyOnDec6[0].date)
        assertEquals("€11.99", historyOnDec6[0].formattedAmount)
        assertEquals("Paid", historyOnDec6[0].status)
        assertEquals("November 05, 2026", historyOnDec6[1].date)
        assertEquals("€9.99", historyOnDec6[1].formattedAmount)
        assertEquals("December 05, 2024", historyOnDec6.last().date)
        assertEquals("€9.99", historyOnDec6.last().formattedAmount)

        // With future endDate on Jan 5, 2027 viewed on Dec 4, 2026:
        // Scheduled future rows show €11.99 while Total paid remains €239.76
        val spotifyWithFutureEnd = spotify.copy(endDate = "January 05, 2027")
        assertEquals("€239.76", calculateTotalPaid(spotifyWithFutureEnd, dec4, ZoneOffset.UTC, Locale.US))
        val scheduledHistory = calculatePaymentDates(spotifyWithFutureEnd, dec4, ZoneOffset.UTC, Locale.US)
        assertEquals(26, scheduledHistory.size)
        assertEquals("January 05, 2027", scheduledHistory[0].date)
        assertEquals("Scheduled", scheduledHistory[0].status)
        assertEquals("€11.99", scheduledHistory[0].formattedAmount)
        assertEquals("December 05, 2026", scheduledHistory[1].date)
        assertEquals("Scheduled", scheduledHistory[1].status)
        assertEquals("€11.99", scheduledHistory[1].formattedAmount)
        assertEquals("November 05, 2026", scheduledHistory[2].date)
        assertEquals("Paid", scheduledHistory[2].status)
        assertEquals("€9.99", scheduledHistory[2].formattedAmount)
    }

    @Test
    fun priceHistory_sequentialChanges_typoFix_andCycleDateHelpers() {
        val start = LocalDate.of(2025, 1, 10)
        val startMillis = start.toEpochDay() * Payable.MILLIS_PER_DAY

        // First increase: 9.99 -> 10.99 on 2026-01-10
        val afterFirst = Payable.applyPriceChange(
            existingBillingDateMillis = startMillis,
            existingAmount = "9.99",
            existingCurrency = "EUR",
            existingSavedMainCurrency = null,
            existingSavedExchangeRate = null,
            existingSavedConvertedPrice = null,
            existingPriceHistory = emptyList(),
            newAmount = "10.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = LocalDate.of(2026, 1, 10)
        )
        // Second increase: 10.99 -> 12.99 on 2026-07-10
        val afterSecond = Payable.applyPriceChange(
            existingBillingDateMillis = startMillis,
            existingAmount = "10.99",
            existingCurrency = "EUR",
            existingSavedMainCurrency = null,
            existingSavedExchangeRate = null,
            existingSavedConvertedPrice = null,
            existingPriceHistory = afterFirst,
            newAmount = "12.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = LocalDate.of(2026, 7, 10)
        )
        // Replace the 2026-07-10 entry with 11.99 (no duplicate on same date)
        val replacedSecond = Payable.applyPriceChange(
            existingBillingDateMillis = startMillis,
            existingAmount = "12.99",
            existingCurrency = "EUR",
            existingSavedMainCurrency = null,
            existingSavedExchangeRate = null,
            existingSavedConvertedPrice = null,
            existingPriceHistory = afterSecond,
            newAmount = "11.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = LocalDate.of(2026, 7, 10)
        )
        assertEquals(3, replacedSecond.size)
        assertEquals("9.99", Payable.resolvePriceEntryForDate(LocalDate.of(2025, 12, 10), "11.99", "EUR", priceHistory = replacedSecond).amount)
        assertEquals("10.99", Payable.resolvePriceEntryForDate(LocalDate.of(2026, 6, 10), "11.99", "EUR", priceHistory = replacedSecond).amount)
        assertEquals("11.99", Payable.resolvePriceEntryForDate(LocalDate.of(2026, 8, 10), "11.99", "EUR", priceHistory = replacedSecond).amount)

        // Typo fix clears history
        val typoFixed = Payable.applyPriceChange(
            existingBillingDateMillis = startMillis,
            existingAmount = "11.99",
            existingCurrency = "EUR",
            existingSavedMainCurrency = null,
            existingSavedExchangeRate = null,
            existingSavedConvertedPrice = null,
            existingPriceHistory = replacedSecond,
            newAmount = "9.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = null
        )
        assertEquals(emptyList<PriceHistoryEntry>(), typoFixed)

        // Rebase initial history date when start date shifts earlier
        val newStartMillis = LocalDate.of(2024, 12, 10).toEpochDay() * Payable.MILLIS_PER_DAY
        val rebased = Payable.rebaseInitialHistoryDate(replacedSecond, startMillis, newStartMillis)
        assertEquals(newStartMillis, rebased.first().effectiveDateMillis)

        // Latest cycle date checks
        assertEquals(
            LocalDate.of(2026, 11, 5),
            Payable.latestCycleDateOnOrBefore(
                billingDate = LocalDate.of(2024, 12, 5),
                cycle = "Monthly",
                today = LocalDate.of(2026, 12, 4)
            )
        )
        assertEquals(
            LocalDate.of(2026, 12, 5),
            Payable.latestCycleDateOnOrBefore(
                billingDate = LocalDate.of(2024, 12, 5),
                cycle = "Monthly",
                today = LocalDate.of(2026, 12, 6)
            )
        )
        assertNull(
            Payable.latestCycleDateOnOrBefore(
                billingDate = LocalDate.of(2026, 12, 10),
                cycle = "Monthly",
                today = LocalDate.of(2026, 12, 4)
            )
        )
    }

    @Test
    fun priceHistory_multiCurrencyAndMainCurrencySwitch_convertsTotalPaidCleanly() {
        val start = LocalDate.of(2026, 1, 1)
        val march = LocalDate.of(2026, 3, 1)
        val history = Payable.applyPriceChange(
            existingBillingDateMillis = start.toEpochDay() * Payable.MILLIS_PER_DAY,
            existingAmount = "10.00",
            existingCurrency = "USD",
            existingSavedMainCurrency = "EUR",
            existingSavedExchangeRate = 0.8,
            existingSavedConvertedPrice = 8.0,
            existingPriceHistory = emptyList(),
            newAmount = "12.00",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = march
        )

        val entity = Payable.create(
            id = "multi-curr",
            title = "Cloud",
            amount = "12.00",
            billingDate = start,
            billingCycle = "Monthly",
            currency = "EUR",
            priceHistory = history
        )

        val ratesForEur = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "EUR", lastUpdatedAt = 0L)
        )
        val enrichedEur = entity.toEnrichedPayableItemData("EUR", ratesForEur)
        val april = LocalDate.of(2026, 4, 1)

        // Jan & Feb = $10.00 USD (= €8.00 each), Mar & Apr = €12.00 EUR each -> Total = €40.00
        assertEquals("€40.00", calculateTotalPaid(enrichedEur, april, ZoneOffset.UTC, Locale.US))

        // Payment list preserves original currency per period
        val items = calculatePaymentDates(enrichedEur, april, ZoneOffset.UTC, Locale.US)
        assertEquals(4, items.size)
        assertEquals("€12.00", items[0].formattedAmount)
        assertEquals("€12.00", items[1].formattedAmount)
        assertEquals("$10.00", items[2].formattedAmount)
        assertEquals("$10.00", items[3].formattedAmount)

        // Switching mainCurrency to GBP converts both USD and EUR segments via cross-rates
        val ratesForGbp = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L),
            "EUR" to ExchangeRate("EUR", rate = 1.20, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )
        val enrichedGbp = entity.toEnrichedPayableItemData("GBP", ratesForGbp)
        // Jan & Feb: 10 / 1.25 = 8.00 GBP each (16.00); Mar & Apr: 12 / 1.20 = 10.00 GBP each (20.00) -> £36.00
        assertEquals("£36.00", calculateTotalPaid(enrichedGbp, april, ZoneOffset.UTC, Locale.US))
    }

    private fun sampleItem(
        price: String = "10.00",
        billingStartDate: String,
        endDate: String? = null,
        isRecurring: Boolean = true
    ) = PayableItemData(
        id = "test-id",
        name = "Findomestic",
        planType = "Samsung Odyssey G8",
        price = price,
        currency = "EUR",
        dueDate = "In 3 days",
        icon = Icons.Default.Payment,
        backgroundColor = Color(0xFF4CAF50),
        isRecurring = isRecurring,
        billingStartDate = billingStartDate,
        billingCycle = "Monthly",
        endDate = endDate
    )
}
