package com.app.payables

import android.os.Build
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.app.payables.theme.AppDimensions
import com.app.payables.theme.AppShapes
import com.app.payables.theme.AppTransitions
import com.app.payables.theme.AppTypography
import com.app.payables.theme.DarkColors
import com.app.payables.theme.LightColors
import com.app.payables.theme.brandPrimary
import com.app.payables.theme.brandSecondary
import com.app.payables.theme.brandTertiary
import com.app.payables.theme.buildDashboardTheme
import com.app.payables.theme.computeTopBarAlphaFromContentFade
import com.app.payables.theme.contrastColorsFor
import com.app.payables.theme.cornerGroupInner
import com.app.payables.theme.cornerGroupOuter
import com.app.payables.theme.cornerGroupPressed
import com.app.payables.theme.cornerSheetTop
import com.app.payables.theme.defaultPayableHeaderColor
import com.app.payables.theme.expressiveCardContainerColor
import com.app.payables.theme.groupedCardShape
import com.app.payables.theme.heroAmountText
import com.app.payables.theme.isDynamicColorSupported
import com.app.payables.theme.menuItemText
import com.app.payables.theme.optionBadgeBackgroundColor
import com.app.payables.theme.pressedGroupedCardShape
import com.app.payables.theme.resolveStaticColorScheme
import com.app.payables.theme.shouldUseDynamicColor
import com.app.payables.theme.topSheetShape
import com.app.payables.theme.withTabularNumbers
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
    fun computeTopBarAlphaFromContentFade_clampsProperly() {
        assertEquals(0f, computeTopBarAlphaFromContentFade(-0.5f), 0.001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(0f), 0.001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(0.89f), 0.001f)
        assertEquals(0f, computeTopBarAlphaFromContentFade(0.9f), 0.001f)
        assertEquals(0.5f, computeTopBarAlphaFromContentFade(0.95f), 0.01f)
        assertEquals(1f, computeTopBarAlphaFromContentFade(1f), 0.001f)
        assertEquals(1f, computeTopBarAlphaFromContentFade(1.4f), 0.001f)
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
}
