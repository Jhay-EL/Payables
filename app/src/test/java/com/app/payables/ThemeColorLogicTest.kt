package com.app.payables

import android.os.Build
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.app.payables.theme.AppColorPaletteMode
import com.app.payables.theme.AppDimensions
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppShapes
import com.app.payables.theme.AppTransitions
import com.app.payables.theme.AppTypography
import com.app.payables.theme.CustomColorPreset
import com.app.payables.theme.DarkColors
import com.app.payables.theme.FrostedGlassConfig
import com.app.payables.theme.FrostedGlassPalette
import com.app.payables.theme.FrostedGlassRole
import com.app.payables.theme.FrostedGradientStops
import com.app.payables.theme.LightColors
import com.app.payables.theme.brandPrimary
import com.app.payables.theme.brandSecondary
import com.app.payables.theme.brandTertiary
import com.app.payables.theme.buildDashboardTheme
import com.app.payables.theme.buildFrostedFallbackColors
import com.app.payables.theme.computeDashboardTitleSnapTarget
import com.app.payables.theme.computeDashboardTitleTransition
import com.app.payables.theme.computeTopBarAlphaFromContentFade
import com.app.payables.theme.contrastColorsFor
import com.app.payables.theme.cornerGroupInner
import com.app.payables.theme.cornerGroupOuter
import com.app.payables.theme.cornerGroupPressed
import com.app.payables.theme.cornerSheetTop
import com.app.payables.theme.defaultPayableHeaderColor
import com.app.payables.theme.generateCustomColorScheme
import com.app.payables.theme.lerpFrostedGlassPalette
import androidx.compose.ui.graphics.luminance
import com.app.payables.theme.expressiveCardContainerColor
import com.app.payables.theme.groupedCardShape
import com.app.payables.theme.resolveEffectiveTitleCollapseRangePx
import com.app.payables.theme.resolveFrostedGlassPalette
import com.app.payables.theme.heroAmountText
import com.app.payables.theme.isDynamicColorSupported
import com.app.payables.theme.menuItemText
import com.app.payables.theme.optionBadgeBackgroundColor
import com.app.payables.theme.pressedGroupedCardShape
import com.app.payables.theme.resolveAppGradientPalette
import com.app.payables.theme.resolveFrostedGlassPalette
import com.app.payables.theme.resolveStaticColorScheme
import com.app.payables.theme.shouldUseDynamicColor
import com.app.payables.theme.topSheetShape
import com.app.payables.theme.withTabularNumbers
import com.app.payables.util.SettingsManager
import com.app.payables.util.isColorBright
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorLogicTest {

    private val testDensity = Density(density = 1f, fontScale = 1f)
    private val testSize = Size(100f, 100f)

    @Test
    fun isDynamicColorSupported_requiresAndroid12OrHigher() {
        assertFalse(isDynamicColorSupported(Build.VERSION_CODES.O))
        assertFalse(isDynamicColorSupported(Build.VERSION_CODES.Q))
        assertFalse(isDynamicColorSupported(Build.VERSION_CODES.R))
        assertTrue(isDynamicColorSupported(Build.VERSION_CODES.S))
        assertTrue(isDynamicColorSupported(Build.VERSION_CODES.TIRAMISU))
        assertTrue(isDynamicColorSupported(Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
    }

    @Test
    fun shouldUseDynamicColor_respectsPreferenceAndSdkVersion() {
        assertFalse(shouldUseDynamicColor(useDynamicColor = true, sdkInt = Build.VERSION_CODES.R))
        assertFalse(shouldUseDynamicColor(useDynamicColor = false, sdkInt = Build.VERSION_CODES.S))
        assertFalse(shouldUseDynamicColor(useDynamicColor = false, sdkInt = Build.VERSION_CODES.R))
        assertTrue(shouldUseDynamicColor(useDynamicColor = true, sdkInt = Build.VERSION_CODES.S))
    }

    @Test
    fun resolveStaticColorScheme_selectsMatchingLightOrDarkPalette() {
        assertEquals(LightColors, resolveStaticColorScheme(darkTheme = false))
        assertEquals(DarkColors, resolveStaticColorScheme(darkTheme = true))
    }

    @Test
    fun fallbackSchemes_defineCompleteExpressiveAndFixedTokensWithValidLuminance() {
        assertEquals(brandPrimary, LightColors.primary)
        assertEquals(brandSecondary, LightColors.secondary)
        assertEquals(brandTertiary, LightColors.tertiary)

        val defaultM3PurpleTokens = setOf(
            Color(0xFF6750A4),
            Color(0xFFEADDFF),
            Color(0xFFD0BCFF),
            Color(0xFF4F378B),
        )
        listOf(LightColors, DarkColors).forEach { scheme ->
            val inspectedTokens = listOf(
                scheme.primary,
                scheme.onPrimary,
                scheme.primaryContainer,
                scheme.onPrimaryContainer,
                scheme.inversePrimary,
                scheme.secondary,
                scheme.onSecondary,
                scheme.secondaryContainer,
                scheme.onSecondaryContainer,
                scheme.tertiary,
                scheme.onTertiary,
                scheme.tertiaryContainer,
                scheme.onTertiaryContainer,
                scheme.background,
                scheme.onBackground,
                scheme.surface,
                scheme.onSurface,
                scheme.surfaceVariant,
                scheme.onSurfaceVariant,
                scheme.surfaceContainerLowest,
                scheme.surfaceContainerLow,
                scheme.surfaceContainer,
                scheme.surfaceContainerHigh,
                scheme.surfaceContainerHighest,
                scheme.primaryFixed,
                scheme.primaryFixedDim,
                scheme.onPrimaryFixed,
                scheme.secondaryFixed,
                scheme.tertiaryFixed,
                scheme.outline,
                scheme.error,
                scheme.errorContainer,
            )
            inspectedTokens.forEach { token ->
                assertNotEquals(Color.Unspecified, token)
                assertFalse(token in defaultM3PurpleTokens)
            }
            assertNotEquals(scheme.surface, scheme.surfaceContainer)
            assertNotEquals(scheme.surfaceContainer, scheme.surfaceContainerHigh)
        }

        assertTrue(isColorBright(LightColors.surface))
        assertTrue(isColorBright(LightColors.surfaceContainer))
        assertFalse(isColorBright(LightColors.onSurface))
        assertTrue(isColorBright(LightColors.primaryContainer))
        assertFalse(isColorBright(LightColors.onPrimaryContainer))

        assertFalse(isColorBright(DarkColors.surface))
        assertFalse(isColorBright(DarkColors.surfaceContainer))
        assertTrue(isColorBright(DarkColors.onSurface))
        assertFalse(isColorBright(DarkColors.primaryContainer))
        assertTrue(isColorBright(DarkColors.onPrimaryContainer))
        assertNotEquals(LightColors.background, DarkColors.background)
    }

    @Test
    fun appTypography_definesAll30Material3ExpressiveSlotsAndExtensions() {
        val allStyles = listOf(
            AppTypography.displayLarge,
            AppTypography.displayMedium,
            AppTypography.displaySmall,
            AppTypography.headlineLarge,
            AppTypography.headlineMedium,
            AppTypography.headlineSmall,
            AppTypography.titleLarge,
            AppTypography.titleMedium,
            AppTypography.titleSmall,
            AppTypography.bodyLarge,
            AppTypography.bodyMedium,
            AppTypography.bodySmall,
            AppTypography.labelLarge,
            AppTypography.labelMedium,
            AppTypography.labelSmall,
            AppTypography.displayLargeEmphasized,
            AppTypography.displayMediumEmphasized,
            AppTypography.displaySmallEmphasized,
            AppTypography.headlineLargeEmphasized,
            AppTypography.headlineMediumEmphasized,
            AppTypography.headlineSmallEmphasized,
            AppTypography.titleLargeEmphasized,
            AppTypography.titleMediumEmphasized,
            AppTypography.titleSmallEmphasized,
            AppTypography.bodyLargeEmphasized,
            AppTypography.bodyMediumEmphasized,
            AppTypography.bodySmallEmphasized,
            AppTypography.labelLargeEmphasized,
            AppTypography.labelMediumEmphasized,
            AppTypography.labelSmallEmphasized,
            AppTypography.menuItemText,
            AppTypography.heroAmountText,
        )

        allStyles.forEach { style ->
            assertEquals(FontFamily.SansSerif, style.fontFamily)
            assertTrue(style.fontSize.value > 0f)
            assertTrue(style.lineHeight.value >= style.fontSize.value)
        }
        assertEquals(45f, AppTypography.displayMedium.fontSize.value, 0.001f)
        assertEquals(45f, AppTypography.displayMediumEmphasized.fontSize.value, 0.001f)
        assertEquals(48f, AppTypography.heroAmountText.fontSize.value, 0.001f)
        assertEquals("tnum", AppTypography.heroAmountText.fontFeatureSettings)
        assertEquals("tnum", AppTypography.titleLargeEmphasized.withTabularNumbers().fontFeatureSettings)
        assertEquals(AppTypography.bodyLarge, AppTypography.menuItemText)
    }

    @Test
    fun groupedCardShape_expressiveShapes_andTopSheetShape_handleAllTiersAndPositions() {
        fun CornerSize.toPx(): Float = toPx(testSize, testDensity)

        val single = groupedCardShape(isFirst = true, isLast = true)
        assertEquals(cornerGroupOuter.value, single.topStart.toPx(), 0.001f)
        assertEquals(cornerGroupOuter.value, single.topEnd.toPx(), 0.001f)
        assertEquals(cornerGroupOuter.value, single.bottomStart.toPx(), 0.001f)
        assertEquals(cornerGroupOuter.value, single.bottomEnd.toPx(), 0.001f)

        val first = groupedCardShape(isFirst = true, isLast = false)
        assertEquals(cornerGroupOuter.value, first.topStart.toPx(), 0.001f)
        assertEquals(cornerGroupInner.value, first.bottomStart.toPx(), 0.001f)

        val middle = groupedCardShape(isFirst = false, isLast = false)
        assertEquals(cornerGroupInner.value, middle.topStart.toPx(), 0.001f)
        assertEquals(cornerGroupInner.value, middle.bottomEnd.toPx(), 0.001f)

        val last = groupedCardShape(isFirst = false, isLast = true)
        assertEquals(cornerGroupInner.value, last.topStart.toPx(), 0.001f)
        assertEquals(cornerGroupOuter.value, last.bottomStart.toPx(), 0.001f)

        val pressed = pressedGroupedCardShape()
        assertEquals(cornerGroupPressed.value, pressed.topStart.toPx(), 0.001f)
        assertEquals(cornerGroupPressed.value, pressed.bottomEnd.toPx(), 0.001f)

        val sheet = topSheetShape()
        assertEquals(cornerSheetTop.value, sheet.topStart.toPx(), 0.001f)
        assertEquals(cornerSheetTop.value, sheet.topEnd.toPx(), 0.001f)
        assertEquals(0f, sheet.bottomStart.toPx(), 0.001f)
        assertEquals(0f, sheet.bottomEnd.toPx(), 0.001f)

        assertEquals(20f, AppShapes.largeIncreased.topStart.toPx(), 0.001f)
        assertEquals(32f, AppShapes.extraLargeIncreased.topStart.toPx(), 0.001f)
        assertEquals(48f, AppShapes.extraExtraLarge.topStart.toPx(), 0.001f)
        assertNotEquals(AppShapes.small, AppShapes.medium)
    }

    @Test
    fun appDimensions_alignExpressiveRadiiAndHeroMetrics() {
        val dims = AppDimensions()
        assertEquals(32.dp, dims.titleDimensions.payablesTitleTopPadding)
        assertEquals(64.dp, dims.titleDimensions.payablesTitleToOverviewSpacing)
        assertEquals(4.dp, dims.spacing.navBarContentBottomMargin)
        assertEquals(8.dp, dims.radii.sm)
        assertEquals(12.dp, dims.radii.md)
        assertEquals(16.dp, dims.radii.lg)
        assertEquals(20.dp, dims.radii.largeIncreased)
        assertEquals(32.dp, dims.radii.extraLargeIncreased)
        assertEquals(48.dp, dims.radii.xxl)
        assertEquals(24.dp, dims.radii.groupOuter)
        assertEquals(4.dp, dims.radii.groupInner)
        assertEquals(12.dp, dims.radii.groupPressed)
        assertEquals(2.dp, dims.cardDimensions.stackedGap)
    }

    @Test
    fun appDimensions_defineTopAppBarClearanceTokens() {
        val dims = AppDimensions()
        assertEquals(24.dp, dims.spacing.appBarBottomClearance)
    }

    @Test
    fun contrastAndThemeHelpers_respectBrightnessAndTonalSurfaces() {
        val onLight = contrastColorsFor(Color.White)
        assertEquals(Color.Black, onLight.primary)
        assertEquals(Color.Black.copy(alpha = 0.72f), onLight.secondary)

        val onDark = contrastColorsFor(Color.Black)
        assertEquals(Color.White, onDark.primary)
        assertEquals(Color.White.copy(alpha = 0.72f), onDark.secondary)

        val lightHeader = defaultPayableHeaderColor(isDarkTheme = false)
        val darkHeader = defaultPayableHeaderColor(isDarkTheme = true)
        assertTrue(isColorBright(lightHeader))
        assertFalse(isColorBright(darkHeader))

        assertEquals(
            LightColors.surfaceContainerLowest,
            optionBadgeBackgroundColor(LightColors, isDarkTheme = false),
        )
        assertEquals(
            DarkColors.surfaceContainerHigh,
            optionBadgeBackgroundColor(DarkColors, isDarkTheme = true),
        )
        assertEquals(LightColors.surfaceContainer, expressiveCardContainerColor(LightColors, emphasized = false))
        assertEquals(LightColors.surfaceContainerHigh, expressiveCardContainerColor(LightColors, emphasized = true))
    }

    @Test
    fun buildDashboardTheme_usesOpaqueTonalSurfaceContainersAndExpressiveType() {
        val dims = AppDimensions()
        val lightDashboard = buildDashboardTheme(dims, LightColors)
        val darkDashboard = buildDashboardTheme(dims, DarkColors)

        assertEquals(LightColors.surfaceContainer, lightDashboard.cardContainerColor)
        assertEquals(DarkColors.surfaceContainer, darkDashboard.cardContainerColor)
        assertEquals(LightColors.surfaceContainerHigh, lightDashboard.emphasizedCardContainerColor)
        assertEquals(DarkColors.surfaceContainerHigh, darkDashboard.emphasizedCardContainerColor)
        assertEquals(LightColors.surfaceContainerHigh, lightDashboard.menuContainerColor)
        assertNotEquals(lightDashboard.cardContainerColor, darkDashboard.cardContainerColor)
        assertEquals(AppTypography.displayMediumEmphasized, lightDashboard.titleTextStyle)
        assertEquals(AppTypography.titleLargeEmphasized, lightDashboard.sectionHeaderTextStyle)
        assertEquals(dims.spacing.navBarContentBottomMargin, lightDashboard.bottomNavContentMargin)
        assertEquals(dims.menuDimensions.width, lightDashboard.menuWidth)
        assertEquals(dims.menuDimensions.offsetX, lightDashboard.menuOffsetX)
        assertEquals(AppTypography.menuItemText, lightDashboard.menuItemTextStyle)
    }

    @Test
    fun expressiveTransitionTokens_matchMaterial3SpringPhysics() {
        assertEquals(0.8f, AppTransitions.EXPRESSIVE_DEFAULT_SPATIAL_DAMPING, 0.001f)
        assertEquals(380f, AppTransitions.EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS, 0.001f)
        assertEquals(0.6f, AppTransitions.EXPRESSIVE_FAST_SPATIAL_DAMPING, 0.001f)
        assertEquals(800f, AppTransitions.EXPRESSIVE_FAST_SPATIAL_STIFFNESS, 0.001f)
        assertEquals(1.0f, AppTransitions.EXPRESSIVE_DEFAULT_EFFECTS_DAMPING, 0.001f)
        assertEquals(1600f, AppTransitions.EXPRESSIVE_DEFAULT_EFFECTS_STIFFNESS, 0.001f)
    }

    @Test
    fun resolveAppGradientPalette_adaptsLightAndDarkStopsWithCalibratedAlphas() {
        val lightPalette = resolveAppGradientPalette(colorScheme = LightColors, isDarkTheme = false)
        assertEquals(LightColors.background, lightPalette.base)
        assertEquals(LightColors.primaryContainer.copy(alpha = 0.68f), lightPalette.topStartGlow)
        assertEquals(LightColors.tertiaryContainer.copy(alpha = 0.52f), lightPalette.upperEndGlow)
        assertEquals(LightColors.secondaryContainer.copy(alpha = 0.34f), lightPalette.bottomEndGlow)

        val darkPalette = resolveAppGradientPalette(colorScheme = DarkColors, isDarkTheme = true)
        assertEquals(DarkColors.background, darkPalette.base)
        assertEquals(DarkColors.primary.copy(alpha = 0.16f), darkPalette.topStartGlow)
        assertEquals(DarkColors.tertiary.copy(alpha = 0.11f), darkPalette.upperEndGlow)
        assertEquals(DarkColors.secondary.copy(alpha = 0.07f), darkPalette.bottomEndGlow)

        assertNotEquals(lightPalette, darkPalette)
        assertTrue(lightPalette.topStartGlow.alpha > lightPalette.upperEndGlow.alpha)
        assertTrue(lightPalette.upperEndGlow.alpha > lightPalette.bottomEndGlow.alpha)
        assertTrue(darkPalette.topStartGlow.alpha in 0.05f..0.25f)
        assertTrue(darkPalette.upperEndGlow.alpha in 0.05f..0.25f)
        assertTrue(darkPalette.bottomEndGlow.alpha in 0.03f..0.20f)
    }

    @Test
    fun appGradientPalette_withGlowIntensityScalesAndClampsSafely() {
        val darkPalette = resolveAppGradientPalette(colorScheme = DarkColors, isDarkTheme = true)

        val muted = darkPalette.withGlowIntensity(0f)
        assertEquals(darkPalette.base, muted.base)
        assertEquals(0f, muted.topStartGlow.alpha, 0.0001f)
        assertEquals(0f, muted.upperEndGlow.alpha, 0.0001f)
        assertEquals(0f, muted.bottomEndGlow.alpha, 0.0001f)

        assertEquals(darkPalette, darkPalette.withGlowIntensity(1f))
        assertEquals(darkPalette, darkPalette.withGlowIntensity(1.5f))
        assertEquals(muted, darkPalette.withGlowIntensity(-0.5f))
    }

    @Test
    fun gradientPresets_parseFromStorageAndResolveDistinctLightAndDarkPalettes() {
        assertEquals(AppGradientPreset.Adaptive, AppGradientPreset.fromStoredValue(null))
        assertEquals(AppGradientPreset.Adaptive, AppGradientPreset.fromStoredValue("unknown_preset"))
        AppGradientPreset.entries.forEach { preset ->
            assertEquals(preset, AppGradientPreset.fromStoredValue(preset.storageKey))
            assertEquals(preset, AppGradientPreset.fromStoredValue(preset.name))
        }

        val lightPalettes = AppGradientPreset.entries.map { preset ->
            resolveAppGradientPalette(LightColors, isDarkTheme = false, preset = preset).also { palette ->
                assertEquals(LightColors.background, palette.base)
                assertTrue(palette.topStartGlow.alpha in 0.50f..0.85f)
                assertTrue(palette.upperEndGlow.alpha in 0.40f..0.70f)
                assertTrue(palette.bottomEndGlow.alpha in 0.25f..0.50f)
                assertEquals(palette, palette.forSwatchPreview(isDarkTheme = false))
            }
        }
        assertEquals(AppGradientPreset.entries.size, lightPalettes.toSet().size)

        val darkPalettes = AppGradientPreset.entries.map { preset ->
            resolveAppGradientPalette(DarkColors, isDarkTheme = true, preset = preset).also { palette ->
                assertEquals(DarkColors.background, palette.base)
                assertTrue(palette.topStartGlow.alpha in 0.05f..0.25f)
                assertTrue(palette.upperEndGlow.alpha in 0.05f..0.25f)
                assertTrue(palette.bottomEndGlow.alpha in 0.03f..0.20f)
                val preview = palette.forSwatchPreview(isDarkTheme = true)
                assertTrue(preview.topStartGlow.alpha > palette.topStartGlow.alpha)
                assertTrue(preview.topStartGlow.alpha <= 0.55f)
            }
        }
        assertEquals(AppGradientPreset.entries.size, darkPalettes.toSet().size)
    }

    @Test
    fun computeTopBarAlphaFromContentFade_waitsUntilThresholdAndClamps() {
        assertEquals(0f, computeTopBarAlphaFromContentFade(0f), 0.0001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(0.5f), 0.0001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(0.9f), 0.0001f)
        assertEquals(0.5f, computeTopBarAlphaFromContentFade(0.95f), 0.001f)
        assertEquals(1f, computeTopBarAlphaFromContentFade(1f), 0.0001f)
        assertEquals(1f, computeTopBarAlphaFromContentFade(1.4f), 0.0001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(-0.2f), 0.0001f)
    }

    @Test
    fun titleDimensions_preserveClassicHeroSpacing() {
        val dims = AppDimensions()
        assertEquals(32.dp, dims.titleDimensions.payablesTitleTopPadding)
        assertEquals(16.dp, dims.titleDimensions.payablesTitleHorizontalPadding)
        assertEquals(64.dp, dims.titleDimensions.payablesTitleToOverviewSpacing)
    }

    @Test
    fun resolveFrostedGlassPalette_calibratesTranslucentTintAndAdaptsToBackdropPresets() {
        val oceanLight = resolveAppGradientPalette(LightColors, isDarkTheme = false, preset = AppGradientPreset.Ocean)
        val sunsetLight = resolveAppGradientPalette(LightColors, isDarkTheme = false, preset = AppGradientPreset.Sunset)

        val lightSolid = resolveFrostedGlassPalette(LightColors, isDarkTheme = false)
        val lightOcean = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, backdropPalette = oceanLight)
        val lightSunset = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, backdropPalette = sunsetLight)
        val lightEmphasized = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, emphasized = true, backdropPalette = oceanLight)
        val lightDragging = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, isDragging = true, backdropPalette = oceanLight)

        assertTrue(lightSolid.topTint.alpha in 0.65f..0.85f)
        assertTrue(lightOcean.topTint.alpha in 0.45f..0.68f)
        assertTrue(lightOcean.bottomTint.alpha < lightOcean.topTint.alpha)
        assertTrue(lightEmphasized.topTint.alpha > lightOcean.topTint.alpha)
        assertTrue(lightDragging.topTint.alpha > 0.85f)
        assertTrue(lightOcean.topBorder.alpha > lightOcean.bottomBorder.alpha)
        assertNotEquals(lightOcean.topTint, lightSunset.topTint)
        assertNotEquals(lightOcean.bottomTint, lightSunset.bottomTint)

        val oceanDark = resolveAppGradientPalette(DarkColors, isDarkTheme = true, preset = AppGradientPreset.Ocean)
        val sunsetDark = resolveAppGradientPalette(DarkColors, isDarkTheme = true, preset = AppGradientPreset.Sunset)

        val darkSolid = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true)
        val darkOcean = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true, backdropPalette = oceanDark)
        val darkSunset = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true, backdropPalette = sunsetDark)
        val darkEmphasized = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true, emphasized = true, backdropPalette = oceanDark)
        val darkDragging = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true, isDragging = true, backdropPalette = oceanDark)

        assertTrue(darkSolid.topTint.alpha in 0.55f..0.80f)
        assertTrue(darkOcean.topTint.alpha in 0.45f..0.68f)
        assertTrue(darkOcean.bottomTint.alpha < darkOcean.topTint.alpha)
        assertTrue(darkEmphasized.topTint.alpha > darkOcean.topTint.alpha)
        assertTrue(darkDragging.topTint.alpha > 0.85f)
        assertTrue(darkOcean.topBorder.alpha > darkOcean.bottomBorder.alpha)
        assertNotEquals(darkOcean.topTint, darkSunset.topTint)
        assertNotEquals(lightOcean, darkOcean)
    }

    @Test
    fun resolveFrostedGlassPalette_handlesMenusAndCustomTintedCards() {
        val sunsetLight = resolveAppGradientPalette(LightColors, isDarkTheme = false, preset = AppGradientPreset.Sunset)
        val menuLight = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, backdropPalette = sunsetLight, isMenu = true)
        val menuDark = resolveFrostedGlassPalette(DarkColors, isDarkTheme = true, isMenu = true)

        assertTrue(menuLight.topTint.alpha >= 0.85f)
        assertTrue(menuLight.bottomTint.alpha >= 0.78f)
        assertTrue(menuDark.topTint.alpha >= 0.85f)
        assertTrue(menuLight.topBorder.alpha > menuLight.bottomBorder.alpha)

        val customOpaque = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, customTintColor = Color(0xFFEF4444))
        val customTranslucent = resolveFrostedGlassPalette(LightColors, isDarkTheme = false, customTintColor = LightColors.errorContainer.copy(alpha = 0.35f))
        assertTrue(customOpaque.topTint.alpha >= 0.80f)
        assertTrue(customTranslucent.topTint.alpha in 0.50f..0.75f)
    }

    @Test
    fun resolveFrostedGlassPalette_handlesDialogsSheetsAndButtonsCleanly() {
        val auroraLight = resolveAppGradientPalette(LightColors, isDarkTheme = false, preset = AppGradientPreset.Aurora)
        val dialogLightBlurred = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            backdropPalette = auroraLight,
            role = FrostedGlassRole.Dialog,
            blurredBehind = true,
        )
        val dialogLightFallback = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            backdropPalette = auroraLight,
            role = FrostedGlassRole.Dialog,
            blurredBehind = false,
        )
        val sheetDark = resolveFrostedGlassPalette(
            colorScheme = DarkColors,
            isDarkTheme = true,
            role = FrostedGlassRole.Sheet,
            blurredBehind = true,
        )
        val cardInOverlay = resolveFrostedGlassPalette(
            colorScheme = DarkColors,
            isDarkTheme = true,
            role = FrostedGlassRole.Card,
            inOverlay = true,
        )
        val menuDark = resolveFrostedGlassPalette(
            colorScheme = DarkColors,
            isDarkTheme = true,
            role = FrostedGlassRole.Menu,
        )
        val menuDarkBlurred = resolveFrostedGlassPalette(
            colorScheme = DarkColors,
            isDarkTheme = true,
            role = FrostedGlassRole.Menu,
            blurredBehind = true,
        )
        assertTrue(dialogLightBlurred.topTint.alpha in 0.74f..0.84f)
        assertTrue(dialogLightFallback.topTint.alpha >= 0.94f)
        assertTrue(dialogLightBlurred.bottomTint.alpha < dialogLightBlurred.topTint.alpha)
        assertTrue(dialogLightBlurred.topBorder.alpha > dialogLightBlurred.bottomBorder.alpha)
        assertTrue(sheetDark.topTint.alpha in 0.68f..0.76f)
        assertTrue(sheetDark.bottomTint.alpha < sheetDark.topTint.alpha)
        assertEquals(Color.Transparent, sheetDark.bottomBorder)
        assertTrue(cardInOverlay.topTint.alpha >= 0.74f)
        assertTrue(menuDark.bottomTint.alpha >= 0.90f)
        assertTrue(menuDarkBlurred.topTint.alpha in 0.70f..0.78f)

        val ctaEnabled = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            backdropPalette = auroraLight,
            customTintColor = LightColors.primary,
            role = FrostedGlassRole.Button,
            enabled = true,
        )
        val ctaDisabled = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            backdropPalette = auroraLight,
            customTintColor = LightColors.primary,
            role = FrostedGlassRole.Button,
            enabled = false,
        )
        val subtlePill = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            backdropPalette = auroraLight,
            role = FrostedGlassRole.Button,
            subtle = true,
        )
        assertTrue(ctaEnabled.topTint.alpha >= 0.80f)
        assertTrue(ctaDisabled.topTint.alpha < ctaEnabled.topTint.alpha * 0.6f)
        assertTrue(subtlePill.topTint.alpha in 0.40f..0.60f)
        assertTrue(subtlePill.bottomTint.alpha < subtlePill.topTint.alpha)
    }

    @Test
    fun computeDashboardTitleTransition_interpolatesHeroAndTopBarSmoothlyWithOverlap() {
        val rest = computeDashboardTitleTransition(0f)
        assertEquals(1f, rest.heroAlpha, 0.0001f)
        assertEquals(1f, rest.heroScale, 0.0001f)
        assertEquals(0f, rest.heroTranslationYDp, 0.0001f)
        assertEquals(0f, rest.topBarAlpha, 0.0001f)
        assertTrue(rest.topBarTranslationYDp > 0f)

        val heroPhase = computeDashboardTitleTransition(0.22f)
        assertTrue(heroPhase.heroAlpha in 0.05f..0.95f)
        assertEquals(0f, heroPhase.topBarAlpha, 0.0001f)
        assertTrue(heroPhase.heroScale < 1f && heroPhase.heroScale > 0.64f)
        assertTrue(heroPhase.heroTranslationYDp > 0f)

        val barPhase = computeDashboardTitleTransition(0.72f)
        assertEquals(0f, barPhase.heroAlpha, 0.0001f)
        assertTrue(barPhase.topBarAlpha in 0.05f..0.95f)
        assertTrue(barPhase.topBarScale > 1f)

        // Ensure hero and top-bar titles never render simultaneously (zero doubling).
        for (step in 0..100) {
            val state = computeDashboardTitleTransition(step / 100f)
            assertFalse(state.heroAlpha > 0.001f && state.topBarAlpha > 0.001f)
        }

        val collapsed = computeDashboardTitleTransition(1f)
        assertEquals(0f, collapsed.heroAlpha, 0.0001f)
        assertEquals(0.64f, collapsed.heroScale, 0.0001f)
        assertEquals(1f, collapsed.topBarAlpha, 0.0001f)
        assertEquals(1f, collapsed.topBarScale, 0.0001f)
        assertEquals(0f, collapsed.topBarTranslationYDp, 0.0001f)
        assertEquals(collapsed, computeDashboardTitleTransition(1.5f))
        assertEquals(rest, computeDashboardTitleTransition(-0.5f))
    }

    @Test
    fun computeDashboardTitleSnapTarget_magnetsScrollCleanlyBetweenExpandedAndCollapsed() {
        val range = 200
        assertEquals(null, computeDashboardTitleSnapTarget(0, range, lastScrollDelta = 5, canScrollForward = true))
        assertEquals(null, computeDashboardTitleSnapTarget(range, range, lastScrollDelta = -5, canScrollForward = true))

        // Tiny scroll down rebounds cleanly to expanded top; gentle downward drag snaps into AppBar.
        assertEquals(0, computeDashboardTitleSnapTarget(20, range, lastScrollDelta = 10, canScrollForward = true))
        assertEquals(range, computeDashboardTitleSnapTarget(50, range, lastScrollDelta = 10, canScrollForward = true))

        // Gentle upward pull from collapsed snaps cleanly back open; tiny jitter stays collapsed.
        assertEquals(0, computeDashboardTitleSnapTarget(140, range, lastScrollDelta = -10, canScrollForward = true))
        assertEquals(range, computeDashboardTitleSnapTarget(180, range, lastScrollDelta = -10, canScrollForward = true))

        // Do not try to snap forward past end of a short non-scrollable list: snap back to 0.
        assertEquals(0, computeDashboardTitleSnapTarget(80, range, lastScrollDelta = 10, canScrollForward = false))
    }

    @Test
    fun resolveEffectiveTitleCollapseRangePx_adaptsToShortAndUnmeasuredScreens() {
        val fullRange = 216
        val minRange = 72

        // Initial unmeasured frame (Int.MAX_VALUE) and normal tall screens use full collapse range.
        assertEquals(fullRange, resolveEffectiveTitleCollapseRangePx(Int.MAX_VALUE, fullRange, minRange))
        assertEquals(fullRange, resolveEffectiveTitleCollapseRangePx(600, fullRange, minRange))

        // Medium overflow between minRange and fullRange caps cleanly to maxScrollPx.
        assertEquals(140, resolveEffectiveTitleCollapseRangePx(140, fullRange, minRange))

        // Non-scrollable or tiny overflow below minRange disables snap locking.
        assertEquals(0, resolveEffectiveTitleCollapseRangePx(0, fullRange, minRange))
        assertEquals(0, resolveEffectiveTitleCollapseRangePx(40, fullRange, minRange))
    }

    @Test
    fun frostedGlassConfig_computesEffectiveRolesAndMasterOverride() {
        val defaultConfig = FrostedGlassConfig()
        assertTrue(defaultConfig.enabled)
        assertTrue(defaultConfig.cardsEffective)
        assertTrue(defaultConfig.cardIconsEffective)
        assertTrue(defaultConfig.buttonsEffective)
        assertTrue(defaultConfig.menusEffective)
        assertTrue(defaultConfig.sheetsAndDialogsEffective)
        assertEquals(5, defaultConfig.enabledRoleCount)

        val partialConfig = defaultConfig.copy(buttons = false, menus = false)
        assertTrue(partialConfig.cardsEffective)
        assertTrue(partialConfig.cardIconsEffective)
        assertFalse(partialConfig.buttonsEffective)
        assertFalse(partialConfig.menusEffective)
        assertTrue(partialConfig.sheetsAndDialogsEffective)
        assertEquals(3, partialConfig.enabledRoleCount)

        val masterOff = partialConfig.copy(enabled = false)
        assertFalse(masterOff.cardsEffective)
        assertFalse(masterOff.cardIconsEffective)
        assertFalse(masterOff.buttonsEffective)
        assertFalse(masterOff.menusEffective)
        assertFalse(masterOff.sheetsAndDialogsEffective)
        assertTrue(masterOff.cards)
        assertTrue(masterOff.cardIcons)
        assertFalse(masterOff.buttons)
        assertEquals(3, masterOff.enabledRoleCount)

        assertFalse(FrostedGlassConfig.Disabled.enabled)
        assertFalse(FrostedGlassConfig.Disabled.cardIconsEffective)
        assertEquals(0, FrostedGlassConfig.Disabled.enabledRoleCount)
    }

    @Test
    fun buildFrostedFallbackColors_preservesSheenAndBottomEndpoints() {
        val topTint = Color(0x80FFFFFF)
        val bottomTint = Color(0x40000000)
        val sheenTop = Color(0x66FFFFFF)
        val colors = buildFrostedFallbackColors(topTint, bottomTint, sheenTop)

        assertEquals(FrostedGradientStops.size, colors.size)
        val topAlpha = (colors.first() ushr 24) and 0xFF
        val bottomAlpha = (colors.last() ushr 24) and 0xFF
        assertTrue(topAlpha > bottomAlpha)
        assertEquals(0x40, bottomAlpha)
    }

    @Test
    fun lerpFrostedGlassPalette_interpolatesAllPaletteChannels() {
        val start = FrostedGlassPalette(
            topTint = Color.Black,
            bottomTint = Color.Black,
            sheenTop = Color.Transparent,
            topBorder = Color.Black,
            bottomBorder = Color.Black,
        )
        val end = FrostedGlassPalette(
            topTint = Color.White,
            bottomTint = Color.White,
            sheenTop = Color.White,
            topBorder = Color.White,
            bottomBorder = Color.White,
        )

        assertEquals(start, lerpFrostedGlassPalette(start, end, 0f))
        assertEquals(end, lerpFrostedGlassPalette(start, end, 1f))
        val mid = lerpFrostedGlassPalette(start, end, 0.5f)
        assertEquals(lerp(Color.Black, Color.White, 0.5f), mid.topTint)
        assertEquals(0.5f, mid.sheenTop.alpha, 0.01f)
    }

    @Test
    fun generateCustomColorScheme_preservesSurfaceHierarchyAndContrast() {
        val seeds = listOf(
            CustomColorPreset.Emerald.seedColor,
            CustomColorPreset.Violet.seedColor,
            Color(0xFFFFEB3B),
            Color.Black,
            Color.White,
        )
        seeds.forEach { seed ->
            val light = generateCustomColorScheme(seedColor = seed, isDarkTheme = false)
            val dark = generateCustomColorScheme(seedColor = seed, isDarkTheme = true)

            assertTrue(light.background.luminance() > dark.background.luminance())
            assertTrue(light.surfaceContainerLowest.luminance() >= light.surfaceContainerHigh.luminance())
            assertTrue(dark.surfaceContainerHighest.luminance() >= dark.surfaceContainerLow.luminance())
            assertNotEquals(light.primary, light.onPrimary)
            assertNotEquals(dark.primary, dark.onPrimary)
            assertNotEquals(light.primaryContainer, light.onPrimaryContainer)
            assertNotEquals(dark.primaryContainer, dark.onPrimaryContainer)
        }
    }

    @Test
    fun appColorPaletteMode_resolvesStoredAndLegacyFallbacks() {
        assertEquals(AppColorPaletteMode.Custom, AppColorPaletteMode.fromStoredValue("Custom"))
        assertEquals(AppColorPaletteMode.Default, AppColorPaletteMode.fromStoredValue("Default"))
        assertEquals(AppColorPaletteMode.System, AppColorPaletteMode.fromStoredValue(null, legacyDynamicFallback = true))
        assertEquals(AppColorPaletteMode.Default, AppColorPaletteMode.fromStoredValue(null, legacyDynamicFallback = false))
    }

    @Test
    fun settingsManager_definesExpectedFreshInstallAppearanceDefaults() {
        assertEquals("System", SettingsManager.DEFAULT_APP_THEME)
        assertTrue(SettingsManager.DEFAULT_USE_DYNAMIC_COLOR)
        assertFalse(SettingsManager.DEFAULT_USE_GRADIENT_BACKGROUND)
        assertFalse(SettingsManager.DEFAULT_USE_FROSTED_GLASS_DESIGN)

        val defaultInstallFrostedConfig = FrostedGlassConfig(enabled = SettingsManager.DEFAULT_USE_FROSTED_GLASS_DESIGN)
        assertFalse(defaultInstallFrostedConfig.enabled)
        assertFalse(defaultInstallFrostedConfig.cardsEffective)
        assertFalse(defaultInstallFrostedConfig.cardIconsEffective)
        assertFalse(defaultInstallFrostedConfig.buttonsEffective)
        assertFalse(defaultInstallFrostedConfig.menusEffective)
        assertFalse(defaultInstallFrostedConfig.sheetsAndDialogsEffective)
    }

    @Test
    fun resolveFrostedGlassPalette_iconBadgeHandlesTranslucentAndOpaqueTints() {
        val opaqueLight = resolveFrostedGlassPalette(
            colorScheme = LightColors,
            isDarkTheme = false,
            customTintColor = LightColors.secondaryContainer,
            role = FrostedGlassRole.IconBadge,
        )
        assertTrue(opaqueLight.topTint.alpha in 0.55f..0.80f)
        assertTrue(opaqueLight.sheenTop.alpha > 0.15f)
        assertTrue(opaqueLight.topBorder.alpha > opaqueLight.bottomBorder.alpha)

        val categoryColor = Color(0xFF06B6D4)
        val softTintedDark = resolveFrostedGlassPalette(
            colorScheme = DarkColors,
            isDarkTheme = true,
            customTintColor = categoryColor.copy(alpha = 0.18f),
            role = FrostedGlassRole.IconBadge,
        )
        assertTrue(softTintedDark.topTint.alpha in 0.45f..0.70f)
        assertTrue(softTintedDark.topTint.alpha > softTintedDark.bottomTint.alpha)
        assertTrue(softTintedDark.topBorder.alpha > softTintedDark.bottomBorder.alpha)
    }
}
