package com.app.payables

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payment
import androidx.compose.ui.graphics.Color
import com.app.payables.ui.PayableItemData
import com.app.payables.ui.calculateTotalAmount
import com.app.payables.util.CurrencyFormatter
import com.app.payables.widget.WidgetUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CurrencyFormatterTest {

    @Test
    fun formatCurrency_adaptsSeparatorsAndPlacementToRegion() {
        val amount = 12345.67

        assertEquals("€12,345.67", CurrencyFormatter.formatCurrency(amount, "EUR", Locale.US))
        assertEquals("12.345,67\u00A0€", CurrencyFormatter.formatCurrency(amount, "EUR", Locale.GERMANY))
        assertEquals("12\u202F345,67\u00A0€", CurrencyFormatter.formatCurrency(amount, "EUR", Locale.FRANCE))
        assertEquals("$12,345.67", CurrencyFormatter.formatCurrency(amount, "USD", Locale.US))

        assertEquals("£12,345.67", CurrencyFormatter.formatCurrency(amount, "GBP", Locale.UK))
        val expectedIndia = java.text.NumberFormat.getCurrencyInstance(
            Locale.Builder().setLanguage("en").setRegion("IN").build()
        ).apply { currency = java.util.Currency.getInstance("INR") }.format(123456.78)
        assertEquals(
            expectedIndia,
            CurrencyFormatter.formatCurrency(123456.78, "INR", Locale.Builder().setLanguage("en").setRegion("IN").build())
        )
    }

    @Test
    fun formatCurrency_respectsZeroDecimalCurrenciesAndShowDecimalsFlag() {
        assertEquals("¥12,345", CurrencyFormatter.formatCurrency(12345.0, "JPY", Locale.US))
        assertEquals("₩50,000", CurrencyFormatter.formatCurrency(50000.0, "KRW", Locale.US))
        assertEquals("€1,235", CurrencyFormatter.formatCurrency(1234.56, "EUR", Locale.US, showDecimals = false))
        assertEquals("1.235\u00A0€", CurrencyFormatter.formatCurrency(1234.56, "EUR", Locale.GERMANY, showDecimals = false))
    }

    @Test
    fun formatCurrency_preservesDistinctSymbolsAndAlphabeticSpacing() {
        val phpFormatted = CurrencyFormatter.formatCurrency(1234.5, "PHP", Locale.US)
        assertTrue("Expected ₱ in '$phpFormatted'", phpFormatted.contains("₱"))
        assertTrue("Expected 1,234.50 in '$phpFormatted'", phpFormatted.contains("1,234.50"))

        val chfFormatted = CurrencyFormatter.formatCurrency(1234.5, "CHF", Locale.US)
        assertTrue("Expected space/NBSP between CHF and digits in '$chfFormatted'", chfFormatted.startsWith("CHF\u00A0") || chfFormatted.startsWith("CHF "))
        assertTrue(chfFormatted.contains("1,234.50"))
    }

    @Test
    fun calculateTotalAmount_andWidgetFormatAmount_useRegionalSeparators() {
        val payables = listOf(
            PayableItemData(
                id = "1",
                name = "Rent",
                planType = "Monthly",
                price = "1200.50",
                currency = "EUR",
                dueDate = "Tomorrow",
                icon = Icons.Default.Payment,
                backgroundColor = Color.Blue
            ),
            PayableItemData(
                id = "2",
                name = "Cloud",
                planType = "Monthly",
                price = "100.00",
                currency = "USD",
                dueDate = "In 2 days",
                icon = Icons.Default.Payment,
                backgroundColor = Color.Green,
                convertedPrice = 85.25,
                mainCurrency = "EUR"
            )
        )

        assertEquals("€1,285.75", calculateTotalAmount(payables, "EUR", Locale.US))
        assertEquals("1.285,75\u00A0€", calculateTotalAmount(payables, "EUR", Locale.GERMANY))
        assertEquals("1.285,75\u00A0€", WidgetUtils.formatAmount("EUR", 1285.75, Locale.GERMANY))
    }

    @Test
    fun inputSanitization_andCanonicalParsing_handleUSAndEuropeanInputs() {
        // US locale
        assertEquals("1234.56", CurrencyFormatter.formatForInput("1234.56", Locale.US))
        assertEquals("12.99", CurrencyFormatter.sanitizeAmountInput("12,99", Locale.US))
        assertEquals("1234.56", CurrencyFormatter.sanitizeAmountInput("1,234.56", Locale.US))
        assertEquals("1234.56", CurrencyFormatter.toCanonicalAmountString("1,234.56", Locale.US))

        // German locale
        assertEquals("1234,56", CurrencyFormatter.formatForInput("1234.56", Locale.GERMANY))
        assertEquals("12,99", CurrencyFormatter.sanitizeAmountInput("12.99", Locale.GERMANY))
        assertEquals("1234,56", CurrencyFormatter.sanitizeAmountInput("1.234,56", Locale.GERMANY))
        assertEquals("1234.56", CurrencyFormatter.toCanonicalAmountString("1.234,56", Locale.GERMANY))
        assertEquals(1234.56, CurrencyFormatter.parseAmount("1.234,56", Locale.GERMANY) ?: 0.0, 0.0001)
        assertEquals(12.99, CurrencyFormatter.parseAmount("12,99", Locale.GERMANY) ?: 0.0, 0.0001)

        // Invalid inputs
        assertNull(CurrencyFormatter.parseAmount("", Locale.US))
        assertNull(CurrencyFormatter.parseAmount("abc", Locale.GERMANY))
    }
}
