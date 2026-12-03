// Color.kt
// Defines brand colors, Material 3 Expressive color schemes (including surface container tiers
// and fixed accent roles), and shared contrast utilities used throughout the app.
package com.app.payables.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.app.payables.util.isColorBright

/** Primary brand color used across key components (buttons, highlights). */
val brandPrimary = Color(0xFF3B82F6)
/** Secondary brand color used to complement the primary brand color. */
val brandSecondary = Color(0xFF10B981)
/** Tertiary brand color used for complementary accents and badges. */
val brandTertiary = Color(0xFF6366F1)

/** Retained legacy surface-variant alpha for translucent overlays outside tonal cards. */
const val CARD_CONTAINER_ALPHA = 0.15f
/** Standard opacity applied to container colors inside leading icon badges. */
const val ICON_BADGE_ALPHA = 0.35f
/** Standard opacity applied to error/warning card containers. */
const val WARNING_CONTAINER_ALPHA = 0.35f

/** Default palette choices offered when creating or editing a category. */
val DefaultCategoryPalette: List<Color> = listOf(
    brandPrimary,
    brandSecondary,
    Color(0xFFF59E0B),
    Color(0xFFEF4444),
    Color(0xFF8B5CF6),
)

/** Preset swatch colors shown in the custom color picker and payable color selector. */
val DefaultColorPickerPresets: List<Color> = listOf(
    Color(0xFF2196F3), // Blue
    Color(0xFFF44336), // Red
    Color(0xFF4CAF50), // Green
    Color(0xFFFFEB3B), // Yellow
    Color(0xFF9C27B0), // Purple
    Color(0xFFFF9800), // Orange
    Color(0xFF00BCD4), // Cyan
    Color(0xFFE91E63), // Pink
    Color(0xFFFFFFFF), // White
    Color(0xFF000000), // Black
)

/** High-contrast foreground colors derived from a custom card/surface background color. */
data class ContrastColors(
    val primary: Color,
    val secondary: Color,
    val iconTint: Color,
)

/** Computes accessible primary, secondary, and icon tint colors for [backgroundColor]. */
fun contrastColorsFor(backgroundColor: Color): ContrastColors {
    val base = if (isColorBright(backgroundColor)) Color.Black else Color.White
    return ContrastColors(
        primary = base,
        secondary = base.copy(alpha = 0.72f),
        iconTint = base,
    )
}

/** Default background color for newly created payables based on the active app theme mode. */
fun defaultPayableHeaderColor(isDarkTheme: Boolean): Color =
    if (isDarkTheme) Color(0xFF252B39) else Color(0xFFEAEFF8)

/** Harmonized badge background color used for theme/appearance option icons. */
fun optionBadgeBackgroundColor(colorScheme: ColorScheme, isDarkTheme: Boolean): Color =
    if (isDarkTheme) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest

/**
 * Returns the opaque Material 3 Expressive tonal container color for grouped cards and panels.
 */
fun expressiveCardContainerColor(
    colorScheme: ColorScheme,
    emphasized: Boolean = false,
): Color = if (emphasized) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer

/** Default light color scheme with Material 3 Expressive tonal surfaces and fixed roles. */
val LightColors = lightColorScheme(
    primary = brandPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E6FF),
    onPrimaryContainer = Color(0xFF0A2454),
    inversePrimary = Color(0xFF93C5FD),
    secondary = brandSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAEA),
    onSecondaryContainer = Color(0xFF043D2E),
    tertiary = brandTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0E5FF),
    onTertiaryContainer = Color(0xFF1A164B),
    background = Color(0xFFFAFBFD),
    onBackground = Color(0xFF161922),
    surface = Color(0xFFFAFBFD),
    onSurface = Color(0xFF161922),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF434E61),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCE3F0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F5FA),
    surfaceContainer = Color(0xFFEDF1F8),
    surfaceContainerHigh = Color(0xFFE5EAF4),
    surfaceContainerHighest = Color(0xFFDCE3F0),
    outline = Color(0xFF7B879B),
    outlineVariant = Color(0xFFC8D2E3),
    inverseSurface = Color(0xFF1C212C),
    inverseOnSurface = Color(0xFFF3F5FA),
    scrim = Color.Black,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF6B1111),
    primaryFixed = Color(0xFFD8E6FF),
    primaryFixedDim = Color(0xFFABC7FF),
    onPrimaryFixed = Color(0xFF0A2454),
    onPrimaryFixedVariant = Color(0xFF1B4591),
    secondaryFixed = Color(0xFFCFFAEA),
    secondaryFixedDim = Color(0xFF7CE8C1),
    onSecondaryFixed = Color(0xFF043D2E),
    onSecondaryFixedVariant = Color(0xFF08654C),
    tertiaryFixed = Color(0xFFE0E5FF),
    tertiaryFixedDim = Color(0xFFBCC4FF),
    onTertiaryFixed = Color(0xFF1A164B),
    onTertiaryFixedVariant = Color(0xFF3A3594),
)

/** Default dark color scheme with Material 3 Expressive tonal surfaces and fixed roles. */
val DarkColors = darkColorScheme(
    primary = Color(0xFF84B8FF),
    onPrimary = Color(0xFF092342),
    primaryContainer = Color(0xFF1B4188),
    onPrimaryContainer = Color(0xFFD8E6FF),
    inversePrimary = brandPrimary,
    secondary = Color(0xFF4CE0A8),
    onSecondary = Color(0xFF022B20),
    secondaryContainer = Color(0xFF075A44),
    onSecondaryContainer = Color(0xFFCFFAEA),
    tertiary = Color(0xFFB4BFFF),
    onTertiary = Color(0xFF1A164B),
    tertiaryContainer = Color(0xFF332E82),
    onTertiaryContainer = Color(0xFFE0E5FF),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE6EAF3),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE6EAF3),
    surfaceVariant = Color(0xFF2B3544),
    onSurfaceVariant = Color(0xFFC3CCE0),
    surfaceBright = Color(0xFF353E50),
    surfaceDim = Color(0xFF0C0E13),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF161922),
    surfaceContainer = Color(0xFF1C212C),
    surfaceContainerHigh = Color(0xFF252B39),
    surfaceContainerHighest = Color(0xFF2F3748),
    outline = Color(0xFF8390A6),
    outlineVariant = Color(0xFF384256),
    inverseSurface = Color(0xFFE6EAF3),
    inverseOnSurface = Color(0xFF1C212C),
    scrim = Color.Black,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    primaryFixed = Color(0xFFD8E6FF),
    primaryFixedDim = Color(0xFFABC7FF),
    onPrimaryFixed = Color(0xFF0A2454),
    onPrimaryFixedVariant = Color(0xFF1B4591),
    secondaryFixed = Color(0xFFCFFAEA),
    secondaryFixedDim = Color(0xFF7CE8C1),
    onSecondaryFixed = Color(0xFF043D2E),
    onSecondaryFixedVariant = Color(0xFF08654C),
    tertiaryFixed = Color(0xFFE0E5FF),
    tertiaryFixedDim = Color(0xFFBCC4FF),
    onTertiaryFixed = Color(0xFF1A164B),
    onTertiaryFixedVariant = Color(0xFF3A3594),
)

/**
 * Available app-wide gradient background presets selectable on the Appearance screen.
 * [Adaptive] derives its stops from the active Material 3 [ColorScheme], while the remaining
 * presets provide curated light and dark atmospheric mesh palettes over `colorScheme.background`.
 */
enum class AppGradientPreset(
    val storageKey: String,
    val displayName: String,
    val activeLabel: String,
) {
    Adaptive(
        storageKey = "Adaptive",
        displayName = "Adaptive",
        activeLabel = "Adaptive Gradient",
    ),
    Ocean(
        storageKey = "Ocean",
        displayName = "Ocean",
        activeLabel = "Ocean Gradient",
    ),
    Aurora(
        storageKey = "Aurora",
        displayName = "Aurora",
        activeLabel = "Aurora Gradient",
    ),
    Sunset(
        storageKey = "Sunset",
        displayName = "Sunset",
        activeLabel = "Sunset Gradient",
    ),
    Violet(
        storageKey = "Violet",
        displayName = "Violet",
        activeLabel = "Violet Gradient",
    ),
    Rose(
        storageKey = "Rose",
        displayName = "Rose",
        activeLabel = "Rose Gradient",
    );

    companion object {
        fun fromStoredValue(value: String?): AppGradientPreset =
            entries.firstOrNull { it.storageKey == value || it.name == value } ?: Adaptive
    }
}

/**
 * Adaptive four-stop palette for the app-wide Material 3 atmospheric radial mesh backdrop.
 * Dark mode draws from bright tonal roles (`primary`, `tertiary`, `secondary`) at calibrated low
 * alpha so dark dynamic-color wallpapers still produce visible depth, whereas light mode uses
 * airy container roles (`*Container`) over [base].
 */
@androidx.compose.runtime.Immutable
data class AppGradientPalette(
    val base: Color,
    val topStartGlow: Color,
    val upperEndGlow: Color,
    val bottomEndGlow: Color,
) {
    /**
     * Returns a copy of this palette with every glow stop's alpha scaled by [factor] (`0f..1f`).
     */
    fun withGlowIntensity(factor: Float): AppGradientPalette {
        val clamped = factor.coerceIn(0f, 1f)
        return copy(
            topStartGlow = topStartGlow.copy(alpha = topStartGlow.alpha * clamped),
            upperEndGlow = upperEndGlow.copy(alpha = upperEndGlow.alpha * clamped),
            bottomEndGlow = bottomEndGlow.copy(alpha = bottomEndGlow.alpha * clamped),
        )
    }

    /**
     * Boosts low-alpha dark-mode glows for compact swatch thumbnails so each preset's hue stays
     * visually distinct inside small preview tiles without altering the subtle full-screen backdrop.
     */
    fun forSwatchPreview(isDarkTheme: Boolean): AppGradientPalette {
        if (!isDarkTheme) return this
        return copy(
            topStartGlow = topStartGlow.copy(alpha = (topStartGlow.alpha * 2.6f).coerceAtMost(0.55f)),
            upperEndGlow = upperEndGlow.copy(alpha = (upperEndGlow.alpha * 2.6f).coerceAtMost(0.42f)),
            bottomEndGlow = bottomEndGlow.copy(alpha = (bottomEndGlow.alpha * 2.6f).coerceAtMost(0.32f)),
        )
    }
}

private data class GradientStopTrio(
    val topStart: Color,
    val upperEnd: Color,
    val bottomEnd: Color,
)

private val GradientLightPresets: Map<AppGradientPreset, GradientStopTrio> = mapOf(
    AppGradientPreset.Ocean to GradientStopTrio(
        topStart = Color(0xFFBAE6FD).copy(alpha = 0.72f),
        upperEnd = Color(0xFFA5F3FC).copy(alpha = 0.54f),
        bottomEnd = Color(0xFFBFDBFE).copy(alpha = 0.38f),
    ),
    AppGradientPreset.Aurora to GradientStopTrio(
        topStart = Color(0xFFA7F3D0).copy(alpha = 0.68f),
        upperEnd = Color(0xFFC7D2FE).copy(alpha = 0.54f),
        bottomEnd = Color(0xFF99F6E4).copy(alpha = 0.36f),
    ),
    AppGradientPreset.Sunset to GradientStopTrio(
        topStart = Color(0xFFFED7AA).copy(alpha = 0.72f),
        upperEnd = Color(0xFFFECDD3).copy(alpha = 0.54f),
        bottomEnd = Color(0xFFFDE68A).copy(alpha = 0.38f),
    ),
    AppGradientPreset.Violet to GradientStopTrio(
        topStart = Color(0xFFDDD6FE).copy(alpha = 0.72f),
        upperEnd = Color(0xFFE9D5FF).copy(alpha = 0.54f),
        bottomEnd = Color(0xFFC7D2FE).copy(alpha = 0.38f),
    ),
    AppGradientPreset.Rose to GradientStopTrio(
        topStart = Color(0xFFFBCFE8).copy(alpha = 0.72f),
        upperEnd = Color(0xFFFECDD3).copy(alpha = 0.54f),
        bottomEnd = Color(0xFFE9D5FF).copy(alpha = 0.36f),
    ),
)

private val GradientDarkPresets: Map<AppGradientPreset, GradientStopTrio> = mapOf(
    AppGradientPreset.Ocean to GradientStopTrio(
        topStart = Color(0xFF38BDF8).copy(alpha = 0.18f),
        upperEnd = Color(0xFF2DD4BF).copy(alpha = 0.13f),
        bottomEnd = Color(0xFF3B82F6).copy(alpha = 0.09f),
    ),
    AppGradientPreset.Aurora to GradientStopTrio(
        topStart = Color(0xFF34D399).copy(alpha = 0.17f),
        upperEnd = Color(0xFF818CF8).copy(alpha = 0.13f),
        bottomEnd = Color(0xFF22D3EE).copy(alpha = 0.08f),
    ),
    AppGradientPreset.Sunset to GradientStopTrio(
        topStart = Color(0xFFFB923C).copy(alpha = 0.18f),
        upperEnd = Color(0xFFF472B6).copy(alpha = 0.13f),
        bottomEnd = Color(0xFFFBBF24).copy(alpha = 0.08f),
    ),
    AppGradientPreset.Violet to GradientStopTrio(
        topStart = Color(0xFFA78BFA).copy(alpha = 0.19f),
        upperEnd = Color(0xFFC084FC).copy(alpha = 0.13f),
        bottomEnd = Color(0xFF818CF8).copy(alpha = 0.09f),
    ),
    AppGradientPreset.Rose to GradientStopTrio(
        topStart = Color(0xFFF472B6).copy(alpha = 0.18f),
        upperEnd = Color(0xFFFB7185).copy(alpha = 0.13f),
        bottomEnd = Color(0xFFC084FC).copy(alpha = 0.08f),
    ),
)

/**
 * Resolves the [AppGradientPalette] from the active Material 3 [colorScheme], [isDarkTheme],
 * and selected [preset].
 */
fun resolveAppGradientPalette(
    colorScheme: ColorScheme,
    isDarkTheme: Boolean,
    preset: AppGradientPreset = AppGradientPreset.Adaptive,
): AppGradientPalette {
    val stops = if (preset == AppGradientPreset.Adaptive) {
        null
    } else if (isDarkTheme) {
        GradientDarkPresets[preset]
    } else {
        GradientLightPresets[preset]
    }

    if (stops != null) {
        return AppGradientPalette(
            base = colorScheme.background,
            topStartGlow = stops.topStart,
            upperEndGlow = stops.upperEnd,
            bottomEndGlow = stops.bottomEnd,
        )
    }

    return if (isDarkTheme) {
        AppGradientPalette(
            base = colorScheme.background,
            topStartGlow = colorScheme.primary.copy(alpha = 0.16f),
            upperEndGlow = colorScheme.tertiary.copy(alpha = 0.11f),
            bottomEndGlow = colorScheme.secondary.copy(alpha = 0.07f),
        )
    } else {
        AppGradientPalette(
            base = colorScheme.background,
            topStartGlow = colorScheme.primaryContainer.copy(alpha = 0.68f),
            upperEndGlow = colorScheme.tertiaryContainer.copy(alpha = 0.52f),
            bottomEndGlow = colorScheme.secondaryContainer.copy(alpha = 0.34f),
        )
    }
}
