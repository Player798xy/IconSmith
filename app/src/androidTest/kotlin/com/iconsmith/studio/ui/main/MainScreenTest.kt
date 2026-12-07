package com.iconsmith.studio.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import com.iconsmith.studio.ui.theme.IconSmithTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setup() {
        composeTestRule.setContent {
            IconSmithTheme {
                MainScreen()
            }
        }
    }

    @Test
    fun studioHeader_exists() {
        composeTestRule.onNodeWithText("ICONSMITH").assertExists()
    }

    @Test
    fun navigationTabs_switchBetweenIconsAndStyleAndKeepSearchBar() {
        composeTestRule.onNodeWithText("Search apps").assertIsDisplayed()
        composeTestRule.onNodeWithText("Classic").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dot Matrix").assertIsDisplayed()

        composeTestRule.onNodeWithText("Style").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Search apps").assertDoesNotExist()
        composeTestRule.onNodeWithText("Look").assertIsDisplayed()
        composeTestRule.onNodeWithText("Shape").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Icons").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Edited (0)").assertIsDisplayed()
    }

    @Test
    fun solidColorSwatches_switchBackgroundAndIconColors() {
        composeTestRule.onNodeWithText("Style").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Colors").assertIsDisplayed()
        composeTestRule.onNodeWithText("Background").assertIsDisplayed()
        composeTestRule.onNodeWithText("Icon").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Cyan").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("#00D4D4").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Icon").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Black").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("#000000").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun customOverrideFilter_togglesEmptyStateWhenNoOverrides() {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithText("Loading installed apps").fetchSemanticsNodes().isEmpty()
        }

        composeTestRule.onNodeWithText("Edited (0)").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("No edited icons yet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Show all apps").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("No edited icons yet").assertDoesNotExist()
    }

    @Test
    fun applyGuideSheet_opensFromHelpAndDismisses() {
        composeTestRule.onNodeWithContentDescription("How to apply").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("How to apply").assertIsDisplayed()
        composeTestRule.onNodeWithText("Samsung").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Samsung Theme Park preset").assertIsDisplayed()
        composeTestRule.onNodeWithText("Done").assertIsDisplayed()

        composeTestRule.onNodeWithText("Done").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("How to apply").assertDoesNotExist()
    }

    @Test
    fun swipeLeftAndRight_switchesBetweenIconsAndStyle() {
        composeTestRule.onNodeWithText("Edited (0)").assertIsDisplayed()

        composeTestRule.onRoot().performTouchInput {
            swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 250)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Look").assertIsDisplayed()

        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(width * 0.15f, height * 0.30f),
                end = Offset(width * 0.85f, height * 0.30f),
                durationMillis = 250,
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Edited (0)").assertIsDisplayed()
    }

    @Test
    fun customColorPicker_expands2dPaletteAndSwapsColors() {
        composeTestRule.onNodeWithText("Style").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Custom color").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Hue").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Swap").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("#FFFFFF").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun lookControls_toggle3dDepthAndOmitLegacyOptions() {
        composeTestRule.onNodeWithText("Style").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Glyph Only").assertDoesNotExist()
        composeTestRule.onNodeWithText("Red accent dot").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("3D depth").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("3D depth").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Reset").performScrollTo().assertIsDisplayed()
    }
}
