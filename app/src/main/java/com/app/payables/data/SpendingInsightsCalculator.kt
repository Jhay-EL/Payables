package com.app.payables.data

import com.app.payables.ui.PayableItemData
import com.app.payables.util.CurrencyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class ForecastTrend {
    Up,
    Down,
    Stable,
}

data class MonthlyCashFlowPoint(
    val month: YearMonth,
    val amount: Double,
    val paymentCount: Int,
)

data class SpendingForecast(
    val forecast3Months: Double,
    val forecast6Months: Double,
    val forecast1Year: Double,
    val trend3Months: ForecastTrend,
    val trend6Months: ForecastTrend,
    val trend1Year: ForecastTrend,
    val dueRemainingThisMonth: Double = 0.0,
    val dueNextMonth: Double = 0.0,
    val monthlyTimeline: List<MonthlyCashFlowPoint> = emptyList(),
)

enum class RankedCostType {
    Annualized,
    Remaining,
    OneTime,
}

data class RankedPayable(
    val payable: PayableItemData,
    val rankedCost: Double,
    val costType: RankedCostType,
)

enum class BreakdownDimension(val label: String) {
    Category("Category"),
    PaymentMethod("Payment"),
    BillingCycle("Cycle"),
}

data class HistoricalSpendSummary(
    val paidThisMonth: Double,
    val paidYearToDate: Double,
    val paidAllTime: Double,
    val totalPaymentsCount: Int,
)

data class PriceChangeInsight(
    val payable: PayableItemData,
    val previousAmount: Double,
    val previousCurrency: String,
    val newAmount: Double,
    val newCurrency: String,
    val deltaInMainCurrency: Double?,
    val effectiveDate: LocalDate,
    val billingCycle: String,
)

data class ExpiringPayableInfo(
    val payable: PayableItemData,
    val endDate: LocalDate,
    val daysRemaining: Long,
    val monthlyDropOff: Double,
)

data class PausedAndExpiringSummary(
    val pausedCount: Int,
    val monthlySavedFromPaused: Double,
    val yearlySavedFromPaused: Double,
    val expiringSoon: List<ExpiringPayableInfo>,
)

data class DashboardInsightsSummary(
    val monthlyTotal: Double,
    val activeRecurringCount: Int,
    val topCategoryName: String?,
    val topCategoryAmount: Double,
)

data class YtdMonthComparisonPoint(
    val monthNumber: Int,
    val currentYearAmount: Double,
    val previousYearAmount: Double,
)

data class YtdComparisonSummary(
    val currentYear: Int,
    val previousYear: Int,
    val currentYearYtdTotal: Double,
    val previousYearSamePeriodTotal: Double,
    val previousYearFullTotal: Double,
    val ytdDeltaAmount: Double,
    val ytdDeltaPercent: Double?,
    val monthlyComparison: List<YtdMonthComparisonPoint>,
    val currentMonthlyRunRate: Double,
    val originalMonthlyBaseline: Double,
    val annualizedHikeImpact: Double,
)

data class PriceHikeImpactItem(
    val payable: PayableItemData,
    val previousMonthlyMain: Double,
    val currentMonthlyMain: Double,
    val previousCycleRaw: Double,
    val previousCycleCurrency: String,
    val currentCycleRaw: Double,
    val currentCycleCurrency: String,
    val percentChange: Double,
    val annualizedDeltaMain: Double,
    val effectiveDate: LocalDate,
)

/**
 * Shared pure-Kotlin calculation helpers for Spending Insights across repository flows and UI.
 */
object SpendingInsightsCalculator {
    const val DAYS_PER_WEEK = 7.0
    const val DAYS_PER_MONTH = 30.4375
    const val DAYS_PER_QUARTER = 91.3125
    const val DAYS_PER_YEAR = 365.25
    private const val MAX_OCCURRENCE_ITERATIONS = 1000
    private const val MAX_HISTORICAL_ITERATIONS = 5000
    private const val TREND_THRESHOLD = 0.05

    fun parseAmount(raw: String): Double {
        val parsed = CurrencyFormatter.parseAmount(raw) ?: return 0.0
        return if (parsed.isFinite()) parsed else 0.0
    }

    /**
     * Scales an ongoing recurring [amountValue] from its [billingCycle] into [timeframe].
     * Non-recurring (one-time) payables contribute `0.0` to recurring run-rate averages.
     */
    fun scaleAmountForTimeframe(
        amountValue: Double,
        billingCycle: String,
        timeframe: SpendingTimeframe,
        isRecurring: Boolean = true,
    ): Double {
        if (!isRecurring) return 0.0
        val dailyAmount = when (billingCycle.trim().lowercase()) {
            "weekly" -> amountValue / DAYS_PER_WEEK
            "monthly" -> amountValue / DAYS_PER_MONTH
            "quarterly" -> amountValue / DAYS_PER_QUARTER
            "yearly" -> amountValue / DAYS_PER_YEAR
            else -> amountValue / DAYS_PER_MONTH
        }
        return when (timeframe) {
            SpendingTimeframe.Daily -> dailyAmount
            SpendingTimeframe.Weekly -> dailyAmount * DAYS_PER_WEEK
            SpendingTimeframe.Monthly -> dailyAmount * DAYS_PER_MONTH
            SpendingTimeframe.Yearly -> dailyAmount * DAYS_PER_YEAR
        }
    }

    /**
     * Resolves [payable]'s current price in its enriched `mainCurrency`, returning `null` when
     * the payable uses a foreign currency with no available exchange rate so totals never mix
     * unconverted currencies.
     */
    fun resolvedMainCurrencyAmount(payable: PayableItemData): Double? {
        val main = payable.mainCurrency?.trim()?.uppercase()
        val curr = payable.currency.trim().uppercase()
        return when {
            (main == null) || (curr == main) -> parseAmount(payable.price)
            payable.convertedPrice != null -> payable.convertedPrice
            else -> null
        }
    }

    fun monthlyEquivalentCost(payable: PayableItemData): Double {
        val amount = resolvedMainCurrencyAmount(payable) ?: return 0.0
        return scaleAmountForTimeframe(
            amountValue = amount,
            billingCycle = payable.billingCycle,
            timeframe = SpendingTimeframe.Monthly,
            isRecurring = payable.isRecurring,
        )
    }

    /**
     * Groups active recurring [payables] by [dimension], normalized to [timeframe],
     * omitting zero-amount and unconverted foreign entries.
     */
    fun calculateBreakdown(
        payables: List<PayableItemData>,
        dimension: BreakdownDimension,
        timeframe: SpendingTimeframe,
    ): Map<String, Double> {
        val totals = LinkedHashMap<String, Double>()
        for (payable in payables) {
            if (!payable.isRecurring) continue
            val amount = resolvedMainCurrencyAmount(payable) ?: continue
            val scaled = scaleAmountForTimeframe(
                amountValue = amount,
                billingCycle = payable.billingCycle,
                timeframe = timeframe,
                isRecurring = true,
            )
            if (scaled <= 0.0) continue
            val key = breakdownKeyFor(payable, dimension)
            totals[key] = (totals[key] ?: 0.0) + scaled
        }
        return totals
    }

    fun payablesMatchingBreakdownKey(
        payables: List<PayableItemData>,
        dimension: BreakdownDimension,
        key: String,
    ): List<PayableItemData> = payables
        .asSequence()
        .filter { it.isRecurring && (breakdownKeyFor(it, dimension) == key) }
        .sortedByDescending(::monthlyEquivalentCost)
        .toList()

    private fun breakdownKeyFor(
        payable: PayableItemData,
        dimension: BreakdownDimension,
    ): String = when (dimension) {
        BreakdownDimension.Category -> payable.category.ifBlank { "Not set" }
        BreakdownDimension.PaymentMethod -> payable.paymentMethod.ifBlank { "Not set" }
        BreakdownDimension.BillingCycle -> when (payable.billingCycle.trim().lowercase()) {
            "weekly" -> "Weekly"
            "monthly" -> "Monthly"
            "quarterly" -> "Quarterly"
            "yearly" -> "Yearly"
            else -> "Monthly"
        }
    }

    /**
     * Projects actual scheduled cash-flow totals over the next 3M, 6M, and 1Y windows
     * `[today, today.plusMonths(n))`, plus remaining-this-month, next-month, and a 12-month timeline.
     */
    fun calculateSpendingForecast(
        payables: List<PayableItemData>,
        today: LocalDate = LocalDate.now(),
    ): SpendingForecast {
        val currentMonth = YearMonth.from(today)
        val nextMonth = currentMonth.plusMonths(1)
        val endOfCurrentMonth = today.withDayOfMonth(today.lengthOfMonth())
        val endOfNextMonthExclusive = nextMonth.plusMonths(1).atDay(1)
        val horizon3End = today.plusMonths(3)
        val horizon6End = today.plusMonths(6)
        val horizon12End = today.plusMonths(12)

        var total3M = 0.0
        var total6M = 0.0
        var total1Y = 0.0
        var dueRemainingThisMonth = 0.0
        var dueNextMonth = 0.0

        val monthlyTotals = LinkedHashMap<YearMonth, Pair<Double, Int>>(12)
        for (offset in 0L until 12L) {
            monthlyTotals[currentMonth.plusMonths(offset)] = 0.0 to 0
        }

        val maxEndExclusive = if (endOfNextMonthExclusive.isAfter(horizon12End)) endOfNextMonthExclusive else horizon12End

        for (payable in payables) {
            forEachScheduledOccurrence(payable, today, maxEndExclusive) { date, amount ->
                if (date.isBefore(horizon3End)) total3M += amount
                if (date.isBefore(horizon6End)) total6M += amount
                if (date.isBefore(horizon12End)) {
                    total1Y += amount
                    val ym = YearMonth.from(date)
                    monthlyTotals[ym]?.let { (prevAmount, prevCount) ->
                        monthlyTotals[ym] = (prevAmount + amount) to (prevCount + 1)
                    }
                }
                if (!date.isAfter(endOfCurrentMonth)) {
                    dueRemainingThisMonth += amount
                } else if (YearMonth.from(date) == nextMonth) {
                    dueNextMonth += amount
                }
            }
        }

        val timeline = monthlyTotals.map { (month, stats) ->
            MonthlyCashFlowPoint(month = month, amount = stats.first, paymentCount = stats.second)
        }

        val monthlyRunRate = payables.sumOf(::monthlyEquivalentCost)

        return SpendingForecast(
            forecast3Months = total3M,
            forecast6Months = total6M,
            forecast1Year = total1Y,
            trend3Months = computeTrend(total3M / 3.0, monthlyRunRate),
            trend6Months = computeTrend(total6M / 6.0, monthlyRunRate),
            trend1Year = computeTrend(total1Y / 12.0, monthlyRunRate),
            dueRemainingThisMonth = dueRemainingThisMonth,
            dueNextMonth = dueNextMonth,
            monthlyTimeline = timeline,
        )
    }

    /**
     * Iterates over every historical payment occurrence up through [today], respecting pause/finish
     * timestamps, planned end dates, and [PayableItemData.priceHistory].
     */
    private inline fun forEachHistoricalOccurrence(
        allPayables: List<PayableItemData>,
        today: LocalDate,
        zoneId: ZoneId,
        onOccurrence: (PayableItemData, LocalDate, Double) -> Unit,
    ) {
        for (payable in allPayables) {
            val startDate = resolveStartDate(payable, today)
            val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            val statusCutoff = when {
                payable.isPaused && (payable.pausedAtMillis != null) ->
                    millisToLocalDate(payable.pausedAtMillis, zoneId)
                payable.isFinished && (payable.finishedAtMillis != null) -> {
                    val finishedDate = millisToLocalDate(payable.finishedAtMillis, zoneId)
                    if ((paidThroughDate != null) && paidThroughDate.isAfter(finishedDate)) paidThroughDate else finishedDate
                }
                else -> if ((paidThroughDate != null) && paidThroughDate.isAfter(today)) paidThroughDate else today
            }
            val maxAllowed = if (!payable.isPaused && (paidThroughDate != null) && paidThroughDate.isAfter(today)) {
                paidThroughDate
            } else {
                today
            }
            val effectiveCutoff = if (statusCutoff.isAfter(maxAllowed)) maxAllowed else statusCutoff
            val plannedEnd = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            val cutoffDate = if ((plannedEnd != null) && plannedEnd.isBefore(effectiveCutoff)) plannedEnd else effectiveCutoff

            if (startDate.isAfter(cutoffDate)) continue

            if (!payable.isRecurring) {
                onOccurrence(payable, startDate, resolveOccurrenceAmount(payable, startDate))
            } else {
                var currentDate = startDate
                var iterations = 0
                while (!currentDate.isAfter(cutoffDate) && (iterations < MAX_HISTORICAL_ITERATIONS)) {
                    onOccurrence(payable, currentDate, resolveOccurrenceAmount(payable, currentDate))
                    currentDate = Payable.advanceDueDateByCycle(currentDate, payable.billingCycle)
                    iterations++
                }
            }
        }
    }

    /**
     * Aggregates historical payments from all payables (active, paused, and finished)
     * up through [today], pause/finish timestamps, and planned end dates, resolving [PayableItemData.priceHistory].
     */
    fun calculateHistoricalSpend(
        allPayables: List<PayableItemData>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): HistoricalSpendSummary {
        val currentMonth = YearMonth.from(today)
        var paidThisMonth = 0.0
        var paidYtd = 0.0
        var paidAllTime = 0.0
        var count = 0

        forEachHistoricalOccurrence(allPayables, today, zoneId) { _, date, amount ->
            paidAllTime += amount
            if (date.year == today.year) paidYtd += amount
            if (YearMonth.from(date) == currentMonth) paidThisMonth += amount
            count++
        }

        return HistoricalSpendSummary(
            paidThisMonth = paidThisMonth,
            paidYearToDate = paidYtd,
            paidAllTime = paidAllTime,
            totalPaymentsCount = count,
        )
    }

    /**
     * Computes Year-to-Date (YTD) spend comparison between [today]'s year and the prior year
     * (both same-period YTD and month-by-month breakdown), plus active run-rate vs. original baseline.
     */
    fun calculateYtdComparison(
        allPayables: List<PayableItemData>,
        mainCurrency: String,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): YtdComparisonSummary {
        val currentYear = today.year
        val previousYear = currentYear - 1
        val previousYearSameDate = today.minusYears(1)

        var currentYtd = 0.0
        var previousSamePeriod = 0.0
        var previousFull = 0.0
        val currentByMonth = DoubleArray(12)
        val previousByMonth = DoubleArray(12)

        forEachHistoricalOccurrence(allPayables, today, zoneId) { _, date, amount ->
            when (date.year) {
                currentYear -> {
                    currentYtd += amount
                    currentByMonth[date.monthValue - 1] += amount
                }
                previousYear -> {
                    previousFull += amount
                    previousByMonth[date.monthValue - 1] += amount
                    if (!date.isAfter(previousYearSameDate)) {
                        previousSamePeriod += amount
                    }
                }
            }
        }

        val activeRecurring = allPayables.filter { isActivePayable(it) && it.isRecurring }
        val currentMonthlyRunRate = activeRecurring.sumOf(::monthlyEquivalentCost)
        val originalMonthlyBaseline = activeRecurring.sumOf { payable ->
            val normalized = Payable.normalizePriceHistory(payable.priceHistory)
            if (normalized.isEmpty()) {
                monthlyEquivalentCost(payable)
            } else {
                val earliest = normalized.first()
                val earliestMain = resolveEntryInMainCurrency(earliest, payable, mainCurrency)
                if (earliestMain != null) {
                    scaleAmountForTimeframe(
                        amountValue = earliestMain,
                        billingCycle = payable.billingCycle,
                        timeframe = SpendingTimeframe.Monthly,
                        isRecurring = true,
                    )
                } else {
                    monthlyEquivalentCost(payable)
                }
            }
        }

        val ytdDelta = currentYtd - previousSamePeriod
        val ytdDeltaPct = if (previousSamePeriod > 0.0) {
            (ytdDelta / previousSamePeriod) * 100.0
        } else {
            null
        }

        val monthlyPoints = (1..12).map { month ->
            YtdMonthComparisonPoint(
                monthNumber = month,
                currentYearAmount = currentByMonth[month - 1],
                previousYearAmount = previousByMonth[month - 1],
            )
        }

        return YtdComparisonSummary(
            currentYear = currentYear,
            previousYear = previousYear,
            currentYearYtdTotal = currentYtd,
            previousYearSamePeriodTotal = previousSamePeriod,
            previousYearFullTotal = previousFull,
            ytdDeltaAmount = ytdDelta,
            ytdDeltaPercent = ytdDeltaPct,
            monthlyComparison = monthlyPoints,
            currentMonthlyRunRate = currentMonthlyRunRate,
            originalMonthlyBaseline = originalMonthlyBaseline,
            annualizedHikeImpact = (currentMonthlyRunRate - originalMonthlyBaseline) * 12.0,
        )
    }

    /**
     * Extracts positive price increases from recorded [PriceHistoryEntry] records, sorted by impact.
     */
    fun extractPriceHikeImpacts(
        allPayables: List<PayableItemData>,
        mainCurrency: String,
    ): List<PriceHikeImpactItem> {
        val results = mutableListOf<PriceHikeImpactItem>()
        for (payable in allPayables) {
            if (payable.priceHistory.size < 2) continue
            val normalized = Payable.normalizePriceHistory(payable.priceHistory)
            if (normalized.size < 2) continue
            val prev = normalized[normalized.size - 2]
            val curr = normalized[normalized.size - 1]
            val prevRaw = parseAmount(prev.amount)
            val currRaw = parseAmount(curr.amount)
            val prevMain = resolveEntryInMainCurrency(prev, payable, mainCurrency) ?: continue
            val currMain = resolveEntryInMainCurrency(curr, payable, mainCurrency) ?: continue
            if (currMain <= prevMain + 0.0001) continue

            val prevMonthly = if (payable.isRecurring) {
                scaleAmountForTimeframe(prevMain, payable.billingCycle, SpendingTimeframe.Monthly, true)
            } else {
                prevMain
            }
            val currMonthly = if (payable.isRecurring) {
                scaleAmountForTimeframe(currMain, payable.billingCycle, SpendingTimeframe.Monthly, true)
            } else {
                currMain
            }
            val pct = if (prevMain > 0.0) ((currMain - prevMain) / prevMain) * 100.0 else 0.0
            val annualized = if (payable.isRecurring) (currMonthly - prevMonthly) * 12.0 else (currMain - prevMain)

            results.add(
                PriceHikeImpactItem(
                    payable = payable,
                    previousMonthlyMain = prevMonthly,
                    currentMonthlyMain = currMonthly,
                    previousCycleRaw = prevRaw,
                    previousCycleCurrency = prev.currency,
                    currentCycleRaw = currRaw,
                    currentCycleCurrency = curr.currency,
                    percentChange = pct,
                    annualizedDeltaMain = annualized,
                    effectiveDate = LocalDate.ofEpochDay(curr.effectiveDateMillis / Payable.MILLIS_PER_DAY),
                ),
            )
        }
        return results.sortedByDescending(PriceHikeImpactItem::annualizedDeltaMain)
    }

    /**
     * Extracts recent price changes from payables that have >= 2 recorded [PriceHistoryEntry] segments.
     */
    fun extractRecentPriceChanges(
        allPayables: List<PayableItemData>,
        mainCurrency: String,
        limit: Int = 5,
    ): List<PriceChangeInsight> {
        if (limit <= 0) return emptyList()
        val results = mutableListOf<PriceChangeInsight>()
        for (payable in allPayables) {
            if (payable.priceHistory.size < 2) continue
            val normalized = Payable.normalizePriceHistory(payable.priceHistory)
            if (normalized.size < 2) continue
            val prev = normalized[normalized.size - 2]
            val curr = normalized[normalized.size - 1]
            val prevRaw = parseAmount(prev.amount)
            val currRaw = parseAmount(curr.amount)
            val prevMain = resolveEntryInMainCurrency(prev, payable, mainCurrency)
            val currMain = resolveEntryInMainCurrency(curr, payable, mainCurrency)
            val deltaMain = if ((prevMain != null) && (currMain != null)) currMain - prevMain else null

            // Skip no-op entries where both raw and converted values are identical
            if ((prev.currency == curr.currency) && (kotlin.math.abs(currRaw - prevRaw) < 0.0001)) continue

            results.add(
                PriceChangeInsight(
                    payable = payable,
                    previousAmount = prevRaw,
                    previousCurrency = prev.currency,
                    newAmount = currRaw,
                    newCurrency = curr.currency,
                    deltaInMainCurrency = deltaMain,
                    effectiveDate = LocalDate.ofEpochDay(curr.effectiveDateMillis / Payable.MILLIS_PER_DAY),
                    billingCycle = if (payable.isRecurring) payable.billingCycle else "One-time",
                ),
            )
        }
        return results
            .asSequence()
            .sortedByDescending(PriceChangeInsight::effectiveDate)
            .take(limit)
            .toList()
    }

    /**
     * Computes monthly/yearly savings from paused subscriptions and lists active subscriptions
     * scheduled to end within [horizonDays].
     */
    fun calculatePausedAndExpiring(
        allPayables: List<PayableItemData>,
        today: LocalDate = LocalDate.now(),
        horizonDays: Long = 90L,
    ): PausedAndExpiringSummary {
        val paused = allPayables.filter(::isPausedOnlyPayable)
        val monthlySaved = paused.sumOf(::monthlyEquivalentCost)

        val horizonEnd = today.plusDays(horizonDays)
        val expiring = allPayables
            .asSequence()
            .filter(::isActivePayable)
            .mapNotNull { payable ->
                val endMillis = payable.endDateMillis ?: return@mapNotNull null
                val endDate = LocalDate.ofEpochDay(endMillis / Payable.MILLIS_PER_DAY)
                if (endDate.isBefore(today) || endDate.isAfter(horizonEnd)) {
                    null
                } else {
                    ExpiringPayableInfo(
                        payable = payable,
                        endDate = endDate,
                        daysRemaining = ChronoUnit.DAYS.between(today, endDate),
                        monthlyDropOff = monthlyEquivalentCost(payable),
                    )
                }
            }
            .sortedBy(ExpiringPayableInfo::endDate)
            .toList()

        return PausedAndExpiringSummary(
            pausedCount = paused.size,
            monthlySavedFromPaused = monthlySaved,
            yearlySavedFromPaused = monthlySaved * 12.0,
            expiringSoon = expiring,
        )
    }

    fun summarizeForDashboard(activePayables: List<PayableItemData>): DashboardInsightsSummary {
        var monthlyTotal = 0.0
        var recurringCount = 0
        val categoryTotals = HashMap<String, Double>()

        for (payable in activePayables) {
            if (!payable.isRecurring) continue
            val monthly = monthlyEquivalentCost(payable)
            monthlyTotal += monthly
            recurringCount++
            if (monthly > 0.0) {
                val cat = payable.category.ifBlank { "Not set" }
                categoryTotals[cat] = (categoryTotals[cat] ?: 0.0) + monthly
            }
        }

        val topEntry = categoryTotals.maxByOrNull { (_, value) -> value }
        return DashboardInsightsSummary(
            monthlyTotal = monthlyTotal,
            activeRecurringCount = recurringCount,
            topCategoryName = topEntry?.key,
            topCategoryAmount = topEntry?.value ?: 0.0,
        )
    }

    fun estimateAnnualOrRemainingCost(
        payable: PayableItemData,
        today: LocalDate = LocalDate.now(),
    ): Pair<Double, RankedCostType> {
        val baseAmount = resolvedMainCurrencyAmount(payable) ?: 0.0
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

        if (!payable.isRecurring) {
            if ((endDate != null) && endDate.isBefore(today)) {
                return 0.0 to RankedCostType.OneTime
            }
            return baseAmount to RankedCostType.OneTime
        }

        if (endDate != null) {
            if (endDate.isBefore(today)) {
                return 0.0 to RankedCostType.Remaining
            }
            var currentDue = resolveFirstDueDate(payable, today)
            while (currentDue.isBefore(today) && !currentDue.isAfter(endDate)) {
                currentDue = Payable.advanceDueDateByCycle(currentDue, payable.billingCycle)
            }
            var total = 0.0
            var count = 0
            while (!currentDue.isAfter(endDate) && (count < MAX_OCCURRENCE_ITERATIONS)) {
                total += resolveOccurrenceAmount(payable, currentDue)
                count++
                currentDue = Payable.advanceDueDateByCycle(currentDue, payable.billingCycle)
            }
            return total to RankedCostType.Remaining
        }

        val annualized = scaleAmountForTimeframe(
            amountValue = baseAmount,
            billingCycle = payable.billingCycle,
            timeframe = SpendingTimeframe.Yearly,
            isRecurring = true,
        )
        return annualized to RankedCostType.Annualized
    }

    fun topExpensivePayables(
        payables: List<PayableItemData>,
        limit: Int = 5,
        today: LocalDate = LocalDate.now(),
    ): List<RankedPayable> {
        if (limit <= 0) return emptyList()
        return payables
            .asSequence()
            .map { payable ->
                val (cost, type) = estimateAnnualOrRemainingCost(payable, today)
                RankedPayable(payable = payable, rankedCost = cost, costType = type)
            }
            .sortedWith(
                compareByDescending(RankedPayable::rankedCost)
                    .thenBy { (payable) -> payable.name.lowercase() },
            )
            .take(limit)
            .toList()
    }

    fun countUnconvertedPayables(
        payables: List<PayableItemData>,
        mainCurrency: String,
    ): Int = payables.count { payable -> isUnconvertedPayable(payable, mainCurrency) }

    private fun isUnconvertedPayable(
        payable: PayableItemData,
        mainCurrency: String,
    ): Boolean = (payable.currency != mainCurrency) && (payable.convertedPrice == null)

    private inline fun forEachScheduledOccurrence(
        payable: PayableItemData,
        windowStart: LocalDate,
        windowEndExclusive: LocalDate,
        onOccurrence: (LocalDate, Double) -> Unit,
    ) {
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        if ((endDate != null) && endDate.isBefore(windowStart)) return

        val firstDue = resolveFirstDueDate(payable, windowStart)
        if (!payable.isRecurring) {
            val withinEnd = (endDate == null) || !firstDue.isAfter(endDate)
            if (!firstDue.isBefore(windowStart) && firstDue.isBefore(windowEndExclusive) && withinEnd) {
                onOccurrence(firstDue, resolveOccurrenceAmount(payable, firstDue))
            }
            return
        }

        var currentDue = firstDue
        var guard = 0
        while (currentDue.isBefore(windowStart) && (guard < MAX_OCCURRENCE_ITERATIONS)) {
            val next = Payable.advanceDueDateByCycle(currentDue, payable.billingCycle)
            if ((endDate != null) && next.isAfter(endDate)) {
                currentDue = next
                break
            }
            currentDue = next
            guard++
        }

        var count = 0
        while (currentDue.isBefore(windowEndExclusive) &&
            ((endDate == null) || !currentDue.isAfter(endDate)) &&
            (count < MAX_OCCURRENCE_ITERATIONS)
        ) {
            onOccurrence(currentDue, resolveOccurrenceAmount(payable, currentDue))
            currentDue = Payable.advanceDueDateByCycle(currentDue, payable.billingCycle)
            count++
        }
    }

    private fun resolveFirstDueDate(
        payable: PayableItemData,
        fallbackDate: LocalDate,
    ): LocalDate = when {
        payable.nextDueDateMillis > 0L -> LocalDate.ofEpochDay(payable.nextDueDateMillis / Payable.MILLIS_PER_DAY)
        payable.billingDateMillis > 0L -> LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        else -> fallbackDate
    }

    private fun resolveStartDate(
        payable: PayableItemData,
        fallbackDate: LocalDate,
    ): LocalDate = when {
        payable.billingDateMillis > 0L -> LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        else -> fallbackDate
    }

    private fun millisToLocalDate(millis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()

    private fun resolveEntryInMainCurrency(
        entry: PriceHistoryEntry,
        payable: PayableItemData,
        mainCurrency: String,
    ): Double? {
        val raw = parseAmount(entry.amount)
        return when {
            entry.currency == mainCurrency -> raw
            (entry.savedMainCurrency == mainCurrency) && (entry.savedConvertedPrice != null) -> entry.savedConvertedPrice
            (entry.currency == payable.currency) && (payable.mainCurrency == mainCurrency) && (payable.exchangeRate != null) ->
                raw * payable.exchangeRate
            else -> null
        }
    }

    private fun resolveOccurrenceAmount(
        payable: PayableItemData,
        occurrenceDate: LocalDate,
    ): Double {
        if (payable.priceHistory.isEmpty()) {
            return resolvedMainCurrencyAmount(payable) ?: 0.0
        }
        val (_, amount, currency, savedMainCurrency, _, savedConvertedPrice) = Payable.resolvePriceEntryForDate(
            date = occurrenceDate,
            fallbackAmount = payable.price,
            fallbackCurrency = payable.currency,
            fallbackMainCurrency = payable.mainCurrency,
            fallbackExchangeRate = payable.exchangeRate,
            fallbackConvertedPrice = payable.convertedPrice,
            priceHistory = payable.priceHistory,
        )
        val rawAmount = parseAmount(amount)
        val normalizedMain = payable.mainCurrency?.trim()?.uppercase()
        val normalizedEntryCurrency = currency.trim().uppercase()
        val normalizedSavedMain = savedMainCurrency?.trim()?.uppercase()
        val normalizedPayableCurrency = payable.currency.trim().uppercase()
        return when {
            normalizedMain == null -> rawAmount
            normalizedEntryCurrency == normalizedMain -> rawAmount
            (normalizedSavedMain == normalizedMain) && (savedConvertedPrice != null) ->
                savedConvertedPrice
            (normalizedEntryCurrency == normalizedPayableCurrency) && (payable.exchangeRate != null) ->
                rawAmount * payable.exchangeRate
            else -> 0.0
        }
    }

    private fun computeTrend(
        projectedMonthlyAvg: Double,
        currentMonthlyRunRate: Double,
    ): ForecastTrend {
        if (currentMonthlyRunRate <= 0.0) {
            return if (projectedMonthlyAvg > 0.0) ForecastTrend.Up else ForecastTrend.Stable
        }
        val ratio = projectedMonthlyAvg / currentMonthlyRunRate
        return when {
            ratio > (1.0 + TREND_THRESHOLD) -> ForecastTrend.Up
            ratio < (1.0 - TREND_THRESHOLD) -> ForecastTrend.Down
            else -> ForecastTrend.Stable
        }
    }

    private fun isPausedOnlyPayable(payable: PayableItemData): Boolean =
        payable.isPaused && !payable.isFinished

    private fun isActivePayable(payable: PayableItemData): Boolean =
        !payable.isPaused && !payable.isFinished
}
