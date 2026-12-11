package com.app.payables.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.util.AlarmScheduler
import com.app.payables.util.CalendarSyncManager
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.flow.first

class PayableStatusWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "PayableStatusWorker"
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting payable status worker")

        return try {
            if (WidgetUtils.hasAnyActiveWidgets(applicationContext)) {
                WidgetUtils.updateAllWidgetProviders(applicationContext)
            }
            CalendarSyncManager.syncIfEnabled(applicationContext)
            val application = applicationContext as PayablesApplication
            val repository = application.payableRepository
            val settingsManager = SettingsManager(applicationContext)
            val alarmScheduler = AlarmScheduler(applicationContext)

            if (!settingsManager.isPushNotificationsEnabled() ||
                (!settingsManager.isDueDateNotificationEnabled() && !settingsManager.isAdvanceReminderEnabled())
            ) {
                Log.d(TAG, "Push notifications or both alarm tracks disabled - cancelling any pending alarms")
                repository.cancelAllAlarms()
                return Result.success()
            }

            if (!alarmScheduler.canScheduleExactAlarms()) {
                Log.w(TAG, "Exact alarm permission not granted - falling back to inexact alarms")
            }

            val activePayables = repository.getActivePayableEntities().first()
            Log.d(TAG, "Processing ${activePayables.size} active payables for notifications")

            var scheduledCount = 0
            activePayables.forEach { payable ->
                try {
                    if (alarmScheduler.rescheduleNextAlarm(payable, settingsManager)) {
                        scheduledCount++
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error scheduling alarm for payable ${payable.id}: ${e.message}", e)
                }
            }

            Log.d(TAG, "Successfully scheduled $scheduledCount notifications")
            Result.success()
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception in worker: ${e.message}", e)
            Result.failure()
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Illegal state exception in worker: ${e.message}", e)
            Result.failure()
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in worker: ${e.message}", e)
            Result.failure()
        }
    }
}
