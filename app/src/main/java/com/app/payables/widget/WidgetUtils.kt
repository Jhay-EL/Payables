package com.app.payables.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.theme.resolveAppColorScheme
import com.app.payables.util.AppLanguageManager
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.SettingsManager
import com.app.payables.util.storedColorToArgb
import com.app.payables.util.storedColorToComposeColor
import com.app.payables.work.WidgetRefreshWorker
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class WidgetPayablesFilter(val storageKey: String, val label: String) {
    All("all", "All"),
    ThisWeek("this_week", "This Week"),
    ThisMonth("this_month", "This Month");

    companion object {
        fun fromStoredValue(value: String?): WidgetPayablesFilter =
            entries.firstOrNull {
                it.storageKey.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true)
            } ?: All
    }
}

/**
 * Shared styling, calculation, formatting, and bitmap helpers for home-screen AppWidgets
 * and the Widget Settings live preview.
 */
object WidgetUtils {

    private const val TAG = "WidgetUtils"
    private const val MAX_DECODE_DIM_PX = 2560
    private const val MAX_WIDGET_BITMAP_BYTES = 750 * 1024
    private const val WIDGET_BG_CACHE_DIR = "widget_backgrounds"
    private const val MAX_CACHED_FILES_PER_ASPECT = 2
    const val ACTION_WIDGET_UPDATE = "com.app.payables.ACTION_WIDGET_UPDATE"
    const val ACTION_MIDNIGHT_WIDGET_REFRESH = "com.app.payables.ACTION_MIDNIGHT_WIDGET_REFRESH"
    const val EXTRA_PAYABLE_ID = "widget_payable_id"
    private val widgetUpdateMutex = Mutex()
    private val widgetProviderClasses: List<Class<out BasePayableWidgetProvider>> = listOf(
        PayableWidgetProvider::class.java,
        PayableWidgetProvider2x2::class.java,
        PayableWidgetProvider2x1::class.java,
    )

    data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

    data class PayableWithDueDate(
        val payable: Payable,
        val dueDate: LocalDate,
    )

    data class NextDueSummary(
        val payable: Payable?,
        val dueDate: LocalDate?,
        val daysUntil: Long?,
        val formattedAmount: String,
    )

    data class FourByTwoSummary(
        val formattedAmount: String,
        val primaryLabel: String,
        val count: Int,
        val countLabel: String,
        val upcomingPayables: List<PayableWithDueDate>,
    )

    fun hasAnyActiveWidgets(context: Context): Boolean {
        return try {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            widgetProviderClasses.any { providerClass ->
                appWidgetManager.getAppWidgetIds(ComponentName(context, providerClass)).isNotEmpty()
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun <T> withUpdateLock(block: suspend () -> T): T = widgetUpdateMutex.withLock { block() }

    suspend fun updateAllWidgetProviders(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val providers = listOf(
            PayableWidgetProvider(),
            PayableWidgetProvider2x2(),
            PayableWidgetProvider2x1(),
        )
        for (provider in providers) {
            val ids = appWidgetManager.getAppWidgetIds(ComponentName(context, provider::class.java))
            if (ids.isNotEmpty()) {
                provider.refreshWidgets(context, appWidgetManager, ids)
            }
        }
    }

    fun notifyAllWidgetsUpdated(context: Context) {
        if (!hasAnyActiveWidgets(context)) return
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)
        val intent = Intent(ACTION_WIDGET_UPDATE).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
        WidgetRefreshWorker.enqueueImmediate(context)
    }

    private fun isDarkThemeActive(context: Context, settings: SettingsManager): Boolean {
        return when (settings.getAppTheme()) {
            "Dark" -> true
            "Light" -> false
            else -> {
                val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMask == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun getResolvedTextColor(context: Context, settings: SettingsManager): Int {
        if (settings.hasWidgetTextColor()) {
            return storedColorToArgb(settings.getWidgetTextColor())
        }
        return resolveAppColorScheme(
            context = context,
            darkTheme = isDarkThemeActive(context, settings),
            colorPaletteMode = settings.getColorPaletteMode(),
            customSeedColor = storedColorToComposeColor(settings.getCustomPaletteColorArgb()),
        ).onSurface.toArgb()
    }

    fun getResolvedBackgroundColor(context: Context, settings: SettingsManager): Int {
        if (settings.hasWidgetBackgroundColor()) {
            return storedColorToArgb(settings.getWidgetBackgroundColor())
        }
        return resolveAppColorScheme(
            context = context,
            darkTheme = isDarkThemeActive(context, settings),
            colorPaletteMode = settings.getColorPaletteMode(),
            customSeedColor = storedColorToComposeColor(settings.getCustomPaletteColorArgb()),
        ).primaryContainer.toArgb()
    }

    fun withAlpha(argbColor: Int, alpha: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or (argbColor and 0x00FFFFFF)
    }

    fun applyBackgroundStyling(
        context: Context,
        views: RemoteViews,
        settings: SettingsManager,
        targetAspectRatio: Float? = null,
        targetWidthDp: Float = 250f,
    ) {
        val bgColor = getResolvedBackgroundColor(context, settings)
        val transparency = settings.getWidgetTransparency().coerceIn(0f, 1f)
        val bgImageUri = settings.getWidgetBackgroundImageUri()
        val blurDp = settings.getWidgetBackgroundBlur().coerceIn(0f, 25f)

        val alpha = ((1f - transparency) * 255f).roundToInt().coerceIn(0, 255)
        val opaqueBg = withAlpha(bgColor, 0xFF)

        // Tint the rounded-corner drawable rather than setting a square background behind it.
        views.setInt(R.id.widget_background_overlay, "setColorFilter", opaqueBg)
        views.setInt(R.id.widget_background_overlay, "setImageAlpha", alpha)

        if (bgImageUri.isNullOrBlank()) {
            clearCachedBackgroundFiles(context)
            views.setViewVisibility(R.id.widget_background_image, View.GONE)
            return
        }

        val contentUri = loadWidgetBackgroundContentUri(
            context = context,
            uriString = bgImageUri,
            blurDp = blurDp,
            targetAspectRatio = targetAspectRatio,
            targetWidthDp = targetWidthDp,
        )
        if (contentUri != null) {
            views.setViewVisibility(R.id.widget_background_image, View.VISIBLE)
            views.setImageViewUri(R.id.widget_background_image, contentUri)
            return
        }

        val bitmap = loadWidgetBackgroundBitmap(context, bgImageUri, blurDp, targetAspectRatio, targetWidthDp)
        if (bitmap != null) {
            views.setViewVisibility(R.id.widget_background_image, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_background_image, bitmap)
        } else {
            views.setViewVisibility(R.id.widget_background_image, View.GONE)
        }
    }

    fun buildUpcomingItemRemoteViews(
        context: Context,
        payable: Payable,
        dueDate: LocalDate,
        textColor: Int,
        categoryColorsByName: Map<String, Long>,
        today: LocalDate = LocalDate.now(),
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_payable_list_item)
        val daysUntil = ChronoUnit.DAYS.between(today, dueDate)

        views.setTextViewText(R.id.item_title, payable.title)
        views.setTextViewText(R.id.item_due, formatDueText(daysUntil, context = context))

        views.setTextColor(R.id.item_title, textColor)
        views.setTextColor(R.id.item_due, withAlpha(textColor, 0x80))

        val rawColor = categoryColorsByName[payable.category] ?: payable.colorValue
        views.setInt(R.id.item_dot, "setColorFilter", storedColorToArgb(rawColor))

        val fillInIntent = Intent().apply {
            putExtra(EXTRA_PAYABLE_ID, payable.id)
        }
        views.setOnClickFillInIntent(R.id.widget_list_item_root, fillInIntent)
        return views
    }

    /**
     * Converts a payable's active-cycle amount as of [today] to [mainCurrency] using cached [ratesByCode] first,
     * falling back to stored conversion only if it matches [mainCurrency]. Returns `null` if the payable
     * uses a foreign currency and no conversion rate is available yet.
     */
    fun convertPayableAmountOrNull(
        payable: Payable,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        today: LocalDate = LocalDate.now(),
    ): Double? {
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val activeLookupDate = if ((endDate != null) && today.isAfter(endDate)) endDate else today
        val activeEntry = if (payable.priceHistory.isNotEmpty()) {
            Payable.resolvePriceEntryForDate(
                date = activeLookupDate,
                fallbackAmount = payable.amount,
                fallbackCurrency = payable.currency,
                fallbackMainCurrency = payable.savedMainCurrency,
                fallbackExchangeRate = payable.savedExchangeRate,
                fallbackConvertedPrice = payable.savedConvertedPrice,
                priceHistory = payable.priceHistory,
            )
        } else {
            null
        }
        val sourceAmountStr = activeEntry?.amount ?: payable.amount
        val sourceCurrency = activeEntry?.currency ?: payable.currency
        val storedMain = if (activeEntry != null) activeEntry.savedMainCurrency else payable.savedMainCurrency
        val storedConverted = if (activeEntry != null) activeEntry.savedConvertedPrice else payable.savedConvertedPrice

        val originalAmount = sourceAmountStr.toDoubleOrNull() ?: 0.0
        val normalizedSource = sourceCurrency.trim().uppercase()
        val normalizedMain = mainCurrency.trim().uppercase()
        if (normalizedSource == normalizedMain) return originalAmount

        val live = Payable.resolveCurrencyConversion(
            amount = originalAmount,
            fromCurrency = normalizedSource,
            mainCurrency = normalizedMain,
            ratesByCode = ratesByCode,
        )
        if (live != null) return live.convertedPrice

        if ((storedMain?.trim()?.uppercase() == normalizedMain) && (storedConverted != null)) {
            return storedConverted
        }
        return null
    }

    /**
     * Converts a payable's active-cycle amount to [mainCurrency], returning `0.0` for unconverted
     * foreign payables so totals never mix currencies.
     */
    fun convertPayableAmount(
        payable: Payable,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        today: LocalDate = LocalDate.now(),
    ): Double = convertPayableAmountOrNull(payable, mainCurrency, ratesByCode, today) ?: 0.0

    fun calculateNextDueDate(
        payable: Payable,
        today: LocalDate = LocalDate.now(),
    ): LocalDate {
        val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        return Payable.resolveDisplayDueDate(
            billingDate = billingDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            endDate = endDate,
            today = today,
            paidThroughDate = paidThroughDate,
        )
    }

    fun sortPayablesByDueDate(
        payables: List<Payable>,
        today: LocalDate = LocalDate.now(),
    ): List<PayableWithDueDate> {
        return payables
            .map { PayableWithDueDate(it, calculateNextDueDate(it, today)) }
            .sortedWith(
                compareBy<PayableWithDueDate> { (_, dueDate) -> dueDate.toEpochDay() }
                    .thenBy { (payable) -> payable.title.lowercase(Locale.getDefault()) }
                    .thenBy { (payable) -> payable.id },
            )
    }

    private fun filterPayablesForWidget(
        sorted: List<PayableWithDueDate>,
        filter: WidgetPayablesFilter,
        today: LocalDate,
    ): List<PayableWithDueDate> = when (filter) {
        WidgetPayablesFilter.All -> sorted
        WidgetPayablesFilter.ThisWeek -> {
            val endOfWeek = today.plusDays(6)
            sorted.filter { (_, dueDate) -> !dueDate.isBefore(today) && !dueDate.isAfter(endOfWeek) }
        }
        WidgetPayablesFilter.ThisMonth -> {
            val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
            sorted.filter { (_, dueDate) -> !dueDate.isBefore(today) && !dueDate.isAfter(endOfMonth) }
        }
    }

    fun getUpcomingPayables(
        payables: List<Payable>,
        filter: WidgetPayablesFilter,
        today: LocalDate = LocalDate.now(),
    ): List<PayableWithDueDate> {
        val sorted = sortPayablesByDueDate(payables, today)
        return filterPayablesForWidget(sorted, filter, today)
    }

    fun getUpcomingPayables(
        payables: List<Payable>,
        showAllActive: Boolean,
        today: LocalDate = LocalDate.now(),
    ): List<PayableWithDueDate> = getUpcomingPayables(
        payables = payables,
        filter = if (showAllActive) WidgetPayablesFilter.All else WidgetPayablesFilter.ThisMonth,
        today = today,
    )

    fun formatAmount(
        currencyCode: String,
        amount: Double,
        locale: Locale = AppLanguageManager.getEffectiveLocale(),
    ): String {
        return CurrencyFormatter.formatCurrency(amount, currencyCode, locale)
    }

    fun buildNextDueSummary(
        payables: List<Payable>,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        today: LocalDate = LocalDate.now(),
    ): NextDueSummary {
        val next = sortPayablesByDueDate(payables, today).firstOrNull()
            ?: return NextDueSummary(
                payable = null,
                dueDate = null,
                daysUntil = null,
                formattedAmount = formatAmount(mainCurrency, 0.0),
            )
        val convertedAmount = convertPayableAmountOrNull(next.payable, mainCurrency, ratesByCode, today)
        val formattedNextAmount = if (convertedAmount != null) {
            formatAmount(mainCurrency, convertedAmount)
        } else {
            formatAmount(next.payable.currency, next.payable.amount.toDoubleOrNull() ?: 0.0)
        }
        val daysUntil = ChronoUnit.DAYS.between(today, next.dueDate)
        return NextDueSummary(
            payable = next.payable,
            dueDate = next.dueDate,
            daysUntil = daysUntil,
            formattedAmount = formattedNextAmount,
        )
    }

    fun buildFourByTwoSummary(
        payables: List<Payable>,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        showTomorrow: Boolean,
        today: LocalDate = LocalDate.now(),
        payablesFilter: WidgetPayablesFilter = if (showTomorrow) WidgetPayablesFilter.All else WidgetPayablesFilter.ThisMonth,
        context: Context? = null,
    ): FourByTwoSummary {
        val locCtx = context?.let { AppLanguageManager.localizedContext(it) }
        val activeLocale = AppLanguageManager.getEffectiveLocale(locCtx)
        val sorted = sortPayablesByDueDate(payables, today)
        val filteredPayables = filterPayablesForWidget(sorted, payablesFilter, today)
        val countLabel = when (payablesFilter) {
            WidgetPayablesFilter.All -> locCtx?.getString(R.string.widget_ui_total_active) ?: "Total Active"
            WidgetPayablesFilter.ThisWeek -> locCtx?.getString(R.string.widget_ui_filter_this_week) ?: "This Week"
            WidgetPayablesFilter.ThisMonth -> if (showTomorrow) {
                locCtx?.getString(R.string.widget_ui_filter_this_month) ?: "This Month"
            } else {
                locCtx?.getString(R.string.widget_ui_due_soon) ?: "Due Soon"
            }
        }

        return if (showTomorrow) {
            val nextDue = filteredPayables.firstOrNull()
            val formattedNext = if (nextDue == null) {
                formatAmount(mainCurrency, 0.0, activeLocale)
            } else {
                val converted = convertPayableAmountOrNull(nextDue.payable, mainCurrency, ratesByCode, today)
                if (converted != null) {
                    formatAmount(mainCurrency, converted, activeLocale)
                } else {
                    formatAmount(nextDue.payable.currency, nextDue.payable.amount.toDoubleOrNull() ?: 0.0, activeLocale)
                }
            }
            FourByTwoSummary(
                formattedAmount = formattedNext,
                primaryLabel = locCtx?.getString(R.string.widget_ui_next_due) ?: "Next Due",
                count = filteredPayables.size,
                countLabel = countLabel,
                upcomingPayables = filteredPayables,
            )
        } else {
            val totalFiltered = filteredPayables.sumOf { (payable) -> convertPayableAmount(payable, mainCurrency, ratesByCode, today) }
            val monthName = today.month.getDisplayName(TextStyle.FULL, activeLocale)
            val primaryLabel = when (payablesFilter) {
                WidgetPayablesFilter.All -> locCtx?.getString(R.string.widget_ui_all_active) ?: "All Active"
                WidgetPayablesFilter.ThisWeek -> locCtx?.getString(R.string.widget_ui_filter_this_week) ?: "This Week"
                WidgetPayablesFilter.ThisMonth -> "$monthName ${today.year}"
            }
            FourByTwoSummary(
                formattedAmount = formatAmount(mainCurrency, totalFiltered, activeLocale),
                primaryLabel = primaryLabel,
                count = filteredPayables.size,
                countLabel = countLabel,
                upcomingPayables = filteredPayables,
            )
        }
    }

    fun formatDueText(
        daysUntil: Long,
        withDuePrefix: Boolean = false,
        capitalizeUnit: Boolean = false,
        context: Context? = null,
    ): String {
        val locCtx = context?.let { AppLanguageManager.localizedContext(it) }
        if (locCtx != null) {
            return when {
                daysUntil < 0L -> locCtx.getString(R.string.widget_ui_overdue)
                daysUntil == 0L -> locCtx.getString(
                    if (withDuePrefix) R.string.widget_ui_due_today else R.string.widget_ui_today,
                )
                daysUntil == 1L -> locCtx.getString(
                    if (withDuePrefix) R.string.widget_ui_due_tomorrow else R.string.widget_ui_tomorrow,
                )
                daysUntil < 7L -> when {
                    withDuePrefix -> locCtx.getString(R.string.widget_ui_due_in_days, daysUntil.toInt())
                    capitalizeUnit -> locCtx.getString(R.string.widget_ui_days_count_cap, daysUntil.toInt())
                    else -> locCtx.getString(R.string.widget_ui_days_count, daysUntil.toInt())
                }
                daysUntil < 30L -> {
                    val weeks = (daysUntil / 7L).toInt()
                    when {
                        withDuePrefix && weeks == 1 -> locCtx.getString(R.string.widget_ui_due_in_week_one)
                        withDuePrefix -> locCtx.getString(R.string.widget_ui_due_in_weeks, weeks)
                        weeks == 1 && capitalizeUnit -> locCtx.getString(R.string.widget_ui_week_one_cap)
                        weeks == 1 -> locCtx.getString(R.string.widget_ui_week_one)
                        capitalizeUnit -> locCtx.getString(R.string.widget_ui_weeks_count_cap, weeks)
                        else -> locCtx.getString(R.string.widget_ui_weeks_count, weeks)
                    }
                }
                else -> {
                    val months = (daysUntil / 30L).toInt()
                    when {
                        withDuePrefix && months == 1 -> locCtx.getString(R.string.widget_ui_due_in_month_one)
                        withDuePrefix -> locCtx.getString(R.string.widget_ui_due_in_months, months)
                        months == 1 && capitalizeUnit -> locCtx.getString(R.string.widget_ui_month_one_cap)
                        months == 1 -> locCtx.getString(R.string.widget_ui_month_one)
                        capitalizeUnit -> locCtx.getString(R.string.widget_ui_months_count_cap, months)
                        else -> locCtx.getString(R.string.widget_ui_months_count, months)
                    }
                }
            }
        }
        val base = when {
            daysUntil < 0L -> "Overdue"
            daysUntil == 0L -> if (withDuePrefix) "Due today" else "Today"
            daysUntil == 1L -> if (withDuePrefix) "Due tomorrow" else "Tomorrow"
            daysUntil < 7L -> {
                val unit = if (capitalizeUnit) "Days" else "days"
                if (withDuePrefix) "Due in $daysUntil days" else "$daysUntil $unit"
            }
            daysUntil < 30L -> {
                val weeks = daysUntil / 7L
                val unit = when {
                    (weeks == 1L) && capitalizeUnit -> "Week"
                    weeks == 1L -> "week"
                    capitalizeUnit -> "Weeks"
                    else -> "weeks"
                }
                if (withDuePrefix) "Due in $weeks ${unit.lowercase()}" else "$weeks $unit"
            }
            else -> {
                val months = daysUntil / 30L
                val unit = when {
                    (months == 1L) && capitalizeUnit -> "Month"
                    months == 1L -> "month"
                    capitalizeUnit -> "Months"
                    else -> "months"
                }
                if (withDuePrefix) "Due in $months ${unit.lowercase()}" else "$months $unit"
            }
        }
        return base
    }

    fun computeCenterCropRect(srcWidth: Int, srcHeight: Int, targetAspectRatio: Float): CropRect {
        if ((srcWidth <= 0) || (srcHeight <= 0) || (targetAspectRatio <= 0f)) {
            return CropRect(0, 0, srcWidth.coerceAtLeast(1), srcHeight.coerceAtLeast(1))
        }
        val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
        return if (srcAspect > targetAspectRatio) {
            val cropWidth = (srcHeight * targetAspectRatio).roundToInt().coerceIn(1, srcWidth)
            val left = ((srcWidth - cropWidth) / 2).coerceAtLeast(0)
            CropRect(left, 0, cropWidth, srcHeight)
        } else {
            val cropHeight = (srcWidth / targetAspectRatio).roundToInt().coerceIn(1, srcHeight)
            val top = ((srcHeight - cropHeight) / 2).coerceAtLeast(0)
            CropRect(0, top, srcWidth, cropHeight)
        }
    }

    fun computeTargetBitmapDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxPixels: Int,
        maxWidthPx: Int,
    ): Pair<Int, Int> {
        val safeW = srcWidth.coerceAtLeast(1)
        val safeH = srcHeight.coerceAtLeast(1)
        val safeMaxPixels = maxPixels.coerceAtLeast(1)
        val safeMaxWidth = maxWidthPx.coerceAtLeast(1)

        var scale = 1.0
        if (safeW > safeMaxWidth) {
            scale = min(scale, safeMaxWidth.toDouble() / safeW.toDouble())
        }
        val totalPixels = safeW.toDouble() * safeH.toDouble()
        if (totalPixels * scale * scale > safeMaxPixels.toDouble()) {
            scale = min(scale, sqrt(safeMaxPixels.toDouble() / totalPixels))
        }

        val targetW = (safeW * scale).toInt().coerceIn(1, safeW)
        val targetH = (safeH * scale).toInt().coerceIn(1, safeH)
        return targetW to targetH
    }

    fun computeInSampleSizeForRegion(
        regionWidth: Int,
        regionHeight: Int,
        fullWidth: Int,
        fullHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        maxDecodeDim: Int = MAX_DECODE_DIM_PX,
    ): Int {
        var sampleSize = 1
        while (max(fullWidth / sampleSize, fullHeight / sampleSize) > maxDecodeDim) {
            sampleSize *= 2
        }
        while (
            ((regionWidth / (sampleSize * 2)) >= reqWidth) &&
            ((regionHeight / (sampleSize * 2)) >= reqHeight)
        ) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun isOrientationSwappingDimensions(orientation: Int): Boolean {
        return (orientation == ExifInterface.ORIENTATION_ROTATE_90) ||
            (orientation == ExifInterface.ORIENTATION_ROTATE_270) ||
            (orientation == ExifInterface.ORIENTATION_TRANSPOSE) ||
            (orientation == ExifInterface.ORIENTATION_TRANSVERSE)
    }

    private fun loadWidgetBackgroundContentUri(
        context: Context,
        uriString: String,
        blurDp: Float,
        targetAspectRatio: Float?,
        targetWidthDp: Float,
    ): Uri? {
        return try {
            val launcherPackages = queryHomeLauncherPackages(context)
            if (launcherPackages.isEmpty()) return null

            val displayWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(1080)
            val widthRatio = (targetWidthDp / 250f).coerceIn(0.65f, 1.0f)
            val targetMaxWidthPx = (displayWidthPx * widthRatio).roundToInt().coerceIn(720, 1600)
            val aspectTag = targetAspectRatio?.let { "${(it * 10).roundToInt()}" } ?: "auto"
            val blurBucket = (blurDp * 10f).roundToInt()
            val cacheKey = "$uriString|$blurBucket|$aspectTag|$targetMaxWidthPx|${Build.VERSION.SDK_INT >= Build.VERSION_CODES.S}"
            val cacheHash = shortSha256(cacheKey)

            // Persist rendered backgrounds under filesDir so OS/Device Care cache cleaners don't purge them
            val cacheDir = File(context.filesDir, WIDGET_BG_CACHE_DIR).apply { mkdirs() }
            val existingFile = cacheDir.listFiles { file ->
                file.isFile &&
                    (file.length() > 0L) &&
                    file.name.startsWith("widget_bg_${aspectTag}_${cacheHash}.")
            }?.firstOrNull()

            val targetFile = if (existingFile != null) {
                existingFile
            } else {
                val rendered = renderProcessedBackgroundBitmap(
                    context = context,
                    uriString = uriString,
                    blurDp = blurDp,
                    targetAspectRatio = targetAspectRatio,
                    targetWidthDp = targetWidthDp,
                    maxPixels = targetMaxWidthPx * targetMaxWidthPx,
                    maxWidthPx = targetMaxWidthPx,
                    useRgb565 = false,
                ) ?: return null

                val usePng = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) || rendered.hasAlpha()
                val ext = if (usePng) "png" else "jpg"
                val destFile = File(cacheDir, "widget_bg_${aspectTag}_$cacheHash.$ext")
                val tmpFile = File(cacheDir, "widget_bg_${aspectTag}_$cacheHash.${System.nanoTime()}.tmp")

                try {
                    tmpFile.outputStream().use { output ->
                        val format = if (usePng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                        val quality = if (usePng) 100 else 95
                        if (!rendered.compress(format, quality, output)) {
                            return null
                        }
                    }
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                } finally {
                    rendered.recycle()
                    if (tmpFile.exists()) tmpFile.delete()
                }

                pruneOldCachedBackgroundFiles(cacheDir, aspectTag, keepFile = destFile)
                destFile
            }

            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, targetFile)
            val grantedLauncher = grantUriPermissionToPackages(context, contentUri, launcherPackages)
            grantUriPermissionToPackages(context, contentUri, listOf("com.android.systemui"))
            if (grantedLauncher) contentUri else null
        } catch (e: Exception) {
            Log.w(TAG, "Unable to prepare FileProvider background URI: ${e.message}")
            null
        }
    }

    private fun queryHomeLauncherPackages(context: Context): Set<String> {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                homeIntent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(homeIntent, 0)
        }
        return resolveInfos.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private fun grantUriPermissionToPackages(context: Context, uri: Uri, packages: Collection<String>): Boolean {
        var grantedAny = false
        for (pkg in packages) {
            try {
                context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                grantedAny = true
            } catch (_: Exception) {
                // Ignore missing system packages (e.g., if SystemUI isn't the host)
            }
        }
        return grantedAny
    }

    private fun clearCachedBackgroundFiles(context: Context) {
        listOf(
            File(context.filesDir, WIDGET_BG_CACHE_DIR),
            File(context.cacheDir, WIDGET_BG_CACHE_DIR),
        ).forEach { dir ->
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun pruneOldCachedBackgroundFiles(cacheDir: File, aspectTag: String, keepFile: File) {
        val prefix = "widget_bg_${aspectTag}_"
        val olderFiles = cacheDir.listFiles { file ->
            file.isFile &&
                file.name.startsWith(prefix) &&
                !file.name.endsWith(".tmp") &&
                (file.name != keepFile.name)
        }?.sortedByDescending { it.lastModified() } ?: return

        // Keep at most 1 previous file in addition to keepFile so in-flight RemoteViews binds don't race.
        olderFiles.drop((MAX_CACHED_FILES_PER_ASPECT - 1).coerceAtLeast(0)).forEach { it.delete() }
    }

    private fun shortSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun loadWidgetBackgroundBitmap(
        context: Context,
        uriString: String,
        blurDp: Float,
        targetAspectRatio: Float?,
        targetWidthDp: Float,
    ): Bitmap? {
        val useRgb565 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val bytesPerPixel = if (useRgb565) 2 else 4
        val maxPixels = MAX_WIDGET_BITMAP_BYTES / bytesPerPixel
        val displayWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(480)
        return renderProcessedBackgroundBitmap(
            context = context,
            uriString = uriString,
            blurDp = blurDp,
            targetAspectRatio = targetAspectRatio,
            targetWidthDp = targetWidthDp,
            maxPixels = maxPixels,
            maxWidthPx = displayWidthPx,
            useRgb565 = useRgb565,
        )
    }

    private fun renderProcessedBackgroundBitmap(
        context: Context,
        uriString: String,
        blurDp: Float,
        targetAspectRatio: Float?,
        targetWidthDp: Float,
        maxPixels: Int,
        maxWidthPx: Int,
        useRgb565: Boolean,
    ): Bitmap? {
        return try {
            val uri = uriString.toUri()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openUriStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if ((bounds.outWidth <= 0) || (bounds.outHeight <= 0)) return null

            val exifOrientation = readExifOrientation(context, uri)
            val swapsAxes = isOrientationSwappingDimensions(exifOrientation)
            val rawOrientedW = if (swapsAxes) bounds.outHeight else bounds.outWidth
            val rawOrientedH = if (swapsAxes) bounds.outWidth else bounds.outHeight

            val rawCrop = if ((targetAspectRatio != null) && (targetAspectRatio > 0f)) {
                computeCenterCropRect(rawOrientedW, rawOrientedH, targetAspectRatio)
            } else {
                CropRect(0, 0, rawOrientedW, rawOrientedH)
            }

            val (reqW, reqH) = computeTargetBitmapDimensions(
                srcWidth = rawCrop.width,
                srcHeight = rawCrop.height,
                maxPixels = maxPixels,
                maxWidthPx = maxWidthPx,
            )

            val sampleSize = computeInSampleSizeForRegion(
                regionWidth = rawCrop.width,
                regionHeight = rawCrop.height,
                fullWidth = bounds.outWidth,
                fullHeight = bounds.outHeight,
                reqWidth = reqW,
                reqHeight = reqH,
            )

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = openUriStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val oriented = applyExifOrientation(decoded, exifOrientation).also {
                if (it !== decoded) decoded.recycle()
            }

            val cropped = if ((targetAspectRatio != null) && (targetAspectRatio > 0f)) {
                val rect = computeCenterCropRect(oriented.width, oriented.height, targetAspectRatio)
                if ((rect.width != oriented.width) || (rect.height != oriented.height)) {
                    Bitmap.createBitmap(oriented, rect.left, rect.top, rect.width, rect.height).also {
                        if (it !== oriented) oriented.recycle()
                    }
                } else {
                    oriented
                }
            } else {
                oriented
            }

            val (finalW, finalH) = computeTargetBitmapDimensions(
                srcWidth = cropped.width,
                srcHeight = cropped.height,
                maxPixels = maxPixels,
                maxWidthPx = maxWidthPx,
            )
            val resized = if ((cropped.width != finalW) || (cropped.height != finalH)) {
                cropped.scale(finalW, finalH).also {
                    if (it !== cropped) cropped.recycle()
                }
            } else {
                cropped
            }

            val blurred = if (blurDp > 0.5f) {
                fastDownscaleBlur(resized, blurDp).also {
                    if (it !== resized) resized.recycle()
                }
            } else {
                resized
            }

            if (useRgb565) {
                convertToDitheredRgb565(blurred).also {
                    if (it !== blurred) blurred.recycle()
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurred
            } else {
                val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                val targetCornerPx = context.resources.getDimension(R.dimen.widget_corner_radius)
                val widthPx = (targetWidthDp * density).coerceAtLeast(1f)
                val maxCornerPx = min(blurred.width, blurred.height) / 2f
                val scaledCornerPx = (targetCornerPx * (blurred.width.toFloat() / widthPx)).coerceIn(0f, maxCornerPx)

                roundCorners(blurred, scaledCornerPx).also {
                    if (it !== blurred) blurred.recycle()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load widget background image: ${e.message}")
            null
        }
    }

    private fun convertToDitheredRgb565(source: Bitmap): Bitmap {
        val output = createBitmap(source.width, source.height, Bitmap.Config.RGB_565)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val rect = Rect(0, 0, source.width, source.height)
        canvas.drawBitmap(source, rect, rect, paint)
        return output
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            openUriStream(context, uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun openUriStream(context: Context, uri: Uri) = when (uri.scheme) {
        null, "file" -> uri.path?.let { path ->
            val file = File(path)
            if (file.exists()) file.inputStream() else null
        }
        else -> context.contentResolver.openInputStream(uri)
    }

    /**
     * Produces a smooth blur without RenderScript by downscaling proportionally to blurDp
     * and upscaling back with bilinear filtering.
     */
    private fun fastDownscaleBlur(source: Bitmap, blurDp: Float): Bitmap {
        val factor = (1f + (blurDp / 2.5f)).coerceIn(1.2f, 12f)
        val smallW = (source.width / factor).roundToInt().coerceAtLeast(8)
        val smallH = (source.height / factor).roundToInt().coerceAtLeast(8)
        val downscaled = source.scale(smallW, smallH)
        val upscaled = downscaled.scale(source.width, source.height)
        if (downscaled !== upscaled) downscaled.recycle()
        return upscaled
    }

    private fun roundCorners(source: Bitmap, radiusPx: Float): Bitmap {
        val output = createBitmap(source.width, source.height)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
