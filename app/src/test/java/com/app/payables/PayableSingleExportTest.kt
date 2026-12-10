package com.app.payables

import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.SinglePayableExportPayload
import com.app.payables.util.PayableFileExporter
import com.app.payables.util.SinglePayableExportGenerator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

class PayableSingleExportTest {

    private val jsonCodec = Json { ignoreUnknownKeys = true }

    @Test
    fun prepareSinglePayableExportData_includesPaidFirstThenScheduledChronological() {
        val today = LocalDate.of(2026, 12, 10)
        val payable = Payable.create(
            id = "findo-1",
            title = "Findomestic",
            amount = "149.30",
            description = "Apple MacBook Air 13",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 12, 5),
            endDate = LocalDate.of(2027, 11, 5),
            billingCycle = "Monthly",
            currency = "EUR",
            category = "Tech",
            paymentMethod = "Maya",
            website = "findomestic.it",
            notes = "12-month installment plan",
        ).toEnrichedPayableItemData(mainCurrency = "EUR", ratesByCode = emptyMap(), today = today)

        val customMethod = CustomPaymentMethod.create(
            name = "Maya",
            lastFourDigits = "7966",
            iconName = "CreditCard",
        )

        val data = SinglePayableExportGenerator.prepareSinglePayableExportData(
            payable = payable,
            paymentMethodDetails = customMethod,
            mainCurrencyOverride = "EUR",
            today = today,
            zoneId = ZoneOffset.UTC,
            locale = Locale.US,
        )

        val list = data.payload.paymentList
        assertEquals(12, list.size)
        // Paid date appears first
        assertEquals("December 05, 2026", list.first().displayDate)
        assertEquals("Paid", list.first().status)
        assertEquals(1, list.first().installmentNumber)
        // Next upcoming payment immediately follows Paid
        assertEquals("January 05, 2027", list[1].displayDate)
        assertEquals("Scheduled", list[1].status)
        assertEquals(2, list[1].installmentNumber)
        // Final installment at bottom
        assertEquals("November 05, 2027", list.last().displayDate)
        assertEquals("Scheduled", list.last().status)
        assertEquals(12, list.last().installmentNumber)

        assertEquals(1, data.payload.summary.paidCount)
        assertEquals(11, data.payload.summary.scheduledCount)
        assertEquals(149.30, data.payload.summary.totalPaid, 0.01)
        assertEquals("Maya •••• 7966", data.payload.payable.paymentMethod.displayLabel)
    }

    @Test
    fun prepareSinglePayableExportData_stopsAtPausedOrFinishedStatus() {
        val today = LocalDate.of(2026, 12, 10)
        val finishedEntity = Payable.create(
            id = "fin-1",
            title = "Klarna",
            amount = "18.95",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 10, 10),
            endDate = LocalDate.of(2027, 5, 10),
            billingCycle = "Monthly",
            currency = "EUR",
            isFinished = true,
            finishedAtMillis = LocalDate.of(2026, 11, 20).toEpochDay() * Payable.MILLIS_PER_DAY,
        ).toEnrichedPayableItemData(mainCurrency = "EUR", ratesByCode = emptyMap(), today = today)

        val data = SinglePayableExportGenerator.prepareSinglePayableExportData(
            payable = finishedEntity,
            today = today,
            zoneId = ZoneOffset.UTC,
            locale = Locale.US,
        )

        assertEquals("Finished", data.payload.payable.status)
        assertEquals(0, data.payload.summary.scheduledCount)
        assertEquals(2, data.payload.summary.paidCount)
        assertTrue(data.payload.paymentList.none { it.isUpcoming })
    }

    @Test
    fun buildSinglePayableJson_and_writeSinglePayableExcel_containCompleteDetailsAndPaymentList() {
        val today = LocalDate.of(2026, 12, 10)
        val rates = mapOf(
            "USD" to ExchangeRate(currencyCode = "USD", rate = 1.25, baseCurrency = "EUR", lastUpdatedAt = 0L),
        )
        val history = listOf(
            PriceHistoryEntry(
                effectiveDateMillis = LocalDate.of(2026, 10, 1).toEpochDay() * Payable.MILLIS_PER_DAY,
                amount = "15.00",
                currency = "USD",
            ),
            PriceHistoryEntry(
                effectiveDateMillis = LocalDate.of(2026, 12, 1).toEpochDay() * Payable.MILLIS_PER_DAY,
                amount = "20.00",
                currency = "USD",
            ),
        )
        val entity = Payable.create(
            id = "perp-1",
            title = "Perplexity & Co <Pro>",
            amount = "20.00",
            description = "Pro Plan",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 10, 1),
            endDate = LocalDate.of(2027, 1, 1),
            billingCycle = "Monthly",
            currency = "USD",
            category = "AI & Tools",
            website = "perplexity.ai",
            notes = "Annual research & assistant",
            priceHistory = history,
        ).toEnrichedPayableItemData(mainCurrency = "EUR", ratesByCode = rates, today = today)

        val data = SinglePayableExportGenerator.prepareSinglePayableExportData(
            payable = entity,
            mainCurrencyOverride = "EUR",
            today = today,
            zoneId = ZoneOffset.UTC,
            locale = Locale.US,
        )

        // JSON verification
        val jsonText = SinglePayableExportGenerator.buildSinglePayableJson(data)
        val parsed = jsonCodec.decodeFromString(SinglePayableExportPayload.serializer(), jsonText)
        assertEquals("Perplexity & Co <Pro>", parsed.payable.title)
        assertEquals(4, parsed.paymentList.size)
        assertEquals(3, parsed.summary.paidCount)
        assertEquals(1, parsed.summary.scheduledCount)
        assertEquals(2, parsed.priceHistory.size)

        // Excel (.xlsx) ZIP archive & sheet XML verification
        val baos = ByteArrayOutputStream()
        SinglePayableExportGenerator.writeSinglePayableExcel(data, baos)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet3.xml"))
        assertTrue(entries.getValue("xl/workbook.xml").contains("Overview"))
        assertTrue(entries.getValue("xl/workbook.xml").contains("Payment List"))
        assertTrue(entries.getValue("xl/workbook.xml").contains("Price History"))
        assertTrue(entries.getValue("xl/worksheets/sheet1.xml").contains("Perplexity &amp; Co &lt;Pro&gt;"))
        assertTrue(entries.getValue("xl/worksheets/sheet2.xml").contains("Scheduled"))
        assertTrue(entries.getValue("xl/worksheets/sheet2.xml").contains("Paid"))
    }

    @Test
    fun buildSafeExportFilename_sanitizesTitle() {
        val filename = PayableFileExporter.buildSafeExportFilename(
            baseName = "Discord Nitro / Pro!",
            extension = "pdf",
            date = Date(0L),
        )
        assertTrue(filename.startsWith("discord_nitro_pro_"))
        assertTrue(filename.endsWith(".pdf"))
    }
}
