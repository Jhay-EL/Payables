package com.app.payables

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.app.payables.theme.AppCollapsingTopBar
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppTheme
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.rememberCollapsingTitleState
import com.app.payables.theme.rememberPinnedTopBarScrollBehavior
import com.app.payables.ui.AddPayableScreen
import com.app.payables.ui.CustomIconsScreen
import com.app.payables.ui.PayableScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppImmersiveToolbarInstrumentedTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun appCollapsingTopBar_andAppHeroTitle_placeClassicTitleSpacingAndActions() {
        var backClicks = 0
        var saveClicks = 0

        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                val titleState = rememberCollapsingTitleState()
                val scrollBehavior = rememberPinnedTopBarScrollBehavior()
                AppTopBarScaffold(
                    scrollBehavior = scrollBehavior,
                    topBar = {
                        AppCollapsingTopBar(
                            title = "Top Bar Showcase",
                            topBarAlpha = titleState.topBarAlpha,
                            scrollBehavior = scrollBehavior,
                            onBack = { backClicks++ },
                            actions = {
                                Button(
                                    onClick = { saveClicks++ },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Save")
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding())
                            .padding(horizontal = 16.dp),
                    ) {
                        AppHeroTitle(
                            text = "Top Bar Showcase",
                            state = titleState,
                        )
                        Text("Body Content")
                    }
                }
            }
        }

        val backBounds = composeTestRule.onNodeWithContentDescription("Back")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val saveBounds = composeTestRule.onNodeWithText("Save")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeTestRule.onNodeWithText("Top Bar Showcase")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val bodyBounds = composeTestRule.onNodeWithText("Body Content")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Top App Bar navigation and Save actions should sit cleanly above AppHeroTitle",
            backBounds.bottom <= titleBounds.top && saveBounds.bottom <= titleBounds.top,
        )
        assertTrue(
            "AppHeroTitle should keep generous 32dp top / 64dp bottom spacing above body content",
            titleBounds.top - backBounds.bottom >= 24.dp && bodyBounds.top - titleBounds.bottom >= 48.dp,
        )

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        composeTestRule.onNodeWithText("Save").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, backClicks)
        assertEquals(1, saveClicks)
    }

    @Test
    fun payableScreen_compressesActionsIntoOverflowMenuAndMorphsIntoSearchTopBar() {
        composeTestRule.setContent {
            AppTheme(darkTheme = true, useDynamicColor = false) {
                PayableScreen(screenTitle = "Entertainment")
            }
        }

        val titleBounds = composeTestRule.onNodeWithText("Entertainment")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val backBounds = composeTestRule.onNodeWithContentDescription("Back")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val overflowBounds = composeTestRule.onNodeWithContentDescription("More options")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val totalBounds = composeTestRule.onNodeWithText("Total Payable")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Title, Back, and overflow menu button should sit together in TopAppBar above Total Payable",
            titleBounds.top < backBounds.bottom &&
                backBounds.top < titleBounds.bottom &&
                backBounds.bottom <= totalBounds.top &&
                overflowBounds.bottom <= totalBounds.top &&
                titleBounds.bottom <= totalBounds.top,
        )

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Add Payable").assertIsDisplayed()
        composeTestRule.onNodeWithText("Filter").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sort").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Search payables...").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Close search").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Entertainment").assertIsDisplayed()
    }

    @Test
    fun customIconsScreen_morphsCompactTopAppBarIntoBrandSearchBar() {
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                CustomIconsScreen(
                    onPick = { _, _ -> },
                    onBack = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Custom Icons").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Search brands").performClick()
        composeTestRule.waitForIdle()

        val placeholder = "Brand name or domain (e.g., Spotify)"
        composeTestRule.onNodeWithText(placeholder).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close search").assertIsDisplayed()
        composeTestRule.onNodeWithText(placeholder).performTextInput("Spotify")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Run brand search").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Close search").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Custom Icons").assertIsDisplayed()
    }

    @Test
    fun addPayableScreen_opensNativeDatePickerDialogAndPlacesSaveAtTop() {
        composeTestRule.setContent {
            AppTheme(darkTheme = false, useDynamicColor = false) {
                AddPayableScreen()
            }
        }

        val backBounds = composeTestRule.onNodeWithContentDescription("Back")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val saveBounds = composeTestRule.onNodeWithText("Save")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val infoBounds = composeTestRule.onNodeWithText("Payable Information")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Save and Back should stay pinned in the Top App Bar above form content",
            backBounds.bottom < infoBounds.top && saveBounds.bottom < infoBounds.top,
        )

        composeTestRule.onAllNodesWithContentDescription("Select date").onFirst().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun appCollapsingTopBar_keepsEdgesCrispAndMaintainsConstantColorWhenScrolled() {
        var capturedBackdropColor = Color.Transparent

        composeTestRule.setContent {
            AppTheme(darkTheme = true, useDynamicColor = false) {
                val colorScheme = MaterialTheme.colorScheme
                capturedBackdropColor = colorScheme.background
                val listState = rememberLazyListState()
                val isScrolledPast by remember {
                    derivedStateOf { listState.firstVisibleItemIndex > 0 }
                }
                val titleState = rememberCollapsingTitleState(isScrolledPastTitle = isScrolledPast)
                val scrollBehavior = rememberPinnedTopBarScrollBehavior()

                Box(
                    modifier = Modifier
                        .size(width = 320.dp, height = 420.dp)
                        .background(colorScheme.background)
                        .testTag("clean_edge_sample"),
                ) {
                    AppTopBarScaffold(
                        scrollBehavior = scrollBehavior,
                        topBar = {
                            AppCollapsingTopBar(
                                title = "Edge Clean",
                                topBarAlpha = titleState.topBarAlpha,
                                scrollBehavior = scrollBehavior,
                            )
                        },
                    ) { innerPadding ->
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                                .testTag("clean_edge_list"),
                        ) {
                            item {
                                AppHeroTitle(
                                    text = "Edge Clean",
                                    state = titleState,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            items(30) { index ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .padding(horizontal = 48.dp)
                                        .background(Color.White),
                                ) {
                                    Text("Item $index", color = Color.Black)
                                }
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val unscrolledPixels = composeTestRule.onNodeWithTag("clean_edge_sample")
            .captureToImage()
            .toPixelMap()
        val topRightSampleX = (unscrolledPixels.width * 0.85f).toInt()
        val topStripSampleY = (unscrolledPixels.height * 0.04f).toInt()
        val centerX = unscrolledPixels.width / 2
        val bottomEdgeY = (unscrolledPixels.height * 0.96f).toInt()

        val unscrolledTopPixel = unscrolledPixels[topRightSampleX, topStripSampleY]
        val bottomEdgePixel = unscrolledPixels[centerX, bottomEdgeY]

        assertEquals(capturedBackdropColor, unscrolledTopPixel)
        assertEquals(Color.White, bottomEdgePixel)

        composeTestRule.onNodeWithTag("clean_edge_list").performTouchInput {
            swipeUp(startY = bottom * 0.8f, endY = top + 40f, durationMillis = 300)
            swipeUp(startY = bottom * 0.8f, endY = top + 40f, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        val scrolledPixels = composeTestRule.onNodeWithTag("clean_edge_sample")
            .captureToImage()
            .toPixelMap()
        val scrolledTopPixel = scrolledPixels[topRightSampleX, topStripSampleY]
        val scrolledBottomPixel = scrolledPixels[centerX, bottomEdgeY]

        assertEquals(capturedBackdropColor, scrolledTopPixel)
        assertEquals(Color.White, scrolledBottomPixel)
    }
}
