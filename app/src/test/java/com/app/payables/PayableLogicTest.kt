package com.app.payables

import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.widget.WidgetPayablesFilter
import com.app.payables.widget.WidgetUtils
import com.app.payables.work.WidgetRefreshWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PayableLogicTest {

    @Test
    fun calculateNextDueDate_oneTimePastDateDoesNotAdvance() {
        val pastDate = LocalDate.now().minusDays(10)
        val result = Payable.calculateNextDueDate(pastDate, "Monthly", isRecurring = false)
        assertEquals(pastDate, result)
    }

    @Test
    fun calculateNextDueDate_recurringPastDateAdvancesToTodayOrFuture() {
        val pastDate = LocalDate.now().minusMonths(2).plusDays(3)
        val result = Payable.calculateNextDueDate(pastDate, "Monthly", isRecurring = true)
        assertFalse(result.isBefore(LocalDate.now()))
    }

    @Test
    fun advanceDueDateByCycle_advancesAllSupportedCycles() {
        val base = LocalDate.of(2026, 1, 15)
        assertEquals(LocalDate.of(2026, 1, 22), Payable.advanceDueDateByCycle(base, "Weekly"))
        assertEquals(LocalDate.of(2026, 2, 15), Payable.advanceDueDateByCycle(base, "Monthly"))
        assertEquals(LocalDate.of(2026, 4, 15), Payable.advanceDueDateByCycle(base, "Quarterly"))
        assertEquals(LocalDate.of(2027, 1, 15), Payable.advanceDueDateByCycle(base, "Yearly"))
    }

    @Test
    fun convertPayableAmount_ignoresStaleSavedPriceWhenMainCurrencyChanges() {
        val payable = Payable.create(
            id = "p1",
            title = "USD Plan",
            amount = "10.00",
            billingDate = LocalDate.now(),
            currency = "USD",
            savedMainCurrency = "EUR",
            savedExchangeRate = 0.9,
            savedConvertedPrice = 9.0
        )

        val ratesForGbp = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )

        // Uses live GBP rate (10 / 1.25 = 8.0), not stale EUR savedConvertedPrice (9.0)
        assertEquals(8.0, WidgetUtils.convertPayableAmount(payable, "GBP", ratesForGbp), 0.0001)
        // Same currency returns raw amount directly
        assertEquals(10.0, WidgetUtils.convertPayableAmount(payable, "USD", ratesForGbp), 0.0001)
        // Matching savedMainCurrency falls back to savedConvertedPrice when live rates unavailable
        assertEquals(9.0, WidgetUtils.convertPayableAmount(payable, "EUR", emptyMap()), 0.0001)
        assertTrue(WidgetUtils.formatDueText(0, withDuePrefix = true) == "Due today")
    }

    @Test
    fun convertPayableAmount_convertsFromCachedBaseCurrencyToNewMainCurrency() {
        val payable = Payable.create(
            id = "p-base",
            title = "EUR Plan",
            amount = "10.00",
            billingDate = LocalDate.now(),
            currency = "EUR"
        )
        val ratesForEur = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.2, baseCurrency = "EUR", lastUpdatedAt = 0L)
        )

        assertEquals(12.0, WidgetUtils.convertPayableAmount(payable, "USD", ratesForEur), 0.0001)
    }

    @Test
    fun calculateNextDueDate_respectsOneTimePayableFlag() {
        val pastDate = LocalDate.now().minusDays(5)
        val oneTime = Payable.create(
            id = "one-time",
            title = "Dentist",
            amount = "50.00",
            isRecurring = false,
            billingDate = pastDate
        )

        assertEquals(pastDate, WidgetUtils.calculateNextDueDate(oneTime))
        assertEquals("Overdue", WidgetUtils.formatDueText(-5, withDuePrefix = true))
        assertEquals("Overdue", WidgetUtils.formatDueText(-1))
        assertEquals("Due in 2 weeks", WidgetUtils.formatDueText(14, withDuePrefix = true))
        assertEquals("1 Month", WidgetUtils.formatDueText(35, capitalizeUnit = true))
    }

    @Test
    fun widgetUtils_respectsEndDateAndActiveCyclePrice() {
        val today = LocalDate.of(2026, 12, 4)
        val expiredRecurring = Payable.create(
            id = "expired-sub",
            title = "Old Lease",
            amount = "100.00",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 6, 1),
            billingCycle = "Monthly",
            currency = "EUR",
        )
        assertEquals(LocalDate.of(2026, 6, 1), WidgetUtils.calculateNextDueDate(expiredRecurring, today))

        val scheduledFuture = Payable.create(
            id = "future-hike",
            title = "Music",
            amount = "11.99",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 1, 5),
            billingCycle = "Monthly",
            currency = "EUR",
            priceHistory = listOf(
                PriceHistoryEntry(LocalDate.of(2026, 1, 5).toEpochDay() * Payable.MILLIS_PER_DAY, "9.99", "EUR"),
                PriceHistoryEntry(LocalDate.of(2026, 12, 5).toEpochDay() * Payable.MILLIS_PER_DAY, "11.99", "EUR"),
            ),
        )
        assertEquals(9.99, WidgetUtils.convertPayableAmount(scheduledFuture, "EUR", emptyMap(), today), 0.0001)
        assertEquals(
            11.99,
            WidgetUtils.convertPayableAmount(scheduledFuture, "EUR", emptyMap(), LocalDate.of(2026, 12, 5)),
            0.0001,
        )

        val summary = WidgetUtils.buildFourByTwoSummary(
            payables = listOf(expiredRecurring, scheduledFuture),
            mainCurrency = "EUR",
            ratesByCode = emptyMap(),
            showTomorrow = false,
            today = today,
        )
        // Expired recurring stays in the past and does not inflate "Due Soon" total or count
        assertEquals(1, summary.count)
        assertEquals(listOf("future-hike"), summary.upcomingPayables.map { it.payable.id })
    }

    @Test
    fun buildFourByTwoSummary_andUpcomingFilter_alignCountsAndLists() {
        val today = LocalDate.of(2026, 12, 10)
        val soonUsd = Payable.create(
            id = "soon",
            title = "Netflix",
            amount = "10.00",
            billingDate = today.plusDays(2),
            currency = "USD",
            billingCycle = "Monthly"
        )
        val laterEur = Payable.create(
            id = "later",
            title = "Domain",
            amount = "20.00",
            billingDate = today.plusMonths(2),
            currency = "EUR",
            billingCycle = "Yearly"
        )
        val rates = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "EUR", lastUpdatedAt = 0L)
        )

        val nextMode = WidgetUtils.buildFourByTwoSummary(
            payables = listOf(laterEur, soonUsd),
            mainCurrency = "EUR",
            ratesByCode = rates,
            showTomorrow = true,
            today = today
        )
        assertEquals("Next Due", nextMode.primaryLabel)
        assertEquals(2, nextMode.count)
        assertEquals("Total Active", nextMode.countLabel)
        assertEquals(2, nextMode.upcomingPayables.size)
        assertEquals("soon", nextMode.upcomingPayables.first().payable.id)
        assertEquals(WidgetUtils.formatAmount("EUR", 8.0), nextMode.formattedAmount)

        val monthMode = WidgetUtils.buildFourByTwoSummary(
            payables = listOf(laterEur, soonUsd),
            mainCurrency = "EUR",
            ratesByCode = rates,
            showTomorrow = false,
            today = today
        )
        assertEquals(1, monthMode.count)
        assertEquals("Due Soon", monthMode.countLabel)
        assertEquals(1, monthMode.upcomingPayables.size)
        assertEquals("soon", monthMode.upcomingPayables.first().payable.id)
        assertEquals(WidgetUtils.formatAmount("EUR", 8.0), monthMode.formattedAmount)
        assertEquals(
            monthMode.upcomingPayables.map { it.payable.id },
            WidgetUtils.getUpcomingPayables(listOf(laterEur, soonUsd), showAllActive = false, today = today)
                .map { it.payable.id }
        )

        val emptyNextMode = WidgetUtils.buildFourByTwoSummary(
            payables = emptyList(),
            mainCurrency = "EUR",
            ratesByCode = rates,
            showTomorrow = true,
            today = today
        )
        assertEquals("Next Due", emptyNextMode.primaryLabel)
        assertEquals(0, emptyNextMode.count)
        assertEquals(WidgetUtils.formatAmount("EUR", 0.0), emptyNextMode.formattedAmount)
    }

    @Test
    fun buildNextDueSummary_convertsAmountToMainCurrency() {
        val today = LocalDate.now()
        val payableUsd = Payable.create(
            id = "usd-1",
            title = "Cloud",
            amount = "25.00",
            billingDate = today.plusDays(3),
            currency = "USD",
            billingCycle = "Monthly"
        )
        val rates = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "EUR", lastUpdatedAt = 0L)
        )

        val summary = WidgetUtils.buildNextDueSummary(
            payables = listOf(payableUsd),
            mainCurrency = "EUR",
            ratesByCode = rates,
            today = today
        )
        assertEquals("usd-1", summary.payable?.id)
        assertEquals(3L, summary.daysUntil)
        assertEquals(WidgetUtils.formatAmount("EUR", 20.0), summary.formattedAmount)

        val emptySummary = WidgetUtils.buildNextDueSummary(
            payables = emptyList(),
            mainCurrency = "EUR",
            ratesByCode = rates,
            today = today
        )
        assertEquals(null, emptySummary.payable)
        assertEquals(WidgetUtils.formatAmount("EUR", 0.0), emptySummary.formattedAmount)
    }

    @Test
    fun computeCenterCropRect_cropsPortraitAndLandscapeToTargetAspect() {
        val portraitToWide = WidgetUtils.computeCenterCropRect(srcWidth = 400, srcHeight = 800, targetAspectRatio = 2f)
        assertEquals(WidgetUtils.CropRect(left = 0, top = 300, width = 400, height = 200), portraitToWide)

        val wideToSquare = WidgetUtils.computeCenterCropRect(srcWidth = 800, srcHeight = 400, targetAspectRatio = 1f)
        assertEquals(WidgetUtils.CropRect(left = 200, top = 0, width = 400, height = 400), wideToSquare)

        val matching = WidgetUtils.computeCenterCropRect(srcWidth = 400, srcHeight = 200, targetAspectRatio = 2f)
        assertEquals(WidgetUtils.CropRect(left = 0, top = 0, width = 400, height = 200), matching)
    }

    @Test
    fun computeTargetBitmapDimensions_andSampleSize_preserveHighResWithinByteBudget() {
        // Portrait 3000x4000 photo cropped to 2:1 -> 3000x1500 crop region
        val crop = WidgetUtils.computeCenterCropRect(srcWidth = 3000, srcHeight = 4000, targetAspectRatio = 2f)
        assertEquals(3000, crop.width)
        assertEquals(1500, crop.height)

        val rgb565MaxPixels = (750 * 1024) / 2
        val (targetW, targetH) = WidgetUtils.computeTargetBitmapDimensions(
            srcWidth = crop.width,
            srcHeight = crop.height,
            maxPixels = rgb565MaxPixels,
            maxWidthPx = 1080
        )
        assertTrue(targetW >= 850)
        assertTrue(targetW * targetH <= rgb565MaxPixels)

        val sampleSize = WidgetUtils.computeInSampleSizeForRegion(
            regionWidth = crop.width,
            regionHeight = crop.height,
            fullWidth = 3000,
            fullHeight = 4000,
            reqWidth = targetW,
            reqHeight = targetH
        )
        // Decodes at 1500x750 crop instead of shrinking the whole portrait image down to <= 480px
        assertEquals(2, sampleSize)

        // Small image is not upscaled beyond its native resolution
        val (smallW, smallH) = WidgetUtils.computeTargetBitmapDimensions(
            srcWidth = 400,
            srcHeight = 200,
            maxPixels = rgb565MaxPixels,
            maxWidthPx = 1080
        )
        assertEquals(400, smallW)
        assertEquals(200, smallH)

        // Full-res FileProvider mode uses full display width without Binder cap
        val fullResDisplayW = 1344
        val (uriW, uriH) = WidgetUtils.computeTargetBitmapDimensions(
            srcWidth = crop.width,
            srcHeight = crop.height,
            maxPixels = fullResDisplayW * fullResDisplayW,
            maxWidthPx = fullResDisplayW
        )
        assertEquals(1344, uriW)
        assertEquals(672, uriH)
    }

    @Test
    fun computeDelayUntilNextMidnightMillis_targetsNextDayAfterMidnight() {
        val zone = ZoneId.of("Europe/Rome")
        val midday = ZonedDateTime.of(2026, 12, 4, 15, 0, 0, 0, zone)
        // Next 00:01:00 on 2026-12-05 is 9h 1m later = 32,460,000 ms
        assertEquals(32_460_000L, WidgetRefreshWorker.computeDelayUntilNextMidnightMillis(midday))

        val lateNight = ZonedDateTime.of(2026, 12, 4, 23, 59, 30, 0, zone)
        // Next 00:01:00 on 2026-12-05 is 90 seconds later
        assertEquals(90_000L, WidgetRefreshWorker.computeDelayUntilNextMidnightMillis(lateNight))

        val rightAfterMidnight = ZonedDateTime.of(2026, 12, 5, 0, 0, 30, 0, zone)
        // Schedules next calendar day (2026-12-06 00:01:00) cleanly even during the first minute
        assertEquals(86_430_000L, WidgetRefreshWorker.computeDelayUntilNextMidnightMillis(rightAfterMidnight))
    }

    @Test
    fun buildFourByTwoSummary_filtersByAllThisWeekAndThisMonth() {
        val today = LocalDate.of(2026, 12, 10)
        val dueIn2Days = Payable.create(
            id = "week-item",
            title = "Cloud",
            amount = "10.00",
            billingDate = today.plusDays(2),
            currency = "EUR",
            billingCycle = "Monthly",
        )
        val dueIn15Days = Payable.create(
            id = "month-item",
            title = "Internet",
            amount = "30.00",
            billingDate = today.plusDays(15),
            currency = "EUR",
            billingCycle = "Monthly",
        )
        // Monthly payable due earlier this month rolls to Jan 5 (next month) and must be excluded from "This Month"
        val dueNextMonthEarly = Payable.create(
            id = "next-month-early",
            title = "Streaming",
            amount = "15.00",
            billingDate = LocalDate.of(2026, 12, 5),
            currency = "EUR",
            billingCycle = "Monthly",
        )
        val dueIn2Months = Payable.create(
            id = "later-item",
            title = "Domain",
            amount = "50.00",
            billingDate = today.plusMonths(2),
            currency = "EUR",
            billingCycle = "Yearly",
        )
        val allItems = listOf(dueIn2Months, dueNextMonthEarly, dueIn15Days, dueIn2Days)

        val weekSummary = WidgetUtils.buildFourByTwoSummary(
            payables = allItems,
            mainCurrency = "EUR",
            ratesByCode = emptyMap(),
            showTomorrow = false,
            today = today,
            payablesFilter = WidgetPayablesFilter.ThisWeek,
        )
        assertEquals(1, weekSummary.count)
        assertEquals("This Week", weekSummary.primaryLabel)
        assertEquals("This Week", weekSummary.countLabel)
        assertEquals(listOf("week-item"), weekSummary.upcomingPayables.map { it.payable.id })
        assertEquals(WidgetUtils.formatAmount("EUR", 10.0), weekSummary.formattedAmount)

        val monthSummary = WidgetUtils.buildFourByTwoSummary(
            payables = allItems,
            mainCurrency = "EUR",
            ratesByCode = emptyMap(),
            showTomorrow = true,
            today = today,
            payablesFilter = WidgetPayablesFilter.ThisMonth,
        )
        assertEquals(2, monthSummary.count)
        assertEquals("Next Due", monthSummary.primaryLabel)
        assertEquals("This Month", monthSummary.countLabel)
        assertEquals(listOf("week-item", "month-item"), monthSummary.upcomingPayables.map { it.payable.id })
        assertEquals(WidgetUtils.formatAmount("EUR", 10.0), monthSummary.formattedAmount)

        val allSummary = WidgetUtils.buildFourByTwoSummary(
            payables = allItems,
            mainCurrency = "EUR",
            ratesByCode = emptyMap(),
            showTomorrow = false,
            today = today,
            payablesFilter = WidgetPayablesFilter.All,
        )
        assertEquals(4, allSummary.count)
        assertEquals("All Active", allSummary.primaryLabel)
        assertEquals("Total Active", allSummary.countLabel)
        assertEquals(
            listOf("week-item", "month-item", "next-month-early", "later-item"),
            allSummary.upcomingPayables.map { it.payable.id },
        )
        assertEquals(WidgetUtils.formatAmount("EUR", 105.0), allSummary.formattedAmount)

        assertEquals(
            listOf("week-item"),
            WidgetUtils.getUpcomingPayables(allItems, WidgetPayablesFilter.ThisWeek, today).map { it.payable.id },
        )
        assertEquals(
            WidgetPayablesFilter.ThisWeek,
            WidgetPayablesFilter.fromStoredValue("this_week"),
        )
        assertEquals(
            WidgetPayablesFilter.All,
            WidgetPayablesFilter.fromStoredValue("unknown"),
        )
    }
}
