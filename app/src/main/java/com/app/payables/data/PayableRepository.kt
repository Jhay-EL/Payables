@file:Suppress("unused")

package com.app.payables.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
            com.app.payables.util.CalendarSyncManager.enqueueSyncIfEnabled(ctx)
            android.util.Log.d("PayableRepository", "Triggered widget update")
        }
    }
    
    @Volatile
    var cachedPayables: List<Payable> = emptyList()
        private set

    // Get all payables as Flow of Payable entities
    fun getAllPayables(): Flow<List<Payable>> {
        return payableDao.getAllPayables()
            .onEach { cachedPayables = it }
    }

    suspend fun getAllPayablesList(): List<Payable> {
        return payableDao.getAllPayablesList()
    }

    suspend fun getPayableById(id: String): Payable? {
        return payableDao.getPayableById(id)
    }
    
    private fun hasAnyDueOrReminderAlarmEnabled(settingsManager: SettingsManager): Boolean =
        settingsManager.isPushNotificationsEnabled() &&
            (settingsManager.isDueDateNotificationEnabled() || settingsManager.isAdvanceReminderEnabled())

    /**
     * Schedule notification alarms (advance reminder & due-date) for a payable
     * Only schedules enabled tracks if push notifications are enabled and payable is active
     */
    fun scheduleNotificationForPayable(payable: Payable) {
        context?.let { ctx ->
            val settingsManager = SettingsManager(ctx)

            android.util.Log.d("PayableRepository", "Attempting to schedule notification for: ${payable.title}")
            android.util.Log.d("PayableRepository", "Notifications enabled: ${settingsManager.isPushNotificationsEnabled()}")

            if (!hasAnyDueOrReminderAlarmEnabled(settingsManager) || payable.isPaused || payable.isFinished) {
                android.util.Log.d("PayableRepository", "Skipping/cancelling alarms for ${payable.title}")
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
     * Reschedule all notification alarms for active payables, or cancel all if disabled
     */
    suspend fun rescheduleAllAlarms() {
        val ctx = context ?: return
        val settingsManager = SettingsManager(ctx)

        if (!hasAnyDueOrReminderAlarmEnabled(settingsManager)) {
            android.util.Log.d("PayableRepository", "No due/advance alarms enabled - cancelling all alarms")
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
        category: String = "Not set",
        paymentMethod: String = "Not set",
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
        
        // Sync active category count if repository provided
        syncCategoryCount(category, categoryRepository)
        return payable
    }

    // Insert a new payable (object version)
    suspend fun insertPayable(
        payable: Payable,
        categoryRepository: CategoryRepository? = null,
    ): Payable {
        payableDao.insertPayable(payable)
        
        // Schedule notification if payable is active
        if (!payable.isPaused && !payable.isFinished) {
            scheduleNotificationForPayable(payable)
        }
        
        // Sync active category count if repository provided
        syncCategoryCount(payable.category, categoryRepository)

        // Trigger cloud backup if enabled
        triggerCloudBackupIfNeeded()
        
        // Trigger widget update
        triggerWidgetUpdate()
        return payable
    }
    
    // Duplicate an existing payable exactly, tagging it with source content signature until edited
    suspend fun duplicatePayable(
        payableId: String,
        categoryRepository: CategoryRepository? = null,
    ): Payable? {
        val source = payableDao.getPayableById(payableId) ?: return null
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = java.util.UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            duplicateSourceSignature = source.contentSignature(),
        )
        return insertPayable(copy, categoryRepository)
    }

    // Update an existing payable
    suspend fun updatePayable(
        payable: Payable,
        categoryRepository: CategoryRepository? = null,
    ): Payable {
        val previousCategory = if (categoryRepository != null) {
            payableDao.getPayableById(payable.id)?.category
        } else {
            null
        }
        val resolvedDuplicateSig = if (payable.duplicateSourceSignature != null &&
            payable.duplicateSourceSignature == payable.contentSignature()
        ) {
            payable.duplicateSourceSignature
        } else {
            null
        }
        val persisted = payable.copy(
            updatedAt = System.currentTimeMillis(),
            duplicateSourceSignature = resolvedDuplicateSig,
        )
        payableDao.updatePayable(persisted)

        // Cancel old alarm and clear previous cycle notification state
        alarmScheduler?.cancelAlarm(persisted.id)
        context?.let { SettingsManager(it).clearNotifiedState(persisted.id) }

        // Reschedule if payable is active
        if (!persisted.isPaused && !persisted.isFinished) {
            scheduleNotificationForPayable(persisted)
        }

        // Sync category counts when updating (including both old & new categories if moved)
        if (!previousCategory.isNullOrBlank() && (previousCategory != persisted.category)) {
            syncCategoryCount(previousCategory, categoryRepository)
        }
        syncCategoryCount(persisted.category, categoryRepository)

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
            syncCategoryCount(category, categoryRepository)
        }
    }

    /** Updates stored category names across existing payables when a category is renamed. */
    suspend fun renameCategory(oldName: String, newName: String) {
        if (oldName == newName) return
        payableDao.renameCategory(oldName, newName)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }

    suspend fun deleteActivePayables(categoryRepository: CategoryRepository? = null) {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getActivePayablesList().forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deleteActivePayables()
        syncAllCategoryCounts(categoryRepository)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deleteFinishedPayables(categoryRepository: CategoryRepository? = null) {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getAllPayablesList().asSequence().filter(Payable::isFinished).forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deleteFinishedPayables()
        syncAllCategoryCounts(categoryRepository)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deletePausedPayables(categoryRepository: CategoryRepository? = null) {
        val settingsManager = context?.let { SettingsManager(it) }
        payableDao.getAllPayablesList().asSequence().filter(Payable::isPaused).forEach { (id) ->
            alarmScheduler?.cancelAlarm(id)
            settingsManager?.clearNotifiedState(id)
        }
        payableDao.deletePausedPayables()
        syncAllCategoryCounts(categoryRepository)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun resetAllPaymentMethods() {
        payableDao.resetAllPaymentMethods()
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    suspend fun deleteAllPayables(categoryRepository: CategoryRepository? = null) {
        payableDao.getAllPayablesList().forEach { (id) -> alarmScheduler?.cancelAlarm(id) }
        context?.let { SettingsManager(it).clearAllNotifiedStates() }
        payableDao.deleteAllPayables()
        syncAllCategoryCounts(categoryRepository)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Pause a payable by ID
    suspend fun pausePayable(
        id: String,
        categoryRepository: CategoryRepository? = null,
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        // Cancel any scheduled alarms when pausing
        alarmScheduler?.cancelAlarm(id)

        val now = System.currentTimeMillis()
        val pausedPayable = payable.copy(
            isPaused = true,
            pausedAtMillis = now, // Track when paused
            isFinished = false,
            finishedAtMillis = null,
            updatedAt = now,
        )
        payableDao.updatePayable(pausedPayable)
        syncCategoryCount(pausedPayable.category, categoryRepository)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return pausedPayable
    }

    // Unpause a payable by ID
    // When unpausing, the billing cycle restarts from today to exclude paused periods from payment history
    suspend fun unpausePayable(
        id: String,
        categoryRepository: CategoryRepository? = null,
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        val newBillingDateMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
        val reconciledHistory = Payable.rebaseInitialHistoryDate(
            priceHistory = payable.priceHistory,
            oldBillingDateMillis = payable.billingDateMillis,
            newBillingDateMillis = newBillingDateMillis,
        )
        val unpausedPayable = payable.copy(
            isPaused = false,
            pausedAtMillis = null,
            billingDateMillis = newBillingDateMillis,
            priceHistory = reconciledHistory,
            paidThroughMillis = null,
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(unpausedPayable)
        context?.let { SettingsManager(it).clearNotifiedState(id) }
        syncCategoryCount(unpausedPayable.category, categoryRepository)

        // Reschedule notification alarm
        scheduleNotificationForPayable(unpausedPayable)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return unpausedPayable
    }

    // Mark a payable as finished
    suspend fun finishPayable(
        id: String,
        categoryRepository: CategoryRepository? = null,
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        // Cancel alarms
        alarmScheduler?.cancelAlarm(id)

        val now = System.currentTimeMillis()
        val finishedPayable = payable.copy(
            isFinished = true,
            finishedAtMillis = now,
            isPaused = false,
            pausedAtMillis = null,
            updatedAt = now,
        )
        payableDao.updatePayable(finishedPayable)
        syncCategoryCount(finishedPayable.category, categoryRepository)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return finishedPayable
    }

    // Re-activate a finished payable
    suspend fun unfinishPayable(
        id: String,
        categoryRepository: CategoryRepository? = null,
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        val newBillingDateMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
        val reconciledHistory = Payable.rebaseInitialHistoryDate(
            priceHistory = payable.priceHistory,
            oldBillingDateMillis = payable.billingDateMillis,
            newBillingDateMillis = newBillingDateMillis,
        )
        val unfinishedPayable = payable.copy(
            isFinished = false,
            finishedAtMillis = null,
            billingDateMillis = newBillingDateMillis,
            priceHistory = reconciledHistory,
            paidThroughMillis = null,
            updatedAt = System.currentTimeMillis(),
        )
        payableDao.updatePayable(unfinishedPayable)
        context?.let { SettingsManager(it).clearNotifiedState(id) }
        syncCategoryCount(unfinishedPayable.category, categoryRepository)

        // Reschedule alarm
        scheduleNotificationForPayable(unfinishedPayable)

        // Trigger cloud backup & widget update
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return unfinishedPayable
    }

    /**
     * Marks an active payable as paid for its current due cycle, advancing recurring payables
     * to their next billing date and marking one-time or final-cycle payables as finished.
     */
    suspend fun markAsPaid(
        id: String,
        categoryRepository: CategoryRepository? = null,
        today: LocalDate = LocalDate.now(),
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        if (payable.isPaused || payable.isFinished) return payable

        val transition = Payable.markPayableAsPaid(
            payable = payable,
            today = today,
            nowMillis = System.currentTimeMillis(),
        )
        val persisted = transition.updatedPayable.copy(updatedAt = System.currentTimeMillis())
        payableDao.updatePayable(persisted)

        alarmScheduler?.cancelAlarm(persisted.id)
        context?.let { SettingsManager(it).clearNotifiedState(persisted.id) }
        if (!persisted.isPaused && !persisted.isFinished) {
            scheduleNotificationForPayable(persisted)
        } else {
            syncCategoryCount(persisted.category, categoryRepository)
        }

        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return persisted
    }

    /**
     * Reverts the most recent cycle marked as paid, restoring the previous due date
     * (and reactivating a finished one-time or final-cycle payable if applicable).
     */
    suspend fun markAsUnpaid(
        id: String,
        categoryRepository: CategoryRepository? = null,
        today: LocalDate = LocalDate.now(),
    ): Payable? {
        val payable = payableDao.getPayableById(id) ?: return null
        if (!Payable.canMarkAsUnpaid(payable.paidThroughMillis, payable.isPaused, payable.isFinished, today)) {
            return payable
        }
        val wasFinished = payable.isFinished
        val persisted = Payable.markPayableAsUnpaid(payable, today = today)
            .copy(updatedAt = System.currentTimeMillis())
        payableDao.updatePayable(persisted)

        alarmScheduler?.cancelAlarm(persisted.id)
        context?.let { SettingsManager(it).clearNotifiedState(persisted.id) }
        if (!persisted.isPaused && !persisted.isFinished) {
            scheduleNotificationForPayable(persisted)
        }
        if (wasFinished && !persisted.isFinished) {
            syncCategoryCount(persisted.category, categoryRepository)
        }

        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
        return persisted
    }

    private suspend fun syncCategoryCount(
        category: String,
        categoryRepository: CategoryRepository?,
    ) {
        if ((categoryRepository == null) || (category == "Not set")) return
        val activeCount = getPayablesCountByCategory(category)
        categoryRepository.updateCategoryCountByName(category, activeCount.toString())
    }

    private suspend fun syncAllCategoryCounts(categoryRepository: CategoryRepository?) {
        if (categoryRepository == null) return
        val countsByCategory = payableDao.getActivePayablesList()
            .groupingBy(Payable::category)
            .eachCount()
        categoryRepository.syncAllCounts(countsByCategory)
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

    private fun activeEntryForToday(payable: Payable): PriceHistoryEntry? {
        if (payable.priceHistory.isEmpty()) return null
        return Payable.resolvePriceEntryForDate(
            date = LocalDate.now(),
            fallbackAmount = payable.amount,
            fallbackCurrency = payable.currency,
            fallbackMainCurrency = payable.savedMainCurrency,
            fallbackExchangeRate = payable.savedExchangeRate,
            fallbackConvertedPrice = payable.savedConvertedPrice,
            priceHistory = payable.priceHistory,
        )
    }

    private fun scalePayableForTimeframe(
        payable: Payable,
        timeframe: SpendingTimeframe,
    ): Double {
        val activeEntry = activeEntryForToday(payable)
        val amountValue = SpendingInsightsCalculator.parseAmount(activeEntry?.amount ?: payable.amount)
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
        val activeEntry = activeEntryForToday(payable)
        val sourceAmountStr = activeEntry?.amount ?: payable.amount
        val sourceCurrency = activeEntry?.currency ?: payable.currency
        val storedMain = if (activeEntry != null) activeEntry.savedMainCurrency else payable.savedMainCurrency
        val storedConverted = if (activeEntry != null) activeEntry.savedConvertedPrice else payable.savedConvertedPrice

        val originalAmount = SpendingInsightsCalculator.parseAmount(sourceAmountStr)
        val normalizedSource = sourceCurrency.trim().uppercase()
        val normalizedMain = mainCurrency.trim().uppercase()
        if (normalizedSource == normalizedMain) return originalAmount

        val live = Payable.resolveCurrencyConversion(
            amount = originalAmount,
            fromCurrency = normalizedSource,
            mainCurrency = normalizedMain,
            ratesByCode = exchangeRatesByCode,
        )
        return when {
            live != null -> live.convertedPrice
            (storedMain?.trim()?.uppercase() == normalizedMain) && (storedConverted != null) ->
                storedConverted
            else -> 0.0
        }
    }
}
