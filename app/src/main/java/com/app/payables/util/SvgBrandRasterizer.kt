package com.app.payables.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.util.LruCache
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.net.toUri
import com.app.payables.data.ImportedIconsStore
import com.caverock.androidsvg.PreserveAspectRatio
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class SvgBitmapContrastTone {
    Default,
    LightPlate,
    DarkPlate,
}

/**
 * Lightweight native Android SVG rasterizer backed by AndroidSVG (`com.caverock:androidsvg-aar`).
 * Renders bundled/overlay theSVG vectors into crisp transparent bitmaps for grid previews
 * and high-resolution 512×512 PNG files saved in `filesDir/brand_logos/`.
 */
object SvgBrandRasterizer {
    private const val TAG = "SvgBrandRasterizer"
    private const val PREVIEW_CACHE_MAX_BYTES = 16 * 1024 * 1024

    private val currentColorRegex = Regex("currentColor", RegexOption.IGNORE_CASE)
    private val emWidthRegex = Regex("""\bwidth\s*=\s*"[0-9.]+em"""", RegexOption.IGNORE_CASE)
    private val emHeightRegex = Regex("""\bheight\s*=\s*"[0-9.]+em"""", RegexOption.IGNORE_CASE)

    private val previewCache = object : LruCache<String, Bitmap>(PREVIEW_CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    fun getCachedPreview(
        cacheKey: String,
        pixelSize: Int = 128,
        currentColorHex: String? = null,
    ): Bitmap? {
        val fullKey = makeCacheKey(cacheKey, pixelSize, currentColorHex)
        return synchronized(previewCache) {
            previewCache.get(fullKey)?.takeUnless { it.isRecycled }
        }
    }

    fun clearPreviewCache() {
        synchronized(previewCache) {
            previewCache.evictAll()
        }
    }

    suspend fun renderPreviewBitmap(
        svgString: String,
        cacheKey: String,
        pixelSize: Int = 128,
        currentColorHex: String? = null,
    ): Bitmap? {
        val fullKey = makeCacheKey(cacheKey, pixelSize, currentColorHex)
        synchronized(previewCache) {
            previewCache.get(fullKey)?.takeUnless { it.isRecycled }?.let { return it }
        }

        val bitmap = withContext(Dispatchers.Default) {
            rasterizeToBitmap(
                svgString = svgString,
                pixelSize = pixelSize,
                currentColorHex = currentColorHex,
            )
        } ?: return null

        synchronized(previewCache) {
            previewCache.put(fullKey, bitmap)
        }
        return bitmap
    }

    /**
     * Rasterizes an SVG string at 512×512 PNG into `filesDir/brand_logos/`, registers it in
     * [ImportedIconsStore] along with its brand hex colors, and returns the saved absolute file path.
     */
    suspend fun rasterizeAndSaveLogo(
        context: Context,
        svgString: String,
        brandTitle: String,
        brandColorHexes: List<String> = emptyList(),
        monoColorHex: String? = null,
        pixelSize: Int = 512,
    ): String? = withContext(Dispatchers.IO) {
        val bitmap = rasterizeToBitmap(
            svgString = svgString,
            pixelSize = pixelSize,
            currentColorHex = monoColorHex,
        ) ?: return@withContext null

        try {
            val safeName = brandTitle.trim()
                .lowercase()
                .replace(" ", "_")
                .replace(Regex("[^a-z0-9_]"), "")
                .ifEmpty { "brand" }
            val fileName = "${safeName}_${System.currentTimeMillis()}.png"
            val iconsDir = File(context.filesDir, "brand_logos").apply { mkdirs() }
            val file = File(iconsDir, fileName)

            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            ImportedIconsStore.addIcon(
                context = context,
                uriString = file.toUri().toString(),
                brandColorHexes = brandColorHexes,
            )
            file.absolutePath
        } catch (e: Exception) {
            safeLogError("Failed to save rasterized SVG logo: ${e.message}", e)
            null
        } finally {
            bitmap.recycle()
        }
    }

    internal fun rasterizeToBitmap(
        svgString: String,
        pixelSize: Int = 512,
        currentColorHex: String? = null,
    ): Bitmap? {
        val clampedSize = pixelSize.coerceIn(32, 1024)
        val prepared = prepareSvgString(svgString, currentColorHex)

        return try {
            val svg = SVG.getFromString(prepared)

            // Ensure viewBox exists for consistent scaling across icons that only specify width/height
            val viewBox = svg.documentViewBox
            val docWidth = svg.documentWidth
            val docHeight = svg.documentHeight
            if (viewBox == null && docWidth > 0f && docHeight > 0f) {
                svg.setDocumentViewBox(0f, 0f, docWidth, docHeight)
            }

            // Compute fitted aspect-preserving viewport with 5% inner breathing room (90% fill)
            val inset = clampedSize * 0.05f
            val innerSize = clampedSize - inset * 2f
            val aspect = when {
                viewBox != null && viewBox.width() > 0f && viewBox.height() > 0f ->
                    viewBox.width() / viewBox.height()
                docWidth > 0f && docHeight > 0f -> docWidth / docHeight
                else -> 1f
            }

            val targetWidth: Float
            val targetHeight: Float
            if (aspect >= 1f) {
                targetWidth = innerSize
                targetHeight = (innerSize / aspect).coerceAtLeast(1f)
            } else {
                targetHeight = innerSize
                targetWidth = (innerSize * aspect).coerceAtLeast(1f)
            }

            val left = (clampedSize - targetWidth) / 2f
            val top = (clampedSize - targetHeight) / 2f

            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            svg.documentPreserveAspectRatio = PreserveAspectRatio.LETTERBOX

            val renderOptions = RenderOptions.create()
                .viewPort(left, top, targetWidth, targetHeight)
            val resolvedColor = currentColorHex ?: "#111111"
            renderOptions.css("svg { color: $resolvedColor; }")

            val bitmap = createBitmap(clampedSize, clampedSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            svg.renderToCanvas(canvas, renderOptions)
            bitmap
        } catch (e: Exception) {
            safeLogError("Failed to rasterize SVG: ${e.message}", e)
            null
        }
    }

    /**
     * Analyzes pixel brightness on a rendered transparent bitmap to decide if a
     * contrasting light or dark backing plate is needed for legibility.
     */
    fun analyzeBitmapContrast(bitmap: Bitmap, isDarkTheme: Boolean): SvgBitmapContrastTone {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return SvgBitmapContrastTone.Default
        }
        return try {
            val step = (maxOf(bitmap.width, bitmap.height) / 32).coerceAtLeast(1)
            var totalSamples = 0
            var transparentCount = 0
            var visibleCount = 0
            var darkNeutralCount = 0
            var lightNeutralCount = 0

            var y = 0
            while (y < bitmap.height) {
                var x = 0
                while (x < bitmap.width) {
                    val pixel = bitmap[x, y]
                    totalSamples++
                    val alpha = (pixel ushr 24) and 0xFF
                    if (alpha < 48) {
                        transparentCount++
                    } else {
                        val r = ((pixel ushr 16) and 0xFF) / 255.0
                        val g = ((pixel ushr 8) and 0xFF) / 255.0
                        val b = (pixel and 0xFF) / 255.0
                        val maxC = maxOf(r, g, b)
                        val minC = minOf(r, g, b)
                        if (maxC < 0.25) darkNeutralCount++
                        if (minC > 0.78) lightNeutralCount++
                        visibleCount++
                    }
                    x += step
                }
                y += step
            }

            if (visibleCount == 0 || totalSamples == 0) return SvgBitmapContrastTone.Default
            val transparentRatio = transparentCount.toFloat() / totalSamples
            if (transparentRatio < 0.12f) return SvgBitmapContrastTone.Default

            val darkRatio = darkNeutralCount.toFloat() / visibleCount
            val lightRatio = lightNeutralCount.toFloat() / visibleCount

            when {
                isDarkTheme && darkRatio >= 0.60f -> SvgBitmapContrastTone.LightPlate
                !isDarkTheme && lightRatio >= 0.60f -> SvgBitmapContrastTone.DarkPlate
                else -> SvgBitmapContrastTone.Default
            }
        } catch (_: Throwable) {
            SvgBitmapContrastTone.Default
        }
    }

    private fun prepareSvgString(svgString: String, currentColorHex: String?): String {
        var result = svgString
        val effectiveColor = currentColorHex ?: "#111111"
        if (result.contains("currentColor", ignoreCase = true)) {
            result = currentColorRegex.replace(result, effectiveColor)
        }
        // Sanitize em-based width/height attributes on root <svg> when viewBox is present
        if (result.contains("viewBox", ignoreCase = true)) {
            if (emWidthRegex.containsMatchIn(result)) {
                result = emWidthRegex.replace(result, "")
            }
            if (emHeightRegex.containsMatchIn(result)) {
                result = emHeightRegex.replace(result, "")
            }
        }
        return result
    }

    private fun makeCacheKey(cacheKey: String, pixelSize: Int, currentColorHex: String?): String =
        "${cacheKey}_${pixelSize}_${currentColorHex.orEmpty()}"

    private fun safeLogError(msg: String, error: Throwable? = null) {
        try {
            if (error != null) Log.e(TAG, msg, error) else Log.e(TAG, msg)
        } catch (_: Throwable) {
        }
    }
}
