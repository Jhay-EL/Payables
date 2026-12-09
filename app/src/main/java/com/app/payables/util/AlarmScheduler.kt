package com.app.payables.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.app.payables.MainActivity
import com.app.payables.data.Payable
import com.app.payables.work.NotificationBroadcastReceiver

class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    companion object {
        private const val TAG = "AlarmScheduler"
        private const val SHOW_INTENT_SALT = 0x5f3759df
        private const val SNOOZE_REQUEST_SALT = 0x3a7f1b2c
    }

    /**
     * Returns true if exact alarms can be scheduled on this device/OS version.
     */
    fun canScheduleExactAlarms(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    /**
     * Schedule an alarm for a specific payable at the given time.
     * Uses [AlarmManager.setAlarmClock] when exact alarms are allowed, and falls back to
     * [AlarmManager.setAndAllowWhileIdle] otherwise so reminders are not dropped silently.
     * @return true if scheduled successfully, false otherwise
     */
    fun scheduleAlarm(payableId: String, timeInMillis: Long): Boolean {
        return try {
            if (timeInMillis <= System.currentTimeMillis()) {
                Log.w(TAG, "Cannot schedule alarm in the past for payable: $payableId")
                cancelAlarm(payableId)
                return false
            }

            val intent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                putExtra("payable_id", payableId)
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                payableId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (canScheduleExactAlarms()) {
                val showIntentTarget = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("PAYABLE_ID", payableId)
                    putExtra("OPEN_PAYABLE", true)
                }
                val showIntent = PendingIntent.getActivity(
                    context,
                    payableId.hashCode() xor SHOW_INTENT_SALT,
                    showIntentTarget,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val alarmInfo = AlarmManager.AlarmClockInfo(timeInMillis, showIntent)
                alarmManager.setAlarmClock(alarmInfo, pendingIntent)
                Log.d(TAG, "Scheduled exact alarm for payable $payableId at $timeInMillis")
            } else {
                Log.w(TAG, "Exact alarm permission not granted; scheduling inexact fallback for $payableId")
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
                Log.d(TAG, "Scheduled inexact fallback alarm for payable $payableId at $timeInMillis")
            }

            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm blocked by OS for $payableId, trying inexact fallback", e)
            scheduleInexactFallback(payableId, timeInMillis)
        } catch (e: Exception) {
            Log.e(TAG, "Error scheduling alarm for $payableId", e)
            false
        }
    }

    private fun scheduleInexactFallback(payableId: String, timeInMillis: Long): Boolean {
        return try {
            val intent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                putExtra("payable_id", payableId)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                payableId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Fallback alarm scheduling failed for $payableId", e)
            false
        }
    }

    /**
     * Schedules a one-time snooze reminder for [payableId] after [delayMillis] (default 1 hour).
     */
    fun scheduleSnoozeAlarm(
        payableId: String,
        delayMillis: Long = java.util.concurrent.TimeUnit.HOURS.toMillis(1),
    ): Boolean {
        return try {
            val triggerAtMillis = System.currentTimeMillis() + delayMillis
            val intent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                putExtra("payable_id", payableId)
                putExtra("is_snooze", true)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                payableId.hashCode() xor SNOOZE_REQUEST_SALT,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
            Log.d(TAG, "Scheduled snooze alarm for payable $payableId at $triggerAtMillis")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error scheduling snooze alarm for $payableId", e)
            false
        }
    }

    /**
     * Cancel an existing alarm for a payable if one is registered.
     */
    fun cancelAlarm(payableId: String) {
        try {
            val intent = Intent(context, NotificationBroadcastReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                payableId.hashCode(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )

            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
                Log.d(TAG, "Cancelled alarm for payable: $payableId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling alarm for $payableId", e)
        }
    }

    /**
     * Reschedule the next alarm for a payable, cancelling any stale alarm if none applies.
     *
     * @param advanceIfReminderPassed When true (e.g., immediately after a reminder fires),
     *                                advances to the following billing cycle.
     */
    fun rescheduleNextAlarm(
        payable: Payable,
        settingsManager: SettingsManager,
        advanceIfReminderPassed: Boolean = false
    ): Boolean {
        return try {
            val reminderPrefDays = settingsManager.getReminderPreference()
            val (hour, minute) = settingsManager.getNotificationTime()
            val lastNotifiedDueEpochDay = settingsManager.getLastNotifiedDueEpochDay(payable.id)

            when (
                val computation = NotificationScheduleCalculator.computeNextAlarm(
                    payable = payable,
                    reminderPrefDays = reminderPrefDays,
                    hour = hour,
                    minute = minute,
                    nowMillis = System.currentTimeMillis(),
                    lastNotifiedDueEpochDay = lastNotifiedDueEpochDay,
                    forceAdvanceCurrentCycle = advanceIfReminderPassed
                )
            ) {
                is ScheduleComputation.Schedule -> {
                    val scheduled = scheduleAlarm(payable.id, computation.triggerAtMillis)
                    if (scheduled) {
                        Log.d(
                            TAG,
                            "Rescheduled alarm for ${payable.title} on ${computation.reminderDate} at $hour:$minute (due ${computation.targetDueDate})"
                        )
                    }
                    scheduled
                }
                is ScheduleComputation.Skip -> {
                    cancelAlarm(payable.id)
                    Log.d(TAG, "Skipped alarm for ${payable.title}: ${computation.reason}")
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error rescheduling alarm for ${payable.id}", e)
            false
        }
    }
}
