@file:Suppress("unused")

package com.app.payables.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.app.payables.util.AlarmScheduler
import com.app.payables.util.SettingsManager
import com.app.payables.work.CloudBackupSyncWorker
import androidx.compose.ui.graphics.Color
import java.time.LocalDate

enum class SpendingTimeframe {
    Daily,
    Weekly,
    Monthly,
    Yearly
}

class PayableRepository(
    private val payableDao: PayableDao,
    private val context: Context? = null,
) {
    private val alarmScheduler: AlarmScheduler? by lazy {
        context?.let { AlarmScheduler(it) }
    }
    
    /**
     * Trigger a cloud backup if the backup frequency is set to "on_change".
     * Uses a OneTimeWorkRequest so it doesn't block the UI.
     */
    private fun triggerCloudBackupIfNeeded() {
        context?.let { ctx ->
            CloudBackupSyncWorker.enqueueOnChange(ctx)
        }
    }
    
    /**
     * Trigger widget update to refresh displayed data.
     * Called when payables are deleted, updated, or otherwise changed.
     */
    private fun triggerWidgetUpdate() {
        context?.let { ctx ->
            com.app.payables.widget.WidgetUtils.notifyAllWidgetsUpdated(ctx)
            android.util.Log.d("PayableRepository", "Triggered widget update")
        }
    }
    
    // Get all payables as Flow of Payable entities
    fun getAllPayables(): Flow<List<Payable>> {
        return payableDao.getAllPayables()
    }

    suspend fun getAllPayablesList(): List<Payable> {
        return payableDao.getAllPayablesList()
    }

    suspend fun getPayableById(id: String): Payable? {
        return payableDao.getPayableById(id)
    }
    
    /**
     * Schedule notification alarm for a payable
     * Only schedules if notifications are enabled, payable is active, and the alarm time is valid
     */
    fun scheduleNotificationForPayable(payable: Payable) {
        context?.let { ctx ->
            val settingsManager = SettingsManager(ctx)

            android.util.Log.d("PayableRepository", "Attempting to schedule notification for: ${payable.title}")
            android.util.Log.d("PayableRepository", "Notifications enabled: ${settingsManager.isPushNotificationsEnabled()}")

            if (!settingsManager.isPushNotificationsEnabled() || payable.isPaused || payable.isFinished) {
                android.util.Log.d("PayableRepository", "Skipping/cancelling alarm for ${payable.title}")
                alarmScheduler?.cancelAlarm(payable.id)
                return
            }

            alarmScheduler?.rescheduleNextAlarm(payable, settingsManager)
        }
    }

    /**
     * Cancel all scheduled notification alarms across all payables
     */
    suspend fun cancelAllAlarms() {
        val allPayables = payableDao.getAllPayablesList()
        android.util.Log.d("PayableRepository", "Cancelling alarms for ${allPayables.size} payables")
        allPayables.forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
        }
    }

    /**
     * Reschedule all notification alarms for active payables, or cancel all if notifications are disabled
     */
    suspend fun rescheduleAllAlarms() {
        val ctx = context ?: return
        val settingsManager = SettingsManager(ctx)

        if (!settingsManager.isPushNotificationsEnabled()) {
            android.util.Log.d("PayableRepository", "Push notifications disabled - cancelling all alarms")
            cancelAllAlarms()
            return
        }

        val activePayables = payableDao.getActivePayablesList()
        android.util.Log.d("PayableRepository", "Rescheduling alarms for ${activePayables.size} active payables")

        activePayables.forEach { payable ->
            alarmScheduler?.rescheduleNextAlarm(payable, settingsManager)
        }
        android.util.Log.d("PayableRepository", "Successfully rescheduled all alarms")
    }

    // Insert a new payable with all fields
    suspend fun insertPayable(
        id: String,
        title: String,
        amount: String,
        description: String = "",
        isRecurring: Boolean = true,
        billingDate: LocalDate = LocalDate.now(),
        endDate: LocalDate? = null,
        billingCycle: String = "Monthly",
        currency: String = "EUR",
        category: String = "General",
        paymentMethod: String = "None",
        website: String = "",
        notes: String = "",
        iconName: String = "Payment",
        customIconUri: String? = null,
        color: Color = Color(0xFF2196F3),
        iconColor: Color = Color(0xFF1976D2),
        savedMainCurrency: String? = null,
        savedExchangeRate: Double? = null,
        savedConvertedPrice: Double? = null,
        brandColors: String? = null,
        categoryRepository: CategoryRepository? = null,
    ): Payable {
        val payable = Payable.create(
            id = id,
            title = title,
            amount = amount,
            description = description,
            isRecurring = isRecurring,
            billingDate = billingDate,
            endDate = endDate,
            billingCycle = billingCycle,
            currency = currency,
            category = category,
            paymentMethod = paymentMethod,
            website = website,
            notes = notes,
            iconName = iconName,
            customIconUri = customIconUri,
            color = color,
            iconColor = iconColor,
            savedMainCurrency = savedMainCurrency,
            savedExchangeRate = savedExchangeRate,
            savedConvertedPrice = savedConvertedPrice,
            brandColors = brandColors,
        )
        payableDao.insertPayable(payable)
        
        // Schedule notification for new payable
        scheduleNotificationForPayable(payable)
        
        // Trigger cloud backup if enabled
        triggerCloudBackupIfNeeded()
        
        // Trigger widget update
        triggerWidgetUpdate()
        
        // Update category count if repository provided
        categoryRepository?.let { repo ->
            val currentCount = getPayablesCountByCategory(category)
            repo.updateCategoryCount(category, currentCount.toString())
        }
        return payable
    }

    // Insert a new payable (object version)
    suspend fun insertPayable(payable: Payable): Payable {
        payableDao.insertPayable(payable)
        
        // Schedule notification if payable is active
        if (!payable.isPaused && !payable.isFinished) {
            scheduleNotificationForPayable(payable)
        }
        
        // Trigger cloud backup if enabled
        triggerCloudBackupIfNeeded()
        
        // Trigger widget update
        triggerWidgetUpdate()
        return payable
    }
    
    // Update an existing payable
    suspend fun updatePayable(payable: Payable): Payable {
        val persisted = payable.copy(updatedAt = System.currentTimeMillis())
        payableDao.updatePayable(persisted)

        // Cancel old alarm and clear previous cycle notification state
        alarmScheduler?.cancelAlarm(persisted.id)
        context?.let { SettingsManager(it).clearNotifiedState(persisted.id) }

        // Reschedule if payable is active
        if (!persisted.isPaused && !persisted.isFinished) {
            scheduleNotificationForPayable(persisted)
        }

        // Trigger cloud backup if enabled
        triggerCloudBackupIfNeeded()

        // Trigger widget update to show updated data
        triggerWidgetUpdate()
        return persisted
    }

    /**
     * Updates cached currency conversion columns for [id] without disrupting alarms or timestamps
     * unnecessarily beyond triggering UI/widget sync.
     */
    suspend fun updatePayableConversion(
        id: String,
        mainCurrency: String,
        exchangeRate: Double,
        convertedPrice: Double,
    ): Payable? {
        val existing = payableDao.getPayableById(id) ?: return null
        val updatedHistory = if (existing.priceHistory.isNotEmpty()) {
            val normalized = Payable.normalizePriceHistory(existing.priceHistory)
            val last = normalized.last()
            if (last.currency == existing.currency) {
                val lastAmount = last.amount.toDoubleOrNull() ?: 0.0
                val updatedLast = last.copy(
                    savedMainCurrency = mainCurrency,
                    savedExchangeRate = exchangeRate,
                    savedConvertedPrice = lastAmount * exchangeRate,
                )
                normalized.dropLast(1) + updatedLast
            } else {
                normalized
            }
        } else {
            existing.priceHistory
        }
        val updated = existing.copy(
            savedMainCurrency = mainCurrency,
            savedExchangeRate = exchangeRate,
            savedConvertedPrice = convertedPrice,
            priceHistory = updatedHistory,
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(updated)
        triggerWidgetUpdate()
        return updated
    }

    // Delete a payable by ID
    suspend fun deletePayable(id: String, categoryRepository: CategoryRepository? = null) {
        // Get the payable to find its category before deleting
        val payable = payableDao.getPayableById(id)

        // Cancel any scheduled alarms and clear notification state for this payable
        alarmScheduler?.cancelAlarm(id)
        context?.let { SettingsManager(it).clearNotifiedState(id) }

        payableDao.deletePayableById(id)

        // Trigger cloud backup if enabled
        triggerCloudBackupIfNeeded()

        // Trigger widget update to show next due payable
        triggerWidgetUpdate()

        // Update category count if repository provided
        payable?.category?.let { category ->
            categoryRepository?.let { repo ->
                val newCount = getPayablesCountByCategory(category)
                repo.updateCategoryCount(category, newCount.toString())
            }
        }
    }

    suspend fun deleteActivePayables() {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getActivePayablesList().forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deleteActivePayables()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deleteFinishedPayables() {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getAllPayablesList().asSequence().filter(Payable::isFinished).forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deleteFinishedPayables()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deletePausedPayables() {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getAllPayablesList().asSequence().filter(Payable::isPaused).forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deletePausedPayables()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun resetAllPaymentMethods() {
        payableDao.resetAllPaymentMethods()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deleteAllPayables() {
        payableDao.getAllPayablesList().forEach { (id) -> alarmScheduler?.cancelAlarm(id) }
        context?.let { SettingsManager(it).clearAllNotifiedStates() }
        payableDao.deleteAllPayables()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Pause a payable by ID
    suspend fun pausePayable(id: String): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        // Cancel any scheduled alarms when pausing
        alarmScheduler?.cancelAlarm(id)

        val pausedPayable = payable.copy(
            isPaused = true,
            pausedAtMillis = System.currentTimeMillis(), // Track when paused
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(pausedPayable)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return pausedPayable
    }

    // Unpause a payable by ID
    // When unpausing, the billing cycle restarts from today to exclude paused periods from payment history
    suspend fun unpausePayable(id: String): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        val unpausedPayable = payable.copy(
            isPaused = false,
            pausedAtMillis = null,
            billingDateMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY,
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(unpausedPayable)
        context?.let { SettingsManager(it).clearNotifiedState(id) }

        // Reschedule notification alarm
        scheduleNotificationForPayable(unpausedPayable)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return unpausedPayable
    }

    // Mark a payable as finished
    suspend fun finishPayable(id: String): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        // Cancel alarms
        alarmScheduler?.cancelAlarm(id)

        val finishedPayable = payable.copy(
            isFinished = true,
            finishedAtMillis = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(finishedPayable)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return finishedPayable
    }

    // Re-activate a finished payable
    suspend fun unfinishPayable(id: String): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        val unfinishedPayable = payable.copy(
            isFinished = false,
            finishedAtMillis = null,
            billingDateMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY,
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(unfinishedPayable)
        context?.let { SettingsManager(it).clearNotifiedState(id) }

        // Reschedule alarm
        scheduleNotificationForPayable(unfinishedPayable)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return unfinishedPayable
    }

    // Get payables count by category (useful for updating category counts)
    suspend fun getPayablesCountByCategory(category: String): Int {
        return payableDao.getPayablesCountByCategory(category)
    }

    suspend fun getActivePayablesList(): List<Payable> {
        return payableDao.getActivePayablesList()
    }

    fun getActivePayables(): Flow<List<Payable>> {
        return payableDao.getActivePayables()
    }

    fun getActivePayableEntities(): Flow<List<Payable>> {
        return payableDao.getActivePayables()
    }

    fun getAverageCost(timeframe: SpendingTimeframe): Flow<Double> {
        return getActivePayables().map { payables ->
            payables.sumOf { payable -> scalePayableForTimeframe(payable, timeframe) }
        }
    }

    fun getSpendingPerCategory(timeframe: SpendingTimeframe): Flow<Map<String, Double>> {
        return getActivePayables().map { payables ->
            payables.groupBy(Payable::category)
                .mapValues { (_, categoryPayables) ->
                    categoryPayables.sumOf { payable -> scalePayableForTimeframe(payable, timeframe) }
                }
                .filterValues { it > 0.0 }
        }
    }

    fun getAverageCostConverted(
        timeframe: SpendingTimeframe,
        mainCurrency: String,
        exchangeRatesByCode: Map<String, ExchangeRate>,
    ): Flow<Double> {
        return getActivePayables().map { payables ->
            payables.sumOf { payable ->
                val convertedAmount = convertPayableAmount(payable, mainCurrency, exchangeRatesByCode)
                SpendingInsightsCalculator.scaleAmountForTimeframe(
                    amountValue = convertedAmount,
                    billingCycle = payable.billingCycle,
                    timeframe = timeframe,
                    isRecurring = payable.isRecurring,
                )
            }
        }
    }

    fun getSpendingPerCategoryConverted(
        timeframe: SpendingTimeframe,
        mainCurrency: String,
        exchangeRatesByCode: Map<String, ExchangeRate>,
    ): Flow<Map<String, Double>> {
        return getActivePayables().map { payables ->
            payables.groupBy(Payable::category)
                .mapValues { (_, categoryPayables) ->
                    categoryPayables.sumOf { payable ->
                        val convertedAmount = convertPayableAmount(payable, mainCurrency, exchangeRatesByCode)
                        SpendingInsightsCalculator.scaleAmountForTimeframe(
                            amountValue = convertedAmount,
                            billingCycle = payable.billingCycle,
                            timeframe = timeframe,
                            isRecurring = payable.isRecurring,
                        )
                    }
                }
                .filterValues { it > 0.0 }
        }
    }

    private fun scalePayableForTimeframe(
        payable: Payable,
        timeframe: SpendingTimeframe,
    ): Double {
        val amountValue = SpendingInsightsCalculator.parseAmount(payable.amount)
        return SpendingInsightsCalculator.scaleAmountForTimeframe(
            amountValue = amountValue,
            billingCycle = payable.billingCycle,
            timeframe = timeframe,
            isRecurring = payable.isRecurring,
        )
    }

    private fun convertPayableAmount(
        payable: Payable,
        mainCurrency: String,
        exchangeRatesByCode: Map<String, ExchangeRate>,
    ): Double {
        val originalAmount = SpendingInsightsCalculator.parseAmount(payable.amount)
        if (payable.currency == mainCurrency) return originalAmount

        val live = Payable.resolveCurrencyConversion(
            amount = originalAmount,
            fromCurrency = payable.currency,
            mainCurrency = mainCurrency,
            ratesByCode = exchangeRatesByCode,
        )
        return when {
            live != null -> live.convertedPrice
            (payable.savedMainCurrency == mainCurrency) && (payable.savedConvertedPrice != null) ->
                payable.savedConvertedPrice
            else -> originalAmount
        }
    }
}
