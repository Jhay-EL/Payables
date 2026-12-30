package com.app.payables.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pixel color summary of a brand logo icon, used to select high-contrast,
 * brand-harmonious card backgrounds and detect clashing manual colors.
 */
data class IconColorProfile(
    val averageColor: Color,
    val dominantChromaticColor: Color?,
    val averageLuminance: Float,
    val darkPixelRatio: Float,
    val lightPixelRatio: Float,
    val transparentRatio: Float,
)

/**
 * Result of optimizing a brand's raw palette for a Payable card:
 * - [recommendedColor]: Best auto-selected card background color that preserves brand identity
 *   while guaranteeing crisp icon and text visibility.
 * - [paletteColors]: Up to 5 curated, perceptually distinct brand swatches (starting with
 *   [recommendedColor], followed by official raw brand colors and complementary light/dark tints).
 */
data class OptimizedBrandPalette(
    val recommendedColor: Color,
    val paletteColors: List<Color>,
)

object BrandCardColorOptimizer {

    private val LightBackingPlate = Color(0xFFF3F5FA)
    private val DarkBackingPlate = Color(0xFF17191F)
    private val NeutralDarkSurface = Color(0xFF1C1E24)
    private val NeutralRichDark = Color(0xFF2B2F3A)
    private val NeutralPearlLight = Color(0xFFF0F2F7)

    /**
     * Analyzes an icon file on disk (off-main-thread) and produces an optimized card color + palette.
     */
    suspend fun optimizeForIconFile(
        iconPathOrUri: String?,
        rawBrandColors: List<Color>,
    ): OptimizedBrandPalette = withContext(Dispatchers.IO) {
        val profile = iconPathOrUri?.let { analyzeIconFromPathOrUri(it) }
        optimizePalette(rawBrandColors = rawBrandColors, iconProfile = profile)
    }

    /**
     * Pure, JVM-testable brand card color optimization.
     */
    fun optimizePalette(
        rawBrandColors: List<Color>,
        iconProfile: IconColorProfile?,
    ): OptimizedBrandPalette {
        val cleanedRaw = deduplicateColors(rawBrandColors)
        val anchorColor = cleanedRaw.firstOrNull()
            ?: iconProfile?.dominantChromaticColor
            ?: iconProfile?.averageColor
            ?: Color(0xFF1C1E24)

        val (hue, sat, _) = colorToHsv(anchorColor)
        val isAchromatic = sat < 0.12f

        val deepBrandSurface = if (isAchromatic) {
            NeutralDarkSurface
        } else {
            hsvToColor(
                hue = hue,
                sat = (sat * 0.55f).coerceIn(0.30f, 0.58f),
                value = 0.15f,
            )
        }

        val richBrandDark = if (isAchromatic) {
            NeutralRichDark
        } else {
            hsvToColor(
                hue = hue,
                sat = (sat * 0.72f).coerceIn(0.42f, 0.76f),
                value = 0.24f,
            )
        }

        val softBrandLight = if (isAchromatic) {
            NeutralPearlLight
        } else {
            hsvToColor(
                hue = hue,
                sat = (sat * 0.14f).coerceIn(0.06f, 0.14f),
                value = 0.95f,
            )
        }

        val recommended = selectBestCardColor(
            rawBrandColors = cleanedRaw,
            deepBrandSurface = deepBrandSurface,
            richBrandDark = richBrandDark,
            softBrandLight = softBrandLight,
            iconProfile = iconProfile,
        )

        val palette = deduplicateColors(
            buildList {
                add(recommended)
                addAll(cleanedRaw)
                add(richBrandDark)
                add(deepBrandSurface)
                add(softBrandLight)
            },
        ).take(5)

        return OptimizedBrandPalette(
            recommendedColor = recommended,
            paletteColors = palette,
        )
    }

    private fun selectBestCardColor(
        rawBrandColors: List<Color>,
        deepBrandSurface: Color,
        richBrandDark: Color,
        softBrandLight: Color,
        iconProfile: IconColorProfile?,
    ): Color {
        if (iconProfile == null) {
            val primary = rawBrandColors.firstOrNull() ?: return deepBrandSurface
            val lum = relativeLuminance(primary)
            return when {
                lum < 0.04f -> softBrandLight
                lum > 0.85f -> deepBrandSurface
                else -> deepBrandSurface
            }
        }

        // 1. Predominantly dark/black icon (Apple, OpenAI, GitHub, Notion, Uber):
        //    Pick a bright official brand color if high contrast, else crisp brand-tinted pearl light.
        if (iconProfile.darkPixelRatio >= 0.55f && iconProfile.lightPixelRatio < 0.20f) {
            val brightOfficial = rawBrandColors.firstOrNull { candidate ->
                hasStrongIconVisibility(candidate, iconProfile) && relativeLuminance(candidate) >= 0.35f
            }
            return brightOfficial ?: softBrandLight
        }

        // 2. Predominantly light/white icon (white wordmarks/glyphs):
        //    Vibrant saturated official brand colors look great behind white logos if contrast >= 3.0.
        if (iconProfile.lightPixelRatio >= 0.55f && iconProfile.darkPixelRatio < 0.20f) {
            val saturatedOfficial = rawBrandColors.firstOrNull { candidate ->
                hasStrongIconVisibility(candidate, iconProfile) && relativeLuminance(candidate) <= 0.30f
            }
            return saturatedOfficial ?: richBrandDark
        }

        // 3. Chromatic / multi-colored icon (Netflix red, Spotify green, YouTube red, Disney+ blue, etc.):
        //    a) First check secondary official brand colors (e.g. Brandfetch dark charcoal or companion hue)
        //       that have strong contrast and clear color distance from the icon.
        val contrastingSecondary = rawBrandColors.drop(1).firstOrNull { candidate ->
            hasStrongIconVisibility(candidate, iconProfile)
        }
        if (contrastingSecondary != null) {
            return contrastingSecondary
        }

        //    b) Next check if the first raw brand color itself already has strong contrast with the icon
        //       (e.g. a white-heavy or differently colored icon paired with a contrasting primary brand hex).
        val firstRaw = rawBrandColors.firstOrNull()
        if (firstRaw != null && hasStrongIconVisibility(firstRaw, iconProfile)) {
            return firstRaw
        }

        //    c) Classic same-color clash (e.g. Netflix red N on #E50914, Spotify green on #1DB954):
        //       Compare deep brand-tinted dark surface vs soft brand-tinted light pearl by contrast score.
        val deepScore = visibilityScore(deepBrandSurface, iconProfile)
        val lightScore = visibilityScore(softBrandLight, iconProfile)

        // Prefer deep brand-tinted dark surface when it achieves comfortable contrast (>= 3.0),
        // falling back to soft pearl light for very dark chromatic icons (e.g. dark navy logos).
        return if (deepScore >= 3.0f && deepScore >= lightScore * 0.55f) {
            deepBrandSurface
        } else if (lightScore > deepScore) {
            softBrandLight
        } else {
            deepBrandSurface
        }
    }

    /**
     * Returns a contrasting backing plate color ONLY when the icon's visible pixels clash
     * with [cardBackgroundColor] (e.g., if the user manually selects red-on-red or black-on-black).
     * Returns `null` when the icon already has good natural contrast on [cardBackgroundColor].
     */
    fun resolveContrastBackingColor(
        cardBackgroundColor: Color,
        iconProfile: IconColorProfile?,
    ): Color? {
        if (iconProfile == null) return null
        // Opaque tile icons already bring their own background box
        if (iconProfile.transparentRatio < 0.08f) return null
        if (hasAdequateManualVisibility(cardBackgroundColor, iconProfile)) return null

        val darkContrast = visibilityScore(DarkBackingPlate, iconProfile)
        val lightContrast = visibilityScore(LightBackingPlate, iconProfile)
        return if (lightContrast > darkContrast) {
            LightBackingPlate.copy(alpha = 0.94f)
        } else {
            DarkBackingPlate.copy(alpha = 0.88f)
        }
    }

    fun hasStrongIconVisibility(cardBg: Color, iconProfile: IconColorProfile): Boolean {
        val sample = iconProfile.dominantChromaticColor ?: iconProfile.averageColor
        val contrast = wcagContrastRatio(cardBg, sample)
        val avgContrast = wcagContrastRatio(cardBg, iconProfile.averageColor)
        val dist = perceptualRgbDistance(cardBg, sample)
        val avgDist = perceptualRgbDistance(cardBg, iconProfile.averageColor)
        val minContrast = min(contrast, avgContrast)
        val minDist = min(dist, avgDist)
        return (minContrast >= 3.0f && minDist >= 0.22f) || (minContrast >= 2.3f && minDist >= 0.42f)
    }

    private fun hasAdequateManualVisibility(cardBg: Color, iconProfile: IconColorProfile): Boolean {
        val sample = iconProfile.dominantChromaticColor ?: iconProfile.averageColor
        val contrast = min(wcagContrastRatio(cardBg, sample), wcagContrastRatio(cardBg, iconProfile.averageColor))
        val dist = min(perceptualRgbDistance(cardBg, sample), perceptualRgbDistance(cardBg, iconProfile.averageColor))
        return (contrast >= 2.2f && dist >= 0.18f) || dist >= 0.36f
    }

    internal fun visibilityScore(cardBg: Color, iconProfile: IconColorProfile): Float {
        val sample = iconProfile.dominantChromaticColor ?: iconProfile.averageColor
        return min(
            wcagContrastRatio(cardBg, sample),
            wcagContrastRatio(cardBg, iconProfile.averageColor),
        )
    }

    fun analyzeIconFromPathOrUri(pathOrUri: String): IconColorProfile? {
        val filePath = when {
            pathOrUri.startsWith("file://", ignoreCase = true) ->
                runCatching { pathOrUri.toUri().path }.getOrNull()
                    ?: pathOrUri.removePrefix("file://")
            pathOrUri.startsWith("/") -> pathOrUri
            else -> return null
        }
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null

        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while ((maxDim / sampleSize) > 64) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(filePath, opts) ?: return null
            try {
                analyzeBitmap(bitmap)
            } finally {
                bitmap.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun analyzeBitmap(bitmap: Bitmap): IconColorProfile? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return analyzeArgbPixels(pixels)
    }

    /** Pure JVM pixel analyzer (also unit-testable without Android Bitmap). */
    internal fun analyzeArgbPixels(pixels: IntArray): IconColorProfile? {
        if (pixels.isEmpty()) return null

        var transparentCount = 0
        var visibleCount = 0
        var darkCount = 0
        var lightCount = 0

        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumLum = 0.0

        var chromCount = 0
        var chromR = 0.0
        var chromG = 0.0
        var chromB = 0.0

        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 48) {
                transparentCount++
                continue
            }
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            val c = Color(r, g, b, 1f)
            val lum = relativeLuminance(c)

            visibleCount++
            sumR += r
            sumG += g
            sumB += b
            sumLum += lum

            if (lum < 0.14f) darkCount++
            if (lum > 0.72f) lightCount++

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val sat = if (maxC > 0f) (maxC - minC) / maxC else 0f
            if (sat >= 0.25f && maxC >= 0.15f) {
                chromCount++
                chromR += r
                chromG += g
                chromB += b
            }
        }

        if (visibleCount == 0) return null

        val avgColor = Color(
            red = (sumR / visibleCount).toFloat().coerceIn(0f, 1f),
            green = (sumG / visibleCount).toFloat().coerceIn(0f, 1f),
            blue = (sumB / visibleCount).toFloat().coerceIn(0f, 1f),
            alpha = 1f,
        )
        val chromColor = if (chromCount >= max(1, (visibleCount * 0.12f).toInt())) {
            Color(
                red = (chromR / chromCount).toFloat().coerceIn(0f, 1f),
                green = (chromG / chromCount).toFloat().coerceIn(0f, 1f),
                blue = (chromB / chromCount).toFloat().coerceIn(0f, 1f),
                alpha = 1f,
            )
        } else {
            null
        }

        return IconColorProfile(
            averageColor = avgColor,
            dominantChromaticColor = chromColor,
            averageLuminance = (sumLum / visibleCount).toFloat(),
            darkPixelRatio = darkCount.toFloat() / visibleCount,
            lightPixelRatio = lightCount.toFloat() / visibleCount,
            transparentRatio = transparentCount.toFloat() / pixels.size,
        )
    }

    internal fun relativeLuminance(color: Color): Float {
        fun lin(c: Float): Float = if (c <= 0.04045f) {
            c / 12.92f
        } else {
            (((c + 0.055f) / 1.055f).toDouble().pow(2.4)).toFloat()
        }
        return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
    }

    internal fun wcagContrastRatio(c1: Color, c2: Color): Float {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /** Normalized perceptual sRGB distance in [0, 1]. */
    internal fun perceptualRgbDistance(c1: Color, c2: Color): Float {
        val dr = c1.red - c2.red
        val dg = c1.green - c2.green
        val db = c1.blue - c2.blue
        val rMean = (c1.red + c2.red) * 0.5f
        val weightR = 2f + rMean
        val weightG = 4f
        val weightB = 3f - rMean
        val distSq = weightR * dr * dr + weightG * dg * dg + weightB * db * db
        // Max possible distSq is 9.0 (black vs white) -> sqrt(9) = 3.0
        return (sqrt(distSq) / 3f).coerceIn(0f, 1f)
    }

    internal fun colorToHsv(color: Color): Triple<Float, Float, Float> {
        val r = color.red
        val g = color.green
        val b = color.blue
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val hue = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC < 1e-5f) 0f else delta / maxC
        return Triple(hue, sat, maxC)
    }

    internal fun hsvToColor(hue: Float, sat: Float, value: Float): Color {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }

    fun colorToHex(color: Color): String {
        val argb = color.toArgb()
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return "#%02X%02X%02X".format(r, g, b)
    }

    private fun deduplicateColors(colors: List<Color>): List<Color> {
        val result = ArrayList<Color>(colors.size)
        for (c in colors) {
            if (result.none { perceptualRgbDistance(it, c) < 0.06f }) {
                result.add(c)
            }
        }
        return result
    }
}
