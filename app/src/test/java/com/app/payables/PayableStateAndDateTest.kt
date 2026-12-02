package com.app.payables

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payment
import androidx.compose.ui.graphics.Color
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.ui.PayableItemData
import com.app.payables.ui.calculatePaymentDates
import com.app.payables.ui.calculateTotalPaid
import com.app.payables.ui.formatNextBillingDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PayableStateAndDateTest {

    @Test
    fun resolveDisplayDueDate_respectsOneTimeDueTodayAndEndDate() {
        val today = LocalDate.of(2026, 12, 2)

        // One-time past date does not advance
        val oneTimePast = LocalDate.of(2026, 11, 20)
        assertEquals(
            oneTimePast,
            Payable.resolveDisplayDueDate(oneTimePast, "Monthly", isRecurring = false, today = today)
        )

        // Recurring due today stays today
        assertEquals(
            today,
            Payable.resolveDisplayDueDate(today, "Monthly", isRecurring = true, today = today)
        )

        // Recurring past endDate stops at the final cycle on or before endDate
        val start = LocalDate.of(2024, 12, 5)
        val ended = LocalDate.of(2026, 11, 5)
        assertEquals(
            LocalDate.of(2026, 11, 5),
            Payable.resolveDisplayDueDate(
                billingDate = start,
                cycle = "Monthly",
                isRecurring = true,
                endDate = ended,
                today = today
            )
        )

        // Recurring with future endDate advances to next occurrence (Dec 5, 2026)
        assertEquals(
            LocalDate.of(2026, 12, 5),
            Payable.resolveDisplayDueDate(
                billingDate = start,
                cycle = "Monthly",
                isRecurring = true,
                endDate = LocalDate.of(2026, 12, 5),
                today = today
            )
        )
    }

    @Test
    fun toEnrichedPayableItemData_preservesRawDescriptionAndCrossConverts() {
        val payable = Payable.create(
            id = "p-edit",
            title = "Cloud Storage",
            amount = "100.00",
            description = "",
            billingDate = LocalDate.of(2026, 12, 5),
            currency = "USD",
            iconName = "Cloud",
            savedMainCurrency = "EUR",
            savedExchangeRate = 0.9,
            savedConvertedPrice = 90.0
        )

        val base = payable.toPayableItemData()
        assertEquals("", base.rawDescription)
        assertEquals("Monthly", base.planType)
        assertEquals("Cloud", base.iconName)

        // Cross-rate conversion when cached base is GBP instead of mainCurrency EUR
        val gbpRates = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L),
            "EUR" to ExchangeRate("EUR", rate = 1.15, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )
        val crossConverted = payable.toEnrichedPayableItemData("EUR", gbpRates)
        assertEquals(92.0, crossConverted.convertedPrice ?: 0.0, 0.0001)
        assertEquals(0.92, crossConverted.exchangeRate ?: 0.0, 0.0001)
        assertEquals("EUR", crossConverted.mainCurrency)

        // Stale saved conversion from EUR is cleared when mainCurrency changes to GBP with no rates
        val offlineMismatch = payable.toEnrichedPayableItemData("GBP", emptyMap())
        assertNull(offlineMismatch.convertedPrice)
        assertNull(offlineMismatch.exchangeRate)
        assertEquals("GBP", offlineMismatch.mainCurrency)

        // Same currency clears conversion
        val sameCurrency = payable.toEnrichedPayableItemData("USD", gbpRates)
        assertNull(sameCurrency.convertedPrice)
        assertNull(sameCurrency.exchangeRate)
        assertEquals("USD", sameCurrency.mainCurrency)
    }

    @Test
    fun viewPayableDateAndTotalPaidHelpers_matchExpectedRules() {
        val today = LocalDate.of(2026, 12, 2)

        // Active monthly recurring from Dec 5, 2024 to Dec 5, 2026 -> 24 paid cycles as of Dec 2, 2026
        val activeRecurring = sampleItem(
            price = "45.19",
            billingStartDate = "December 05, 2024",
            endDate = "December 05, 2026",
            isRecurring = true
        )
        assertEquals("December 05, 2026", formatNextBillingDate(activeRecurring, today))
        assertEquals("€1084.56", calculateTotalPaid(activeRecurring, today, ZoneOffset.UTC))

        // Due today stays today
        val dueToday = sampleItem(
            billingStartDate = "November 02, 2026",
            isRecurring = true
        )
        assertEquals("December 02, 2026", formatNextBillingDate(dueToday, today))

        // Future start date has €0.00 paid
        val futureStart = sampleItem(
            price = "20.00",
            billingStartDate = "December 10, 2026",
            isRecurring = true
        )
        assertEquals("€0.00", calculateTotalPaid(futureStart, today, ZoneOffset.UTC))

        // Past endDate stops counting and stops advancing next billing date
        val expiredRecurring = sampleItem(
            price = "10.00",
            billingStartDate = "January 01, 2026",
            endDate = "March 01, 2026",
            isRecurring = true
        )
        assertEquals("March 01, 2026", formatNextBillingDate(expiredRecurring, today))
        assertEquals("€30.00", calculateTotalPaid(expiredRecurring, today, ZoneOffset.UTC))

        // One-time past payable counts once and keeps billing date
        val oneTimePast = sampleItem(
            price = "50.00",
            billingStartDate = "September 15, 2026",
            isRecurring = false
        )
        assertEquals("September 15, 2026", formatNextBillingDate(oneTimePast, today))
        assertEquals("€50.00", calculateTotalPaid(oneTimePast, today, ZoneOffset.UTC))
        val oneTimeHistory = calculatePaymentDates(oneTimePast, today, ZoneOffset.UTC)
        assertEquals(1, oneTimeHistory.size)
        assertEquals("Paid", oneTimeHistory.first().status)
    }

    private fun sampleItem(
        price: String = "10.00",
        billingStartDate: String,
        endDate: String? = null,
        isRecurring: Boolean = true
    ) = PayableItemData(
        id = "test-id",
        name = "Findomestic",
        planType = "Samsung Odyssey G8",
        price = price,
        currency = "EUR",
        dueDate = "In 3 days",
        icon = Icons.Default.Payment,
        backgroundColor = Color(0xFF4CAF50),
        isRecurring = isRecurring,
        billingStartDate = billingStartDate,
        billingCycle = "Monthly",
        endDate = endDate
    )
}
