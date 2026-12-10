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
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.launch
import java.time.LocalDate

class NotificationBroadcastReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "NotificationReceiver"
        const val ACTION_MARK_AS_PAID = "com.app.payables.ACTION_MARK_PAYABLE_PAID"
        const val ACTION_SNOOZE_1H = "com.app.payables.ACTION_SNOOZE_PAYABLE_1H"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val payableId = intent.getStringExtra(AlarmScheduler.EXTRA_PAYABLE_ID) ?: run {
            Log.w(TAG, "Received intent without payable_id")
            return
        }
        val action = intent.action
        val isSnooze = intent.getBooleanExtra("is_snooze", false)
        val alarmType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TYPE)
            ?: AlarmScheduler.EXTRA_ALARM_TYPE_DUE_DATE
        val isAdvanceReminder = !isSnooze && (alarmType == AlarmScheduler.EXTRA_ALARM_TYPE_ADVANCE)

        Log.d(TAG, "Received notification trigger for payable: $payableId (action=$action, type=$alarmType, snooze=$isSnooze)")

        val app = (context.applicationContext as? PayablesApplication) ?: run {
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
                if (action == ACTION_MARK_AS_PAID) {
                    val payable = repository.getPayableById(payableId)
                    if (payable != null && !payable.isPaused && !payable.isFinished) {
                        val transition = Payable.markPayableAsPaid(payable)
                        repository.updatePayable(transition.updatedPayable)
                        WidgetUtils.notifyAllWidgetsUpdated(context)
                        Log.d(TAG, "Marked payable as paid from notification: ${payable.title}")
                    }
                    notificationManager.cancelPayableNotification(payableId)
                    return@launch
                }

                if (action == ACTION_SNOOZE_1H) {
                    notificationManager.cancelPayableNotification(payableId)
                    alarmScheduler.scheduleSnoozeAlarm(payableId)
                    Log.d(TAG, "Snoozed payable notification for 1 hour: $payableId")
                    return@launch
                }

                if (!settingsManager.isPushNotificationsEnabled()) {
                    Log.d(TAG, "Push notifications disabled - cancelling alarms and skipping notification for: $payableId")
                    alarmScheduler.cancelAlarm(payableId)
                    return@launch
                }

                if (isAdvanceReminder && !settingsManager.isAdvanceReminderEnabled()) {
                    Log.d(TAG, "Advance reminders disabled - cancelling advance alarm for: $payableId")
                    alarmScheduler.cancelAdvanceReminderAlarm(payableId)
                    return@launch
                }

                if (!isAdvanceReminder && !isSnooze && !settingsManager.isDueDateNotificationEnabled()) {
                    Log.d(TAG, "Due-date notifications disabled - cancelling due-date alarm for: $payableId")
                    alarmScheduler.cancelDueDateAlarm(payableId)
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

                if ((endDate != null) && dueDate.isAfter(endDate)) {
                    Log.d(TAG, "Skipping notification for ${payable.title} - past end date ($endDate)")
                    alarmScheduler.cancelAlarm(payable.id)
                    return@launch
                }

                val showOnLockscreen = settingsManager.getShowOnLockscreen()
                val daysUntilDue = NotificationScheduleCalculator.daysUntilDue(dueDate, today)

                if (isAdvanceReminder) {
                    val alreadyReminded =
                        settingsManager.getLastAdvanceReminderNotifiedEpochDay(payable.id) == dueDate.toEpochDay()
                    if (!alreadyReminded) {
                        val sent = notificationManager.sendAdvanceReminderNotification(
                            payable = payable,
                            dueDate = dueDate,
                            daysUntilDue = daysUntilDue,
                            showOnLockscreen = showOnLockscreen,
                            showAmount = settingsManager.isDueNotificationShowAmount(),
                        )
                        if (sent) {
                            settingsManager.markAdvanceReminderNotified(payable.id, dueDate.toEpochDay())
                        }
                    } else {
                        Log.d(TAG, "Advance reminder for $dueDate already sent for ${payable.title}")
                    }

                    if (payable.isRecurring) {
                        alarmScheduler.rescheduleAdvanceReminderAlarm(
                            payable = payable,
                            settingsManager = settingsManager,
                            advanceIfReminderPassed = true,
                        )
                    }
                } else {
                    val alreadyNotifiedThisCycle =
                        !isSnooze && settingsManager.getLastNotifiedDueEpochDay(payable.id) == dueDate.toEpochDay()
                    if (!alreadyNotifiedThisCycle) {
                        val alertStyle = settingsManager.getDueNotificationStyle()
                        val showAmount = settingsManager.isDueNotificationShowAmount()
                        val showQuickActions = settingsManager.isDueNotificationQuickActions()

                        Log.d(TAG, "Sending due-date notification for: ${payable.title} (daysUntilDue=$daysUntilDue, style=$alertStyle)")
                        val sent = notificationManager.sendDuePayableNotification(
                            payable = payable,
                            showOnLockscreen = showOnLockscreen,
                            daysBeforeDue = daysUntilDue,
                            alertStyle = alertStyle,
                            showAmount = showAmount,
                            showQuickActions = showQuickActions,
                        )
                        if (sent) {
                            settingsManager.markCycleNotified(payable.id, dueDate.toEpochDay())
                            Log.d(TAG, "Successfully sent due-date notification for: ${payable.title}")
                        }
                    } else {
                        Log.d(TAG, "Due cycle $dueDate already notified for ${payable.title}; advancing schedule")
                    }

                    if (!isSnooze && payable.isRecurring) {
                        alarmScheduler.rescheduleDueDateAlarm(
                            payable = payable,
                            settingsManager = settingsManager,
                            advanceIfReminderPassed = true,
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing notification for payable: $payableId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
