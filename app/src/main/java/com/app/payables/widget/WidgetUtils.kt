package com.app.payables.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.util.SettingsManager
import com.app.payables.util.storedColorToArgb
import java.io.File
import java.util.Currency
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared styling, formatting, and bitmap helpers for home-screen AppWidgets.
 */
object WidgetUtils {

    private const val TAG = "WidgetUtils"
    private const val MAX_WIDGET_BG_DIM_PX = 480
    private const val WIDGET_CORNER_RADIUS_DP = 24f

    fun getResolvedTextColor(settings: SettingsManager): Int {
        return storedColorToArgb(settings.getWidgetTextColor())
    }

    fun getResolvedBackgroundColor(settings: SettingsManager): Int {
        return storedColorToArgb(settings.getWidgetBackgroundColor())
    }

    fun withAlpha(argbColor: Int, alpha: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or (argbColor and 0x00FFFFFF)
    }

    fun applyBackgroundStyling(
        context: Context,
        views: RemoteViews,
        settings: SettingsManager
    ) {
        val bgColor = getResolvedBackgroundColor(settings)
        val transparency = settings.getWidgetTransparency().coerceIn(0f, 1f)
        val bgImageUri = settings.getWidgetBackgroundImageUri()
        val blurDp = settings.getWidgetBackgroundBlur().coerceIn(0f, 25f)

        val alpha = ((1f - transparency) * 255f).roundToInt().coerceIn(0, 255)
        val opaqueBg = withAlpha(bgColor, 0xFF)

        // Tint the rounded-corner drawable rather than setting a square background behind it.
        views.setInt(R.id.widget_background_overlay, "setColorFilter", opaqueBg)
        views.setInt(R.id.widget_background_overlay, "setImageAlpha", alpha)

        val bitmap = if (!bgImageUri.isNullOrBlank()) {
            loadWidgetBackgroundBitmap(context, bgImageUri, blurDp)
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
        if (fromEntry != null && fromEntry.rate > 0.0) {
            if (fromEntry.baseCurrency == mainCurrency) {
                return originalAmount / fromEntry.rate
            }
            val toEntry = ratesByCode[mainCurrency]
            if (toEntry != null && toEntry.baseCurrency == fromEntry.baseCurrency && toEntry.rate > 0.0) {
                return originalAmount * (toEntry.rate / fromEntry.rate)
            }
        }

        if (payable.savedMainCurrency == mainCurrency && payable.savedConvertedPrice != null) {
            return payable.savedConvertedPrice
        }
        return originalAmount
    }

    fun formatDueText(daysUntil: Long, withDuePrefix: Boolean = false, capitalizeUnit: Boolean = false): String {
        val base = when {
            daysUntil <= 0L -> if (withDuePrefix) "Due today" else "Today"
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

    private fun loadWidgetBackgroundBitmap(context: Context, uriString: String, blurDp: Float): Bitmap? {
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

            val blurred = if (blurDp > 0.5f) {
                fastDownscaleBlur(decoded, blurDp).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val cornerPx = WIDGET_CORNER_RADIUS_DP * context.resources.displayMetrics.density
            roundCorners(blurred, cornerPx).also {
                if (it !== blurred) blurred.recycle()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load widget background image: ${e.message}")
            null
        }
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
