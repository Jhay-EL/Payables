package com.app.payables.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.util.AlarmScheduler
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.first

class PayableStatusWorker(
    appContext: Context,
    workerParams: WorkerParameters
): CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "PayableStatusWorker"
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting payable status worker")
        
        return try {
            val application = applicationContext as PayablesApplication
            val repository = application.payableRepository
            val settingsManager = SettingsManager(applicationContext)
            val alarmScheduler = AlarmScheduler(applicationContext)

            if (!settingsManager.isPushNotificationsEnabled()) {
                Log.d(TAG, "Push notifications disabled - skipping alarm scheduling")
                return Result.success()
            }

            val activePayables = repository.getActivePayableEntities().first()

            Log.d(TAG, "Processing ${activePayables.size} active payables for notifications")

            // Check if we have permission to schedule exact alarms on Android 12+
            val alarmManager = applicationContext.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            val canScheduleExactAlarms = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true  // Permission not required on older versions
            }
            
            if (!canScheduleExactAlarms) {
                Log.w(TAG, "Cannot schedule exact alarms - permission not granted. Notifications will not work.")
                // Still return success to avoid retry, but log the issue
                return Result.success()
            }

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
