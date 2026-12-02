package com.app.payables.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.app.payables.PayablesApplication
import com.app.payables.data.Payable
import com.app.payables.util.AlarmScheduler
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.NotificationScheduleCalculator
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch
import java.time.LocalDate

class NotificationBroadcastReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "NotificationReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val payableId = intent.getStringExtra("payable_id") ?: run {
            Log.w(TAG, "Received intent without payable_id")
            return
        }

        Log.d(TAG, "Received notification trigger for payable: $payableId")

        val app = context.applicationContext as? PayablesApplication ?: run {
            Log.e(TAG, "PayablesApplication not available")
            return
        }
        val repository = app.payableRepository
        val notificationManager = AppNotificationManager(context)
        val alarmScheduler = AlarmScheduler(context)
        val settingsManager = SettingsManager(context)

        // Use goAsync for database lookup and rescheduling
        val pendingResult = goAsync()

        app.applicationScope.launch {
            try {
                if (!settingsManager.isPushNotificationsEnabled()) {
                    Log.d(TAG, "Push notifications disabled - cancelling alarm and skipping notification for: $payableId")
                    alarmScheduler.cancelAlarm(payableId)
                    return@launch
                }

                val payable = repository.getPayableById(payableId)
                if (payable == null) {
                    Log.w(TAG, "Payable not found: $payableId")
                    alarmScheduler.cancelAlarm(payableId)
                    return@launch
                }

                if (payable.isPaused || payable.isFinished) {
                    Log.d(TAG, "Skipping notification for inactive payable: ${payable.title} (paused=${payable.isPaused}, finished=${payable.isFinished})")
                    alarmScheduler.cancelAlarm(payable.id)
                    return@launch
                }

                val today = LocalDate.now()
                val dueDate = NotificationScheduleCalculator.resolveDueDateForDelivery(payable, today)
                val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

                if (endDate != null && dueDate.isAfter(endDate)) {
                    Log.d(TAG, "Skipping notification for ${payable.title} - past end date ($endDate)")
                    alarmScheduler.cancelAlarm(payable.id)
                    return@launch
                }

                val alreadyNotifiedThisCycle =
                    settingsManager.getLastNotifiedDueEpochDay(payable.id) == dueDate.toEpochDay()

                if (!alreadyNotifiedThisCycle) {
                    val showOnLockscreen = settingsManager.getShowOnLockscreen()
                    val daysUntilDue = NotificationScheduleCalculator.daysUntilDue(dueDate, today)

                    Log.d(TAG, "Sending notification for: ${payable.title} (daysUntilDue=$daysUntilDue)")
                    val sent = notificationManager.sendDuePayableNotification(
                        payable = payable,
                        showOnLockscreen = showOnLockscreen,
                        daysBeforeDue = daysUntilDue
                    )
                    if (sent) {
                        settingsManager.markCycleNotified(payable.id, dueDate.toEpochDay())
                        Log.d(TAG, "Successfully sent notification for: ${payable.title}")
                    }
                } else {
                    Log.d(TAG, "Cycle $dueDate already notified for ${payable.title}; advancing schedule")
                }

                // Reschedule the next notification for recurring payables
                if (payable.isRecurring && !payable.isPaused && !payable.isFinished) {
                    val rescheduled = alarmScheduler.rescheduleNextAlarm(
                        payable = payable,
                        settingsManager = settingsManager,
                        advanceIfReminderPassed = true
                    )
                    if (rescheduled) {
                        Log.d(TAG, "Rescheduled next notification for: ${payable.title}")
                    } else {
                        Log.d(TAG, "No further alarm scheduled for: ${payable.title}")
                    }
                } else {
                    Log.d(TAG, "Not rescheduling one-time payable: ${payable.title}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing notification for payable: $payableId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
