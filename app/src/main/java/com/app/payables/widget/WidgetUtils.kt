package com.app.payables.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.theme.resolveAppColorScheme
import com.app.payables.util.SettingsManager
import com.app.payables.util.storedColorToArgb
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared styling, calculation, formatting, and bitmap helpers for home-screen AppWidgets
 * and the Widget Settings live preview.
 */
object WidgetUtils {

    private const val TAG = "WidgetUtils"
    private const val MAX_WIDGET_BG_DIM_PX = 480
    const val ACTION_WIDGET_UPDATE = "com.app.payables.ACTION_WIDGET_UPDATE"

    data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

    data class PayableWithDueDate(
        val payable: Payable,
        val dueDate: LocalDate
    )

    data class NextDueSummary(
        val payable: Payable?,
        val dueDate: LocalDate?,
        val daysUntil: Long?,
        val formattedAmount: String
    )

    data class FourByTwoSummary(
        val formattedAmount: String,
        val primaryLabel: String,
        val count: Int,
        val countLabel: String,
        val upcomingPayables: List<PayableWithDueDate>
    )

    fun notifyAllWidgetsUpdated(context: Context) {
        val intent = Intent(ACTION_WIDGET_UPDATE).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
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

    fun getResolvedTextColor(settings: SettingsManager): Int {
        return storedColorToArgb(settings.getWidgetTextColor())
    }

    fun getResolvedTextColor(context: Context, settings: SettingsManager): Int {
        if (settings.hasWidgetTextColor()) {
            return storedColorToArgb(settings.getWidgetTextColor())
        }
        return resolveAppColorScheme(
            context = context,
            darkTheme = isDarkThemeActive(context, settings),
            useDynamicColor = settings.isDynamicColorEnabled()
        ).onSurface.toArgb()
    }

    fun getResolvedBackgroundColor(settings: SettingsManager): Int {
        return storedColorToArgb(settings.getWidgetBackgroundColor())
    }

    fun getResolvedBackgroundColor(context: Context, settings: SettingsManager): Int {
        if (settings.hasWidgetBackgroundColor()) {
            return storedColorToArgb(settings.getWidgetBackgroundColor())
        }
        return resolveAppColorScheme(
            context = context,
            darkTheme = isDarkThemeActive(context, settings),
            useDynamicColor = settings.isDynamicColorEnabled()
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
        targetWidthDp: Float = 250f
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

        val bitmap = if (!bgImageUri.isNullOrBlank()) {
            loadWidgetBackgroundBitmap(context, bgImageUri, blurDp, targetAspectRatio, targetWidthDp)
        } else {
            null
        }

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
        today: LocalDate = LocalDate.now()
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_payable_list_item)
        val daysUntil = ChronoUnit.DAYS.between(today, dueDate)

        views.setTextViewText(R.id.item_title, payable.title)
        views.setTextViewText(R.id.item_due, formatDueText(daysUntil))

        views.setTextColor(R.id.item_title, textColor)
        views.setTextColor(R.id.item_due, withAlpha(textColor, 0x80))

        val rawColor = categoryColorsByName[payable.category] ?: payable.colorValue
        views.setInt(R.id.item_dot, "setColorFilter", storedColorToArgb(rawColor))
        return views
    }

    fun getCurrencySymbol(currencyCode: String): String {
        return try {
            Currency.getInstance(currencyCode).symbol
        } catch (_: Exception) {
            currencyCode
        }
    }

    /**
     * Converts a payable's amount to [mainCurrency] using cached [ratesByCode] first,
     * falling back to stored conversion only if it matches [mainCurrency].
     */
    fun convertPayableAmount(
        payable: Payable,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>
    ): Double {
        val originalAmount = payable.amount.toDoubleOrNull() ?: 0.0
        if (payable.currency == mainCurrency) return originalAmount

        val fromEntry = ratesByCode[payable.currency]
        val toEntry = ratesByCode[mainCurrency]
        if (fromEntry != null && fromEntry.rate > 0.0) {
            if (fromEntry.baseCurrency == mainCurrency) {
                return originalAmount / fromEntry.rate
            }
            if (toEntry != null && toEntry.baseCurrency == fromEntry.baseCurrency && toEntry.rate > 0.0) {
                return originalAmount * (toEntry.rate / fromEntry.rate)
            }
        }
        if (toEntry != null && toEntry.baseCurrency == payable.currency && toEntry.rate > 0.0) {
            return originalAmount * toEntry.rate
        }

        if (payable.savedMainCurrency == mainCurrency && payable.savedConvertedPrice != null) {
            return payable.savedConvertedPrice
        }
        return originalAmount
    }

    fun calculateNextDueDate(payable: Payable): LocalDate {
        val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        return Payable.calculateNextDueDate(billingDate, payable.billingCycle, payable.isRecurring)
    }

    fun sortPayablesByDueDate(payables: List<Payable>): List<PayableWithDueDate> {
        return payables
            .map { PayableWithDueDate(it, calculateNextDueDate(it)) }
            .sortedWith(
                compareBy<PayableWithDueDate> { it.dueDate.toEpochDay() }
                    .thenBy { it.payable.title.lowercase(Locale.getDefault()) }
                    .thenBy { it.payable.id }
            )
    }

    fun getUpcomingPayables(
        payables: List<Payable>,
        showAllActive: Boolean,
        today: LocalDate = LocalDate.now()
    ): List<PayableWithDueDate> {
        val sorted = sortPayablesByDueDate(payables)
        if (showAllActive) return sorted
        val monthEnd = today.plusMonths(1)
        return sorted.filter { !it.dueDate.isBefore(today) && it.dueDate.isBefore(monthEnd) }
    }

    fun formatAmount(currencyCode: String, amount: Double): String {
        val symbol = getCurrencySymbol(currencyCode)
        return "$symbol ${String.format(Locale.getDefault(), "%.2f", amount)}"
    }

    fun buildNextDueSummary(
        payables: List<Payable>,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        today: LocalDate = LocalDate.now()
    ): NextDueSummary {
        val next = sortPayablesByDueDate(payables).firstOrNull()
            ?: return NextDueSummary(
                payable = null,
                dueDate = null,
                daysUntil = null,
                formattedAmount = formatAmount(mainCurrency, 0.0)
            )
        val convertedAmount = convertPayableAmount(next.payable, mainCurrency, ratesByCode)
        val daysUntil = ChronoUnit.DAYS.between(today, next.dueDate)
        return NextDueSummary(
            payable = next.payable,
            dueDate = next.dueDate,
            daysUntil = daysUntil,
            formattedAmount = formatAmount(mainCurrency, convertedAmount)
        )
    }

    fun buildFourByTwoSummary(
        payables: List<Payable>,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        showTomorrow: Boolean,
        today: LocalDate = LocalDate.now()
    ): FourByTwoSummary {
        val sorted = sortPayablesByDueDate(payables)
        val monthEnd = today.plusMonths(1)
        val dueSoonPayables = sorted.filter { !it.dueDate.isBefore(today) && it.dueDate.isBefore(monthEnd) }

        return if (showTomorrow) {
            val nextDue = sorted.firstOrNull()
            val amount = nextDue?.let { convertPayableAmount(it.payable, mainCurrency, ratesByCode) } ?: 0.0
            FourByTwoSummary(
                formattedAmount = formatAmount(mainCurrency, amount),
                primaryLabel = "Next Due",
                count = sorted.size,
                countLabel = "Total Active",
                upcomingPayables = sorted
            )
        } else {
            val totalDueSoon = dueSoonPayables.sumOf { convertPayableAmount(it.payable, mainCurrency, ratesByCode) }
            val monthName = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
            FourByTwoSummary(
                formattedAmount = formatAmount(mainCurrency, totalDueSoon),
                primaryLabel = "$monthName ${today.year}",
                count = dueSoonPayables.size,
                countLabel = "Due Soon",
                upcomingPayables = dueSoonPayables
            )
        }
    }

    fun formatDueText(daysUntil: Long, withDuePrefix: Boolean = false, capitalizeUnit: Boolean = false): String {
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
                    weeks == 1L && capitalizeUnit -> "Week"
                    weeks == 1L -> "week"
                    capitalizeUnit -> "Weeks"
                    else -> "weeks"
                }
                if (withDuePrefix) "Due in $weeks ${unit.lowercase()}" else "$weeks $unit"
            }
            else -> {
                val months = daysUntil / 30L
                val unit = when {
                    months == 1L && capitalizeUnit -> "Month"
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
        if (srcWidth <= 0 || srcHeight <= 0 || targetAspectRatio <= 0f) {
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

    private fun loadWidgetBackgroundBitmap(
        context: Context,
        uriString: String,
        blurDp: Float,
        targetAspectRatio: Float?,
        targetWidthDp: Float
    ): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openUriStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > MAX_WIDGET_BG_DIM_PX) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = openUriStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val exifOrientation = readExifOrientation(context, uri)
            val oriented = applyExifOrientation(decoded, exifOrientation).also {
                if (it !== decoded) decoded.recycle()
            }

            val cropped = if (targetAspectRatio != null && targetAspectRatio > 0f) {
                val rect = computeCenterCropRect(oriented.width, oriented.height, targetAspectRatio)
                if (rect.width != oriented.width || rect.height != oriented.height) {
                    Bitmap.createBitmap(oriented, rect.left, rect.top, rect.width, rect.height).also {
                        if (it !== oriented) oriented.recycle()
                    }
                } else {
                    oriented
                }
            } else {
                oriented
            }

            val blurred = if (blurDp > 0.5f) {
                fastDownscaleBlur(cropped, blurDp).also {
                    if (it !== cropped) cropped.recycle()
                }
            } else {
                cropped
            }

            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            val targetCornerPx = context.resources.getDimension(R.dimen.widget_corner_radius)
            val widthPx = (targetWidthDp * density).coerceAtLeast(1f)
            val maxCornerPx = min(blurred.width, blurred.height) / 2f
            val scaledCornerPx = (targetCornerPx * (blurred.width.toFloat() / widthPx)).coerceIn(0f, maxCornerPx)

            roundCorners(blurred, scaledCornerPx).also {
                if (it !== blurred) blurred.recycle()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load widget background image: ${e.message}")
            null
        }
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            openUriStream(context, uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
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
        val downscaled = Bitmap.createScaledBitmap(source, smallW, smallH, true)
        val upscaled = Bitmap.createScaledBitmap(downscaled, source.width, source.height, true)
        if (downscaled !== upscaled) downscaled.recycle()
        return upscaled
    }

    private fun roundCorners(source: Bitmap, radiusPx: Float): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
