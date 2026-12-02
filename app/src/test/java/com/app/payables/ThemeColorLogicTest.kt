package com.app.payables

import android.os.Build
import androidx.compose.ui.graphics.Color
import com.app.payables.theme.DarkColors
import com.app.payables.theme.LightColors
import com.app.payables.theme.brandPrimary
import com.app.payables.theme.brandSecondary
import com.app.payables.theme.brandTertiary
import com.app.payables.theme.isDynamicColorSupported
import com.app.payables.theme.resolveStaticColorScheme
import com.app.payables.theme.shouldUseDynamicColor
import com.app.payables.util.isColorBright
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorLogicTest {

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
    fun fallbackSchemes_defineCompleteNonDefaultBrandTokensWithValidLuminance() {
        assertEquals(brandPrimary, LightColors.primary)
        assertEquals(brandSecondary, LightColors.secondary)
        assertEquals(brandTertiary, LightColors.tertiary)

        val defaultM3PurpleTokens = setOf(
            Color(0xFF6750A4),
            Color(0xFFEADDFF),
            Color(0xFFD0BCFF),
            Color(0xFF4F378B)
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
                scheme.surfaceContainer,
                scheme.surfaceContainerHigh,
                scheme.outline,
                scheme.error,
                scheme.errorContainer
            )
            inspectedTokens.forEach { token ->
                assertNotEquals(Color.Unspecified, token)
                assertFalse(token in defaultM3PurpleTokens)
            }
        }

        assertTrue(isColorBright(LightColors.surface))
        assertFalse(isColorBright(LightColors.onSurface))
        assertTrue(isColorBright(LightColors.primaryContainer))
        assertFalse(isColorBright(LightColors.onPrimaryContainer))

        assertFalse(isColorBright(DarkColors.surface))
        assertTrue(isColorBright(DarkColors.onSurface))
        assertFalse(isColorBright(DarkColors.primaryContainer))
        assertTrue(isColorBright(DarkColors.onPrimaryContainer))
        assertNotEquals(LightColors.background, DarkColors.background)
    }
}
