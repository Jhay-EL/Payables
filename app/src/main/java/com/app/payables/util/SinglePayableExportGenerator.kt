package com.app.payables.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.SinglePayableDetailsExport
import com.app.payables.data.SinglePayableExportData
import com.app.payables.data.SinglePayableExportPayload
import com.app.payables.data.SinglePayableExportSummary
import com.app.payables.data.SinglePayablePaymentExportItem
import com.app.payables.data.SinglePayablePaymentMethodExport
import com.app.payables.data.SinglePayablePriceHistoryExportItem
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import com.app.payables.ui.PayableItemData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Generates complete, single-payable exports (styled A4 PDF statement with icon, details, and
 * paginated payment schedule; multi-sheet .xlsx workbook; and complete JSON payload) for
 * [com.app.payables.ui.ViewPayableScreen].
 */
object SinglePayableExportGenerator {

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private const val DISPLAY_DATE_FORMATTER_PATTERN = "MMMM dd, yyyy"

    /**
     * Resolves all metadata, currency conversions, price history, payment list entries,
     * and summary totals for a single payable as of [today].
     */
    fun prepareSinglePayableExportData(
        payable: PayableItemData,
        paymentMethodDetails: CustomPaymentMethod? = null,
        mainCurrencyOverride: String? = null,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        nowMillis: Long = System.currentTimeMillis(),
    ): SinglePayableExportData {
        val displayFormatter = DateTimeFormatter.ofPattern(DISPLAY_DATE_FORMATTER_PATTERN, locale)
        val fallbackUsFormatter = DateTimeFormatter.ofPattern(DISPLAY_DATE_FORMATTER_PATTERN, Locale.US)

        fun parseDisplayDateSafe(text: String?): LocalDate? {
            if (text.isNullOrBlank()) return null
            return try {
                LocalDate.parse(text, displayFormatter)
            } catch (_: Exception) {
                try {
                    LocalDate.parse(text, fallbackUsFormatter)
                } catch (_: Exception) {
                    null
                }
            }
        }

        val resolvedMainCurrency = mainCurrencyOverride?.takeIf { it.isNotBlank() }
            ?: payable.mainCurrency?.takeIf { it.isNotBlank() }
            ?: payable.currency

        val subscriptionStart = if (payable.billingDateMillis > 0L) {
            LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        } else {
            parseDisplayDateSafe(payable.billingStartDate) ?: today
        }

        val plannedEndDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            ?: parseDisplayDateSafe(payable.endDate)

        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val pausedOnDate = payable.pausedAtMillis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
        val finishedOnDate = payable.finishedAtMillis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }

        val status = when {
            payable.isFinished -> "Finished"
            payable.isPaused -> "Paused"
            else -> "Active"
        }

        val nextBillingDate = Payable.resolveDisplayDueDate(
            billingDate = subscriptionStart,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            endDate = plannedEndDate,
            today = today,
            paidThroughDate = paidThroughDate,
        )

        val (scheduleLabel, scheduleValue) = when {
            payable.isFinished -> {
                if (finishedOnDate != null) {
                    "Finished on" to finishedOnDate.format(displayFormatter)
                } else {
                    "Status" to "Finished"
                }
            }
            payable.isPaused -> {
                if (pausedOnDate != null) {
                    "Paused on" to pausedOnDate.format(displayFormatter)
                } else {
                    "Status" to "Paused"
                }
            }
            else -> "Next billing date" to nextBillingDate.format(displayFormatter)
        }

        val activeAmountValue = SpendingInsightsCalculator.parseAmount(payable.price)
        val configuredAmountValue = SpendingInsightsCalculator.parseAmount(payable.configuredPrice)
        val activeFormattedAmount = CurrencyFormatter.formatCurrency(activeAmountValue, payable.currency, locale)
        val configuredFormattedAmount = CurrencyFormatter.formatCurrency(configuredAmountValue, payable.configuredCurrency, locale)

        val hasForeignConversion = (payable.convertedPrice != null) &&
            (payable.mainCurrency != null) &&
            (payable.currency != payable.mainCurrency)

        val convertedFormattedAmount = if (hasForeignConversion) {
            CurrencyFormatter.formatCurrency(payable.convertedPrice, payable.mainCurrency, locale)
        } else {
            null
        }

        val exchangeRateDisplay = if (hasForeignConversion && (payable.exchangeRate != null) && (payable.exchangeRate > 0.0)) {
            val invertedRate = 1.0 / payable.exchangeRate
            "1 ${payable.mainCurrency} = ${CurrencyFormatter.formatNumber(invertedRate, locale = locale)} ${payable.currency}"
        } else {
            null
        }

        fun resolveConvertedAmountForEntry(entry: PriceHistoryEntry, targetCurrency: String): Double? {
            val raw = SpendingInsightsCalculator.parseAmount(entry.amount)
            if (entry.currency == targetCurrency) return raw
            if ((entry.savedMainCurrency == targetCurrency) && (entry.savedConvertedPrice != null)) {
                return entry.savedConvertedPrice
            }
            if ((entry.currency == payable.currency) && (payable.mainCurrency == targetCurrency) && (payable.exchangeRate != null)) {
                return raw * payable.exchangeRate
            }
            return null
        }

        // Build chronological payment schedule matching ViewPayableScreen.calculatePaymentDates rules
        val isInactive = payable.isPaused || payable.isFinished
        val eventCutoff = when {
            payable.isFinished -> finishedOnDate ?: today
            payable.isPaused -> pausedOnDate ?: today
            else -> null
        }

        val chronologicalEntries = mutableListOf<Pair<LocalDate, PriceHistoryEntry>>()
        if (!payable.isRecurring) {
            val isPaidOneTime = (paidThroughDate != null) && !subscriptionStart.isAfter(paidThroughDate)
            if ((eventCutoff == null) || !subscriptionStart.isAfter(eventCutoff) || isPaidOneTime) {
                val entry = Payable.resolvePriceEntryForDate(
                    date = subscriptionStart,
                    fallbackAmount = payable.price,
                    fallbackCurrency = payable.currency,
                    fallbackMainCurrency = payable.mainCurrency,
                    fallbackExchangeRate = payable.exchangeRate,
                    fallbackConvertedPrice = payable.convertedPrice,
                    priceHistory = payable.priceHistory,
                )
                chronologicalEntries.add(subscriptionStart to entry)
            }
        } else {
            val baseEndDate = when {
                eventCutoff != null ->
                    if ((plannedEndDate != null) && plannedEndDate.isBefore(eventCutoff)) plannedEndDate else eventCutoff
                plannedEndDate != null -> plannedEndDate
                else -> today
            }
            val endDate = if (!payable.isPaused && (paidThroughDate != null) && paidThroughDate.isAfter(baseEndDate)) {
                if ((plannedEndDate != null) && paidThroughDate.isAfter(plannedEndDate)) plannedEndDate else paidThroughDate
            } else {
                baseEndDate
            }

            var currentDate = subscriptionStart
            while (!currentDate.isAfter(endDate)) {
                val entry = Payable.resolvePriceEntryForDate(
                    date = currentDate,
                    fallbackAmount = payable.price,
                    fallbackCurrency = payable.currency,
                    fallbackMainCurrency = payable.mainCurrency,
                    fallbackExchangeRate = payable.exchangeRate,
                    fallbackConvertedPrice = payable.convertedPrice,
                    priceHistory = payable.priceHistory,
                )
                chronologicalEntries.add(currentDate to entry)
                currentDate = Payable.advanceDueDateByCycle(currentDate, payable.billingCycle)
            }
        }

        val rawPaymentItems = chronologicalEntries.mapIndexed { idx, (date, entry) ->
            val isPaidExplicit = (paidThroughDate != null) && !date.isAfter(paidThroughDate)
            val isUpcoming = !isInactive && !isPaidExplicit && date.isAfter(today)
            val numeric = SpendingInsightsCalculator.parseAmount(entry.amount)
            val converted = if (entry.currency != resolvedMainCurrency) {
                resolveConvertedAmountForEntry(entry, resolvedMainCurrency)
            } else {
                null
            }
            val formattedConv = converted?.let { CurrencyFormatter.formatCurrency(it, resolvedMainCurrency, locale) }

            SinglePayablePaymentExportItem(
                installmentNumber = idx + 1,
                dateIso = date.format(isoDateFormatter),
                displayDate = date.format(displayFormatter),
                status = if (isUpcoming) "Scheduled" else "Paid",
                isUpcoming = isUpcoming,
                amount = numeric,
                currency = entry.currency,
                formattedAmount = CurrencyFormatter.formatCurrency(numeric, entry.currency, locale),
                convertedAmount = converted,
                formattedConvertedAmount = formattedConv,
                mainCurrency = if (converted != null) resolvedMainCurrency else null,
            )
        }

        // Order: Paid payments first (most recent first), followed by Scheduled dates chronologically
        val paidItems = rawPaymentItems.filterNot(SinglePayablePaymentExportItem::isUpcoming)
        val upcomingItems = rawPaymentItems.filter(SinglePayablePaymentExportItem::isUpcoming)
        val orderedPaymentItems = paidItems.reversed() + upcomingItems

        // Compute total paid matching ViewPayableScreen.calculateTotalPaid multi-currency rules
        val hasForeignPaidEntry = paidItems.any { (_, _, _, _, _, _, currency) -> currency != resolvedMainCurrency } ||
            (payable.currency != resolvedMainCurrency)
        val canSumPaidInMain = hasForeignPaidEntry &&
            paidItems.all { (_, _, _, _, _, _, currency, _, convertedAmount) ->
                (currency == resolvedMainCurrency) || (convertedAmount != null)
            }

        val (totalPaidCurrency, totalPaidNumeric) = when {
            paidItems.isEmpty() -> {
                val fallbackCurrency = if (hasForeignConversion) {
                    payable.mainCurrency
                } else {
                    payable.currency
                }
                fallbackCurrency to 0.0
            }
            canSumPaidInMain -> {
                val sum = paidItems.sumOf { (_, _, _, _, _, amount, currency, _, convertedAmount) ->
                    if (currency == resolvedMainCurrency) amount else (convertedAmount ?: 0.0)
                }
                resolvedMainCurrency to sum
            }
            else -> {
                val targetCurr = payable.currency
                val sum = paidItems.sumOf { (_, _, _, _, _, amount, currency, _, convertedAmount) ->
                    if (currency == targetCurr) amount else (convertedAmount ?: amount)
                }
                targetCurr to sum
            }
        }

        val canSumScheduledInMain = upcomingItems.isNotEmpty() &&
            upcomingItems.all { (_, _, _, _, _, _, currency, _, convertedAmount) ->
                (currency == resolvedMainCurrency) || (convertedAmount != null)
            }
        val (scheduledTotalCurrency, scheduledTotalNumeric) = when {
            upcomingItems.isEmpty() -> totalPaidCurrency to 0.0
            canSumScheduledInMain -> resolvedMainCurrency to upcomingItems.sumOf { (_, _, _, _, _, amount, currency, _, convertedAmount) ->
                if (currency == resolvedMainCurrency) amount else (convertedAmount ?: amount)
            }
            else -> payable.currency to upcomingItems.sumOf(SinglePayablePaymentExportItem::amount)
        }

        val activeMainEquiv = when {
            payable.currency.equals(resolvedMainCurrency, ignoreCase = true) -> activeAmountValue
            (payable.mainCurrency.equals(resolvedMainCurrency, ignoreCase = true)) && (payable.convertedPrice != null) ->
                payable.convertedPrice
            else -> 0.0
        }
        val estimatedMonthlySpend = if (!isInactive && (activeMainEquiv > 0.0)) {
            SpendingInsightsCalculator.scaleAmountForTimeframe(
                amountValue = activeMainEquiv,
                billingCycle = payable.billingCycle,
                timeframe = SpendingTimeframe.Monthly,
                isRecurring = payable.isRecurring,
            )
        } else {
            0.0
        }
        val estimatedYearlySpend = estimatedMonthlySpend * 12.0

        val normalizedPriceHistory = if (payable.priceHistory.isNotEmpty()) {
            Payable.normalizePriceHistory(payable.priceHistory)
        } else {
            listOf(
                PriceHistoryEntry(
                    effectiveDateMillis = subscriptionStart.toEpochDay() * Payable.MILLIS_PER_DAY,
                    amount = payable.configuredPrice,
                    currency = payable.configuredCurrency,
                    savedMainCurrency = payable.configuredMainCurrency,
                    savedExchangeRate = payable.configuredExchangeRate,
                    savedConvertedPrice = payable.configuredConvertedPrice,
                ),
            )
        }

        val priceHistoryExport = normalizedPriceHistory.map { entry ->
            val effectiveLocal = LocalDate.ofEpochDay(entry.effectiveDateMillis / Payable.MILLIS_PER_DAY)
            val amt = SpendingInsightsCalculator.parseAmount(entry.amount)
            val conv = if (entry.currency != resolvedMainCurrency) {
                resolveConvertedAmountForEntry(entry, resolvedMainCurrency)
            } else {
                null
            }
            SinglePayablePriceHistoryExportItem(
                effectiveDateIso = effectiveLocal.format(isoDateFormatter),
                displayDate = effectiveLocal.format(displayFormatter),
                amount = amt,
                currency = entry.currency,
                formattedAmount = CurrencyFormatter.formatCurrency(amt, entry.currency, locale),
                convertedAmount = conv,
                formattedConvertedAmount = conv?.let { CurrencyFormatter.formatCurrency(it, resolvedMainCurrency, locale) },
                mainCurrency = if (conv != null) resolvedMainCurrency else null,
                exchangeRate = entry.savedExchangeRate,
            )
        }

        // Next scheduled price change if active & future change exists before endDate
        val todayMillis = today.toEpochDay() * Payable.MILLIS_PER_DAY
        val endMillis = plannedEndDate?.let { it.toEpochDay() * Payable.MILLIS_PER_DAY }
        val nextScheduledPriceEntry = if (!isInactive) {
            normalizedPriceHistory.firstOrNull { (effectiveMillis) ->
                (effectiveMillis > todayMillis) && ((endMillis == null) || (effectiveMillis <= endMillis))
            }?.takeIf { (_, amount, currency) -> (amount != payable.price) || (currency != payable.currency) }
        } else {
            null
        }
        val nextScheduledPriceLabel = nextScheduledPriceEntry?.let { (effectiveDateMillis) ->
            val effDate = LocalDate.ofEpochDay(effectiveDateMillis / Payable.MILLIS_PER_DAY)
            "From ${effDate.format(displayFormatter)}"
        }
        val nextScheduledPriceValue = nextScheduledPriceEntry?.let { (_, amount, currency) ->
            CurrencyFormatter.formatCurrency(SpendingInsightsCalculator.parseAmount(amount), currency, locale)
        }

        val paymentMethodDisplay = paymentMethodDetails?.let { (_, name, lastFour) ->
            "$name •••• $lastFour"
        } ?: payable.paymentMethod.ifBlank { "Not set" }

        val paymentMethodExport = SinglePayablePaymentMethodExport(
            name = payable.paymentMethod.ifBlank { "Not set" },
            lastFourDigits = paymentMethodDetails?.lastFourDigits,
            displayLabel = paymentMethodDisplay,
            isCustomMethod = paymentMethodDetails != null,
        )

        val bgArgb = payable.backgroundColor.toArgb()
        val bgHex = "#%02X%02X%02X".format(
            Locale.US,
            (payable.backgroundColor.red * 255f).roundToInt().coerceIn(0, 255),
            (payable.backgroundColor.green * 255f).roundToInt().coerceIn(0, 255),
            (payable.backgroundColor.blue * 255f).roundToInt().coerceIn(0, 255),
        )

        val createdLocal = if (payable.createdAt > 0L) {
            Instant.ofEpochMilli(payable.createdAt).atZone(zoneId).toLocalDate()
        } else {
            subscriptionStart
        }

        val exportedInstant = Instant.ofEpochMilli(nowMillis)
        val exportedDateDisplay = SimpleDateFormat(DISPLAY_DATE_FORMATTER_PATTERN, locale).format(Date(nowMillis))

        val detailsExport = SinglePayableDetailsExport(
            id = payable.id,
            title = payable.name,
            description = payable.rawDescription.orEmpty(),
            planType = payable.planType,
            status = status,
            isRecurring = payable.isRecurring,
            billingCycle = if (payable.isRecurring) payable.billingCycle else "One-time",
            activeAmount = activeAmountValue,
            activeAmountFormatted = activeFormattedAmount,
            activeCurrency = payable.currency,
            configuredAmount = configuredAmountValue,
            configuredAmountFormatted = configuredFormattedAmount,
            configuredCurrency = payable.configuredCurrency,
            convertedAmount = payable.convertedPrice,
            convertedAmountFormatted = convertedFormattedAmount,
            mainCurrency = payable.mainCurrency,
            exchangeRate = payable.exchangeRate,
            exchangeRateDisplay = exchangeRateDisplay,
            subscribedSinceIso = subscriptionStart.format(isoDateFormatter),
            subscribedSinceDisplay = subscriptionStart.format(displayFormatter),
            billingScheduleLabel = scheduleLabel,
            billingScheduleValue = scheduleValue,
            nextBillingDateIso = if (!isInactive) nextBillingDate.format(isoDateFormatter) else null,
            nextBillingDateDisplay = if (!isInactive) nextBillingDate.format(displayFormatter) else null,
            endDateIso = plannedEndDate?.format(isoDateFormatter),
            endDateDisplay = plannedEndDate?.format(displayFormatter) ?: "N/A",
            paidThroughDateIso = paidThroughDate?.format(isoDateFormatter),
            paidThroughDateDisplay = paidThroughDate?.format(displayFormatter),
            pausedOnIso = pausedOnDate?.format(isoDateFormatter),
            pausedOnDisplay = pausedOnDate?.format(displayFormatter),
            finishedOnIso = finishedOnDate?.format(isoDateFormatter),
            finishedOnDisplay = finishedOnDate?.format(displayFormatter),
            createdAtIso = createdLocal.format(isoDateFormatter),
            createdAtDisplay = createdLocal.format(displayFormatter),
            category = payable.category.ifBlank { "Not set" },
            paymentMethod = paymentMethodExport,
            website = payable.website.trim(),
            notes = payable.notes.trim(),
            iconName = payable.iconName,
            customIconUri = payable.customIconUri,
            backgroundColorHex = bgHex,
            brandColors = payable.brandColors
                ?.split(",")
                ?.asSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toList()
                ?: emptyList(),
            isDuplicate = payable.isDuplicate,
        )

        val summaryExport = SinglePayableExportSummary(
            totalPaid = totalPaidNumeric,
            totalPaidCurrency = totalPaidCurrency,
            totalPaidFormatted = CurrencyFormatter.formatCurrency(totalPaidNumeric, totalPaidCurrency, locale),
            paidCount = paidItems.size,
            scheduledCount = upcomingItems.size,
            totalPaymentCount = orderedPaymentItems.size,
            remainingScheduledTotal = scheduledTotalNumeric,
            remainingScheduledCurrency = scheduledTotalCurrency,
            remainingScheduledFormatted = CurrencyFormatter.formatCurrency(scheduledTotalNumeric, scheduledTotalCurrency, locale),
            estimatedMonthlySpend = estimatedMonthlySpend,
            estimatedMonthlySpendFormatted = CurrencyFormatter.formatCurrency(estimatedMonthlySpend, resolvedMainCurrency, locale),
            estimatedYearlySpend = estimatedYearlySpend,
            estimatedYearlySpendFormatted = CurrencyFormatter.formatCurrency(estimatedYearlySpend, resolvedMainCurrency, locale),
        )

        val payload = SinglePayableExportPayload(
            schemaVersion = 1,
            exportedAtIso = exportedInstant.toString(),
            exportedAtMillis = nowMillis,
            mainCurrency = resolvedMainCurrency,
            payable = detailsExport,
            summary = summaryExport,
            priceHistory = priceHistoryExport,
            paymentList = orderedPaymentItems,
        )

        val initials = payable.name
            .trim()
            .firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()
            ?.toString()
            ?: "P"

        return SinglePayableExportData(
            payload = payload,
            exportDateDisplay = exportedDateDisplay,
            accentColorArgb = bgArgb,
            iconInitials = initials,
            hasForeignConversion = hasForeignConversion ||
                orderedPaymentItems.any { (_, _, _, _, _, _, _, _, convertedAmount) -> convertedAmount != null },
            nextScheduledPriceLabel = nextScheduledPriceLabel,
            nextScheduledPriceValue = nextScheduledPriceValue,
        )
    }

    /**
     * Loads the payable's custom icon (PNG, JPG, WebP, or SVG) into a software ARGB_8888 [Bitmap]
     * using Coil's registered decoders so it can be drawn cleanly into the PDF header.
     */
    suspend fun loadCustomIconBitmap(
        context: Context,
        customIconUri: String?,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (customIconUri.isNullOrBlank()) return@withContext null
        suspend fun fetchUri(uriText: String): Bitmap? = try {
            val request = ImageRequest.Builder(context)
                .data(uriText.toUri())
                .size(160)
                .allowHardware(enable = false)
                .build()
            val result = context.imageLoader.execute(request)
            if (result is SuccessResult) {
                val drawable = result.drawable
                val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 160
                val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 160
                val scale = minOf(160f / w, 160f / h, 1f)
                drawable.toBitmap(
                    width = (w * scale).roundToInt().coerceAtLeast(1),
                    height = (h * scale).roundToInt().coerceAtLeast(1),
                    config = Bitmap.Config.ARGB_8888,
                )
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }

        fetchUri(customIconUri)
            ?: customIconUri.takeIf { it.contains("/symbol") }?.let { fetchUri(it.replace("/symbol", "/icon")) }
            ?: customIconUri.takeIf { it.contains("/icon") }?.let { fetchUri(it.replace("/icon", "/logo")) }
    }

    // =========================================================================
    // SINGLE-PAYABLE PDF STATEMENT GENERATOR (A4, multi-page paginated)
    // =========================================================================

    fun writeSinglePayablePdf(
        data: SinglePayableExportData,
        iconBitmap: Bitmap?,
        outputStream: OutputStream,
    ) {
        val (payload) = data
        val (_, _, _, _, p, summary) = payload

        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - (margin * 2f) // 523f
        val footerTopY = pageHeight - 38f
        val contentBottomLimit = footerTopY - 14f

        // Palette
        val colorPrimary = "#1E3A8A".toColorInt()
        val colorTextPrimary = "#0F172A".toColorInt()
        val colorTextSecondary = "#334155".toColorInt()
        val colorTextMuted = "#64748B".toColorInt()
        val colorCardBg = "#F8FAFC".toColorInt()
        val colorZebra = "#F8FAFC".toColorInt()
        val colorBorder = "#E2E8F0".toColorInt()
        val colorTableHeaderBg = "#1E3A8A".toColorInt()

        val (statusBg, statusFg) = when (p.status) {
            "Active" -> "#DCFCE7".toColorInt() to "#15803D".toColorInt()
            "Paused" -> "#FEF3C7".toColorInt() to "#B45309".toColorInt()
            else -> "#E2E8F0".toColorInt() to "#475569".toColorInt()
        }
        val colorScheduledBg = "#F1F5F9".toColorInt()
        val colorScheduledFg = "#475569".toColorInt()
        val colorPaidBg = "#DBEAFE".toColorInt()
        val colorPaidFg = "#1D4ED8".toColorInt()

        // Paints
        val heroTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18.5f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val heroSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f
            color = colorTextSecondary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val metaRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
            textAlign = Paint.Align.RIGHT
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7.8f
            color = colorTextMuted
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.5f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val kpiSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val fieldLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val fieldValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.2f
            color = colorTextSecondary
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.5f
            color = Color.WHITE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tableHeaderRightPaint = Paint(tableHeaderPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cellBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellRegularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f
            color = colorTextSecondary
        }
        val cellAmountRightPaint = Paint(cellBoldPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cellSubRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.6f
            color = colorTextMuted
            textAlign = Paint.Align.RIGHT
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = colorBorder
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
        }
        val footerRightPaint = Paint(footerPaint).apply {
            textAlign = Paint.Align.RIGHT
        }

        val showConvertedCol = data.hasForeignConversion

        // Payment table column geometry (sum = 523f)
        val colNumW = 34f
        val colDateW = if (showConvertedCol) 185f else 255f
        val colAmountW = 104f
        val colConvertedW = if (showConvertedCol) 104f else 0f
        val colStatusW = contentWidth - colNumW - colDateW - colAmountW - colConvertedW // 96f or 130f

        val colDateX = margin + colNumW
        val colAmountRightX = (colDateX + colDateW + colAmountW) - 8f
        val colConvertedRightX = (colDateX + colDateW + colAmountW + colConvertedW) - 8f
        val colStatusX = ((margin + contentWidth) - colStatusW) + 10f

        val pdfDocument = PdfDocument()
        try {
            var pageNumber = 1
            var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = margin

            fun drawFooter(c: Canvas, pageNum: Int) {
                c.drawLine(margin, footerTopY, pageWidth - margin, footerTopY, strokePaint)
                val footerTitle = PayablesExportGenerator.ellipsize(
                    "Payables · ${p.title} Statement",
                    footerPaint,
                    contentWidth - 70f,
                )
                c.drawText(footerTitle, margin, footerTopY + 14f, footerPaint)
                c.drawText("Page $pageNum", pageWidth - margin, footerTopY + 14f, footerRightPaint)
            }

            fun drawPaymentTableHeader() {
                fillPaint.color = colorTableHeaderBg
                canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + 23f), 5f, 5f, fillPaint)
                val textY = y + 15f
                canvas.drawText("#", margin + 8f, textY, tableHeaderPaint)
                canvas.drawText("Payment Date", colDateX, textY, tableHeaderPaint)
                canvas.drawText("Amount", colAmountRightX, textY, tableHeaderRightPaint)
                if (showConvertedCol) {
                    canvas.drawText("In ${payload.mainCurrency}", colConvertedRightX, textY, tableHeaderRightPaint)
                }
                canvas.drawText("Status", colStatusX, textY, tableHeaderPaint)
                y += 25f
            }

            fun startNewPage(repeatPaymentHeader: Boolean = false) {
                drawFooter(canvas, pageNumber)
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = margin
                if (repeatPaymentHeader) {
                    drawPaymentTableHeader()
                }
            }

            fun ensureSpace(needed: Float, repeatPaymentHeader: Boolean = false) {
                if ((y + needed) > contentBottomLimit) {
                    startNewPage(repeatPaymentHeader = repeatPaymentHeader)
                }
            }

            fun drawStatusPill(label: String, xRight: Float, centerY: Float, bg: Int, fg: Int): Float {
                pillTextPaint.color = fg
                val textW = pillTextPaint.measureText(label)
                val pillW = textW + 16f
                val pillH = 16f
                val left = xRight - pillW
                val top = centerY - (pillH / 2f)
                fillPaint.color = bg
                canvas.drawRoundRect(RectF(left, top, xRight, top + pillH), 8f, 8f, fillPaint)
                canvas.drawText(label, left + 8f, top + 11f, pillTextPaint)
                return left
            }

            // =================================================================
            // 1. HERO HEADER CARD (Brand accent + icon/monogram + title + status)
            // =================================================================
            val heroHeight = 76f
            val heroRect = RectF(margin, y, margin + contentWidth, y + heroHeight)
            fillPaint.color = colorCardBg
            canvas.drawRoundRect(heroRect, 10f, 10f, fillPaint)
            canvas.drawRoundRect(heroRect, 10f, 10f, strokePaint)

            // Left accent bar using payable's theme color (or primary if pure white/too bright)
            val accentBarColor = if (ColorUtils.calculateLuminance(data.accentColorArgb) > 0.90) {
                colorPrimary
            } else {
                data.accentColorArgb
            }
            fillPaint.color = accentBarColor
            canvas.drawRoundRect(RectF(margin, y, margin + 6f, y + heroHeight), 4f, 4f, fillPaint)

            // Icon container (46x46)
            val badgeSize = 46f
            val badgeLeft = margin + 16f
            val badgeTop = y + ((heroHeight - badgeSize) / 2f)
            val badgeRect = RectF(badgeLeft, badgeTop, badgeLeft + badgeSize, badgeTop + badgeSize)
            fillPaint.color = data.accentColorArgb
            canvas.drawRoundRect(badgeRect, 10f, 10f, fillPaint)
            if (ColorUtils.calculateLuminance(data.accentColorArgb) > 0.85) {
                canvas.drawRoundRect(badgeRect, 10f, 10f, strokePaint)
            }

            if (iconBitmap != null) {
                val pad = 5f
                val avail = badgeSize - (pad * 2f)
                val bw = iconBitmap.width.toFloat().coerceAtLeast(1f)
                val bh = iconBitmap.height.toFloat().coerceAtLeast(1f)
                val scale = minOf(avail / bw, avail / bh)
                val drawW = bw * scale
                val drawH = bh * scale
                val left = badgeLeft + ((badgeSize - drawW) / 2f)
                val top = badgeTop + ((badgeSize - drawH) / 2f)
                canvas.drawBitmap(
                    iconBitmap,
                    null,
                    RectF(left, top, left + drawW, top + drawH),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
            } else {
                val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 20f
                    color = if (ColorUtils.calculateLuminance(data.accentColorArgb) > 0.55) {
                        colorTextPrimary
                    } else {
                        Color.WHITE
                    }
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val textY = badgeRect.centerY() - ((monoPaint.descent() + monoPaint.ascent()) / 2f)
                canvas.drawText(data.iconInitials, badgeRect.centerX(), textY, monoPaint)
            }

            // Status pill & export timestamp on top right of hero card
            var pillCursorX = (margin + contentWidth) - 14f
            pillCursorX = drawStatusPill(p.status, pillCursorX, y + 23f, statusBg, statusFg)
            if (p.isDuplicate) {
                drawStatusPill("Duplicate", pillCursorX - 6f, y + 23f, "#EDE9FE".toColorInt(), "#5B21B6".toColorInt())
            }
            canvas.drawText("Payables Statement", (margin + contentWidth) - 14f, y + 48f, metaRightPaint)
            canvas.drawText("Exported ${data.exportDateDisplay}", (margin + contentWidth) - 14f, y + 60f, metaRightPaint)

            // Title & plan type on left
            val textStartX = badgeLeft + badgeSize + 14f
            val titleMaxW = ((margin + contentWidth) - 145f) - textStartX
            canvas.drawText(
                PayablesExportGenerator.ellipsize(p.title, heroTitlePaint, titleMaxW),
                textStartX,
                y + 33f,
                heroTitlePaint,
            )
            val subtitleText = buildString {
                append(p.planType)
                if (p.category != "Not set") {
                    append("  ·  ")
                    append(p.category)
                }
            }
            canvas.drawText(
                PayablesExportGenerator.ellipsize(subtitleText, heroSubPaint, titleMaxW),
                textStartX,
                y + 52f,
                heroSubPaint,
            )
            y += heroHeight + 14f

            // =================================================================
            // 2. KPI SUMMARY STRIP (3 Cards)
            // =================================================================
            val kpiGap = 8f
            val kpiW = (contentWidth - (kpiGap * 2f)) / 3f
            val kpiH = 56f

            val amountSub = p.convertedAmountFormatted?.let { "≈ $it ${p.mainCurrency}" } ?: p.billingCycle
            val paidSub = if (summary.scheduledCount > 0) {
                "${summary.paidCount} paid · ${summary.scheduledCount} scheduled"
            } else {
                "${summary.paidCount} ${if (summary.paidCount == 1) "payment" else "payments"} recorded"
            }
            val scheduleKpiLabel = p.billingScheduleLabel.uppercase(Locale.US)
            val scheduleKpiSub = if (p.isRecurring) "Cycle: ${p.billingCycle}" else "One-time payment"

            val kpis = listOf(
                Triple("AMOUNT", p.activeAmountFormatted, amountSub),
                Triple("TOTAL PAID", summary.totalPaidFormatted, paidSub),
                Triple(scheduleKpiLabel, p.billingScheduleValue, scheduleKpiSub),
            )
            kpis.forEachIndexed { idx, (label, value, sub) ->
                val left = margin + (idx * (kpiW + kpiGap))
                val rect = RectF(left, y, left + kpiW, y + kpiH)
                fillPaint.color = Color.WHITE
                canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                canvas.drawRoundRect(rect, 8f, 8f, strokePaint)
                canvas.drawText(label, left + 10f, y + 16f, kpiLabelPaint)
                canvas.drawText(
                    PayablesExportGenerator.ellipsize(value, kpiValuePaint, kpiW - 20f),
                    left + 10f,
                    y + 34f,
                    kpiValuePaint,
                )
                canvas.drawText(
                    PayablesExportGenerator.ellipsize(sub, kpiSubPaint, kpiW - 20f),
                    left + 10f,
                    y + 47f,
                    kpiSubPaint,
                )
            }
            y += kpiH + 18f

            // =================================================================
            // 3. PAYABLE DETAILS SECTION (2-column grid card)
            // =================================================================
            val detailPairs = mutableListOf(
                "Billing Type" to if (p.isRecurring) "Recurring" else "One-time",
                "Billing Cycle" to p.billingCycle,
                "Subscribed Since" to p.subscribedSinceDisplay,
                "End Date" to p.endDateDisplay,
                "Payment Method" to p.paymentMethod.displayLabel,
                "Category" to p.category,
                "Website" to p.website.ifBlank { "Not provided" },
                "Created On" to p.createdAtDisplay,
            )
            p.exchangeRateDisplay?.let { rate ->
                detailPairs.add("Exchange Rate" to rate)
            }
            p.paidThroughDateDisplay?.let { paidThrough ->
                detailPairs.add("Paid Through" to paidThrough)
            }
            if ((data.nextScheduledPriceLabel != null) && (data.nextScheduledPriceValue != null)) {
                detailPairs.add(data.nextScheduledPriceLabel to data.nextScheduledPriceValue)
            }

            val rowCount = (detailPairs.size + 1) / 2
            val detailsHeaderH = 26f
            val detailRowH = 28f
            val detailsCardH = detailsHeaderH + (rowCount * detailRowH) + 8f

            ensureSpace(detailsCardH + 14f)
            canvas.drawText("Payable Details", margin, y + 11f, sectionTitlePaint)
            y += 18f

            val detailsRect = RectF(margin, y, margin + contentWidth, (y + detailsCardH) - 8f)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(detailsRect, 8f, 8f, fillPaint)
            canvas.drawRoundRect(detailsRect, 8f, 8f, strokePaint)

            val colHalfW = (contentWidth - 28f) / 2f
            val leftColX = margin + 12f
            val rightColX = margin + 12f + colHalfW + 8f

            var rowY = y + 18f
            for (r in 0 until rowCount) {
                val (leftLabel, leftValue) = detailPairs[r * 2]

                canvas.drawText(leftLabel.uppercase(Locale.US), leftColX, rowY, fieldLabelPaint)
                canvas.drawText(
                    PayablesExportGenerator.ellipsize(leftValue, fieldValuePaint, colHalfW - 6f),
                    leftColX,
                    rowY + 12f,
                    fieldValuePaint,
                )

                detailPairs.getOrNull((r * 2) + 1)?.let { (rightLabel, rightValue) ->
                    canvas.drawText(rightLabel.uppercase(Locale.US), rightColX, rowY, fieldLabelPaint)
                    canvas.drawText(
                        PayablesExportGenerator.ellipsize(rightValue, fieldValuePaint, colHalfW - 6f),
                        rightColX,
                        rowY + 12f,
                        fieldValuePaint,
                    )
                }

                if (r < (rowCount - 1)) {
                    val ruleY = rowY + 19f
                    canvas.drawLine(margin + 10f, ruleY, (margin + contentWidth) - 10f, ruleY, strokePaint)
                }
                rowY += detailRowH
            }
            y += detailsCardH + 10f

            // =================================================================
            // 4. NOTES SECTION (Word-wrapped with page-break support)
            // =================================================================
            val notesText = p.notes.ifBlank { "No notes available." }
            val wrappedNoteLines = wrapTextLines(notesText, bodyPaint, contentWidth - 24f)
            val noteLineH = 13.5f
            val minNotesBoxH = 38f
            val notesBoxH = maxOf(minNotesBoxH, (wrappedNoteLines.size * noteLineH) + 18f)

            ensureSpace(minOf(notesBoxH, 90f) + 28f)
            canvas.drawText("Notes", margin, y + 11f, sectionTitlePaint)
            y += 18f

            if ((y + notesBoxH) <= contentBottomLimit) {
                val notesRect = RectF(margin, y, margin + contentWidth, y + notesBoxH)
                fillPaint.color = colorCardBg
                canvas.drawRoundRect(notesRect, 8f, 8f, fillPaint)
                canvas.drawRoundRect(notesRect, 8f, 8f, strokePaint)
                var textY = y + 16f
                val notePaintToUse = if (p.notes.isBlank()) kpiSubPaint else bodyPaint
                for (line in wrappedNoteLines) {
                    canvas.drawText(line, margin + 12f, textY, notePaintToUse)
                    textY += noteLineH
                }
                y += notesBoxH + 16f
            } else {
                // Paginate very long notes cleanly
                var lineY = y + 12f
                for (line in wrappedNoteLines) {
                    if ((lineY + noteLineH) > contentBottomLimit) {
                        startNewPage(repeatPaymentHeader = false)
                        lineY = y + 12f
                    }
                    canvas.drawText(line, margin + 4f, lineY, bodyPaint)
                    lineY += noteLineH
                }
                y = lineY + 12f
            }

            // =================================================================
            // 5. PRICE HISTORY SECTION (Shown when multiple price segments exist)
            // =================================================================
            if (payload.priceHistory.size > 1) {
                ensureSpace(64f)
                canvas.drawText("Price History (${payload.priceHistory.size})", margin, y + 11f, sectionTitlePaint)
                y += 18f

                fillPaint.color = colorTableHeaderBg
                canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + 22f), 5f, 5f, fillPaint)
                canvas.drawText("Effective Date", margin + 8f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Amount", margin + 270f, y + 14.5f, tableHeaderRightPaint)
                if (showConvertedCol) {
                    canvas.drawText("In ${payload.mainCurrency}", margin + 390f, y + 14.5f, tableHeaderRightPaint)
                }
                canvas.drawText("Currency", margin + 430f, y + 14.5f, tableHeaderPaint)
                y += 24f

                payload.priceHistory.forEachIndexed { idx, (_, displayDate, _, currency, formattedAmount, _, formattedConvertedAmount) ->
                    ensureSpace(22f)
                    if ((idx % 2) == 1) {
                        fillPaint.color = colorZebra
                        canvas.drawRect(margin, y, margin + contentWidth, y + 21f, fillPaint)
                    }
                    canvas.drawText(displayDate, margin + 8f, y + 14f, cellRegularPaint)
                    canvas.drawText(formattedAmount, margin + 270f, y + 14f, cellAmountRightPaint)
                    if (showConvertedCol) {
                        canvas.drawText(formattedConvertedAmount ?: "—", margin + 390f, y + 14f, cellSubRightPaint)
                    }
                    canvas.drawText(currency, margin + 430f, y + 14f, cellRegularPaint)
                    canvas.drawLine(margin, y + 21f, margin + contentWidth, y + 21f, strokePaint)
                    y += 21f
                }
                y += 16f
            }

            // =================================================================
            // 6. FULL PAYMENT LIST TABLE (Paginated with repeated header)
            // =================================================================
            ensureSpace(72f)
            canvas.drawText("Payment List (${payload.paymentList.size})", margin, y + 11f, sectionTitlePaint)
            val listSubtitle = buildString {
                append("${summary.paidCount} paid")
                if (summary.scheduledCount > 0) {
                    append("  ·  ${summary.scheduledCount} scheduled")
                }
                when (p.status) {
                    "Paused" -> append("  ·  Paused (no upcoming payments)")
                    "Finished" -> append("  ·  Finished (no further payments)")
                }
            }
            canvas.drawText(listSubtitle, margin + contentWidth, y + 11f, metaRightPaint)
            y += 18f

            if (payload.paymentList.isEmpty()) {
                val emptyRect = RectF(margin, y, margin + contentWidth, y + 36f)
                fillPaint.color = colorCardBg
                canvas.drawRoundRect(emptyRect, 6f, 6f, fillPaint)
                canvas.drawRoundRect(emptyRect, 6f, 6f, strokePaint)
                canvas.drawText("No payment dates recorded for this payable.", margin + 12f, y + 21f, bodyPaint)
                y += 44f
            } else {
                drawPaymentTableHeader()
                val rowHeight = 23f

                payload.paymentList.forEachIndexed { idx, (installmentNumber, _, displayDate, status, isUpcoming, _, _, formattedAmount, _, formattedConvertedAmount) ->
                    ensureSpace(rowHeight + 2f, repeatPaymentHeader = true)
                    if ((idx % 2) == 1) {
                        fillPaint.color = colorZebra
                        canvas.drawRect(margin, y, margin + contentWidth, y + rowHeight, fillPaint)
                    }

                    val textY = y + 15f
                    canvas.drawText(installmentNumber.toString(), margin + 8f, textY, cellRegularPaint)
                    canvas.drawText(
                        PayablesExportGenerator.ellipsize(displayDate, cellBoldPaint, colDateW - 8f),
                        colDateX,
                        textY,
                        cellBoldPaint,
                    )
                    canvas.drawText(
                        PayablesExportGenerator.ellipsize(formattedAmount, cellAmountRightPaint, colAmountW - 10f),
                        colAmountRightX,
                        textY,
                        cellAmountRightPaint,
                    )
                    if (showConvertedCol) {
                        val convText = formattedConvertedAmount ?: "—"
                        canvas.drawText(
                            PayablesExportGenerator.ellipsize(convText, cellSubRightPaint, colConvertedW - 10f),
                            colConvertedRightX,
                            textY,
                            cellSubRightPaint,
                        )
                    }

                    val (pillBg, pillFg) = if (isUpcoming) {
                        colorScheduledBg to colorScheduledFg
                    } else {
                        colorPaidBg to colorPaidFg
                    }
                    drawStatusPill(status, (margin + contentWidth) - 8f, y + (rowHeight / 2f), pillBg, pillFg)

                    canvas.drawLine(margin, y + rowHeight, margin + contentWidth, y + rowHeight, strokePaint)
                    y += rowHeight
                }

                // Payment List Totals Summary Footer Row
                val summaryRowH = if (summary.scheduledCount > 0) 40f else 26f
                ensureSpace(summaryRowH + 8f)
                val totRect = RectF(margin, y + 6f, margin + contentWidth, y + 6f + summaryRowH)
                fillPaint.color = "#EEF2FF".toColorInt()
                canvas.drawRoundRect(totRect, 6f, 6f, fillPaint)
                canvas.drawRoundRect(totRect, 6f, 6f, strokePaint)

                canvas.drawText("Total Paid (${summary.paidCount})", margin + 12f, y + 22f, cellBoldPaint)
                canvas.drawText(summary.totalPaidFormatted, (margin + contentWidth) - 12f, y + 22f, cellAmountRightPaint)
                if (summary.scheduledCount > 0) {
                    canvas.drawText("Remaining Scheduled (${summary.scheduledCount})", margin + 12f, y + 38f, cellRegularPaint)
                    canvas.drawText(summary.remainingScheduledFormatted, (margin + contentWidth) - 12f, y + 38f, cellAmountRightPaint)
                }
            }

            drawFooter(canvas, pageNumber)
            pdfDocument.finishPage(page)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    private fun wrapTextLines(
        text: String,
        paint: Paint,
        maxWidth: Float,
    ): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = text.replace("\r\n", "\n").split("\n")
        for (paragraph in paragraphs) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) {
                result.add("")
                continue
            }
            val words = trimmed.split(Regex("\\s+"))
            var currentLine = StringBuilder()
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    currentLine = StringBuilder(candidate)
                } else {
                    if (currentLine.isNotEmpty()) {
                        result.add(currentLine.toString())
                        currentLine = StringBuilder()
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        currentLine.append(word)
                    } else {
                        // Break long URLs or unspaced strings cleanly
                        var start = 0
                        while (start < word.length) {
                            var end = start + 1
                            while ((end <= word.length) && (paint.measureText(word.substring(start, end)) <= maxWidth)) {
                                end++
                            }
                            val splitEnd = (end - 1).coerceAtLeast(start + 1)
                            result.add(word.substring(start, splitEnd))
                            start = splitEnd
                        }
                    }
                }
            }
            if (currentLine.isNotEmpty()) {
                result.add(currentLine.toString())
            }
        }
        return if (result.isEmpty()) listOf("") else result
    }

    // =========================================================================
    // SINGLE-PAYABLE EXCEL (.xlsx) WORKBOOK GENERATOR (3 sheets)
    // =========================================================================

    fun writeSinglePayableExcel(
        data: SinglePayableExportData,
        outputStream: OutputStream,
    ) {
        val overviewXml = buildSingleOverviewSheetXml(data)
        val paymentListXml = buildSinglePaymentListSheetXml(data)
        val priceHistoryXml = buildSinglePriceHistorySheetXml(data)

        PayablesExportGenerator.writeXlsxPackage(
            sheets = listOf(
                "Overview" to overviewXml,
                "Payment List" to paymentListXml,
                "Price History" to priceHistoryXml,
            ),
            outputStream = outputStream,
        )
    }

    private fun buildSingleOverviewSheetXml(data: SinglePayableExportData): String {
        val (payload) = data
        val (_, _, _, _, p, summary) = payload

        val fieldRows: List<Pair<String, Any>> = buildList {
            add("Title" to p.title)
            add("Plan / Subtitle" to p.planType)
            add("Status" to p.status)
            add("Billing Type" to if (p.isRecurring) "Recurring" else "One-time")
            add("Billing Cycle" to p.billingCycle)
            add("Active Amount (${p.activeCurrency})" to p.activeAmount)
            add("Active Currency" to p.activeCurrency)
            if ((p.configuredAmount != p.activeAmount) || (p.configuredCurrency != p.activeCurrency)) {
                add("Configured Price (${p.configuredCurrency})" to p.configuredAmount)
                add("Configured Currency" to p.configuredCurrency)
            }
            if ((p.convertedAmount != null) && (p.mainCurrency != null)) {
                add("Converted Amount (${p.mainCurrency})" to p.convertedAmount)
                p.exchangeRateDisplay?.let { add("Exchange Rate" to it) }
            }
            add("Subscribed Since" to p.subscribedSinceDisplay)
            add(p.billingScheduleLabel to p.billingScheduleValue)
            add("End Date" to p.endDateDisplay)
            p.paidThroughDateDisplay?.let { add("Paid Through Date" to it) }
            p.pausedOnDisplay?.let { add("Paused On" to it) }
            p.finishedOnDisplay?.let { add("Finished On" to it) }
            add("Payment Method" to p.paymentMethod.displayLabel)
            add("Category" to p.category)
            add("Website" to p.website.ifBlank { "Not provided" })
            add("Notes" to p.notes.ifBlank { "No notes available" })
            add("Duplicate Indicator" to if (p.isDuplicate) "Yes" else "No")
            add("Created Date" to p.createdAtDisplay)
            add("Total Paid (${summary.totalPaidCurrency})" to summary.totalPaid)
            add("Paid Payments Count" to summary.paidCount)
            add("Scheduled Payments Count" to summary.scheduledCount)
            if (summary.scheduledCount > 0) {
                add("Remaining Scheduled Total" to summary.remainingScheduledTotal)
            }
            add("Est. Monthly Spend (${payload.mainCurrency})" to summary.estimatedMonthlySpend)
            add("Est. Yearly Spend (${payload.mainCurrency})" to summary.estimatedYearlySpend)
        }

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0"/></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="22"/>""")
            append("<cols>")
            append("""<col min="1" max="1" width="32.0" customWidth="1"/>""")
            append("""<col min="2" max="2" width="44.0" customWidth="1"/>""")
            append("</cols>")
            append("<sheetData>")

            append("""<row r="1" ht="30" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A1", "${p.title} — Payable Report", style = 1))
            append(PayablesExportGenerator.inlineStringCell("B1", "", style = 1))
            append("</row>")

            append("""<row r="2" ht="20" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A2", "Exported on ${data.exportDateDisplay}  ·  Default Currency: ${payload.mainCurrency}", style = 2))
            append(PayablesExportGenerator.inlineStringCell("B2", "", style = 2))
            append("</row>")

            append("""<row r="3" ht="10" customHeight="1"/>""")

            append("""<row r="4" ht="25" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A4", "Field", style = 3))
            append(PayablesExportGenerator.inlineStringCell("B4", "Value", style = 3))
            append("</row>")

            fieldRows.forEachIndexed { idx, (label, value) ->
                val r = idx + 5
                val isZebra = (idx % 2) == 1
                val textStyle = if (isZebra) 5 else 4
                val numStyle = if (isZebra) 7 else 6

                append("""<row r="$r" ht="22" customHeight="1">""")
                append(PayablesExportGenerator.inlineStringCell("A$r", label, style = if (label.startsWith("Total Paid")) 10 else textStyle))
                when (value) {
                    is Double -> append(PayablesExportGenerator.numberCell("B$r", value, style = if (label.startsWith("Total Paid")) 11 else numStyle))
                    is Int -> append(PayablesExportGenerator.inlineStringCell("B$r", value.toString(), style = if (isZebra) 9 else 8))
                    else -> {
                        val valStr = value.toString()
                        val valueStyle = if (label == "Status") {
                            when (valStr) {
                                "Active" -> 12
                                "Paused" -> 13
                                else -> 14
                            }
                        } else {
                            textStyle
                        }
                        append(PayablesExportGenerator.inlineStringCell("B$r", valStr, style = valueStyle))
                    }
                }
                append("</row>")
            }

            append("</sheetData>")
            append("""<mergeCells count="2">""")
            append("""<mergeCell ref="A1:B1"/>""")
            append("""<mergeCell ref="A2:B2"/>""")
            append("""</mergeCells>""")
            append("</worksheet>")
        }
    }

    private fun buildSinglePaymentListSheetXml(data: SinglePayableExportData): String {
        val (payload) = data
        val (_, _, _, _, _, summary, _, rows) = payload
        val headers = listOf(
            "#",
            "Payment Date (ISO)",
            "Display Date",
            "Status",
            "Amount",
            "Currency",
            "Converted (${payload.mainCurrency})",
        )
        val lastCol = PayablesExportGenerator.colLetter(headers.size - 1)

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetViews><sheetView workbookViewId="0">""")
            append("""<pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="21"/>""")
            append("<cols>")
            append("""<col min="1" max="1" width="8.0" customWidth="1"/>""")
            append("""<col min="2" max="2" width="18.0" customWidth="1"/>""")
            append("""<col min="3" max="3" width="24.0" customWidth="1"/>""")
            append("""<col min="4" max="4" width="15.0" customWidth="1"/>""")
            append("""<col min="5" max="5" width="16.0" customWidth="1"/>""")
            append("""<col min="6" max="6" width="12.0" customWidth="1"/>""")
            append("""<col min="7" max="7" width="20.0" customWidth="1"/>""")
            append("</cols>")
            append("<sheetData>")

            append("""<row r="1" ht="30" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A1", "${payload.payable.title} — Payment List", style = 1))
            for (c in 1 until headers.size) append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(c)}1", "", style = 1))
            append("</row>")

            append("""<row r="2" ht="20" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A2", "Total Entries: ${rows.size}  ·  Paid: ${summary.paidCount}  ·  Scheduled: ${summary.scheduledCount}", style = 2))
            for (c in 1 until headers.size) append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(c)}2", "", style = 2))
            append("</row>")

            append("""<row r="3" ht="10" customHeight="1"/>""")

            append("""<row r="4" ht="25" customHeight="1">""")
            headers.forEachIndexed { idx, h ->
                append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(idx)}4", h, style = 3))
            }
            append("</row>")

            rows.forEachIndexed { index, (installmentNumber, dateIso, displayDate, status, isUpcoming, amount, currency, _, convertedAmount) ->
                val rowNum = index + 5
                val isZebra = (index % 2) == 1
                val textStyle = if (isZebra) 5 else 4
                val numStyle = if (isZebra) 7 else 6
                val centerStyle = if (isZebra) 9 else 8
                val statusStyle = if (isUpcoming) 14 else 12

                append("""<row r="$rowNum" ht="22" customHeight="1">""")
                append(PayablesExportGenerator.inlineStringCell("A$rowNum", installmentNumber.toString(), style = centerStyle))
                append(PayablesExportGenerator.inlineStringCell("B$rowNum", dateIso, style = centerStyle))
                append(PayablesExportGenerator.inlineStringCell("C$rowNum", displayDate, style = textStyle))
                append(PayablesExportGenerator.inlineStringCell("D$rowNum", status, style = statusStyle))
                append(PayablesExportGenerator.numberCell("E$rowNum", amount, style = numStyle))
                append(PayablesExportGenerator.inlineStringCell("F$rowNum", currency, style = centerStyle))
                if (convertedAmount != null) {
                    append(PayablesExportGenerator.numberCell("G$rowNum", convertedAmount, style = numStyle))
                } else {
                    append(PayablesExportGenerator.inlineStringCell("G$rowNum", "—", style = centerStyle))
                }
                append("</row>")
            }

            val totalPaidRow = rows.size + 6
            append("""<row r="$totalPaidRow" ht="25" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A$totalPaidRow", "Total Paid (${summary.paidCount})", style = 10))
            append(PayablesExportGenerator.inlineStringCell("B$totalPaidRow", "", style = 10))
            append(PayablesExportGenerator.inlineStringCell("C$totalPaidRow", "", style = 10))
            append(PayablesExportGenerator.inlineStringCell("D$totalPaidRow", "Paid", style = 10))
            append(PayablesExportGenerator.numberCell("E$totalPaidRow", summary.totalPaid, style = 11))
            append(PayablesExportGenerator.inlineStringCell("F$totalPaidRow", summary.totalPaidCurrency, style = 10))
            append(PayablesExportGenerator.inlineStringCell("G$totalPaidRow", "", style = 10))
            append("</row>")

            if (summary.scheduledCount > 0) {
                val schedRow = totalPaidRow + 1
                append("""<row r="$schedRow" ht="24" customHeight="1">""")
                append(PayablesExportGenerator.inlineStringCell("A$schedRow", "Remaining Scheduled (${summary.scheduledCount})", style = 10))
                append(PayablesExportGenerator.inlineStringCell("B$schedRow", "", style = 10))
                append(PayablesExportGenerator.inlineStringCell("C$schedRow", "", style = 10))
                append(PayablesExportGenerator.inlineStringCell("D$schedRow", "Scheduled", style = 10))
                append(PayablesExportGenerator.numberCell("E$schedRow", summary.remainingScheduledTotal, style = 11))
                append(PayablesExportGenerator.inlineStringCell("F$schedRow", summary.remainingScheduledCurrency, style = 10))
                append(PayablesExportGenerator.inlineStringCell("G$schedRow", "", style = 10))
                append("</row>")
            }

            append("</sheetData>")
            append("""<mergeCells count="2">""")
            append("""<mergeCell ref="A1:${lastCol}1"/>""")
            append("""<mergeCell ref="A2:${lastCol}2"/>""")
            append("""</mergeCells>""")
            append("</worksheet>")
        }
    }

    private fun buildSinglePriceHistorySheetXml(data: SinglePayableExportData): String {
        val (payload) = data
        val items = payload.priceHistory
        val headers = listOf(
            "Effective Date (ISO)",
            "Display Date",
            "Amount",
            "Currency",
            "Converted (${payload.mainCurrency})",
            "Exchange Rate",
        )
        val lastCol = PayablesExportGenerator.colLetter(headers.size - 1)

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetViews><sheetView workbookViewId="0">""")
            append("""<pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="21"/>""")
            append("<cols>")
            append("""<col min="1" max="1" width="20.0" customWidth="1"/>""")
            append("""<col min="2" max="2" width="24.0" customWidth="1"/>""")
            append("""<col min="3" max="3" width="16.0" customWidth="1"/>""")
            append("""<col min="4" max="4" width="12.0" customWidth="1"/>""")
            append("""<col min="5" max="5" width="20.0" customWidth="1"/>""")
            append("""<col min="6" max="6" width="18.0" customWidth="1"/>""")
            append("</cols>")
            append("<sheetData>")

            append("""<row r="1" ht="30" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A1", "${payload.payable.title} — Price History", style = 1))
            for (c in 1 until headers.size) append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(c)}1", "", style = 1))
            append("</row>")

            append("""<row r="2" ht="20" customHeight="1">""")
            append(PayablesExportGenerator.inlineStringCell("A2", "Price segments: ${items.size}  ·  Default Currency: ${payload.mainCurrency}", style = 2))
            for (c in 1 until headers.size) append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(c)}2", "", style = 2))
            append("</row>")

            append("""<row r="3" ht="10" customHeight="1"/>""")

            append("""<row r="4" ht="25" customHeight="1">""")
            headers.forEachIndexed { idx, h ->
                append(PayablesExportGenerator.inlineStringCell("${PayablesExportGenerator.colLetter(idx)}4", h, style = 3))
            }
            append("</row>")

            items.forEachIndexed { idx, (effectiveDateIso, displayDate, amount, currency, _, convertedAmount, _, _, exchangeRate) ->
                val rowNum = idx + 5
                val isZebra = (idx % 2) == 1
                val textStyle = if (isZebra) 5 else 4
                val numStyle = if (isZebra) 7 else 6
                val centerStyle = if (isZebra) 9 else 8

                append("""<row r="$rowNum" ht="22" customHeight="1">""")
                append(PayablesExportGenerator.inlineStringCell("A$rowNum", effectiveDateIso, style = centerStyle))
                append(PayablesExportGenerator.inlineStringCell("B$rowNum", displayDate, style = textStyle))
                append(PayablesExportGenerator.numberCell("C$rowNum", amount, style = numStyle))
                append(PayablesExportGenerator.inlineStringCell("D$rowNum", currency, style = centerStyle))
                if (convertedAmount != null) {
                    append(PayablesExportGenerator.numberCell("E$rowNum", convertedAmount, style = numStyle))
                } else {
                    append(PayablesExportGenerator.inlineStringCell("E$rowNum", "—", style = centerStyle))
                }
                if (exchangeRate != null) {
                    append(PayablesExportGenerator.inlineStringCell("F$rowNum", String.format(Locale.US, "%.4f", exchangeRate), style = centerStyle))
                } else {
                    append(PayablesExportGenerator.inlineStringCell("F$rowNum", "—", style = centerStyle))
                }
                append("</row>")
            }

            append("</sheetData>")
            append("""<mergeCells count="2">""")
            append("""<mergeCell ref="A1:${lastCol}1"/>""")
            append("""<mergeCell ref="A2:${lastCol}2"/>""")
            append("""</mergeCells>""")
            append("</worksheet>")
        }
    }

    // =========================================================================
    // SINGLE-PAYABLE JSON GENERATOR
    // =========================================================================

    fun buildSinglePayableJson(data: SinglePayableExportData): String =
        prettyJson.encodeToString(SinglePayableExportPayload.serializer(), data.payload)
}
