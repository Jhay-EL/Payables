package com.app.payables

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.app.payables.theme.DarkColors
import com.app.payables.theme.FrostedGlassConfig
import com.app.payables.theme.LightColors
import com.app.payables.theme.expressiveCardContainerColor
import com.app.payables.theme.resolveAppColorScheme
import com.app.payables.theme.resolveAppGradientPalette
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DynamicColorSettingsInstrumentedTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun settingsManager_persistsDynamicColorPreference() {
        val settings = SettingsManager(context)
        val original = settings.isDynamicColorEnabled()
        try {
            settings.setUseDynamicColor(false)
            assertFalse(SettingsManager(context).isDynamicColorEnabled())

            settings.setUseDynamicColor(true)
            assertTrue(SettingsManager(context).isDynamicColorEnabled())
        } finally {
            settings.setUseDynamicColor(original)
        }
    }

    @Test
    fun settingsManager_persistsGradientPresetPreference() {
        val settings = SettingsManager(context)
        val original = settings.getGradientBackgroundPreset()
        try {
            settings.setGradientBackgroundPreset("Sunset")
            assertEquals("Sunset", SettingsManager(context).getGradientBackgroundPreset())

            settings.setGradientBackgroundPreset("Ocean")
            assertEquals("Ocean", SettingsManager(context).getGradientBackgroundPreset())
        } finally {
            settings.setGradientBackgroundPreset(original)
        }
    }

    @Test
    fun resolveAppColorScheme_matchesSystemDynamicOrStaticFallback() {
        val expectedLightDynamic = dynamicLightColorScheme(context)
        val expectedDarkDynamic = dynamicDarkColorScheme(context)

        assertColorSchemeEquals(
            expectedLightDynamic,
            resolveAppColorScheme(context, darkTheme = false, useDynamicColor = true),
        )
        assertColorSchemeEquals(
            expectedDarkDynamic,
            resolveAppColorScheme(context, darkTheme = true, useDynamicColor = true),
        )
        assertColorSchemeEquals(
            LightColors,
            resolveAppColorScheme(context, darkTheme = false, useDynamicColor = false),
        )
        assertColorSchemeEquals(
            DarkColors,
            resolveAppColorScheme(context, darkTheme = true, useDynamicColor = false),
        )
    }

    @Test
    fun resolvedColorSchemes_produceDistinctExpressiveSurfaceContainerTokens() {
        val lightScheme = resolveAppColorScheme(context, darkTheme = false, useDynamicColor = false)
        val darkScheme = resolveAppColorScheme(context, darkTheme = true, useDynamicColor = false)

        val lightStandardCard = expressiveCardContainerColor(lightScheme, emphasized = false)
        val lightHighCard = expressiveCardContainerColor(lightScheme, emphasized = true)
        val darkStandardCard = expressiveCardContainerColor(darkScheme, emphasized = false)
        val darkHighCard = expressiveCardContainerColor(darkScheme, emphasized = true)

        assertEquals(LightColors.surfaceContainer, lightStandardCard)
        assertEquals(LightColors.surfaceContainerHigh, lightHighCard)
        assertEquals(DarkColors.surfaceContainer, darkStandardCard)
        assertEquals(DarkColors.surfaceContainerHigh, darkHighCard)
        assertNotEquals(lightStandardCard, darkStandardCard)
        assertNotEquals(lightStandardCard, lightHighCard)

        val expressiveMotion = MotionScheme.expressive()
        val standardMotion = MotionScheme.standard()
        assertNotEquals(
            expressiveMotion.fastSpatialSpec<Float>(),
            standardMotion.fastSpatialSpec<Float>(),
        )
    }

    private fun assertColorSchemeEquals(expected: ColorScheme, actual: ColorScheme) {
        assertEquals(expected.primary, actual.primary)
        assertEquals(expected.onPrimary, actual.onPrimary)
        assertEquals(expected.primaryContainer, actual.primaryContainer)
        assertEquals(expected.onPrimaryContainer, actual.onPrimaryContainer)
        assertEquals(expected.inversePrimary, actual.inversePrimary)
        assertEquals(expected.secondary, actual.secondary)
        assertEquals(expected.onSecondary, actual.onSecondary)
        assertEquals(expected.secondaryContainer, actual.secondaryContainer)
        assertEquals(expected.onSecondaryContainer, actual.onSecondaryContainer)
        assertEquals(expected.tertiary, actual.tertiary)
        assertEquals(expected.onTertiary, actual.onTertiary)
        assertEquals(expected.tertiaryContainer, actual.tertiaryContainer)
        assertEquals(expected.onTertiaryContainer, actual.onTertiaryContainer)
        assertEquals(expected.background, actual.background)
        assertEquals(expected.onBackground, actual.onBackground)
        assertEquals(expected.surface, actual.surface)
        assertEquals(expected.onSurface, actual.onSurface)
        assertEquals(expected.surfaceVariant, actual.surfaceVariant)
        assertEquals(expected.onSurfaceVariant, actual.onSurfaceVariant)
        assertEquals(expected.surfaceContainer, actual.surfaceContainer)
        assertEquals(expected.surfaceContainerHigh, actual.surfaceContainerHigh)
        assertEquals(expected.outline, actual.outline)
        assertEquals(expected.error, actual.error)
        assertEquals(expected.errorContainer, actual.errorContainer)
    }

    @Test
    fun widgetUtils_tracksActiveColorSchemeWhenUncustomized() {
        val settings = SettingsManager(context)
        val originalDynamic = settings.isDynamicColorEnabled()
        val originalTheme = settings.getAppTheme()
        val hadBg = settings.hasWidgetBackgroundColor()
        val originalBg = settings.getWidgetBackgroundColor()
        val hadText = settings.hasWidgetTextColor()
        val originalText = settings.getWidgetTextColor()

        try {
            settings.clearWidgetCustomization()
            settings.setAppTheme("Light")

            settings.setUseDynamicColor(false)
            assertEquals(
                LightColors.primaryContainer.toArgb(),
                WidgetUtils.getResolvedBackgroundColor(context, settings),
            )
            assertEquals(
                LightColors.onSurface.toArgb(),
                WidgetUtils.getResolvedTextColor(context, settings),
            )

            settings.setUseDynamicColor(true)
            assertEquals(
                dynamicLightColorScheme(context).primaryContainer.toArgb(),
                WidgetUtils.getResolvedBackgroundColor(context, settings),
            )
            assertEquals(
                dynamicLightColorScheme(context).onSurface.toArgb(),
                WidgetUtils.getResolvedTextColor(context, settings),
            )
        } finally {
            settings.setUseDynamicColor(originalDynamic)
            settings.setAppTheme(originalTheme)
            if (hadBg) settings.setWidgetBackgroundColor(originalBg)
            if (hadText) settings.setWidgetTextColor(originalText)
        }
    }

    @Test
    fun resolveAppGradientPalette_adaptsDynamicAndStaticColorSchemes() {
        val dynamicLight = resolveAppGradientPalette(
            colorScheme = resolveAppColorScheme(context, darkTheme = false, useDynamicColor = true),
            isDarkTheme = false,
        )
        val dynamicDark = resolveAppGradientPalette(
            colorScheme = resolveAppColorScheme(context, darkTheme = true, useDynamicColor = true),
            isDarkTheme = true,
        )

        assertEquals(dynamicLightColorScheme(context).background, dynamicLight.base)
        assertEquals(dynamicDarkColorScheme(context).background, dynamicDark.base)
        assertNotEquals(dynamicLight.topStartGlow, dynamicDark.topStartGlow)
        assertTrue(dynamicLight.topStartGlow.alpha > 0.5f)
        assertTrue(dynamicDark.topStartGlow.alpha in 0.1f..0.25f)
    }

    @Test
    fun settingsManager_persistsGradientBackgroundPreference() {
        val settings = SettingsManager(context)
        val original = settings.isGradientBackgroundEnabled()
        try {
            settings.setGradientBackgroundEnabled(false)
            assertFalse(SettingsManager(context).isGradientBackgroundEnabled())

            settings.setGradientBackgroundEnabled(true)
            assertTrue(SettingsManager(context).isGradientBackgroundEnabled())
        } finally {
            settings.setGradientBackgroundEnabled(original)
        }
    }

    @Test
    fun settingsManager_persistsFrostedGlassCardsPreferenceAndDefaultAppearancePreferences() {
        val settings = SettingsManager(context)
        val originalCards = settings.isFrostedGlassCardsEnabled()
        val originalDesign = settings.isFrostedGlassDesignEnabled()
        try {
            assertEquals("System", SettingsManager.DEFAULT_APP_THEME)
            assertTrue(SettingsManager.DEFAULT_USE_DYNAMIC_COLOR)
            assertFalse(SettingsManager.DEFAULT_USE_GRADIENT_BACKGROUND)
            assertFalse(SettingsManager.DEFAULT_USE_FROSTED_GLASS_DESIGN)

            settings.setFrostedGlassCardsEnabled(false)
            assertFalse(SettingsManager(context).isFrostedGlassCardsEnabled())

            settings.setFrostedGlassCardsEnabled(true)
            assertTrue(SettingsManager(context).isFrostedGlassCardsEnabled())
        } finally {
            settings.setFrostedGlassCardsEnabled(originalCards)
            settings.setFrostedGlassConfig(settings.getFrostedGlassConfig().copy(enabled = originalDesign))
        }
    }

    @Test
    fun settingsManager_persistsGranularFrostedGlassConfig() {
        val settings = SettingsManager(context)
        val original = settings.getFrostedGlassConfig()
        try {
            val custom = FrostedGlassConfig(
                enabled = true,
                cards = true,
                buttons = false,
                menus = true,
                sheetsAndDialogs = false,
                cardIcons = false,
            )
            settings.setFrostedGlassConfig(custom)
            assertEquals(custom, SettingsManager(context).getFrostedGlassConfig())

            val masterDisabled = custom.copy(enabled = false)
            settings.setFrostedGlassConfig(masterDisabled)
            assertEquals(masterDisabled, SettingsManager(context).getFrostedGlassConfig())
        } finally {
            settings.setFrostedGlassConfig(original)
        }
    }
}
