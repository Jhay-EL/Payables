package com.app.payables.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.GeminiResult
import com.app.payables.data.NanoAvailability
import com.app.payables.data.Payable
import com.app.payables.util.AppLanguageManager
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.SettingsManager
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Periodic worker that generates and delivers AI-powered weekly and monthly
 * payable summary notifications when push notifications and an AI engine are enabled.
 */
class AiSummaryNotificationWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "AiSummaryNotifWorker"
        const val WORK_NAME = "ai-summary-notification-worker"
        private const val MAX_CYCLE_STEPS = 2000

        private fun formatShortDate(date: LocalDate, locale: Locale = AppLanguageManager.getEffectiveLocale()): String =
            date.format(DateTimeFormatter.ofPattern("MMM d", locale))

        fun syncScheduling(context: Context) {
            val settingsManager = SettingsManager(context)
            val shouldRun = settingsManager.isPushNotificationsEnabled() &&
                (settingsManager.isAiWeeklySummaryEnabled() || settingsManager.isAiMonthlySummaryEnabled())

            val workManager = WorkManager.getInstance(context)
            if (shouldRun) {
                val request = PeriodicWorkRequestBuilder<AiSummaryNotificationWorker>(
                    6,
                    TimeUnit.HOURS,
                ).build()
                workManager.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            } else {
                workManager.cancelUniqueWork(WORK_NAME)
            }
        }
    }

    private data class PeriodSummaryStats(
        val periodLabel: String,
        val activePayableCount: Int,
        val paidCount: Int,
        val paidTotal: Double,
        val remainingCount: Int,
        val remainingTotal: Double,
        val remainingTitles: List<String>,
        val nextUpcomingTitle: String?,
        val nextUpcomingDate: LocalDate?,
    )

    override suspend fun doWork(): Result {
        val context = applicationContext
        val app = context as? PayablesApplication ?: return Result.success()
        val settingsManager = app.settingsManager

        if (!settingsManager.isPushNotificationsEnabled()) {
            return Result.success()
        }

        val weeklyEnabled = settingsManager.isAiWeeklySummaryEnabled()
        val monthlyEnabled = settingsManager.isAiMonthlySummaryEnabled()
        if (!weeklyEnabled && !monthlyEnabled) {
            return Result.success()
        }

        val today = LocalDate.now()
        val nowTime = LocalTime.now()
        val (notifHour, notifMinute) = settingsManager.getNotificationTime()
        val scheduledTime = LocalTime.of(notifHour.coerceIn(0, 23), notifMinute.coerceIn(0, 59))
        if (nowTime.isBefore(scheduledTime)) {
            return Result.success()
        }

        val weeklyPeriodKey = "${today.get(IsoFields.WEEK_BASED_YEAR)}-W${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
        val monthlyPeriodKey = "${today.year}-${today.monthValue}"

        val shouldSendWeekly = weeklyEnabled &&
            today.dayOfWeek == DayOfWeek.SUNDAY &&
            settingsManager.getLastWeeklySummaryKey() != weeklyPeriodKey

        val shouldSendMonthly = monthlyEnabled &&
            today.dayOfMonth == today.lengthOfMonth() &&
            settingsManager.getLastMonthlySummaryKey() != monthlyPeriodKey

        if (!shouldSendWeekly && !shouldSendMonthly) {
            return Result.success()
        }

        // Verify AI engine is actually enabled and ready before generating summaries
        val useLocalModel = settingsManager.isLocalModelAiEnabled()
        val useOnDevice = settingsManager.isOnDeviceAiEnabled()
        val aiReady = when {
            useLocalModel -> app.localLlmSubscriptionService.isModelReady(settingsManager)
            useOnDevice -> app.geminiNanoSubscriptionService.checkAvailability() is NanoAvailability.Available
            else -> settingsManager.hasGeminiApiKey()
        }
        if (!aiReady) {
            Log.d(TAG, "AI engine is not configured or ready; skipping AI summary notification")
            return Result.success()
        }

        val allPayables = app.payableRepository.getAllPayablesList()
        val activePayables = allPayables.filter { !it.isPaused && !it.isFinished }
        if (activePayables.isEmpty()) {
            return Result.success()
        }

        val locCtx = AppLanguageManager.localizedContext(context)
        val activeLocale = AppLanguageManager.getEffectiveLocale(locCtx)
        val mainCurrency = settingsManager.getDefaultCurrency()
        val notificationManager = AppNotificationManager(context)
        val showOnLockscreen = settingsManager.getShowOnLockscreen()

        if (shouldSendWeekly) {
            val weekStart = today.with(DayOfWeek.MONDAY)
            val weekEnd = today.with(DayOfWeek.SUNDAY)
            val stats = computePeriodStats(
                activePayables = activePayables,
                periodStart = weekStart,
                periodEnd = weekEnd,
                today = today,
                mainCurrency = mainCurrency,
                periodLabel = locCtx.getString(R.string.ai_summary_period_week),
            )
            val message = generateSummaryMessage(
                app = app,
                locCtx = locCtx,
                activeLocale = activeLocale,
                settingsManager = settingsManager,
                stats = stats,
                mainCurrency = mainCurrency,
                isMonthly = false,
                useOnDevice = useOnDevice,
            )
            val sent = notificationManager.sendAiSummaryNotification(
                title = locCtx.getString(R.string.ai_summary_weekly_title),
                message = message,
                isMonthly = false,
                showOnLockscreen = showOnLockscreen,
            )
            if (sent) {
                settingsManager.setLastWeeklySummaryKey(weeklyPeriodKey)
            }
        }

        if (shouldSendMonthly) {
            val monthStart = today.withDayOfMonth(1)
            val monthEnd = today.withDayOfMonth(today.lengthOfMonth())
            val stats = computePeriodStats(
                activePayables = activePayables,
                periodStart = monthStart,
                periodEnd = monthEnd,
                today = today,
                mainCurrency = mainCurrency,
                periodLabel = locCtx.getString(R.string.ai_summary_period_month),
            )
            val message = generateSummaryMessage(
                app = app,
                locCtx = locCtx,
                activeLocale = activeLocale,
                settingsManager = settingsManager,
                stats = stats,
                mainCurrency = mainCurrency,
                isMonthly = true,
                useOnDevice = useOnDevice,
            )
            val sent = notificationManager.sendAiSummaryNotification(
                title = locCtx.getString(R.string.ai_summary_monthly_title),
                message = message,
                isMonthly = true,
                showOnLockscreen = showOnLockscreen,
            )
            if (sent) {
                settingsManager.setLastMonthlySummaryKey(monthlyPeriodKey)
            }
        }

        return Result.success()
    }

    private fun computePeriodStats(
        activePayables: List<Payable>,
        periodStart: LocalDate,
        periodEnd: LocalDate,
        today: LocalDate,
        mainCurrency: String,
        periodLabel: String,
    ): PeriodSummaryStats {
        var paidCount = 0
        var paidTotal = 0.0
        var remainingCount = 0
        var remainingTotal = 0.0
        val remainingTitles = mutableListOf<String>()
        var nextUpcomingTitle: String? = null
        var nextUpcomingDate: LocalDate? = null

        for (payable in activePayables) {
            val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
            val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            val paidThrough = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

            val itemAmount = resolveMainCurrencyAmount(payable, mainCurrency)

            val occurrences = collectOccurrencesInRange(
                billingDate = billingDate,
                endDate = endDate,
                isRecurring = payable.isRecurring,
                billingCycle = payable.billingCycle,
                rangeStart = periodStart,
                rangeEnd = periodEnd,
            )

            for (occDate in occurrences) {
                val isPaid = (paidThrough != null && !paidThrough.isBefore(occDate)) || occDate.isBefore(today)
                if (isPaid) {
                    paidCount++
                    paidTotal += itemAmount
                } else {
                    remainingCount++
                    remainingTotal += itemAmount
                    if (payable.title !in remainingTitles) {
                        remainingTitles.add(payable.title)
                    }
                }
            }

            val nextDue = Payable.resolveDisplayDueDate(
                billingDate = billingDate,
                cycle = payable.billingCycle,
                isRecurring = payable.isRecurring,
                endDate = endDate,
                today = today,
                paidThroughDate = paidThrough,
            )
            if (nextDue.isAfter(today) && (endDate == null || !nextDue.isAfter(endDate))) {
                if (nextUpcomingDate == null || nextDue.isBefore(nextUpcomingDate)) {
                    nextUpcomingDate = nextDue
                    nextUpcomingTitle = payable.title
                }
            }
        }

        return PeriodSummaryStats(
            periodLabel = periodLabel,
            activePayableCount = activePayables.size,
            paidCount = paidCount,
            paidTotal = paidTotal,
            remainingCount = remainingCount,
            remainingTotal = remainingTotal,
            remainingTitles = remainingTitles,
            nextUpcomingTitle = nextUpcomingTitle,
            nextUpcomingDate = nextUpcomingDate,
        )
    }

    private fun resolveMainCurrencyAmount(payable: Payable, mainCurrency: String): Double {
        if (payable.currency.equals(mainCurrency, ignoreCase = true)) {
            return payable.amount.toDoubleOrNull() ?: 0.0
        }
        if (payable.savedMainCurrency.equals(mainCurrency, ignoreCase = true) && payable.savedConvertedPrice != null) {
            return payable.savedConvertedPrice
        }
        return payable.amount.toDoubleOrNull() ?: 0.0
    }

    private fun collectOccurrencesInRange(
        billingDate: LocalDate,
        endDate: LocalDate?,
        isRecurring: Boolean,
        billingCycle: String,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
    ): List<LocalDate> {
        if (!isRecurring) {
            val valid = !billingDate.isBefore(rangeStart) &&
                !billingDate.isAfter(rangeEnd) &&
                (endDate == null || !billingDate.isAfter(endDate))
            return if (valid) listOf(billingDate) else emptyList()
        }

        val results = mutableListOf<LocalDate>()
        var cursor = billingDate
        var steps = 0
        while (!cursor.isAfter(rangeEnd) && steps < MAX_CYCLE_STEPS) {
            if (endDate != null && cursor.isAfter(endDate)) break
            if (!cursor.isBefore(rangeStart)) {
                results.add(cursor)
            }
            val next = Payable.advanceDueDateByCycle(cursor, billingCycle)
            if (!next.isAfter(cursor)) break
            cursor = next
            steps++
        }
        return results
    }

    private suspend fun generateSummaryMessage(
        app: PayablesApplication,
        locCtx: Context,
        activeLocale: Locale,
        settingsManager: SettingsManager,
        stats: PeriodSummaryStats,
        mainCurrency: String,
        isMonthly: Boolean,
        useOnDevice: Boolean,
    ): String {
        val paidFormatted = CurrencyFormatter.formatCurrency(stats.paidTotal, mainCurrency, activeLocale)
        val remainingFormatted = CurrencyFormatter.formatCurrency(stats.remainingTotal, mainCurrency, activeLocale)
        val periodName = if (isMonthly) "monthly" else "weekly"
        val languageInstruction = AppLanguageManager.getAiOutputLanguageInstruction(locCtx)

        val prompt = buildString {
            appendLine("Write a single warm, helpful mobile push notification message (1 to 2 short sentences, under 150 characters, plain text only, no quotes, no markdown, no emojis unless subtle) summarizing the user's $periodName payables.")
            appendLine(languageInstruction)
            appendLine("Facts:")
            appendLine("- Period: ${stats.periodLabel}")
            appendLine("- Total active subscriptions/payables: ${stats.activePayableCount}")
            appendLine("- Paid in ${stats.periodLabel}: ${stats.paidCount} ($paidFormatted)")
            appendLine("- Still due in ${stats.periodLabel}: ${stats.remainingCount} ($remainingFormatted)")
            if (stats.remainingTitles.isNotEmpty()) {
                appendLine("- Remaining items: ${stats.remainingTitles.take(3).joinToString(", ")}")
            }
            if (stats.nextUpcomingTitle != null && stats.nextUpcomingDate != null) {
                appendLine("- Next upcoming after today: ${stats.nextUpcomingTitle} on ${formatShortDate(stats.nextUpcomingDate, activeLocale)}")
            }
            appendLine("If paidCount > 0 and remainingCount == 0, celebrate that they have paid all of their subscriptions ${stats.periodLabel}.")
        }

        val aiResult = when {
            settingsManager.isLocalModelAiEnabled() -> {
                app.localLlmSubscriptionService.generateText(
                    prompt = prompt,
                    settingsManager = settingsManager,
                    temperature = 0.5,
                )
            }
            useOnDevice -> app.geminiNanoSubscriptionService.generateText(prompt)
            else -> app.geminiSubscriptionService.generateText(
                prompt = prompt,
                apiKey = settingsManager.getGeminiApiKey(),
                model = settingsManager.getGeminiModel(),
                temperature = 0.5,
            )
        }

        val cleaned = (aiResult as? GeminiResult.Success)?.value
            ?.replace("\n", " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.trim('"', '\'')
            ?.take(200)

        return if (!cleaned.isNullOrBlank()) {
            cleaned
        } else {
            buildFallbackSummary(locCtx, activeLocale, stats, paidFormatted, remainingFormatted)
        }
    }

    private fun buildFallbackSummary(
        locCtx: Context,
        activeLocale: Locale,
        stats: PeriodSummaryStats,
        paidFormatted: String,
        remainingFormatted: String,
    ): String {
        return when {
            stats.paidCount > 0 && stats.remainingCount == 0 -> {
                locCtx.getString(
                    R.string.ai_summary_fallback_all_paid,
                    stats.paidCount,
                    stats.periodLabel,
                    paidFormatted,
                )
            }
            stats.paidCount > 0 && stats.remainingCount > 0 -> {
                locCtx.getString(
                    R.string.ai_summary_fallback_mixed,
                    stats.paidCount,
                    paidFormatted,
                    stats.remainingCount,
                    remainingFormatted,
                    stats.periodLabel,
                )
            }
            stats.remainingCount > 0 -> {
                val preview = stats.remainingTitles.take(2).joinToString(", ")
                locCtx.getString(
                    R.string.ai_summary_fallback_remaining,
                    stats.remainingCount,
                    stats.periodLabel,
                    remainingFormatted,
                    preview,
                )
            }
            stats.nextUpcomingTitle != null && stats.nextUpcomingDate != null -> {
                locCtx.getString(
                    R.string.ai_summary_fallback_next,
                    stats.periodLabel,
                    stats.nextUpcomingTitle,
                    formatShortDate(stats.nextUpcomingDate, activeLocale),
                )
            }
            else -> {
                locCtx.getString(
                    R.string.ai_summary_fallback_clear,
                    stats.periodLabel,
                    stats.activePayableCount,
                )
            }
        }
    }
}
