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
        const val EXTRA_PAYABLE_ID = "payable_id"
        const val EXTRA_ALARM_TYPE = "alarm_type"
        const val EXTRA_ALARM_TYPE_DUE_DATE = "due_date"
        const val EXTRA_ALARM_TYPE_ADVANCE = "advance_reminder"
        private const val SHOW_INTENT_SALT = 0x5f3759df
        private const val ADVANCE_REMINDER_ALARM_SALT = 0x6b4d2e1f
        private const val ADVANCE_SHOW_INTENT_SALT = 0x2d4e6f81
        private const val SNOOZE_REQUEST_SALT = 0x3a7f1b2c
    }

    private fun broadcastRequestCode(payableId: String, kind: ReminderAlarmKind): Int = when (kind) {
        ReminderAlarmKind.DUE_DATE -> payableId.hashCode()
        ReminderAlarmKind.ADVANCE_REMINDER -> payableId.hashCode() xor ADVANCE_REMINDER_ALARM_SALT
    }

    private fun showRequestCode(payableId: String, kind: ReminderAlarmKind): Int = when (kind) {
        ReminderAlarmKind.DUE_DATE -> payableId.hashCode() xor SHOW_INTENT_SALT
        ReminderAlarmKind.ADVANCE_REMINDER -> payableId.hashCode() xor ADVANCE_SHOW_INTENT_SALT
    }

    private fun alarmTypeExtra(kind: ReminderAlarmKind): String = when (kind) {
        ReminderAlarmKind.DUE_DATE -> EXTRA_ALARM_TYPE_DUE_DATE
        ReminderAlarmKind.ADVANCE_REMINDER -> EXTRA_ALARM_TYPE_ADVANCE
    }

    /**
     * Returns true if exact alarms can be scheduled on this device/OS version.
     */
    fun canScheduleExactAlarms(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    /**
     * Schedule an alarm for a specific payable at the given time.
     * Defaults to [ReminderAlarmKind.DUE_DATE] for backward compatibility.
     */
    fun scheduleAlarm(payableId: String, timeInMillis: Long): Boolean =
        scheduleAlarmForKind(ReminderAlarmKind.DUE_DATE, payableId, timeInMillis)

    /**
     * Schedule an alarm of [kind] for a specific payable at [timeInMillis].
     * Uses [AlarmManager.setAlarmClock] when exact alarms are allowed, and falls back to
     * [AlarmManager.setAndAllowWhileIdle] otherwise so reminders are not dropped silently.
     */
    fun scheduleAlarmForKind(
        kind: ReminderAlarmKind,
        payableId: String,
        timeInMillis: Long,
    ): Boolean {
        return try {
            if (timeInMillis <= System.currentTimeMillis()) {
                Log.w(TAG, "Cannot schedule $kind alarm in the past for payable: $payableId")
                cancelAlarmForKind(kind, payableId)
                return false
            }

            val reqCode = broadcastRequestCode(payableId, kind)
            val intent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                putExtra(EXTRA_PAYABLE_ID, payableId)
                putExtra(EXTRA_ALARM_TYPE, alarmTypeExtra(kind))
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            if (canScheduleExactAlarms()) {
                val showIntentTarget = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("PAYABLE_ID", payableId)
                    putExtra("OPEN_PAYABLE", true)
                }
                val showIntent = PendingIntent.getActivity(
                    context,
                    showRequestCode(payableId, kind),
                    showIntentTarget,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val alarmInfo = AlarmManager.AlarmClockInfo(timeInMillis, showIntent)
                alarmManager.setAlarmClock(alarmInfo, pendingIntent)
                Log.d(TAG, "Scheduled exact $kind alarm for payable $payableId at $timeInMillis")
            } else {
                Log.w(TAG, "Exact alarm permission not granted; scheduling inexact fallback ($kind) for $payableId")
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
                Log.d(TAG, "Scheduled inexact fallback $kind alarm for payable $payableId at $timeInMillis")
            }

            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm blocked by OS ($kind) for $payableId, trying inexact fallback", e)
            scheduleInexactFallback(kind, payableId, timeInMillis)
        } catch (e: Exception) {
            Log.e(TAG, "Error scheduling $kind alarm for $payableId", e)
            false
        }
    }

    private fun scheduleInexactFallback(
        kind: ReminderAlarmKind,
        payableId: String,
        timeInMillis: Long,
    ): Boolean {
        return try {
            val intent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                putExtra(EXTRA_PAYABLE_ID, payableId)
                putExtra(EXTRA_ALARM_TYPE, alarmTypeExtra(kind))
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                broadcastRequestCode(payableId, kind),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Fallback $kind alarm scheduling failed for $payableId", e)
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
                putExtra(EXTRA_PAYABLE_ID, payableId)
                putExtra(EXTRA_ALARM_TYPE, EXTRA_ALARM_TYPE_DUE_DATE)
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

    private fun cancelBroadcastPendingIntent(requestCode: Int, label: String) {
        try {
            val intent = Intent(context, NotificationBroadcastReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
                Log.d(TAG, "Cancelled $label alarm")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling $label alarm", e)
        }
    }

    fun cancelAlarmForKind(kind: ReminderAlarmKind, payableId: String) {
        cancelBroadcastPendingIntent(broadcastRequestCode(payableId, kind), "$kind:$payableId")
    }

    fun cancelDueDateAlarm(payableId: String) = cancelAlarmForKind(ReminderAlarmKind.DUE_DATE, payableId)

    fun cancelAdvanceReminderAlarm(payableId: String) = cancelAlarmForKind(ReminderAlarmKind.ADVANCE_REMINDER, payableId)

    /**
     * Cancel all alarms (due-date, advance reminder, and snooze) for [payableId].
     */
    fun cancelAlarm(payableId: String) {
        cancelDueDateAlarm(payableId)
        cancelAdvanceReminderAlarm(payableId)
        cancelBroadcastPendingIntent(payableId.hashCode() xor SNOOZE_REQUEST_SALT, "snooze:$payableId")
    }

    /**
     * Reschedule the actual due-date alarm for [payable].
     */
    fun rescheduleDueDateAlarm(
        payable: Payable,
        settingsManager: SettingsManager,
        advanceIfReminderPassed: Boolean = false,
    ): Boolean {
        if (!settingsManager.isDueDateNotificationEnabled()) {
            cancelDueDateAlarm(payable.id)
            return false
        }
        val (hour, minute) = settingsManager.getNotificationTime()
        return rescheduleKindAlarm(
            kind = ReminderAlarmKind.DUE_DATE,
            payable = payable,
            leadDays = 0,
            hour = hour,
            minute = minute,
            lastNotifiedDueEpochDay = settingsManager.getLastNotifiedDueEpochDay(payable.id),
            advanceIfReminderPassed = advanceIfReminderPassed,
        )
    }

    /**
     * Reschedule the advance early-reminder alarm for [payable].
     */
    fun rescheduleAdvanceReminderAlarm(
        payable: Payable,
        settingsManager: SettingsManager,
        advanceIfReminderPassed: Boolean = false,
    ): Boolean {
        if (!settingsManager.isAdvanceReminderEnabled()) {
            cancelAdvanceReminderAlarm(payable.id)
            return false
        }
        val leadDays = settingsManager.getAdvanceReminderDays()
        val (hour, minute) = settingsManager.getAdvanceReminderTime()
        return rescheduleKindAlarm(
            kind = ReminderAlarmKind.ADVANCE_REMINDER,
            payable = payable,
            leadDays = leadDays,
            hour = hour,
            minute = minute,
            lastNotifiedDueEpochDay = settingsManager.getLastAdvanceReminderNotifiedEpochDay(payable.id),
            advanceIfReminderPassed = advanceIfReminderPassed,
        )
    }

    private fun rescheduleKindAlarm(
        kind: ReminderAlarmKind,
        payable: Payable,
        leadDays: Int,
        hour: Int,
        minute: Int,
        lastNotifiedDueEpochDay: Long?,
        advanceIfReminderPassed: Boolean,
    ): Boolean {
        return try {
            when (
                val computation = NotificationScheduleCalculator.computeNextAlarmForKind(
                    kind = kind,
                    payable = payable,
                    leadDays = leadDays,
                    hour = hour,
                    minute = minute,
                    nowMillis = System.currentTimeMillis(),
                    lastNotifiedDueEpochDay = lastNotifiedDueEpochDay,
                    forceAdvanceCurrentCycle = advanceIfReminderPassed,
                )
            ) {
                is ScheduleComputation.Schedule -> {
                    val scheduled = scheduleAlarmForKind(kind, payable.id, computation.triggerAtMillis)
                    if (scheduled) {
                        Log.d(
                            TAG,
                            "Rescheduled $kind alarm for ${payable.title} on ${computation.reminderDate} at $hour:$minute (due ${computation.targetDueDate})",
                        )
                    }
                    scheduled
                }
                is ScheduleComputation.Skip -> {
                    cancelAlarmForKind(kind, payable.id)
                    Log.d(TAG, "Skipped $kind alarm for ${payable.title}: ${computation.reason}")
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error rescheduling $kind alarm for ${payable.id}", e)
            false
        }
    }

    /**
     * Reschedule both independent alarm tracks (due-date notification and advance reminder) for [payable],
     * cancelling any track that is disabled or no longer applicable.
     */
    fun rescheduleNextAlarm(
        payable: Payable,
        settingsManager: SettingsManager,
        advanceIfReminderPassed: Boolean = false,
    ): Boolean {
        val dueScheduled = rescheduleDueDateAlarm(payable, settingsManager, advanceIfReminderPassed)
        val advanceScheduled = rescheduleAdvanceReminderAlarm(payable, settingsManager, advanceIfReminderPassed)
        return dueScheduled || advanceScheduled
    }
}
