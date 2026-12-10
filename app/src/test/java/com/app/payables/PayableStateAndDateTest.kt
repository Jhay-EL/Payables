package com.app.payables

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payment
import androidx.compose.ui.graphics.Color
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.ui.CategoryData
import com.app.payables.ui.PayableItemData
import com.app.payables.ui.buildCategoryDropdownOptions
import com.app.payables.ui.buildPaymentMethodDropdownOptions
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
        // Paid rows appear first (most recent first), followed by upcoming scheduled rows chronologically at €11.99 while Total paid remains €239.76
        val spotifyWithFutureEnd = spotify.copy(endDate = "January 05, 2027")
        assertEquals("€239.76", calculateTotalPaid(spotifyWithFutureEnd, dec4, ZoneOffset.UTC, Locale.US))
        val scheduledHistory = calculatePaymentDates(spotifyWithFutureEnd, dec4, ZoneOffset.UTC, Locale.US)
        assertEquals(26, scheduledHistory.size)
        assertEquals("November 05, 2026", scheduledHistory[0].date)
        assertEquals("Paid", scheduledHistory[0].status)
        assertEquals("€9.99", scheduledHistory[0].formattedAmount)
        assertEquals("December 05, 2024", scheduledHistory[23].date)
        assertEquals("Paid", scheduledHistory[23].status)
        assertEquals("December 05, 2026", scheduledHistory[24].date)
        assertEquals("Scheduled", scheduledHistory[24].status)
        assertEquals("€11.99", scheduledHistory[24].formattedAmount)
        assertEquals("January 05, 2027", scheduledHistory[25].date)
        assertEquals("Scheduled", scheduledHistory[25].status)
        assertEquals("€11.99", scheduledHistory[25].formattedAmount)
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

    @Test
    fun buildCategoryDropdownOptions_usesCategoryNamesNotCountsAndPreservesOrphanedSelection() {
        val categories = listOf(
            CategoryData(name = "Entertainment", count = "3", color = Color.Red, icon = Icons.Default.Payment, id = "c1"),
            CategoryData(name = "Food & Drink", count = "1", color = Color.Blue, icon = Icons.Default.Payment, id = "c2"),
            CategoryData(name = "Personal", count = "6", color = Color.Green, icon = Icons.Default.Payment, id = "c3")
        )

        val addOptions = buildCategoryDropdownOptions(categories)
        assertEquals(
            listOf("Not set", "Entertainment", "Food & Drink", "Personal"),
            addOptions
        )

        val editOptionsWithOrphan = buildCategoryDropdownOptions(categories, currentCategory = "Legacy")
        assertEquals(
            listOf("Not set", "Entertainment", "Food & Drink", "Personal", "Legacy"),
            editOptionsWithOrphan
        )
    }

    @Test
    fun toEnrichedPayableItemData_usesActiveCyclePriceUntilFutureEffectiveDateAndPreservesConfigured() {
        val start = LocalDate.of(2024, 12, 5)
        val futureEffective = LocalDate.of(2026, 12, 10)
        val history = Payable.applyPriceChange(
            existingBillingDateMillis = start.toEpochDay() * Payable.MILLIS_PER_DAY,
            existingAmount = "10.00",
            existingCurrency = "USD",
            existingSavedMainCurrency = "EUR",
            existingSavedExchangeRate = 0.8,
            existingSavedConvertedPrice = 8.0,
            existingPriceHistory = emptyList(),
            newAmount = "11.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            effectiveDate = futureEffective,
        )
        val entity = Payable.create(
            id = "future-price",
            title = "Spotify",
            amount = "11.99",
            billingDate = start,
            billingCycle = "Monthly",
            currency = "EUR",
            priceHistory = history,
        )
        val ratesForEur = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "EUR", lastUpdatedAt = 0L),
        )

        val beforeChange = entity.toEnrichedPayableItemData("EUR", ratesForEur, today = LocalDate.of(2026, 12, 4))
        assertEquals("10.00", beforeChange.price)
        assertEquals("USD", beforeChange.currency)
        assertEquals(8.0, beforeChange.convertedPrice ?: 0.0, 0.0001)
        assertEquals("11.99", beforeChange.configuredPrice)
        assertEquals("EUR", beforeChange.configuredCurrency)
        assertNull(beforeChange.configuredConvertedPrice)

        val onEffectiveDate = entity.toEnrichedPayableItemData("EUR", ratesForEur, today = futureEffective)
        assertEquals("11.99", onEffectiveDate.price)
        assertEquals("EUR", onEffectiveDate.currency)
        assertNull(onEffectiveDate.convertedPrice)
        assertEquals("11.99", onEffectiveDate.configuredPrice)
    }

    @Test
    fun resolveUpdatedPriceHistoryOnSave_clearsOneTimeAndReconcilesMovedDates() {
        val start = LocalDate.of(2025, 1, 10)
        val startMillis = start.toEpochDay() * Payable.MILLIS_PER_DAY
        val midChange = LocalDate.of(2026, 1, 10)
        val futureChange = LocalDate.of(2026, 12, 20)
        val today = LocalDate.of(2026, 12, 4)

        val twoChanges = listOf(
            PriceHistoryEntry(startMillis, "9.99", "EUR"),
            PriceHistoryEntry(midChange.toEpochDay() * Payable.MILLIS_PER_DAY, "10.99", "EUR"),
            PriceHistoryEntry(futureChange.toEpochDay() * Payable.MILLIS_PER_DAY, "12.99", "EUR"),
        )

        // Switching recurring -> One time clears recurring priceHistory
        val clearedForOneTime = Payable.resolveUpdatedPriceHistoryOnSave(
            isRecurring = false,
            oldBillingDateMillis = startMillis,
            newBillingDateMillis = startMillis,
            oldAmount = "12.99",
            oldCurrency = "EUR",
            oldSavedMainCurrency = null,
            oldSavedExchangeRate = null,
            oldSavedConvertedPrice = null,
            existingPriceHistory = twoChanges,
            newAmount = "15.00",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            applyPriceChangeOption = false,
            effectiveDate = null,
            today = today,
        )
        assertEquals(emptyList<PriceHistoryEntry>(), clearedForOneTime)

        // Moving billingDate into the future clears prior history
        val futureBilling = LocalDate.of(2026, 12, 15).toEpochDay() * Payable.MILLIS_PER_DAY
        val clearedForFutureBilling = Payable.resolveUpdatedPriceHistoryOnSave(
            isRecurring = true,
            oldBillingDateMillis = startMillis,
            newBillingDateMillis = futureBilling,
            oldAmount = "12.99",
            oldCurrency = "EUR",
            oldSavedMainCurrency = null,
            oldSavedExchangeRate = null,
            oldSavedConvertedPrice = null,
            existingPriceHistory = twoChanges,
            newAmount = "12.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            applyPriceChangeOption = false,
            effectiveDate = null,
            today = today,
        )
        assertEquals(emptyList<PriceHistoryEntry>(), clearedForFutureBilling)

        // Moving billingDate forward past Jan 2026 preserves future Dec 20 entry with Jan 2026 rate as new baseline
        val juneMillis = LocalDate.of(2026, 6, 10).toEpochDay() * Payable.MILLIS_PER_DAY
        val rebasedPartial = Payable.resolveUpdatedPriceHistoryOnSave(
            isRecurring = true,
            oldBillingDateMillis = startMillis,
            newBillingDateMillis = juneMillis,
            oldAmount = "12.99",
            oldCurrency = "EUR",
            oldSavedMainCurrency = null,
            oldSavedExchangeRate = null,
            oldSavedConvertedPrice = null,
            existingPriceHistory = twoChanges,
            newAmount = "12.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            applyPriceChangeOption = false,
            effectiveDate = null,
            today = today,
        )
        assertEquals(2, rebasedPartial.size)
        assertEquals(juneMillis, rebasedPartial[0].effectiveDateMillis)
        assertEquals("10.99", rebasedPartial[0].amount)
        assertEquals(futureChange.toEpochDay() * Payable.MILLIS_PER_DAY, rebasedPartial[1].effectiveDateMillis)
        assertEquals("12.99", rebasedPartial[1].amount)

        // Simultaneous backdated billingDate + new price change anchors baseline at new billingDateMillis
        val backdatedMillis = LocalDate.of(2026, 1, 1).toEpochDay() * Payable.MILLIS_PER_DAY
        val backdatedChange = Payable.resolveUpdatedPriceHistoryOnSave(
            isRecurring = true,
            oldBillingDateMillis = LocalDate.of(2026, 6, 1).toEpochDay() * Payable.MILLIS_PER_DAY,
            newBillingDateMillis = backdatedMillis,
            oldAmount = "9.99",
            oldCurrency = "EUR",
            oldSavedMainCurrency = null,
            oldSavedExchangeRate = null,
            oldSavedConvertedPrice = null,
            existingPriceHistory = emptyList(),
            newAmount = "11.99",
            newCurrency = "EUR",
            newSavedMainCurrency = null,
            newSavedExchangeRate = null,
            newSavedConvertedPrice = null,
            applyPriceChangeOption = true,
            effectiveDate = LocalDate.of(2027, 1, 1),
            today = today,
        )
        assertEquals(2, backdatedChange.size)
        assertEquals(backdatedMillis, backdatedChange[0].effectiveDateMillis)
        assertEquals("9.99", backdatedChange[0].amount)
    }

    @Test
    fun buildPaymentMethodDropdownOptions_formatsCustomCardsAndPreservesOrphans() {
        val methods = listOf(
            CustomPaymentMethod.create(
                name = "MPS",
                lastFourDigits = "5886",
                iconName = "CreditCard",
            ),
        )
        val matched = buildPaymentMethodDropdownOptions(methods, currentPaymentMethod = "MPS")
        assertEquals(
            listOf("Not set", "Credit Card", "Debit Card", "Bank Transfer", "PayPal", "Custom", "MPS •••• 5886"),
            matched,
        )
        val orphaned = buildPaymentMethodDropdownOptions(methods, currentPaymentMethod = "Old Card")
        assertEquals(
            listOf("Not set", "Credit Card", "Debit Card", "Bank Transfer", "PayPal", "Custom", "MPS •••• 5886", "Old Card"),
            orphaned,
        )
        val customGuard = buildPaymentMethodDropdownOptions(methods, currentPaymentMethod = "Custom")
        assertEquals(matched, customGuard)
    }

    @Test
    fun markPayableAsPaid_advancesRecurringCycles_finishesOneTimeAndFinalCycle_andUpdatesTotalsAndHistory() {
        val today = LocalDate.of(2026, 12, 9)
        val discord = Payable.create(
            id = "discord-1",
            title = "Discord",
            amount = "3.79",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 7, 10),
            billingCycle = "Monthly",
            currency = "EUR",
        )

        val beforeItem = discord.toPayableItemData(today = today)
        assertEquals("December 10, 2026", formatNextBillingDate(beforeItem, today))
        assertEquals("€18.95", calculateTotalPaid(beforeItem, today, ZoneOffset.UTC, Locale.US)) // 5 payments: Jul..Nov

        val transition = Payable.markPayableAsPaid(discord, today = today, nowMillis = 123_456L)
        assertEquals(LocalDate.of(2026, 12, 10), transition.markedDueDate)
        assertEquals(LocalDate.of(2027, 1, 10), transition.nextDueDate)
        assertEquals(false, transition.updatedPayable.isFinished)

        val afterItem = transition.updatedPayable.toPayableItemData(today = today)
        assertEquals("January 10, 2027", formatNextBillingDate(afterItem, today))
        assertEquals("€22.74", calculateTotalPaid(afterItem, today, ZoneOffset.UTC, Locale.US)) // 6 payments: Jul..Dec
        val paymentDates = calculatePaymentDates(afterItem, today, ZoneOffset.UTC, Locale.US)
        assertEquals(6, paymentDates.size)
        assertEquals("December 10, 2026", paymentDates.first().date)
        assertEquals("Paid", paymentDates.first().status)

        // Yearly recurring also advances cleanly to next year
        val yearly = Payable.create(
            id = "yearly-1",
            title = "Domain",
            amount = "20.00",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 12, 10),
            billingCycle = "Yearly",
        )
        val yearlyTransition = Payable.markPayableAsPaid(yearly, today = today)
        assertEquals(LocalDate.of(2027, 12, 10), yearlyTransition.nextDueDate)

        // Final installment at endDate marks as finished
        val finalInstallment = discord.copy(endDateMillis = LocalDate.of(2026, 12, 10).toEpochDay() * Payable.MILLIS_PER_DAY)
        val finalTransition = Payable.markPayableAsPaid(finalInstallment, today = today, nowMillis = 555L)
        assertNull(finalTransition.nextDueDate)
        assertEquals(true, finalTransition.updatedPayable.isFinished)
        assertEquals(555L, finalTransition.updatedPayable.finishedAtMillis)

        // One-time bill marks as finished
        val oneTime = Payable.create(
            id = "once-1",
            title = "Ticket",
            amount = "50.00",
            isRecurring = false,
            billingDate = LocalDate.of(2026, 12, 10),
        )
        val oneTimeTransition = Payable.markPayableAsPaid(oneTime, today = today, nowMillis = 777L)
        assertNull(oneTimeTransition.nextDueDate)
        assertEquals(true, oneTimeTransition.updatedPayable.isFinished)
        assertEquals("€50.00", calculateTotalPaid(oneTimeTransition.updatedPayable.toPayableItemData(today), today, ZoneOffset.UTC, Locale.US))

        // Reverting recurring paid payable restores December 10, 2026 due date and previous total paid
        val revertedRecurring = Payable.markPayableAsUnpaid(transition.updatedPayable, today = today)
        assertNull(revertedRecurring.paidThroughMillis)
        val revertedItem = revertedRecurring.toPayableItemData(today = today)
        assertEquals("December 10, 2026", formatNextBillingDate(revertedItem, today))
        assertEquals("€18.95", calculateTotalPaid(revertedItem, today, ZoneOffset.UTC, Locale.US))

        // Reverting finished one-time payable reactivates it
        val revertedOneTime = Payable.markPayableAsUnpaid(oneTimeTransition.updatedPayable, today = today)
        assertEquals(false, revertedOneTime.isFinished)
        assertNull(revertedOneTime.finishedAtMillis)
        assertNull(revertedOneTime.paidThroughMillis)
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
