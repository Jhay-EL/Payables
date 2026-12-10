package com.app.payables.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.toColorInt
import com.app.payables.data.Payable
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates professionally formatted PDF reports and styled Excel (.xlsx) workbooks
 * for local exports from the Backup screen.
 */
object PayablesExportGenerator {

    private data class ExportRow(
        val payable: Payable,
        val status: String,
        val dueDateFormatted: String,
        val createdDateFormatted: String,
        val numericAmount: Double,
        val formattedAmount: String,
        val mainCurrencyEquiv: Double?,
        val monthlyMainEquiv: Double,
        val cycleDisplay: String,
    )

    private fun prepareRows(
        payables: List<Payable>,
        mainCurrency: String,
        today: LocalDate = LocalDate.now(),
    ): List<ExportRow> {
        val dateFormatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.getDefault())
        val createdFormatter = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())

        return payables.asSequence()
            .sortedWith(
                compareBy(
                    fun(it: Payable) = when {
                        !it.isPaused && !it.isFinished -> 0
                        it.isPaused -> 1
                        else -> 2
                    },
                    { (_, title) -> title.lowercase(Locale.getDefault()) },
                ),
            )
            .map { payable ->
                val status = when {
                    payable.isFinished -> "Finished"
                    payable.isPaused -> "Paused"
                    else -> "Active"
                }
                val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
                val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
                val paidThrough = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
                val dueDate = Payable.resolveDisplayDueDate(
                    billingDate = billingDate,
                    cycle = payable.billingCycle,
                    isRecurring = payable.isRecurring,
                    endDate = endDate,
                    today = today,
                    paidThroughDate = paidThrough,
                )
                val numericAmount = SpendingInsightsCalculator.parseAmount(payable.amount)
                val formattedAmount = CurrencyFormatter.formatCurrency(numericAmount, payable.currency)
                val mainEquiv = when {
                    payable.currency.equals(mainCurrency, ignoreCase = true) -> numericAmount
                    (payable.savedMainCurrency.equals(mainCurrency, ignoreCase = true)) && (payable.savedConvertedPrice != null) ->
                        payable.savedConvertedPrice
                    else -> null
                }
                val monthlyMainEquiv = if ((!payable.isPaused) && (!payable.isFinished) && (mainEquiv != null)) {
                    SpendingInsightsCalculator.scaleAmountForTimeframe(
                        amountValue = mainEquiv,
                        billingCycle = payable.billingCycle,
                        timeframe = SpendingTimeframe.Monthly,
                        isRecurring = payable.isRecurring,
                    )
                } else {
                    0.0
                }
                val cycleDisplay = if (payable.isRecurring) payable.billingCycle else "One-time"

                ExportRow(
                    payable = payable,
                    status = status,
                    dueDateFormatted = when {
                        payable.isFinished -> "Finished"
                        payable.isPaused -> "Paused"
                        else -> dueDate.format(dateFormatter)
                    },
                    createdDateFormatted = createdFormatter.format(Date(payable.createdAt)),
                    numericAmount = numericAmount,
                    formattedAmount = formattedAmount,
                    mainCurrencyEquiv = mainEquiv,
                    monthlyMainEquiv = monthlyMainEquiv,
                    cycleDisplay = cycleDisplay,
                )
            }.toList()
    }

    // =========================================================================
    // PDF REPORT GENERATOR (A4, structured tables, KPI summary cards, pagination)
    // =========================================================================

    fun writePdfReport(
        payables: List<Payable>,
        mainCurrency: String,
        outputStream: OutputStream,
    ) {
        val rows = prepareRows(payables, mainCurrency)
        val activeRows = rows.filter { (_, status) -> status == "Active" }
        val pausedRows = rows.filter { (_, status) -> status == "Paused" }
        val finishedRows = rows.filter { (_, status) -> status == "Finished" }

        val monthlyTotal = activeRows.sumOf { (_, _, _, _, _, _, _, monthlyMainEquiv) -> monthlyMainEquiv }
        val yearlyTotal = monthlyTotal * 12.0
        val exportDateStr = SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault()).format(Date())

        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - (margin * 2f) // 523f
        val footerTopY = pageHeight - 38f
        val contentBottomLimit = footerTopY - 14f

        // Column X positions & widths (sum = 523f)
        val colPayableW = 148f
        val colAmountW = 86f
        val colCycleW = 62f
        val colDueW = 79f
        val colCategoryW = 78f
        val colMethodW = 70f

        val colAmountRightX = (margin + colPayableW + colAmountW) - 6f
        val colCycleX = margin + colPayableW + colAmountW + 4f
        val colDueX = colCycleX + colCycleW
        val colCategoryX = colDueX + colDueW
        val colMethodX = colCategoryX + colCategoryW

        // Paints
        val colorPrimary = "#1E3A8A".toColorInt()
        val colorPrimarySoft = "#EEF2FF".toColorInt()
        val colorTextPrimary = "#0F172A".toColorInt()
        val colorTextSecondary = "#475569".toColorInt()
        val colorTextMuted = "#64748B".toColorInt()
        val colorZebra = "#F8FAFC".toColorInt()
        val colorBorder = "#E2E8F0".toColorInt()
        val colorTableHeaderBg = "#1E3A8A".toColorInt()
        val colorActiveDot = "#16A34A".toColorInt()
        val colorPausedDot = "#D97706".toColorInt()
        val colorFinishedDot = "#64748B".toColorInt()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            color = colorPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            color = colorTextMuted
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.5f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tableHeaderTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.5f
            color = Color.WHITE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tableHeaderRightPaint = Paint(tableHeaderTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cellBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f
            color = colorTextPrimary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellRegularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.8f
            color = colorTextSecondary
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val cellAmountPaint = Paint(cellBoldPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cellSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7.6f
            color = colorTextMuted
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.75f
            color = colorBorder
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            color = colorTextMuted
        }
        val footerRightPaint = Paint(footerPaint).apply {
            textAlign = Paint.Align.RIGHT
        }

        val pdfDocument = PdfDocument()
        try {
            var pageNumber = 1
            var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = margin

            fun drawFooter(c: Canvas, pageNum: Int) {
                c.drawLine(margin, footerTopY, pageWidth - margin, footerTopY, strokePaint)
                c.drawText("Payables · Personal Finance Report", margin, footerTopY + 14f, footerPaint)
                c.drawText("Page $pageNum", pageWidth - margin, footerTopY + 14f, footerRightPaint)
            }

            fun startNewPage(repeatTableHeader: Boolean = false) {
                drawFooter(canvas, pageNumber)
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = margin
                if (repeatTableHeader) {
                    fillPaint.color = colorTableHeaderBg
                    canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + 22f), 4f, 4f, fillPaint)
                    val textY = y + 14.5f
                    canvas.drawText("Payable", margin + 6f, textY, tableHeaderTextPaint)
                    canvas.drawText("Amount", colAmountRightX, textY, tableHeaderRightPaint)
                    canvas.drawText("Cycle", colCycleX + 2f, textY, tableHeaderTextPaint)
                    canvas.drawText("Due Date", colDueX + 2f, textY, tableHeaderTextPaint)
                    canvas.drawText("Category", colCategoryX + 2f, textY, tableHeaderTextPaint)
                    canvas.drawText("Method", colMethodX + 2f, textY, tableHeaderTextPaint)
                    y += 24f
                }
            }

            fun ensureSpace(needed: Float, repeatTableHeader: Boolean = false) {
                if ((y + needed) > contentBottomLimit) {
                    startNewPage(repeatTableHeader = repeatTableHeader)
                }
            }

            // 1. Header Banner
            val bannerRect = RectF(margin, y, margin + contentWidth, y + 58f)
            fillPaint.color = colorPrimarySoft
            canvas.drawRoundRect(bannerRect, 8f, 8f, fillPaint)
            fillPaint.color = colorPrimary
            canvas.drawRoundRect(RectF(margin, y, margin + 5f, y + 58f), 4f, 4f, fillPaint)

            canvas.drawText("Payables Report", margin + 16f, y + 26f, titlePaint)
            canvas.drawText(
                "Generated on $exportDateStr  ·  Default Currency: $mainCurrency",
                margin + 16f,
                y + 44f,
                subtitlePaint,
            )
            y += 72f

            // 2. KPI Summary Cards (4 cards across)
            val cardGap = 8f
            val cardW = (contentWidth - (cardGap * 3f)) / 4f
            val cardH = 48f
            val kpis = listOf(
                "TOTAL PAYABLES" to rows.size.toString(),
                "ACTIVE" to activeRows.size.toString(),
                "EST. MONTHLY" to CurrencyFormatter.formatCurrency(monthlyTotal, mainCurrency),
                "EST. YEARLY" to CurrencyFormatter.formatCurrency(yearlyTotal, mainCurrency),
            )
            kpis.forEachIndexed { idx, (label, value) ->
                val left = margin + (idx * (cardW + cardGap))
                val rect = RectF(left, y, left + cardW, y + cardH)
                fillPaint.color = Color.WHITE
                canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
                canvas.drawRoundRect(rect, 6f, 6f, strokePaint)
                canvas.drawText(label, left + 10f, y + 17f, kpiLabelPaint)
                canvas.drawText(ellipsize(value, kpiValuePaint, cardW - 18f), left + 10f, y + 36f, kpiValuePaint)            }
            y += cardH + 20f

            // 3. Section Tables
            fun drawTableHeader() {
                fillPaint.color = colorTableHeaderBg
                canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + 22f), 4f, 4f, fillPaint)
                val textY = y + 14.5f
                canvas.drawText("Payable", margin + 6f, textY, tableHeaderTextPaint)
                canvas.drawText("Amount", colAmountRightX, textY, tableHeaderRightPaint)
                canvas.drawText("Cycle", colCycleX + 2f, textY, tableHeaderTextPaint)
                canvas.drawText("Due Date", colDueX + 2f, textY, tableHeaderTextPaint)
                canvas.drawText("Category", colCategoryX + 2f, textY, tableHeaderTextPaint)
                canvas.drawText("Method", colMethodX + 2f, textY, tableHeaderTextPaint)
                y += 24f            }

            fun drawSection(title: String, dotColor: Int, items: List<ExportRow>) {
                if (items.isEmpty()) return
                ensureSpace(58f, repeatTableHeader = false)

                // Section title with colored status dot
                fillPaint.color = dotColor
                canvas.drawCircle(margin + 5f, y + 5f, 4f, fillPaint)
                canvas.drawText("$title (${items.size})", margin + 15f, y + 9f, sectionTitlePaint)
                y += 18f

                drawTableHeader()

                for ((index, row) in items.withIndex()) {
            val (p) = row
                    val metaParts = buildList {
                        if (p.description.isNotBlank()) add(p.description.trim())
                        if (p.notes.isNotBlank()) add("Note: ${p.notes.trim()}")
                        if (p.website.isNotBlank()) add(p.website.trim())
                    }
                    val subLine = metaParts.joinToString(" · ")
                    val hasSubLine = subLine.isNotEmpty()
                    val rowHeight = if (hasSubLine) 34f else 22f

                    ensureSpace(rowHeight + 2f, repeatTableHeader = true)

                    // Zebra background
                    if ((index % 2) == 1) {
                        fillPaint.color = colorZebra
                        canvas.drawRect(margin, y, margin + contentWidth, y + rowHeight, fillPaint)
                    }

                    val primaryTextY = y + 14.5f
                    canvas.drawText(
                        ellipsize(p.title, cellBoldPaint, colPayableW - 10f),
                        margin + 6f,
                        primaryTextY,
                        cellBoldPaint,
                    )
                    canvas.drawText(
                        ellipsize(row.formattedAmount, cellAmountPaint, colAmountW - 8f),
                        colAmountRightX,
                        primaryTextY,
                        cellAmountPaint,
                    )
                    canvas.drawText(
                        ellipsize(row.cycleDisplay, cellRegularPaint, colCycleW - 6f),
                        colCycleX + 2f,
                        primaryTextY,
                        cellRegularPaint,
                    )
                    canvas.drawText(
                        ellipsize(row.dueDateFormatted, cellRegularPaint, colDueW - 6f),
                        colDueX + 2f,
                        primaryTextY,
                        cellRegularPaint,
                    )
                    canvas.drawText(
                        ellipsize(p.category.ifBlank { "Not set" }, cellRegularPaint, colCategoryW - 6f),
                        colCategoryX + 2f,
                        primaryTextY,
                        cellRegularPaint,
                    )
                    canvas.drawText(
                        ellipsize(p.paymentMethod.ifBlank { "Not set" }, cellRegularPaint, colMethodW - 6f),
                        colMethodX + 2f,
                        primaryTextY,
                        cellRegularPaint,
                    )

                    if (hasSubLine) {
                        canvas.drawText(
                            ellipsize(subLine, cellSubPaint, contentWidth - 14f),
                            margin + 6f,
                            y + 27f,
                            cellSubPaint,
                        )
                    }

                    // Bottom row rule
                    canvas.drawLine(margin, y + rowHeight, margin + contentWidth, y + rowHeight, strokePaint)
                    y += rowHeight
                }

                y += 18f            }

            if (rows.isEmpty()) {
                canvas.drawText("No payables recorded yet.", margin, y + 16f, cellRegularPaint)            } else {
                drawSection("Active", colorActiveDot, activeRows)
                drawSection("Paused", colorPausedDot, pausedRows)
                drawSection("Finished", colorFinishedDot, finishedRows)            }

            drawFooter(canvas, pageNumber)
            pdfDocument.finishPage(page)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    // =========================================================================
    // EXCEL (.xlsx) WORKBOOK GENERATOR (OOXML, styled headers, column widths, 2 sheets)
    // =========================================================================

    @Suppress("UseDestructuring")
    fun writeExcelWorkbook(
        payables: List<Payable>,
        mainCurrency: String,
        outputStream: OutputStream,
    ) {
        val rows = prepareRows(payables, mainCurrency)
        val activeRows = rows.filter { (_, status) -> status == "Active" }
        val pausedRows = rows.filter { (_, status) -> status == "Paused" }
        val finishedRows = rows.filter { (_, status) -> status == "Finished" }
        val monthlyTotal = activeRows.sumOf { (_, _, _, _, _, _, _, monthlyMainEquiv) -> monthlyMainEquiv }
        val yearlyTotal = monthlyTotal * 12.0
        val exportDateStr = SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault()).format(Date())

        val payablesSheetXml = buildPayablesSheetXml(rows, mainCurrency, exportDateStr, monthlyTotal)
        val summarySheetXml = buildSummarySheetXml(
            totalCount = rows.size,
            activeRows = activeRows,
            pausedCount = pausedRows.size,
            finishedCount = finishedRows.size,
            mainCurrency = mainCurrency,
            exportDateStr = exportDateStr,
            monthlyTotal = monthlyTotal,
            yearlyTotal = yearlyTotal,
        )

        writeXlsxPackage(
            sheets = listOf(
                "Payables" to payablesSheetXml,
                "Summary" to summarySheetXml,
            ),
            outputStream = outputStream,
        )
    }

    @Suppress("UseDestructuring")
    private fun buildPayablesSheetXml(
        rows: List<ExportRow>,
        mainCurrency: String,
        exportDateStr: String,
        monthlyTotal: Double,
    ): String {
        val headers = listOf(
            "Title",
            "Status",
            "Amount",
            "Currency",
            "Amount ($mainCurrency)",
            "Billing Cycle",
            "Due Date",
            "Category",
            "Payment Method",
            "Description",
            "Website",
            "Notes",
            "Created Date",
        )

        // Track max display width per column for generous auto-sizing
        val colWidths = headers.asSequence().map { (it.length + 5).toDouble() }.toMutableList()
        fun recordWidth(colIdx: Int, text: String, maxCap: Double = 38.0) {
            val needed = (text.length + 4).toDouble().coerceAtMost(maxCap)
            if (needed > colWidths[colIdx]) colWidths[colIdx] = needed
        }

        for (i in rows.indices) {
            with(rows[i]) {
                recordWidth(0, payable.title, 34.0)
                recordWidth(1, status, 14.0)
                recordWidth(2, String.format(Locale.US, "%.2f", numericAmount), 16.0)
                recordWidth(3, payable.currency, 12.0)
                recordWidth(4, mainCurrencyEquiv?.let { String.format(Locale.US, "%.2f", it) } ?: "", 18.0)
                recordWidth(5, cycleDisplay, 16.0)
                recordWidth(6, dueDateFormatted, 18.0)
                recordWidth(7, payable.category, 22.0)
                recordWidth(8, payable.paymentMethod, 22.0)
                recordWidth(9, payable.description, 32.0)
                recordWidth(10, payable.website, 32.0)
                recordWidth(11, payable.notes, 38.0)
                recordWidth(12, createdDateFormatted, 18.0)
            }
        }

        val lastCol = colLetter(headers.size - 1)
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0">""")
            append("""<pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="21"/>""")

            append("<cols>")
            colWidths.forEachIndexed { i, width ->
                val idx = i + 1
                val finalWidth = String.format(Locale.US, "%.1f", width.coerceAtLeast(12.0))
                append("""<col min="$idx" max="$idx" width="$finalWidth" customWidth="1"/>""")            }
            append("</cols>")

            append("<sheetData>")
            // Row 1: Title Banner
            append("""<row r="1" ht="30" customHeight="1">""")
            append(inlineStringCell("A1", "Payables Export Report", style = 1))
            for (c in 1 until headers.size) append(inlineStringCell("${colLetter(c)}1", "", style = 1))
            append("</row>")

            // Row 2: Subtitle / Metadata
            append("""<row r="2" ht="20" customHeight="1">""")
            append(inlineStringCell("A2", "Generated on $exportDateStr  ·  Default Currency: $mainCurrency  ·  Total Payables: ${rows.size}", style = 2))
            for (c in 1 until headers.size) append(inlineStringCell("${colLetter(c)}2", "", style = 2))
            append("</row>")

            // Row 3: Blank spacer
            append("""<row r="3" ht="10" customHeight="1"/>""")

            // Row 4: Table Header
            append("""<row r="4" ht="26" customHeight="1">""")
            headers.forEachIndexed { idx, title ->
                append(inlineStringCell("${colLetter(idx)}4", title, style = 3))            }
            append("</row>")

            // Data rows starting at row 5
            for ((index, r) in rows.withIndex()) {
                val rowNum = index + 5
                val isZebra = (index % 2) == 1
                val textStyle = if (isZebra) 5 else 4
                val numStyle = if (isZebra) 7 else 6
                val centerStyle = if (isZebra) 9 else 8
                val statusStyle = when (r.status) {
                    "Active" -> 12
                    "Paused" -> 13
                    else -> 14
                }

                append("""<row r="$rowNum" ht="22" customHeight="1">""")
                append(inlineStringCell("A$rowNum", r.payable.title, style = textStyle))
                append(inlineStringCell("B$rowNum", r.status, style = statusStyle))
                append(numberCell("C$rowNum", r.numericAmount, style = numStyle))
                append(inlineStringCell("D$rowNum", r.payable.currency, style = centerStyle))
                if (r.mainCurrencyEquiv != null) {
                    append(numberCell("E$rowNum", r.mainCurrencyEquiv, style = numStyle))
                } else {
                    append(inlineStringCell("E$rowNum", "—", style = centerStyle))
                }
                append(inlineStringCell("F$rowNum", r.cycleDisplay, style = centerStyle))
                append(inlineStringCell("G$rowNum", r.dueDateFormatted, style = centerStyle))
                append(inlineStringCell("H$rowNum", r.payable.category.ifBlank { "Not set" }, style = textStyle))
                append(inlineStringCell("I$rowNum", r.payable.paymentMethod.ifBlank { "Not set" }, style = textStyle))
                append(inlineStringCell("J$rowNum", r.payable.description, style = textStyle))
                append(inlineStringCell("K$rowNum", r.payable.website, style = textStyle))
                append(inlineStringCell("L$rowNum", r.payable.notes, style = textStyle))
                append(inlineStringCell("M$rowNum", r.createdDateFormatted, style = centerStyle))
                append("</row>")            }

            // Totals Row
            val totalRowNum = rows.size + 6
            append("""<row r="$totalRowNum" ht="26" customHeight="1">""")
            append(inlineStringCell("A$totalRowNum", "Estimated Active Monthly Total ($mainCurrency)", style = 10))
            append(inlineStringCell("B$totalRowNum", "", style = 10))
            append(inlineStringCell("C$totalRowNum", "", style = 10))
            append(inlineStringCell("D$totalRowNum", mainCurrency, style = 10))
            append(numberCell("E$totalRowNum", monthlyTotal, style = 11))
            for (c in 5 until headers.size) append(inlineStringCell("${colLetter(c)}$totalRowNum", "", style = 10))
            append("</row>")

            append("</sheetData>")
            append("""<mergeCells count="2">""")
            append("""<mergeCell ref="A1:${lastCol}1"/>""")
            append("""<mergeCell ref="A2:${lastCol}2"/>""")
            append("""</mergeCells>""")
            append("</worksheet>")
        }
    }

    private fun buildSummarySheetXml(
        totalCount: Int,
        activeRows: List<ExportRow>,
        pausedCount: Int,
        finishedCount: Int,
        mainCurrency: String,
        exportDateStr: String,
        monthlyTotal: Double,
        yearlyTotal: Double,
    ): String {
        val byCategory = activeRows
            .groupBy { (payable) -> payable.category.ifBlank { "Not set" } }
            .asSequence()
            .map { (category, list) ->
                val catMonthly = list.sumOf { (_, _, _, _, _, _, _, monthlyMainEquiv) -> monthlyMainEquiv }
                Triple(category, list.size, catMonthly)
            }
            .sortedByDescending { (_, _, third) -> third }
            .toList()

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetViews><sheetView workbookViewId="0"/></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="22"/>""")
            append("<cols>")
            append("""<col min="1" max="1" width="32.0" customWidth="1"/>""")
            append("""<col min="2" max="2" width="18.0" customWidth="1"/>""")
            append("""<col min="3" max="3" width="22.0" customWidth="1"/>""")
            append("""<col min="4" max="4" width="22.0" customWidth="1"/>""")
            append("</cols>")

            append("<sheetData>")
            append("""<row r="1" ht="30" customHeight="1">""")
            append(inlineStringCell("A1", "Payables Summary", style = 1))
            append(inlineStringCell("B1", "", style = 1))
            append(inlineStringCell("C1", "", style = 1))
            append(inlineStringCell("D1", "", style = 1))
            append("</row>")

            append("""<row r="2" ht="20" customHeight="1">""")
            append(inlineStringCell("A2", "Generated on $exportDateStr  ·  Default Currency: $mainCurrency", style = 2))
            append(inlineStringCell("B2", "", style = 2))
            append(inlineStringCell("C2", "", style = 2))
            append(inlineStringCell("D2", "", style = 2))
            append("</row>")

            append("""<row r="3" ht="12" customHeight="1"/>""")

            append("""<row r="4" ht="24" customHeight="1">""")
            append(inlineStringCell("A4", "Overview", style = 3))
            append(inlineStringCell("B4", "Value", style = 3))
            append("</row>")

            val overviewRows = listOf(
                "Total Payables" to totalCount.toDouble(),
                "Active Payables" to activeRows.size.toDouble(),
                "Paused Payables" to pausedCount.toDouble(),
                "Finished Payables" to finishedCount.toDouble(),
                "Est. Monthly Spend ($mainCurrency)" to monthlyTotal,
                "Est. Yearly Spend ($mainCurrency)" to yearlyTotal,
            )
            overviewRows.forEachIndexed { idx, (label, num) ->
                val r = idx + 5
                val isZebra = (idx % 2) == 1
                val isCurrencyRow = idx >= 4
                append("""<row r="$r" ht="22" customHeight="1">""")
                append(inlineStringCell("A$r", label, style = if (isCurrencyRow) 10 else if (isZebra) 5 else 4))
                if (isCurrencyRow) {
                    append(numberCell("B$r", num, style = 11))
                } else {
                    append(inlineStringCell("B$r", num.toInt().toString(), style = if (isZebra) 9 else 8))
                }
                append("</row>")            }

            // Category Breakdown
            val catHeaderRow = 13
            append("""<row r="$catHeaderRow" ht="24" customHeight="1">""")
            append(inlineStringCell("A$catHeaderRow", "Category (Active)", style = 3))
            append(inlineStringCell("B$catHeaderRow", "Count", style = 3))
            append(inlineStringCell("C$catHeaderRow", "Monthly ($mainCurrency)", style = 3))
            append(inlineStringCell("D$catHeaderRow", "Yearly ($mainCurrency)", style = 3))
            append("</row>")

            byCategory.forEachIndexed { idx, (category, count, catMonthly) ->
                val r = catHeaderRow + 1 + idx
                val isZebra = (idx % 2) == 1
                append("""<row r="$r" ht="22" customHeight="1">""")
                append(inlineStringCell("A$r", category, style = if (isZebra) 5 else 4))
                append(inlineStringCell("B$r", count.toString(), style = if (isZebra) 9 else 8))
                append(numberCell("C$r", catMonthly, style = if (isZebra) 7 else 6))
                append(numberCell("D$r", catMonthly * 12.0, style = if (isZebra) 7 else 6))
                append("</row>")            }

            val totalCatRow = catHeaderRow + 1 + byCategory.size
            append("""<row r="$totalCatRow" ht="25" customHeight="1">""")
            append(inlineStringCell("A$totalCatRow", "Total Active Recurring", style = 10))
            append(inlineStringCell("B$totalCatRow", activeRows.size.toString(), style = 10))
            append(numberCell("C$totalCatRow", monthlyTotal, style = 11))
            append(numberCell("D$totalCatRow", yearlyTotal, style = 11))
            append("</row>")

            append("</sheetData>")
            append("""<mergeCells count="2">""")
            append("""<mergeCell ref="A1:D1"/>""")
            append("""<mergeCell ref="A2:D2"/>""")
            append("""</mergeCells>""")
            append("</worksheet>")
        }
    }

    internal fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || (paint.measureText(text) <= maxWidth)) return text
        val ellipsis = "…"
        var end = text.length
        while ((end > 1) && (paint.measureText(text.substring(0, end) + ellipsis) > maxWidth)) {
            end--
        }
        return text.substring(0, end).trimEnd() + ellipsis
    }

    internal fun writeXlsxPackage(
        sheets: List<Pair<String, String>>,
        outputStream: OutputStream,
    ) {
        ZipOutputStream(outputStream).use { zip ->
            fun putEntry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            putEntry("[Content_Types].xml", buildContentTypesXml(sheets.size))
            putEntry("_rels/.rels", ROOT_RELS_XML)
            putEntry("xl/workbook.xml", buildWorkbookXml(sheets.map { it.first }))
            putEntry("xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
            putEntry("xl/styles.xml", STYLES_XML)
            sheets.forEachIndexed { index, (_, sheetXml) ->
                putEntry("xl/worksheets/sheet${index + 1}.xml", sheetXml)
            }
        }
    }

    internal fun colLetter(zeroBasedIndex: Int): String {
        var n = zeroBasedIndex
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    internal fun xmlEscape(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\n', '\r', '\t' -> sb.append(' ')
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }

    internal fun inlineStringCell(ref: String, value: String, style: Int): String {
        return """<c r="$ref" s="$style" t="inlineStr"><is><t>${xmlEscape(value)}</t></is></c>"""
    }

    internal fun numberCell(ref: String, value: Double, style: Int): String {
        val safe = if (value.isFinite()) value else 0.0
        return """<c r="$ref" s="$style" t="n"><v>${String.format(Locale.US, "%.2f", safe)}</v></c>"""
    }

    private fun buildContentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun buildWorkbookXml(sheetNames: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        sheetNames.forEachIndexed { index, rawName ->
            val cleanName = xmlEscape(rawName.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().take(31).ifBlank { "Sheet${index + 1}" })
            val sheetId = index + 1
            append("""<sheet name="$cleanName" sheetId="$sheetId" r:id="rId$sheetId"/>""")
        }
        append("""</sheets>""")
        append("""</workbook>""")
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="1">""" +
            """<numFmt numFmtId="164" formatCode="#,##0.00"/>""" +
            """</numFmts>""" +
            """<fonts count="5">""" +
            """<font><sz val="11"/><color rgb="FF1E293B"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="16"/><color rgb="FF1E3A8A"/><name val="Calibri"/></font>""" +
            """<font><i/><sz val="10"/><color rgb="FF64748B"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FF0F172A"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="8">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1E3A8A"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFEEF2FF"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFDCFCE7"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFFEF3C7"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="3">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border>""" +
            """<left style="thin"><color rgb="FFE2E8F0"/></left>""" +
            """<right style="thin"><color rgb="FFE2E8F0"/></right>""" +
            """<top style="thin"><color rgb="FFE2E8F0"/></top>""" +
            """<bottom style="thin"><color rgb="FFE2E8F0"/></bottom>""" +
            """<diagonal/>""" +
            """</border>""" +
            """<border>""" +
            """<left/><right/>""" +
            """<top style="thin"><color rgb="FF1E3A8A"/></top>""" +
            """<bottom style="medium"><color rgb="FF1E3A8A"/></bottom>""" +
            """<diagonal/>""" +
            """</border>""" +
            """</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="16">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="2" fillId="4" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="3" fillId="4" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="4" fillId="4" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="4" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="4" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="4" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """</styleSheet>"""
}
