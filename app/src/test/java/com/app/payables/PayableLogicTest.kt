package com.app.payables

import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.widget.WidgetUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PayableLogicTest {

    @Test
    fun calculateNextDueDate_oneTimePastDateDoesNotAdvance() {
        val pastDate = LocalDate.now().minusDays(10)
        val result = Payable.calculateNextDueDate(pastDate, "Monthly", isRecurring = false)
        assertEquals(pastDate, result)
    }

    @Test
    fun calculateNextDueDate_recurringPastDateAdvancesToTodayOrFuture() {
        val pastDate = LocalDate.now().minusMonths(2).plusDays(3)
        val result = Payable.calculateNextDueDate(pastDate, "Monthly", isRecurring = true)
        assertFalse(result.isBefore(LocalDate.now()))
    }

    @Test
    fun advanceDueDateByCycle_advancesAllSupportedCycles() {
        val base = LocalDate.of(2026, 1, 15)
        assertEquals(LocalDate.of(2026, 1, 22), Payable.advanceDueDateByCycle(base, "Weekly"))
        assertEquals(LocalDate.of(2026, 2, 15), Payable.advanceDueDateByCycle(base, "Monthly"))
        assertEquals(LocalDate.of(2026, 4, 15), Payable.advanceDueDateByCycle(base, "Quarterly"))
        assertEquals(LocalDate.of(2027, 1, 15), Payable.advanceDueDateByCycle(base, "Yearly"))
    }

    @Test
    fun convertPayableAmount_ignoresStaleSavedPriceWhenMainCurrencyChanges() {
        val payable = Payable.create(
            id = "p1",
            title = "USD Plan",
            amount = "10.00",
            billingDate = LocalDate.now(),
            currency = "USD",
            savedMainCurrency = "EUR",
            savedExchangeRate = 0.9,
            savedConvertedPrice = 9.0
        )

        val ratesForGbp = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )

        // Uses live GBP rate (10 / 1.25 = 8.0), not stale EUR savedConvertedPrice (9.0)
        assertEquals(8.0, WidgetUtils.convertPayableAmount(payable, "GBP", ratesForGbp), 0.0001)
        // Same currency returns raw amount directly
        assertEquals(10.0, WidgetUtils.convertPayableAmount(payable, "USD", ratesForGbp), 0.0001)
        // Matching savedMainCurrency falls back to savedConvertedPrice when live rates unavailable
        assertEquals(9.0, WidgetUtils.convertPayableAmount(payable, "EUR", emptyMap()), 0.0001)
        assertTrue(WidgetUtils.formatDueText(0, withDuePrefix = true) == "Due today")
    }
}
