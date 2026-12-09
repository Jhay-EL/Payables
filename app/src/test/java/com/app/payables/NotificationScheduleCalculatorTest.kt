package com.app.payables

import com.app.payables.data.Payable
import com.app.payables.util.NotificationScheduleCalculator
import com.app.payables.util.ScheduleComputation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationScheduleCalculatorTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun millisAt(date: LocalDate, hour: Int, minute: Int): Long {
        return LocalDateTime.of(date, java.time.LocalTime.of(hour, minute))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    @Test
    fun dueTodayBeforeAlertTime_schedulesToday() {
        val today = LocalDate.of(2026, 12, 2)
        val payable = Payable.create(
            id = "p-today",
            title = "Rent",
            amount = "1000.00",
            isRecurring = true,
            billingDate = today,
            billingCycle = "Monthly"
        )

        val result = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 0,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 8, 30),
            zoneId = zone
        )

        assertTrue(result is ScheduleComputation.Schedule)
        val schedule = result as ScheduleComputation.Schedule
        assertEquals(millisAt(today, 9, 0), schedule.triggerAtMillis)
        assertEquals(today, schedule.targetDueDate)
        assertEquals(today, schedule.reminderDate)
    }

    @Test
    fun dueTodayAfterAlertTime_oneTimeSkips_recurringAdvancesToNextCycle() {
        val today = LocalDate.of(2026, 12, 2)
        val oneTime = Payable.create(
            id = "p-one-time",
            title = "Ticket",
            amount = "50.00",
            isRecurring = false,
            billingDate = today
        )
        val recurring = Payable.create(
            id = "p-recurring",
            title = "Gym",
            amount = "30.00",
            isRecurring = true,
            billingDate = today,
            billingCycle = "Monthly"
        )

        val now = millisAt(today, 10, 0)
        val oneTimeResult = NotificationScheduleCalculator.computeNextAlarm(
            payable = oneTime,
            reminderPrefDays = 0,
            hour = 9,
            minute = 0,
            nowMillis = now,
            zoneId = zone
        )
        assertTrue(oneTimeResult is ScheduleComputation.Skip)

        val recurringResult = NotificationScheduleCalculator.computeNextAlarm(
            payable = recurring,
            reminderPrefDays = 0,
            hour = 9,
            minute = 0,
            nowMillis = now,
            zoneId = zone
        )
        assertTrue(recurringResult is ScheduleComputation.Schedule)
        val expectedNextDue = LocalDate.of(2027, 1, 2)
        val schedule = recurringResult as ScheduleComputation.Schedule
        assertEquals(expectedNextDue, schedule.targetDueDate)
        assertEquals(millisAt(expectedNextDue, 9, 0), schedule.triggerAtMillis)
    }

    @Test
    fun earlyReminder_inFuture_schedulesExactReminderOffset() {
        val today = LocalDate.of(2026, 12, 1)
        val dueDate = LocalDate.of(2026, 12, 10)
        val payable = Payable.create(
            id = "p-early",
            title = "Internet",
            amount = "45.00",
            isRecurring = true,
            billingDate = dueDate,
            billingCycle = "Monthly"
        )

        val result = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 3,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 10, 0),
            zoneId = zone
        )

        assertTrue(result is ScheduleComputation.Schedule)
        val schedule = result as ScheduleComputation.Schedule
        assertEquals(LocalDate.of(2026, 12, 7), schedule.reminderDate)
        assertEquals(dueDate, schedule.targetDueDate)
        assertEquals(millisAt(LocalDate.of(2026, 12, 7), 9, 0), schedule.triggerAtMillis)
    }

    @Test
    fun createdInsideEarlyReminderWindow_schedulesCatchUpSlot() {
        val today = LocalDate.of(2026, 12, 2)
        val dueDate = LocalDate.of(2026, 12, 4) // 2 days away, preference is 3 days before
        val payable = Payable.create(
            id = "p-catchup",
            title = "Water",
            amount = "25.00",
            isRecurring = false,
            billingDate = dueDate
        )

        // Before 9:00 AM -> catch up today at 9:00 AM
        val morningResult = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 3,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 8, 0),
            zoneId = zone
        ) as ScheduleComputation.Schedule
        assertEquals(today, morningResult.reminderDate)
        assertEquals(dueDate, morningResult.targetDueDate)

        // After 9:00 AM -> catch up tomorrow (Dec 3) at 9:00 AM
        val afternoonResult = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 3,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 10, 0),
            zoneId = zone
        ) as ScheduleComputation.Schedule
        assertEquals(LocalDate.of(2026, 12, 3), afternoonResult.reminderDate)
        assertEquals(dueDate, afternoonResult.targetDueDate)
    }

    @Test
    fun alreadyNotifiedCycle_advancesRecurringOnRebootWithoutReNotifying() {
        val today = LocalDate.of(2026, 12, 3)
        val currentDue = LocalDate.of(2026, 12, 5)
        val payable = Payable.create(
            id = "p-notified",
            title = "Cloud",
            amount = "12.00",
            isRecurring = true,
            billingDate = currentDue,
            billingCycle = "Monthly"
        )

        val result = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 3,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 12, 0),
            zoneId = zone,
            lastNotifiedDueEpochDay = currentDue.toEpochDay(),
            forceAdvanceCurrentCycle = false
        )

        assertTrue(result is ScheduleComputation.Schedule)
        val schedule = result as ScheduleComputation.Schedule
        assertEquals(LocalDate.of(2027, 1, 5), schedule.targetDueDate)
        assertEquals(LocalDate.of(2027, 1, 2), schedule.reminderDate)
    }

    @Test
    fun weeklyCycleWithOneWeekReminder_schedulesNextValidSlotAfterAlertTime() {
        val today = LocalDate.of(2026, 12, 5)
        val payable = Payable.create(
            id = "p-weekly",
            title = "Meal Prep",
            amount = "60.00",
            isRecurring = true,
            billingDate = today,
            billingCycle = "Weekly"
        )

        val result = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 7,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 10, 0),
            zoneId = zone,
            forceAdvanceCurrentCycle = true
        ) as ScheduleComputation.Schedule

        assertEquals(LocalDate.of(2026, 12, 12), result.targetDueDate)
        assertEquals(LocalDate.of(2026, 12, 6), result.reminderDate)
    }

    @Test
    fun pausedOrFinishedPayable_isSkipped() {
        val today = LocalDate.of(2026, 12, 2)
        val paused = Payable.create(
            id = "p-paused",
            title = "Paused",
            amount = "10.00",
            billingDate = today.plusDays(5),
            isPaused = true
        )
        val finished = Payable.create(
            id = "p-finished",
            title = "Finished",
            amount = "10.00",
            billingDate = today.plusDays(5),
            isFinished = true
        )

        assertTrue(
            NotificationScheduleCalculator.computeNextAlarm(
                paused, 0, 9, 0, millisAt(today, 8, 0), zone
            ) is ScheduleComputation.Skip
        )
        assertTrue(
            NotificationScheduleCalculator.computeNextAlarm(
                finished, 0, 9, 0, millisAt(today, 8, 0), zone
            ) is ScheduleComputation.Skip
        )
    }

    @Test
    fun endDateEnforcement_skipsPastEndDate() {
        val today = LocalDate.of(2026, 12, 5)
        val endDate = LocalDate.of(2026, 12, 5)
        val payable = Payable.create(
            id = "p-ended",
            title = "Promo Plan",
            amount = "15.00",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 11, 5),
            endDate = endDate,
            billingCycle = "Monthly"
        )

        // When final cycle (Dec 5) already fired, advancing to Jan 5 exceeds endDate -> Skip
        val afterFinalFire = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 0,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 9, 5),
            zoneId = zone,
            forceAdvanceCurrentCycle = true
        )
        assertTrue(afterFinalFire is ScheduleComputation.Skip)

        // Past endDate altogether -> Skip
        val nextDay = LocalDate.of(2026, 12, 6)
        val afterEndDate = NotificationScheduleCalculator.computeNextAlarm(
            payable = payable,
            reminderPrefDays = 0,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(nextDay, 8, 0),
            zoneId = zone
        )
        assertTrue(afterEndDate is ScheduleComputation.Skip)
    }

    @Test
    fun buildDueContentText_andDeliveryDaysUntilDue_formatAccurately() {
        assertEquals("Your payable for Rent is overdue.", NotificationScheduleCalculator.buildDueContentText("Rent", -1))
        assertEquals("Your payable for Rent is due today.", NotificationScheduleCalculator.buildDueContentText("Rent", 0))
        assertEquals("Your payable for Rent is due tomorrow.", NotificationScheduleCalculator.buildDueContentText("Rent", 1))
        assertEquals("Your payable for Rent is due in 3 days.", NotificationScheduleCalculator.buildDueContentText("Rent", 3))

        val deliveryDay = LocalDate.of(2026, 12, 8)
        val dueDate = LocalDate.of(2026, 12, 10)
        val payable = Payable.create(
            id = "p-delivery",
            title = "Rent",
            amount = "500.00",
            isRecurring = false,
            billingDate = dueDate
        )
        val resolvedDue = NotificationScheduleCalculator.resolveDueDateForDelivery(payable, deliveryDay)
        val daysLeft = NotificationScheduleCalculator.daysUntilDue(resolvedDue, deliveryDay)
        assertEquals(dueDate, resolvedDue)
        assertEquals(2, daysLeft)
    }

    @Test
    fun markAsPaid_paidThroughDate_skipsPaidCycleReminderAndSchedulesFollowingCycle() {
        val today = LocalDate.of(2026, 12, 9)
        val recurring = Payable.create(
            id = "p-paid-skip",
            title = "Discord",
            amount = "3.79",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 7, 10),
            billingCycle = "Monthly",
        )
        val marked = Payable.markPayableAsPaid(recurring, today = today).updatedPayable
        val computation = NotificationScheduleCalculator.computeNextAlarm(
            payable = marked,
            reminderPrefDays = 1,
            hour = 9,
            minute = 0,
            nowMillis = millisAt(today, 12, 0),
            zoneId = zone,
        )
        assertTrue(computation is ScheduleComputation.Schedule)
        val scheduled = computation as ScheduleComputation.Schedule
        assertEquals(LocalDate.of(2027, 1, 10), scheduled.targetDueDate)
        assertEquals(LocalDate.of(2027, 1, 9), scheduled.reminderDate)
    }
}
