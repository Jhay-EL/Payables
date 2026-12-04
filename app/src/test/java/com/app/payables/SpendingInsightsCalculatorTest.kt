package com.app.payables

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payment
import androidx.compose.ui.graphics.Color
import com.app.payables.data.BreakdownDimension
import com.app.payables.data.ForecastTrend
import com.app.payables.data.Payable
import com.app.payables.data.PayableDao
import com.app.payables.data.PayableRepository
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.RankedCostType
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import com.app.payables.ui.PayableItemData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class SpendingInsightsCalculatorTest {

    @Test
    fun repositoryAggregations_excludeOneTimePayablesAndDropZeroCategories() = runBlocking {
        val recurringNetflix = Payable.create(
            id = "sub-1",
            title = "Netflix",
            amount = "15,00", // comma decimal format
            billingDate = LocalDate.of(2026, 12, 5),
            isRecurring = true,
            billingCycle = "Monthly",
            currency = "EUR",
            category = "Entertainment",
        )
        val oneTimeFlight = Payable.create(
            id = "one-1",
            title = "Flight",
            amount = "500.00",
            billingDate = LocalDate.of(2026, 12, 10),
            isRecurring = false,
            billingCycle = "Monthly",
            currency = "EUR",
            category = "Travel",
        )
        val unknownCycleSub = Payable.create(
            id = "sub-2",
            title = "Custom",
            amount = "10.00",
            billingDate = LocalDate.of(2026, 12, 5),
            isRecurring = true,
            billingCycle = "CustomUnknown",
            currency = "EUR",
            category = "Not set",
        )

        val proxyDao = Proxy.newProxyInstance(
            PayableDao::class.java.classLoader,
            arrayOf(PayableDao::class.java),
        ) { _, method, _ ->
            if (method.name == "getActivePayables") {
                flowOf(listOf(recurringNetflix, oneTimeFlight, unknownCycleSub))
            } else {
                throw UnsupportedOperationException("Unexpected call: ${method.name}")
            }
        } as PayableDao

        val repo = PayableRepository(proxyDao, context = null)
        val monthlyAvg = repo.getAverageCostConverted(
            timeframe = SpendingTimeframe.Monthly,
            mainCurrency = "EUR",
            exchangeRatesByCode = emptyMap(),
        ).first()

        // 15.00 + 10.00 (unknown cycle falls back to monthly, NOT daily) + 0.00 (one-time excluded)
        assertEquals(25.0, monthlyAvg, 0.01)

        val perCategory = repo.getSpendingPerCategoryConverted(
            timeframe = SpendingTimeframe.Monthly,
            mainCurrency = "EUR",
            exchangeRatesByCode = emptyMap(),
        ).first()

        assertEquals(mapOf("Entertainment" to 15.0, "Not set" to 10.0), perCategory)
        assertTrue("Travel" !in perCategory)
    }

    @Test
    fun forecast_respectsEndDateOneTimeAndPriceHistory() {
        val today = LocalDate.of(2026, 12, 4)

        // Monthly €20 ending after 2 future payments (Dec 10, Jan 10)
        val endingSoon = item(
            id = "ending",
            name = "Installment",
            price = "20.00",
            billingCycle = "Monthly",
            isRecurring = true,
            nextDue = LocalDate.of(2026, 12, 10),
            endDate = LocalDate.of(2027, 1, 10),
        )

        // One-time €50 due in 2 months (inside 3M window)
        val oneTimeUpcoming = item(
            id = "onetime",
            name = "Dentist",
            price = "50.00",
            billingCycle = "Monthly",
            isRecurring = false,
            nextDue = LocalDate.of(2027, 2, 1),
        )

        val forecast = SpendingInsightsCalculator.calculateSpendingForecast(
            payables = listOf(endingSoon, oneTimeUpcoming),
            today = today,
        )

        // 3M [2026-12-04, 2027-03-04): Dec 10 (€20) + Jan 10 (€20) + Feb 1 (€50) = €90
        assertEquals(90.0, forecast.forecast3Months, 0.001)
        // 6M & 1Y have no further payments after Feb 1
        assertEquals(90.0, forecast.forecast6Months, 0.001)
        assertEquals(90.0, forecast.forecast1Year, 0.001)

        // Monthly run-rate is €20/mo:
        // 3M avg = 90/3 = 30 -> Up
        // 6M avg = 90/6 = 15 -> Down
        // 1Y avg = 90/12 = 7.5 -> Down
        assertEquals(ForecastTrend.Up, forecast.trend3Months)
        assertEquals(ForecastTrend.Down, forecast.trend6Months)
        assertEquals(ForecastTrend.Down, forecast.trend1Year)
    }

    @Test
    fun forecast_appliesScheduledPriceHistoryChanges() {
        val today = LocalDate.of(2026, 12, 4)
        val nextDue = LocalDate.of(2026, 12, 10)
        val increaseDate = LocalDate.of(2027, 1, 10)

        val spotify = item(
            id = "spotify",
            name = "Spotify",
            price = "10.00",
            billingCycle = "Monthly",
            isRecurring = true,
            nextDue = nextDue,
            priceHistory = listOf(
                PriceHistoryEntry(
                    effectiveDateMillis = LocalDate.of(2026, 1, 10).toEpochDay() * Payable.MILLIS_PER_DAY,
                    amount = "10.00",
                    currency = "EUR",
                ),
                PriceHistoryEntry(
                    effectiveDateMillis = increaseDate.toEpochDay() * Payable.MILLIS_PER_DAY,
                    amount = "15.00",
                    currency = "EUR",
                ),
            ),
        )

        val forecast = SpendingInsightsCalculator.calculateSpendingForecast(
            payables = listOf(spotify),
            today = today,
        )

        // 3M [Dec 4, Mar 4): Dec 10 (€10) + Jan 10 (€15) + Feb 10 (€15) = €40
        assertEquals(40.0, forecast.forecast3Months, 0.001)
        // 6M: €10 + 5 * €15 = €85
        assertEquals(85.0, forecast.forecast6Months, 0.001)
        // 1Y: €10 + 11 * €15 = €175
        assertEquals(175.0, forecast.forecast1Year, 0.001)
    }

    @Test
    fun topExpensivePayables_ranksRecurringWeeklyVsMonthlyVsOneTimeVsEndedToday() {
        val today = LocalDate.of(2026, 12, 4)

        val weeklyPlan = item(
            id = "weekly",
            name = "Meal Box",
            price = "10.00",
            billingCycle = "Weekly",
            isRecurring = true,
            nextDue = today.plusDays(2),
        )
        val monthlyPlan = item(
            id = "monthly",
            name = "Cloud",
            price = "40.00",
            billingCycle = "Monthly",
            isRecurring = true,
            nextDue = today.plusDays(5),
        )
        val oneTimeHigh = item(
            id = "onetime",
            name = "Flight",
            price = "500.00",
            billingCycle = "Monthly",
            isRecurring = false,
            nextDue = today.plusDays(10),
        )
        val dueTodayFinalEndDate = item(
            id = "ending-today",
            name = "Gym Promo",
            price = "100.00",
            billingCycle = "Monthly",
            isRecurring = true,
            nextDue = today,
            endDate = today,
        )

        val ranked = SpendingInsightsCalculator.topExpensivePayables(
            payables = listOf(monthlyPlan, weeklyPlan, oneTimeHigh, dueTodayFinalEndDate),
            limit = 5,
            today = today,
        )

        // weeklyPlan: 10 * (365.25 / 7) ≈ 521.79 (Annualized)
        // oneTimeHigh: 500.00 (OneTime, NOT 500 * 12)
        // monthlyPlan: 40 * 12 = 480.00 (Annualized)
        // dueTodayFinalEndDate: 100.00 (Remaining, 1 final payment today is NOT dropped)
        assertEquals(listOf("weekly", "onetime", "monthly", "ending-today"), ranked.map { it.payable.id })
        assertEquals(RankedCostType.Annualized, ranked[0].costType)
        assertEquals(RankedCostType.OneTime, ranked[1].costType)
        assertEquals(500.0, ranked[1].rankedCost, 0.001)
        assertEquals(480.0, ranked[2].rankedCost, 0.001)
        assertEquals(RankedCostType.Remaining, ranked[3].costType)
        assertEquals(100.0, ranked[3].rankedCost, 0.001)
    }

    @Test
    fun countUnconvertedPayables_detectsMissingExchangeRatesOnlyForForeignCurrencies() {
        val eur = item(id = "1", name = "A", price = "10", currency = "EUR", convertedPrice = null)
        val usdConverted = item(id = "2", name = "B", price = "10", currency = "USD", convertedPrice = 9.2)
        val jpyMissing = item(id = "3", name = "C", price = "1000", currency = "JPY", convertedPrice = null)

        val count = SpendingInsightsCalculator.countUnconvertedPayables(
            payables = listOf(eur, usdConverted, jpyMissing),
            mainCurrency = "EUR",
        )
        assertEquals(1, count)
    }

    @Test
    fun forecast_computesRemainingThisMonthNextMonthAnd12MonthTimeline() {
        val today = LocalDate.of(2026, 12, 4)
        val monthly = item(
            id = "m1",
            name = "Cloud",
            price = "20.00",
            billingCycle = "Monthly",
            nextDue = LocalDate.of(2026, 12, 10),
        )
        val yearlySpike = item(
            id = "y1",
            name = "Car Insurance",
            price = "300.00",
            billingCycle = "Yearly",
            nextDue = LocalDate.of(2027, 3, 15),
        )

        val forecast = SpendingInsightsCalculator.calculateSpendingForecast(
            payables = listOf(monthly, yearlySpike),
            today = today,
        )

        assertEquals(20.0, forecast.dueRemainingThisMonth, 0.001)
        assertEquals(20.0, forecast.dueNextMonth, 0.001)
        assertEquals(12, forecast.monthlyTimeline.size)
        assertEquals(YearMonth.of(2026, 12), forecast.monthlyTimeline.first().month)
        val marchPoint = forecast.monthlyTimeline.first { it.month == YearMonth.of(2027, 3) }
        assertEquals(320.0, marchPoint.amount, 0.001)
        assertEquals(2, marchPoint.paymentCount)
    }

    @Test
    fun breakdown_groupsByPaymentMethodAndBillingCycleAndDrillsDown() {
        val p1 = item(
            id = "p1",
            name = "Netflix",
            price = "15.00",
            billingCycle = "Monthly",
            category = "Entertainment",
            paymentMethod = "Visa",
        )
        val p2 = item(
            id = "p2",
            name = "Domain",
            price = "12.00",
            billingCycle = "Yearly",
            category = "Tech",
            paymentMethod = "Visa",
        )
        val p3 = item(
            id = "p3",
            name = "Flight",
            price = "400.00",
            billingCycle = "Monthly",
            isRecurring = false,
            category = "Travel",
            paymentMethod = "Cash",
        )

        val byPayment = SpendingInsightsCalculator.calculateBreakdown(
            payables = listOf(p1, p2, p3),
            dimension = BreakdownDimension.PaymentMethod,
            timeframe = SpendingTimeframe.Monthly,
        )
        // Visa: 15.0 + (12.0 / 12) = 16.0; Cash (one-time) excluded
        assertEquals(1, byPayment.size)
        assertEquals(16.0, byPayment["Visa"] ?: 0.0, 0.01)

        val byCycle = SpendingInsightsCalculator.calculateBreakdown(
            payables = listOf(p1, p2, p3),
            dimension = BreakdownDimension.BillingCycle,
            timeframe = SpendingTimeframe.Yearly,
        )
        assertEquals(180.0, byCycle["Monthly"] ?: 0.0, 0.01)
        assertEquals(12.0, byCycle["Yearly"] ?: 0.0, 0.01)

        val visaItems = SpendingInsightsCalculator.payablesMatchingBreakdownKey(
            payables = listOf(p1, p2, p3),
            dimension = BreakdownDimension.PaymentMethod,
            key = "Visa",
        )
        assertEquals(listOf("p1", "p2"), visaItems.map { it.id })
    }

    @Test
    fun historicalSpend_respectsPausedFinishedEndDateAndPriceHistory() {
        val today = LocalDate.of(2026, 12, 4)

        // Active monthly started 2026-10-01 -> Oct 1, Nov 1, Dec 1 = 3 payments (all 2026, 1 in Dec)
        val active = item(
            id = "a1",
            name = "Music",
            price = "10.00",
            billingCycle = "Monthly",
            billingDate = LocalDate.of(2026, 10, 1),
        )
        // Paused monthly started 2025-11-01, paused 2026-01-15 -> Nov 1, Dec 1 (2025), Jan 1 (2026) = 3 payments
        val paused = item(
            id = "p1",
            name = "Gym",
            price = "30.00",
            billingCycle = "Monthly",
            billingDate = LocalDate.of(2025, 11, 1),
            isPaused = true,
            pausedAtMillis = LocalDate.of(2026, 1, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        // One-time paid in 2025-05-01
        val oneTimePast = item(
            id = "o1",
            name = "Keyboard",
            price = "100.00",
            isRecurring = false,
            billingDate = LocalDate.of(2025, 5, 1),
        )

        val history = SpendingInsightsCalculator.calculateHistoricalSpend(
            allPayables = listOf(active, paused, oneTimePast),
            today = today,
            zoneId = ZoneOffset.UTC,
        )

        assertEquals(10.0, history.paidThisMonth, 0.001) // Dec 1 active
        assertEquals(60.0, history.paidYearToDate, 0.001) // 3 * 10 (Oct, Nov, Dec) + 1 * 30 (Jan)
        assertEquals(220.0, history.paidAllTime, 0.001) // 30 + 90 + 100
        assertEquals(7, history.totalPaymentsCount)
    }

    @Test
    fun extractRecentPriceChanges_returnsSortedDeltas() {
        val olderChange = item(
            id = "old",
            name = "Cloud",
            price = "12.00",
            billingCycle = "Monthly",
            priceHistory = listOf(
                PriceHistoryEntry(LocalDate.of(2025, 1, 1).toEpochDay() * Payable.MILLIS_PER_DAY, "10.00", "EUR"),
                PriceHistoryEntry(LocalDate.of(2026, 1, 1).toEpochDay() * Payable.MILLIS_PER_DAY, "12.00", "EUR"),
            ),
        )
        val newerDrop = item(
            id = "new",
            name = "Streaming",
            price = "8.00",
            billingCycle = "Monthly",
            priceHistory = listOf(
                PriceHistoryEntry(LocalDate.of(2025, 6, 1).toEpochDay() * Payable.MILLIS_PER_DAY, "11.00", "EUR"),
                PriceHistoryEntry(LocalDate.of(2026, 11, 1).toEpochDay() * Payable.MILLIS_PER_DAY, "8.00", "EUR"),
            ),
        )

        val changes = SpendingInsightsCalculator.extractRecentPriceChanges(
            allPayables = listOf(olderChange, newerDrop),
            mainCurrency = "EUR",
        )

        assertEquals(listOf("new", "old"), changes.map { it.payable.id })
        assertEquals(-3.0, changes[0].deltaInMainCurrency ?: 0.0, 0.001)
        assertEquals(2.0, changes[1].deltaInMainCurrency ?: 0.0, 0.001)
    }

    @Test
    fun pausedAndExpiring_computesSavingsAndUpcomingEndings() {
        val today = LocalDate.of(2026, 12, 4)
        val paused = item(
            id = "p1",
            name = "Paused Sub",
            price = "15.00",
            billingCycle = "Monthly",
            isPaused = true,
        )
        val expiringSoon = item(
            id = "e1",
            name = "Promo Plan",
            price = "25.00",
            billingCycle = "Monthly",
            endDate = today.plusDays(20),
        )
        val expiringFar = item(
            id = "e2",
            name = "Long Plan",
            price = "50.00",
            billingCycle = "Monthly",
            endDate = today.plusDays(150),
        )

        val summary = SpendingInsightsCalculator.calculatePausedAndExpiring(
            allPayables = listOf(paused, expiringSoon, expiringFar),
            today = today,
            horizonDays = 90L,
        )

        assertEquals(1, summary.pausedCount)
        assertEquals(15.0, summary.monthlySavedFromPaused, 0.001)
        assertEquals(180.0, summary.yearlySavedFromPaused, 0.001)
        assertEquals(1, summary.expiringSoon.size)
        assertEquals("e1", summary.expiringSoon.first().payable.id)
        assertEquals(20L, summary.expiringSoon.first().daysRemaining)
    }

    @Test
    fun summarizeForDashboard_computesMonthlyTotalAndTopCategory() {
        val p1 = item(id = "1", name = "A", price = "120.00", billingCycle = "Yearly", category = "Tech")
        val p2 = item(id = "2", name = "B", price = "30.00", billingCycle = "Monthly", category = "Entertainment")
        val oneTime = item(id = "3", name = "C", price = "999.00", isRecurring = false, category = "Travel")

        val summary = SpendingInsightsCalculator.summarizeForDashboard(listOf(p1, p2, oneTime))
        assertEquals(40.0, summary.monthlyTotal, 0.01)
        assertEquals(2, summary.activeRecurringCount)
        assertEquals("Entertainment", summary.topCategoryName)
    }

    private fun item(
        id: String,
        name: String,
        price: String,
        currency: String = "EUR",
        convertedPrice: Double? = null,
        category: String = "General",
        paymentMethod: String = "Not set",
        billingCycle: String = "Monthly",
        isRecurring: Boolean = true,
        isPaused: Boolean = false,
        pausedAtMillis: Long? = null,
        isFinished: Boolean = false,
        finishedAtMillis: Long? = null,
        billingDate: LocalDate = LocalDate.of(2026, 12, 1),
        nextDue: LocalDate = LocalDate.of(2026, 12, 10),
        endDate: LocalDate? = null,
        priceHistory: List<PriceHistoryEntry> = emptyList(),
    ) = PayableItemData(
        id = id,
        name = name,
        planType = billingCycle,
        price = price,
        currency = currency,
        dueDate = "soon",
        icon = Icons.Default.Payment,
        backgroundColor = Color.Blue,
        category = category,
        paymentMethod = paymentMethod,
        isRecurring = isRecurring,
        isPaused = isPaused,
        isFinished = isFinished,
        billingCycle = billingCycle,
        billingDateMillis = billingDate.toEpochDay() * Payable.MILLIS_PER_DAY,
        nextDueDateMillis = nextDue.toEpochDay() * Payable.MILLIS_PER_DAY,
        pausedAtMillis = pausedAtMillis,
        finishedAtMillis = finishedAtMillis,
        endDateMillis = endDate?.toEpochDay()?.times(Payable.MILLIS_PER_DAY),
        convertedPrice = convertedPrice,
        mainCurrency = "EUR",
        priceHistory = priceHistory,
    )
}
