package com.app.payables

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.app.payables.theme.AppBackdropSurface
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppTheme
import com.app.payables.ui.settings.AppearanceScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppBackdropSurfaceInstrumentedTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun appBackdropSurface_rendersGradientAndPreservesContentColorInDarkAndLightModes() {
        assertGradientDrawnForTheme(darkTheme = true)
    }

    @Test
    fun appBackdropSurface_rendersGradientInLightMode() {
        assertGradientDrawnForTheme(darkTheme = false)
    }

    @Test
    fun appBackdropSurface_handlesZeroSizeWithoutCrashing() {
        composeTestRule.setContent {
            AppTheme(darkTheme = true, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier
                        .size(0.dp)
                        .testTag("zero_backdrop"),
                ) {}
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun appBackdropSurface_rendersFlatBackgroundWhenUseGradientIsFalse() {
        composeTestRule.setContent {
            AppTheme(darkTheme = true, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier
                        .size(200.dp)
                        .testTag("solid_backdrop"),
                    useGradient = false,
                ) {
                    Text("Solid Content")
                }
            }
        }

        composeTestRule.onNodeWithText("Solid Content").assertIsDisplayed()
        composeTestRule.waitForIdle()

        val pixels = composeTestRule.onNodeWithTag("solid_backdrop").captureToImage().toPixelMap()
        val glowPeakX = (pixels.width * 0.14f).toInt().coerceIn(0, pixels.width - 1)
        val glowPeakY = (pixels.height * 0.06f).toInt().coerceIn(0, pixels.height - 1)
        val baseCornerX = (pixels.width * 0.04f).toInt().coerceIn(0, pixels.width - 1)
        val baseCornerY = (pixels.height * 0.96f).toInt().coerceIn(0, pixels.height - 1)

        assertEquals(
            "Expected flat canvas color when useGradient is false",
            pixels[baseCornerX, baseCornerY],
            pixels[glowPeakX, glowPeakY],
        )
    }

    @Test
    fun appearanceScreen_togglesGradientBackgroundSwitchAndStatusText() {
        var latestValue = true
        composeTestRule.setContent {
            var useGradient by remember { mutableStateOf(true) }
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppearanceScreen(
                    useGradientBackground = useGradient,
                    onToggleGradientBackground = { enabled ->
                        useGradient = enabled
                        latestValue = enabled
                    },
                )
            }
        }

        composeTestRule.onNodeWithText("Gradient Background").assertIsDisplayed()
        composeTestRule.onNodeWithText("Active: Adaptive Gradient").assertIsDisplayed()
        composeTestRule.onNodeWithTag("gradient_background_switch").assertIsOn()

        composeTestRule.onNodeWithTag("gradient_background_switch").performClick()
        composeTestRule.waitForIdle()

        assertEquals(false, latestValue)
        composeTestRule.onNodeWithText("Active: Solid Surface").assertIsDisplayed()
        composeTestRule.onNodeWithTag("gradient_background_switch").assertIsOff()

        composeTestRule.onNodeWithTag("gradient_background_switch").performClick()
        composeTestRule.waitForIdle()

        assertEquals(true, latestValue)
        composeTestRule.onNodeWithText("Active: Adaptive Gradient").assertIsDisplayed()
        composeTestRule.onNodeWithTag("gradient_background_switch").assertIsOn()
    }

    @Test
    fun appearanceScreen_selectsGradientPresetSwatchesAndUpdatesActiveLabel() {
        var latestPreset = AppGradientPreset.Adaptive
        composeTestRule.setContent {
            var selectedPreset by remember { mutableStateOf(AppGradientPreset.Adaptive) }
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppearanceScreen(
                    useGradientBackground = true,
                    selectedGradientPreset = selectedPreset,
                    onSelectGradientPreset = { preset ->
                        selectedPreset = preset
                        latestPreset = preset
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag("gradient_preset_ocean").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("gradient_preset_adaptive").assertIsSelected()
        composeTestRule.onNodeWithTag("gradient_preset_ocean").assertIsNotSelected()

        composeTestRule.onNodeWithTag("gradient_preset_sunset").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(AppGradientPreset.Sunset, latestPreset)
        composeTestRule.onNodeWithTag("gradient_preset_sunset").assertIsSelected()
        composeTestRule.onNodeWithText("Active: Sunset Gradient").assertIsDisplayed()
    }

    @Test
    fun appBackdropSurface_rendersDistinctPixelsForDifferentGradientPresets() {
        var preset by mutableStateOf(AppGradientPreset.Ocean)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier
                        .size(200.dp)
                        .testTag("preset_backdrop"),
                    useGradient = true,
                    gradientPreset = preset,
                ) {}
            }
        }

        composeTestRule.waitForIdle()
        val oceanPixels = composeTestRule.onNodeWithTag("preset_backdrop").captureToImage().toPixelMap()
        val glowPeakX = (oceanPixels.width * 0.14f).toInt().coerceIn(0, oceanPixels.width - 1)
        val glowPeakY = (oceanPixels.height * 0.06f).toInt().coerceIn(0, oceanPixels.height - 1)
        val oceanPeakColor = oceanPixels[glowPeakX, glowPeakY]

        composeTestRule.runOnIdle {
            preset = AppGradientPreset.Sunset
        }
        composeTestRule.waitForIdle()
        val sunsetPixels = composeTestRule.onNodeWithTag("preset_backdrop").captureToImage().toPixelMap()
        val sunsetPeakColor = sunsetPixels[glowPeakX, glowPeakY]

        assertNotEquals(
            "Expected Ocean and Sunset gradient presets to render distinct peak colors",
            oceanPeakColor,
            sunsetPeakColor,
        )
    }

    private fun assertGradientDrawnForTheme(darkTheme: Boolean) {
        var resolvedContentColor = Color.Unspecified
        var expectedOnBackground = Color.Unspecified

        composeTestRule.setContent {
            AppTheme(darkTheme = darkTheme, useDynamicColor = false) {
                expectedOnBackground = MaterialTheme.colorScheme.onBackground
                AppBackdropSurface(
                    modifier = Modifier
                        .size(200.dp)
                        .testTag("backdrop"),
                ) {
                    resolvedContentColor = LocalContentColor.current
                    Text("Backdrop Content")
                }
            }
        }

        composeTestRule.onNodeWithText("Backdrop Content").assertIsDisplayed()
        composeTestRule.runOnIdle {
            assertEquals(expectedOnBackground, resolvedContentColor)
        }

        val pixels = composeTestRule.onNodeWithTag("backdrop").captureToImage().toPixelMap()
        val glowPeakX = (pixels.width * 0.14f).toInt().coerceIn(0, pixels.width - 1)
        val glowPeakY = (pixels.height * 0.06f).toInt().coerceIn(0, pixels.height - 1)
        val baseCornerX = (pixels.width * 0.04f).toInt().coerceIn(0, pixels.width - 1)
        val baseCornerY = (pixels.height * 0.96f).toInt().coerceIn(0, pixels.height - 1)

        assertNotEquals(
            "Expected radial glow peak to differ from base canvas corner",
            pixels[baseCornerX, baseCornerY],
            pixels[glowPeakX, glowPeakY],
        )
    }
}
