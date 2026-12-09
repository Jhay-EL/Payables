package com.app.payables.util

import com.app.payables.data.Payable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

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
        )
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
        // Schedule a catch-up alert on the next valid day up to candidateDue.
        if (!candidateDue.isBefore(today)) {
            val todayMillis = toTriggerMillis(today, hour, minute, zoneId)
            if (todayMillis > nowMillis) {
                return ScheduleComputation.Schedule(
                    triggerAtMillis = todayMillis,
                    targetDueDate = candidateDue,
                    reminderDate = today,
                )
            }
            val tomorrow = today.plusDays(1)
            if (!tomorrow.isAfter(candidateDue)) {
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
        if (!tomorrow.isAfter(nextCycleDue)) {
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
     * Formats the notification body message accurately based on actual remaining days.
     */
    fun buildDueContentText(title: String, daysUntilDue: Int): String = when {
        daysUntilDue < 0 -> "Your payable for $title is overdue."
        daysUntilDue == 0 -> "Your payable for $title is due today."
        daysUntilDue == 1 -> "Your payable for $title is due tomorrow."
        else -> "Your payable for $title is due in $daysUntilDue days."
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
