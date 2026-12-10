package com.app.payables.util

import android.content.Context
import com.app.payables.R
import com.app.payables.data.Payable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Identifies which independent notification track an alarm or message belongs to.
 */
enum class ReminderAlarmKind {
    DUE_DATE,
    ADVANCE_REMINDER,
}

/**
 * Result of computing the next reminder trigger for a payable.
 */
sealed class ScheduleComputation {
    data class Schedule(
        val triggerAtMillis: Long,
        val targetDueDate: LocalDate,
        val reminderDate: LocalDate,
    ) : ScheduleComputation()

    data class Skip(val reason: String) : ScheduleComputation()
}

/**
 * Pure date/time calculation helpers for payable reminder scheduling and message formatting.
 */
object NotificationScheduleCalculator {

    /**
     * Computes the next alarm timestamp for [payable] using [kind] semantics:
     * - [ReminderAlarmKind.DUE_DATE] triggers on the payable's actual due date (`leadDays = 0`).
     * - [ReminderAlarmKind.ADVANCE_REMINDER] triggers [leadDays] days before the due date, with
     *   catch-up slots constrained strictly before the due date so it never collides with the
     *   actual due-date notification.
     */
    fun computeNextAlarmForKind(
        kind: ReminderAlarmKind,
        payable: Payable,
        leadDays: Int,
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        lastNotifiedDueEpochDay: Long? = null,
        forceAdvanceCurrentCycle: Boolean = false,
    ): ScheduleComputation {
        return when (kind) {
            ReminderAlarmKind.DUE_DATE -> computeNextAlarm(
                payable = payable,
                reminderPrefDays = 0,
                hour = hour,
                minute = minute,
                nowMillis = nowMillis,
                zoneId = zoneId,
                lastNotifiedDueEpochDay = lastNotifiedDueEpochDay,
                forceAdvanceCurrentCycle = forceAdvanceCurrentCycle,
                requireCatchUpBeforeDueDate = false,
            )
            ReminderAlarmKind.ADVANCE_REMINDER -> {
                if (leadDays <= 0) {
                    ScheduleComputation.Skip("Advance reminder lead days must be positive")
                } else {
                    computeNextAlarm(
                        payable = payable,
                        reminderPrefDays = leadDays,
                        hour = hour,
                        minute = minute,
                        nowMillis = nowMillis,
                        zoneId = zoneId,
                        lastNotifiedDueEpochDay = lastNotifiedDueEpochDay,
                        forceAdvanceCurrentCycle = forceAdvanceCurrentCycle,
                        requireCatchUpBeforeDueDate = true,
                    )
                }
            }
        }
    }

    /**
     * Computes the next alarm timestamp for [payable], accounting for active status,
     * [Payable.endDateMillis], already-notified cycle state, and catch-up slots when a payable
     * is added or unpaused inside its early-reminder window.
     */
    fun computeNextAlarm(
        payable: Payable,
        reminderPrefDays: Int,
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        lastNotifiedDueEpochDay: Long? = null,
        forceAdvanceCurrentCycle: Boolean = false,
        requireCatchUpBeforeDueDate: Boolean = false,
    ): ScheduleComputation {
        if (payable.isPaused || payable.isFinished) {
            return ScheduleComputation.Skip("Payable is paused or finished")
        }

        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

        if (!payable.isRecurring && (paidThroughDate != null) && !billingDate.isAfter(paidThroughDate)) {
            return ScheduleComputation.Skip("One-time payable already paid")
        }

        var candidateDue = Payable.calculateNextDueDate(
            billingDate = billingDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            today = today,
        )
        while (payable.isRecurring && (paidThroughDate != null) && !candidateDue.isAfter(paidThroughDate)) {
            candidateDue = Payable.advanceDueDateByCycle(candidateDue, payable.billingCycle)
        }

        if ((endDate != null) && candidateDue.isAfter(endDate)) {
            return ScheduleComputation.Skip("Next due date is past endDate")
        }

        val alreadyNotifiedThisCycle = forceAdvanceCurrentCycle ||
            ((lastNotifiedDueEpochDay != null) && (lastNotifiedDueEpochDay == candidateDue.toEpochDay()))

        if (alreadyNotifiedThisCycle) {
            if (!payable.isRecurring) {
                return ScheduleComputation.Skip("One-time payable already notified")
            }
            candidateDue = Payable.advanceDueDateByCycle(candidateDue, payable.billingCycle)
            if ((endDate != null) && candidateDue.isAfter(endDate)) {
                return ScheduleComputation.Skip("Advanced due date is past endDate")
            }
        }

        return scheduleForCandidateCycle(
            payable = payable,
            candidateDue = candidateDue,
            endDate = endDate,
            reminderPrefDays = reminderPrefDays,
            hour = hour,
            minute = minute,
            nowMillis = nowMillis,
            today = today,
            zoneId = zoneId,
            requireCatchUpBeforeDueDate = requireCatchUpBeforeDueDate,
        )
    }

    private fun isCatchUpSlotAllowed(
        slotDate: LocalDate,
        candidateDue: LocalDate,
        requireStrictlyBeforeDueDate: Boolean,
    ): Boolean = if (requireStrictlyBeforeDueDate) {
        slotDate.isBefore(candidateDue)
    } else {
        !slotDate.isAfter(candidateDue)
    }

    private fun scheduleForCandidateCycle(
        payable: Payable,
        candidateDue: LocalDate,
        endDate: LocalDate?,
        reminderPrefDays: Int,
        hour: Int,
        minute: Int,
        nowMillis: Long,
        today: LocalDate,
        zoneId: ZoneId,
        requireCatchUpBeforeDueDate: Boolean,
    ): ScheduleComputation {
        val idealReminderDate = candidateDue.minusDays(reminderPrefDays.toLong())
        val idealMillis = toTriggerMillis(idealReminderDate, hour, minute, zoneId)
        if (idealMillis > nowMillis) {
            return ScheduleComputation.Schedule(
                triggerAtMillis = idealMillis,
                targetDueDate = candidateDue,
                reminderDate = idealReminderDate,
            )
        }

        // Ideal reminder timestamp has passed and this cycle hasn't been notified yet.
        // Schedule a catch-up alert on the next valid day up to (or strictly before) candidateDue.
        if (!candidateDue.isBefore(today)) {
            if (isCatchUpSlotAllowed(today, candidateDue, requireCatchUpBeforeDueDate)) {
                val todayMillis = toTriggerMillis(today, hour, minute, zoneId)
                if (todayMillis > nowMillis) {
                    return ScheduleComputation.Schedule(
                        triggerAtMillis = todayMillis,
                        targetDueDate = candidateDue,
                        reminderDate = today,
                    )
                }
            }
            val tomorrow = today.plusDays(1)
            if (isCatchUpSlotAllowed(tomorrow, candidateDue, requireCatchUpBeforeDueDate)) {
                val tomorrowMillis = toTriggerMillis(tomorrow, hour, minute, zoneId)
                return ScheduleComputation.Schedule(
                    triggerAtMillis = tomorrowMillis,
                    targetDueDate = candidateDue,
                    reminderDate = tomorrow,
                )
            }
        }

        if (!payable.isRecurring) {
            return ScheduleComputation.Skip("One-time reminder window has passed")
        }

        val nextCycleDue = Payable.advanceDueDateByCycle(candidateDue, payable.billingCycle)
        if ((endDate != null) && nextCycleDue.isAfter(endDate)) {
            return ScheduleComputation.Skip("Next recurring cycle is past endDate")
        }

        val nextReminderDate = nextCycleDue.minusDays(reminderPrefDays.toLong())
        val nextMillis = toTriggerMillis(nextReminderDate, hour, minute, zoneId)
        if (nextMillis > nowMillis) {
            return ScheduleComputation.Schedule(
                triggerAtMillis = nextMillis,
                targetDueDate = nextCycleDue,
                reminderDate = nextReminderDate,
            )
        }

        // Handle short cycles where reminderPrefDays >= cycle length and today's time already passed
        val tomorrow = today.plusDays(1)
        if (isCatchUpSlotAllowed(tomorrow, nextCycleDue, requireCatchUpBeforeDueDate)) {
            return ScheduleComputation.Schedule(
                triggerAtMillis = toTriggerMillis(tomorrow, hour, minute, zoneId),
                targetDueDate = nextCycleDue,
                reminderDate = tomorrow,
            )
        }

        return ScheduleComputation.Skip("Computed next cycle alarm is not in the future")
    }

    /**
     * Resolves the due date associated with the current delivery of a payable notification.
     */
    fun resolveDueDateForDelivery(
        payable: Payable,
        today: LocalDate = LocalDate.now(),
    ): LocalDate {
        val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        var dueDate = Payable.calculateNextDueDate(
            billingDate = billingDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            today = today,
        )
        while (payable.isRecurring && (paidThroughDate != null) && !dueDate.isAfter(paidThroughDate)) {
            dueDate = Payable.advanceDueDateByCycle(dueDate, payable.billingCycle)
        }
        return dueDate
    }

    /**
     * Computes whole days from [today] until [dueDate].
     */
    fun daysUntilDue(dueDate: LocalDate, today: LocalDate = LocalDate.now()): Int {
        return ChronoUnit.DAYS.between(today, dueDate).toInt()
    }

    /**
     * Formats the due-date notification body message accurately based on actual remaining days.
     */
    fun buildDueContentText(
        title: String,
        daysUntilDue: Int,
        context: Context? = null,
    ): String {
        val locCtx = context?.let { AppLanguageManager.localizedContext(it) }
        if (locCtx != null) {
            return when {
                daysUntilDue < 0 -> locCtx.getString(R.string.notif_body_payable_overdue, title)
                daysUntilDue == 0 -> locCtx.getString(R.string.notif_body_payable_due_today, title)
                daysUntilDue == 1 -> locCtx.getString(R.string.notif_body_payable_due_tomorrow, title)
                else -> locCtx.getString(R.string.notif_body_payable_due_in_days, title, daysUntilDue)
            }
        }
        return when {
            daysUntilDue < 0 -> "Your payable for $title is overdue."
            daysUntilDue == 0 -> "Your payable for $title is due today."
            daysUntilDue == 1 -> "Your payable for $title is due tomorrow."
            else -> "Your payable for $title is due in $daysUntilDue days."
        }
    }

    /**
     * Formats the advance-reminder notification title showing how soon the due date arrives.
     */
    fun buildAdvanceReminderTitle(
        title: String,
        daysUntilDue: Int,
        context: Context? = null,
    ): String {
        val locCtx = context?.let { AppLanguageManager.localizedContext(it) }
        if (locCtx != null) {
            return when {
                daysUntilDue == 1 -> locCtx.getString(R.string.notif_advance_title_tomorrow, title)
                daysUntilDue > 1 -> locCtx.getString(R.string.notif_advance_title_days, title, daysUntilDue)
                daysUntilDue == 0 -> locCtx.getString(R.string.notif_advance_title_today, title)
                else -> locCtx.getString(R.string.notif_advance_title_default, title)
            }
        }
        return when {
            daysUntilDue == 1 -> "Reminder: $title due tomorrow"
            daysUntilDue > 1 -> "Reminder: $title due in $daysUntilDue days"
            daysUntilDue == 0 -> "Reminder: $title due today"
            else -> "Reminder: $title"
        }
    }

    /**
     * Formats the advance-reminder body text clearly displaying the actual due date alongside any
     * configured amount/method info.
     */
    fun buildAdvanceReminderContentText(
        title: String,
        dueDate: LocalDate,
        daysUntilDue: Int,
        formattedAmount: String? = null,
        methodSuffix: String = "",
        locale: Locale = AppLanguageManager.getEffectiveLocale(),
        context: Context? = null,
    ): String {
        val locCtx = context?.let { AppLanguageManager.localizedContext(it) }
        val activeLocale = if (locCtx != null) AppLanguageManager.getEffectiveLocale(locCtx) else locale
        val dateText = dueDate.format(DateTimeFormatter.ofPattern("MMM d", activeLocale))
        if (locCtx != null) {
            return if (formattedAmount != null) {
                when {
                    daysUntilDue == 1 -> locCtx.getString(R.string.notif_advance_amount_tomorrow, formattedAmount, dateText, methodSuffix)
                    daysUntilDue > 1 -> locCtx.getString(R.string.notif_advance_amount_days, formattedAmount, dateText, daysUntilDue, methodSuffix)
                    daysUntilDue == 0 -> locCtx.getString(R.string.notif_advance_amount_today, formattedAmount, dateText, methodSuffix)
                    else -> locCtx.getString(R.string.notif_advance_amount_past, formattedAmount, dateText, methodSuffix)
                }
            } else {
                when {
                    daysUntilDue == 1 -> locCtx.getString(R.string.notif_advance_payable_tomorrow, title, dateText)
                    daysUntilDue > 1 -> locCtx.getString(R.string.notif_advance_payable_days, title, dateText, daysUntilDue)
                    daysUntilDue == 0 -> locCtx.getString(R.string.notif_advance_payable_today, title, dateText)
                    else -> locCtx.getString(R.string.notif_advance_payable_past, title, dateText)
                }
            }
        }
        return if (formattedAmount != null) {
            when {
                daysUntilDue == 1 -> "$formattedAmount due tomorrow ($dateText)$methodSuffix."
                daysUntilDue > 1 -> "$formattedAmount due on $dateText (in $daysUntilDue days)$methodSuffix."
                daysUntilDue == 0 -> "$formattedAmount due today ($dateText)$methodSuffix."
                else -> "$formattedAmount was due on $dateText$methodSuffix."
            }
        } else {
            when {
                daysUntilDue == 1 -> "Your payable for $title is due tomorrow ($dateText)."
                daysUntilDue > 1 -> "Your payable for $title is due on $dateText (in $daysUntilDue days)."
                daysUntilDue == 0 -> "Your payable for $title is due today ($dateText)."
                else -> "Your payable for $title was due on $dateText."
            }
        }
    }

    fun toTriggerMillis(
        date: LocalDate,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        return LocalDateTime.of(date, LocalTime.of(hour, minute))
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }
}
