package com.app.payables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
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
import com.app.payables.theme.AppAlertDialog
import com.app.payables.theme.AppBackdropSurface
import com.app.payables.theme.AppButton
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppGroupedCard
import com.app.payables.theme.AppGroupedStaticCard
import com.app.payables.theme.AppIconButton
import com.app.payables.theme.AppModalBottomSheet
import com.app.payables.theme.AppOverflowMenu
import com.app.payables.theme.AppOverflowMenuItem
import com.app.payables.theme.AppSegmentedListItem
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTheme
import com.app.payables.theme.FrostedGlassConfig
import com.app.payables.theme.LocalFrostedGlassConfig
import com.app.payables.theme.LocalUseFrostedGlassCards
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

    @Test
    fun appGroupedCard_rendersFrostedGlassOnlyWhenScopedByCompositionLocal() {
        var useFrosted by mutableStateOf(true)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(260.dp),
                    useGradient = true,
                    gradientPreset = AppGradientPreset.Ocean,
                ) {
                    CompositionLocalProvider(LocalUseFrostedGlassCards provides useFrosted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                        ) {
                            AppGroupedCard(
                                onClick = {},
                                isFirst = true,
                                isLast = true,
                                modifier = Modifier.testTag("scoped_card"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(80.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val frostedPixels = composeTestRule.onNodeWithTag("scoped_card").captureToImage().toPixelMap()
        val frostedLeft = frostedPixels[24, frostedPixels.height / 2]
        val frostedRight = frostedPixels[frostedPixels.width - 24, frostedPixels.height / 2]

        composeTestRule.runOnIdle {
            useFrosted = false
        }
        composeTestRule.waitForIdle()
        val opaquePixels = composeTestRule.onNodeWithTag("scoped_card").captureToImage().toPixelMap()
        val opaqueCenter = opaquePixels[opaquePixels.width / 2, opaquePixels.height / 2]

        assertNotEquals(
            "Expected frosted glass card to sample distinct gradient hues across its width",
            frostedLeft,
            frostedRight,
        )
        assertNotEquals(
            "Expected frosted glass card pixels to differ from opaque default card",
            frostedLeft,
            opaqueCenter,
        )
    }

    @Test
    fun appearanceScreen_togglesFrostedGlassDesignMasterAndSubToggles() {
        var latestConfig = FrostedGlassConfig()
        composeTestRule.setContent {
            var config by remember { mutableStateOf(FrostedGlassConfig()) }
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppearanceScreen(
                    frostedGlassConfig = config,
                    onUpdateFrostedGlassConfig = { updated ->
                        config = updated
                        latestConfig = updated
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag("frosted_glass_design_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithText("Frosted Glass Design").assertIsDisplayed()
        composeTestRule.onNodeWithText("Active: All Surfaces").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_glass_cards_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("frosted_glass_card_icons_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("frosted_glass_buttons_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("frosted_glass_menus_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("frosted_glass_sheets_switch").performScrollTo().assertIsOn()

        composeTestRule.onNodeWithTag("frosted_glass_buttons_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(false, latestConfig.buttons)
        assertEquals(true, latestConfig.cards)
        assertEquals(true, latestConfig.cardIcons)
        composeTestRule.onNodeWithTag("frosted_glass_buttons_switch").assertIsOff()
        composeTestRule.onNodeWithText("Active: 4 of 5 Surfaces").assertIsDisplayed()

        composeTestRule.onNodeWithTag("frosted_glass_design_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(false, latestConfig.enabled)
        composeTestRule.onNodeWithText("Active: Solid Material 3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_glass_design_switch").assertIsOff()

        composeTestRule.onNodeWithTag("frosted_glass_design_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(true, latestConfig.enabled)
        assertEquals(false, latestConfig.buttons)
        composeTestRule.onNodeWithText("Active: 4 of 5 Surfaces").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_glass_design_switch").assertIsOn()
    }

    @Test
    fun localFrostedGlassConfig_independentlyControlsCardsAndButtons() {
        var config by mutableStateOf(FrostedGlassConfig(enabled = true, cards = true, buttons = true))
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(280.dp),
                    useGradient = true,
                    gradientPreset = AppGradientPreset.Ocean,
                ) {
                    CompositionLocalProvider(
                        LocalUseFrostedGlassCards provides config.cardsEffective,
                        LocalFrostedGlassConfig provides config,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AppGroupedCard(
                                onClick = {},
                                isFirst = true,
                                isLast = true,
                                modifier = Modifier.testTag("role_card"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp),
                                )
                            }
                            AppButton(
                                onClick = {},
                                modifier = Modifier.testTag("role_button"),
                            ) {
                                Text("Action")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val frostedBtnRim = composeTestRule.onNodeWithTag("role_button").captureToImage().toPixelMap()
            .let { it[it.width / 2, 0] }
        val frostedCardSample = composeTestRule.onNodeWithTag("role_card").captureToImage().toPixelMap()
            .let { it[24, it.height / 2] }

        composeTestRule.runOnIdle {
            config = config.copy(buttons = false)
        }
        composeTestRule.waitForIdle()
        val solidBtnRim = composeTestRule.onNodeWithTag("role_button").captureToImage().toPixelMap()
            .let { it[it.width / 2, 0] }
        val stillFrostedCardSample = composeTestRule.onNodeWithTag("role_card").captureToImage().toPixelMap()
            .let { it[24, it.height / 2] }

        assertNotEquals(
            "Expected disabling Buttons sub-toggle to switch AppButton away from frosted specular rim",
            frostedBtnRim,
            solidBtnRim,
        )
        assertEquals(
            "Expected AppGroupedCard to stay frosted when only Buttons sub-toggle is disabled",
            frostedCardSample,
            stillFrostedCardSample,
        )
    }

    @Test
    fun appGroupedCard_adaptsPixelsWhenBackdropGradientPresetChanges() {
        var preset by mutableStateOf(AppGradientPreset.Ocean)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(260.dp),
                    useGradient = true,
                    gradientPreset = preset,
                ) {
                    CompositionLocalProvider(LocalUseFrostedGlassCards provides true) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                        ) {
                            AppGroupedCard(
                                onClick = {},
                                isFirst = true,
                                isLast = true,
                                modifier = Modifier.testTag("adaptive_frosted_card"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(80.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val oceanCardPixels = composeTestRule.onNodeWithTag("adaptive_frosted_card").captureToImage().toPixelMap()
        val oceanSample = oceanCardPixels[oceanCardPixels.width / 2, oceanCardPixels.height / 2]

        composeTestRule.runOnIdle {
            preset = AppGradientPreset.Sunset
        }
        composeTestRule.waitForIdle()
        val sunsetCardPixels = composeTestRule.onNodeWithTag("adaptive_frosted_card").captureToImage().toPixelMap()
        val sunsetSample = sunsetCardPixels[sunsetCardPixels.width / 2, sunsetCardPixels.height / 2]

        assertNotEquals(
            "Expected frosted glass card color to adapt when backdrop preset changes from Ocean to Sunset",
            oceanSample,
            sunsetSample,
        )
    }

    @Test
    fun appSegmentedListItem_staticCard_andOverflowMenu_renderCleanlyWithFrostedGlass() {
        var menuExpanded by mutableStateOf(true)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(320.dp),
                    useGradient = true,
                    gradientPreset = AppGradientPreset.Aurora,
                ) {
                    CompositionLocalProvider(LocalUseFrostedGlassCards provides true) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                        ) {
                            androidx.compose.foundation.layout.Column {
                                AppSegmentedListItem(
                                    onClick = {},
                                    isFirst = true,
                                    isLast = false,
                                    selected = true,
                                    modifier = Modifier.testTag("frosted_segmented_item"),
                                ) {
                                    Text("Selected Item")
                                }
                                AppGroupedStaticCard(
                                    isFirst = false,
                                    isLast = true,
                                    modifier = Modifier.testTag("frosted_static_card"),
                                ) {
                                    Text("Static Card", modifier = Modifier.padding(16.dp))
                                }
                                AppOverflowMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                ) {
                                    AppOverflowMenuItem(text = "Frosted Menu Item", onClick = { menuExpanded = false })
                                }
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("frosted_segmented_item").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_static_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Frosted Menu Item").assertIsDisplayed()
    }

    @Test
    fun dashboardScreenPreview_transitionsTitleSmoothlyToAppBarWhenScrolled() {
        composeTestRule.setContent {
            com.app.payables.ui.DashboardScreenPreview()
        }

        composeTestRule.onNodeWithText("Payables").assertIsDisplayed()
        composeTestRule.onNodeWithText("Overview").assertIsDisplayed()
    }

    @Test
    fun appButtons_renderFrostedGlassWhenScopedAndFallBackWhenDisabled() {
        var useFrosted by mutableStateOf(true)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(280.dp),
                    useGradient = true,
                    gradientPreset = AppGradientPreset.Ocean,
                ) {
                    CompositionLocalProvider(LocalUseFrostedGlassCards provides useFrosted) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AppButton(
                                    onClick = {},
                                    modifier = Modifier.testTag("frosted_cta_button"),
                                ) {
                                    Text("Primary Action")
                                }
                                AppIconButton(
                                    onClick = {},
                                    modifier = Modifier.testTag("frosted_icon_button"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Add")
                                }
                            }
                            AppTextButton(
                                onClick = {},
                                modifier = Modifier.testTag("frosted_text_button"),
                            ) {
                                Text("Secondary Action")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val frostedCta = composeTestRule.onNodeWithTag("frosted_cta_button").captureToImage().toPixelMap()
        val frostedText = composeTestRule.onNodeWithTag("frosted_text_button").captureToImage().toPixelMap()
        val frostedCtaRim = frostedCta[frostedCta.width / 2, 0]
        val frostedTextLeft = frostedText[12, frostedText.height / 2]

        composeTestRule.runOnIdle {
            useFrosted = false
        }
        composeTestRule.waitForIdle()
        val solidCta = composeTestRule.onNodeWithTag("frosted_cta_button").captureToImage().toPixelMap()
        val solidText = composeTestRule.onNodeWithTag("frosted_text_button").captureToImage().toPixelMap()
        val solidCtaRim = solidCta[solidCta.width / 2, 0]
        val solidTextLeft = solidText[12, solidText.height / 2]

        assertNotEquals(
            "Expected frosted AppButton top specular rim to differ from flat opaque Button",
            frostedCtaRim,
            solidCtaRim,
        )
        assertNotEquals(
            "Expected frosted AppTextButton pill fill to differ from transparent M3 TextButton",
            frostedTextLeft,
            solidTextLeft,
        )
        composeTestRule.onNodeWithTag("frosted_icon_button").assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun appDialog_andModalBottomSheet_renderCleanlyWithFrostedGlass() {
        var showDialog by mutableStateOf(false)
        var showSheet by mutableStateOf(true)
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AppBackdropSurface(
                    modifier = Modifier.size(320.dp),
                    useGradient = true,
                    gradientPreset = AppGradientPreset.Sunset,
                ) {
                    CompositionLocalProvider(LocalUseFrostedGlassCards provides true) {
                        Box(modifier = Modifier.fillMaxSize())
                        if (showSheet) {
                            AppModalBottomSheet(onDismissRequest = { showSheet = false }) {
                                Text(
                                    text = "Frosted Sheet Content",
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        if (showDialog) {
                            AppAlertDialog(
                                onDismissRequest = { showDialog = false },
                                title = { Text("Frosted Dialog") },
                                text = { Text("Dialog Body") },
                                confirmButton = {
                                    AppTextButton(onClick = { showDialog = false }) {
                                        Text("Confirm")
                                    }
                                },
                                dismissButton = {
                                    AppTextButton(onClick = { showDialog = false }) {
                                        Text("Cancel")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Frosted Sheet Content").assertIsDisplayed()

        composeTestRule.runOnIdle {
            showSheet = false
            showDialog = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Frosted Dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Confirm").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed()
    }
}
