package com.app.payables.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat

// Theme.kt
// Provides the app's Android 17 Material 3 Expressive theme (`MaterialExpressiveTheme` with
// `MotionScheme.expressive()`), dynamic color support on Android 12+, native AndroidX system bar
// contrast management, and CompositionLocals for `LocalAppDimensions`, `LocalDashboardTheme`,
// and `LocalIsDarkTheme`.

/** Exposes whether the active [AppTheme] is rendering in dark mode (respecting in-app override). */
val LocalIsDarkTheme = compositionLocalOf { false }

data class DashboardTheme(
    val titleTextStyle: TextStyle,
    val sectionHeaderTextStyle: TextStyle,
    val titleToSectionSpacing: Dp,
    val sectionHorizontalPadding: Dp,
    val sectionTopPadding: Dp,
    val groupTopCornerRadius: Dp,
    val groupBottomCornerRadius: Dp,
    val groupInnerCornerRadius: Dp,
    val cardContainerColor: Color,
    val emphasizedCardContainerColor: Color,
    val menuContainerColor: Color,
    val bottomNavContentMargin: Dp,
    val menuWidth: Dp,
    val menuOffsetX: Dp,
    val menuOffsetY: Dp,
    val menuItemHorizontalPadding: Dp,
    val menuItemVerticalPadding: Dp,
    val menuItemTextStyle: TextStyle,
)

internal fun buildDashboardTheme(
    dims: AppDimensions,
    colorScheme: ColorScheme,
): DashboardTheme = DashboardTheme(
    titleTextStyle = AppTypography.displayMediumEmphasized,
    sectionHeaderTextStyle = AppTypography.titleLargeEmphasized,
    titleToSectionSpacing = dims.titleDimensions.payablesTitleToOverviewSpacing,
    sectionHorizontalPadding = dims.spacing.md,
    sectionTopPadding = dims.spacing.md,
    groupTopCornerRadius = dims.radii.groupOuter,
    groupBottomCornerRadius = dims.radii.groupOuter,
    groupInnerCornerRadius = dims.radii.groupInner,
    cardContainerColor = expressiveCardContainerColor(colorScheme, emphasized = false),
    emphasizedCardContainerColor = expressiveCardContainerColor(colorScheme, emphasized = true),
    menuContainerColor = colorScheme.surfaceContainerHigh,
    bottomNavContentMargin = dims.spacing.navBarContentBottomMargin,
    menuWidth = dims.menuDimensions.width,
    menuOffsetX = dims.menuDimensions.offsetX,
    menuOffsetY = dims.menuDimensions.offsetY,
    menuItemHorizontalPadding = dims.menuDimensions.itemHorizontalPadding,
    menuItemVerticalPadding = dims.menuDimensions.itemVerticalPadding,
    menuItemTextStyle = AppTypography.menuItemText,
)

val LocalDashboardTheme = compositionLocalOf {
    buildDashboardTheme(
        dims = AppDimensions(),
        colorScheme = LightColors,
    )
}

/** Returns true when Android 12+ system dynamic color palettes are available. */
fun isDynamicColorSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

/** Returns true when dynamic colors are both enabled by preference and supported by [sdkInt]. */
fun shouldUseDynamicColor(
    useDynamicColor: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean = useDynamicColor && isDynamicColorSupported(sdkInt)

/** Returns the static fallback [ColorScheme] for [darkTheme]. */
fun resolveStaticColorScheme(darkTheme: Boolean): ColorScheme =
    if (darkTheme) DarkColors else LightColors

/**
 * Resolves the active Material 3 [ColorScheme] for [colorPaletteMode] and theme flags:
 * - [AppColorPaletteMode.System]: Android 12+ system dynamic palette (fallback to static default)
 * - [AppColorPaletteMode.Custom]: generated Material 3 palette from [customSeedColor]
 * - [AppColorPaletteMode.Default]: static Payables [LightColors] / [DarkColors]
 */
fun resolveAppColorScheme(
    context: Context,
    darkTheme: Boolean,
    useDynamicColor: Boolean = false,
    sdkInt: Int = Build.VERSION.SDK_INT,
    colorPaletteMode: AppColorPaletteMode = if (useDynamicColor) {
        AppColorPaletteMode.System
    } else {
        AppColorPaletteMode.Default
    },
    customSeedColor: Color = brandPrimary,
): ColorScheme {
    return when (colorPaletteMode) {
        AppColorPaletteMode.System -> {
            if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) && isDynamicColorSupported(sdkInt)) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                resolveStaticColorScheme(darkTheme)
            }
        }
        AppColorPaletteMode.Custom -> generateCustomColorScheme(
            seedColor = customSeedColor,
            isDarkTheme = darkTheme,
        )
        AppColorPaletteMode.Default -> resolveStaticColorScheme(darkTheme)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = true,
    colorPaletteMode: AppColorPaletteMode = if (useDynamicColor) {
        AppColorPaletteMode.System
    } else {
        AppColorPaletteMode.Default
    },
    customSeedColor: Color = brandPrimary,
    paletteRefreshKey: Int = 0,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colors = remember(
        context,
        darkTheme,
        colorPaletteMode,
        customSeedColor,
        configuration,
        paletteRefreshKey,
    ) {
        resolveAppColorScheme(
            context = context,
            darkTheme = darkTheme,
            colorPaletteMode = colorPaletteMode,
            customSeedColor = customSeedColor,
        )
    }
    val dims = remember { AppDimensions() }
    val dashboardTheme = remember(dims, colors) {
        buildDashboardTheme(dims = dims, colorScheme = colors)
    }

    val isInInspectionMode = LocalInspectionMode.current
    val view = LocalView.current
    if (!isInInspectionMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalAppDimensions provides dims,
        LocalIsDarkTheme provides darkTheme,
        LocalDashboardTheme provides dashboardTheme,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            shapes = AppShapes,
            typography = AppTypography,
            content = content,
        )
    }
}
