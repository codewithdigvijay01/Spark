package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.example.ui.components.DeepResearchAvailability
import com.example.ui.components.SparkPlusButton
import com.example.ui.components.SparkPlusWorkspaceSheet
import com.example.ui.navigation.SparkBottomNavigationBar
import com.example.ui.navigation.SparkNavigationController
import com.example.ui.navigation.SparkTabFadeLoadingView
import com.example.ui.screens.main.MainTab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkNavigation3AndPlus2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `rapid continuous tab switching cancels intermediate mounts and commits only final destination`() = runTest {
        var fakeClockMs = 1_000L
        val controller = SparkNavigationController(
            initialTab = MainTab.CHAT,
            rapidSwitchSettleMs = 100L,
            rapidTapWindowMs = 350L,
            clockMs = { fakeClockMs }
        )

        var projectsWarmupRuns = 0
        var codeWarmupRuns = 0

        // Rapid sequence within 40ms intervals: Chat -> Projects -> Code -> Artifacts
        controller.selectDestination(MainTab.PROJECTS, this) { projectsWarmupRuns++ }
        assertEquals(MainTab.PROJECTS, controller.activeTab)
        assertEquals(MainTab.CHAT, controller.committedTab)
        assertTrue(controller.isTransitioningTab)

        fakeClockMs += 40L
        advanceTimeBy(40L)
        controller.selectDestination(MainTab.CODE, this) { codeWarmupRuns++ }
        assertEquals(MainTab.CODE, controller.activeTab)
        assertEquals(MainTab.CHAT, controller.committedTab)
        assertTrue(controller.isTransitioningTab)

        fakeClockMs += 40L
        advanceTimeBy(40L)
        controller.selectDestination(MainTab.HUB, this)
        assertEquals(MainTab.HUB, controller.activeTab)
        assertTrue(controller.isTransitioningTab)

        // Let the final tap settle
        advanceUntilIdle()
        assertEquals(MainTab.HUB, controller.activeTab)
        assertEquals(MainTab.HUB, controller.committedTab)
        assertFalse(controller.isTransitioningTab)

        // Intermediate unmounted tabs MUST NEVER have executed warmup work
        assertEquals(0, projectsWarmupRuns)
        assertEquals(0, codeWarmupRuns)
    }

    @Test
    fun `idle switch back to cached destination commits immediately without artificial delay`() = runTest {
        var fakeClockMs = 10_000L
        val controller = SparkNavigationController(
            initialTab = MainTab.HUB,
            rapidSwitchSettleMs = 100L,
            rapidTapWindowMs = 350L,
            clockMs = { fakeClockMs }
        )

        // Idle tap (well outside rapid window) to cached CHAT commits synchronously
        fakeClockMs += 1_500L
        controller.selectDestination(MainTab.CHAT, this)
        assertEquals(MainTab.CHAT, controller.activeTab)
        assertEquals(MainTab.CHAT, controller.committedTab)
        assertFalse(controller.isTransitioningTab)
    }

    @Test
    fun `per-tab fade loading view renders target tab anti-aliased icon and hides cleanly`() {
        var loadingTab by mutableStateOf(MainTab.PROJECTS)
        var visible by mutableStateOf(true)

        composeRule.setContent {
            SparkTabFadeLoadingView(
                tab = loadingTab,
                visible = visible,
                isDark = false,
                reduceMotion = true
            )
        }

        composeRule.onNodeWithTag("spark_destination_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("spark_tab_fade_loading_icon_projects").assertIsDisplayed()

        loadingTab = MainTab.CODE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_tab_fade_loading_icon_code").assertIsDisplayed()

        visible = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_destination_loading_indicator").assertDoesNotExist()
    }

    @Test
    fun `navigation 3 dock renders four morphing icon slots with capsule and handles rapid taps`() {
        var selectedTab by mutableStateOf(MainTab.CHAT)

        composeRule.setContent {
            SparkBottomNavigationBar(
                selectedTab = selectedTab,
                isDark = false,
                isVisible = true,
                reduceMotion = true,
                onTabSelected = { selectedTab = it }
            )
        }

        composeRule.onNodeWithTag("spark_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_capsule").assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_icon_chat", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_icon_projects", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_icon_code", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_icon_hub", useUnmergedTree = true).assertIsDisplayed()

        // Rapidly tap across all 4 slots
        composeRule.onNodeWithTag("spark_nav_item_projects").performClick()
        composeRule.onNodeWithTag("spark_nav_item_code").performClick()
        composeRule.onNodeWithTag("spark_nav_item_hub").performClick()
        composeRule.onNodeWithTag("spark_nav_item_chat").performClick()
        composeRule.onNodeWithTag("spark_nav_item_code").performClick()
        composeRule.waitForIdle()

        assertEquals(MainTab.CODE, selectedTab)
        composeRule.onNodeWithTag("spark_nav_item_code").assertIsSelected()
    }

    @Test
    fun `plus button morphs accessibility state between open and closed and guards rapid double taps`() {
        var isOpen by mutableStateOf(false)
        var clickCount by mutableIntStateOf(0)

        composeRule.setContent {
            SparkPlusButton(
                isOpen = isOpen,
                isDark = false,
                reduceMotion = true,
                onClick = {
                    clickCount++
                    isOpen = !isOpen
                }
            )
        }

        composeRule.onNodeWithContentDescription("Add to chat").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_attach_button").performClick()
        composeRule.waitForIdle()

        // Rapid second tap immediately within guard window should be ignored
        composeRule.onNodeWithTag("chat_attach_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, clickCount)
        assertTrue(isOpen)
        composeRule.onNodeWithContentDescription("Close attachment menu").assertIsDisplayed()
    }

    @Test
    fun `plus workspace sheet renders all real sections, triggers callbacks, and dismisses cleanly`() {
        var visible by mutableStateOf(true)
        var photosClicked = false
        var cameraClicked = false
        var filesClicked = false
        var createImageClicked = false
        var deepResearchClicked = false
        var thinkHarderClicked = false
        var pluginsClicked = false
        var moreToolsClicked = false

        composeRule.setContent {
            SparkPlusWorkspaceSheet(
                visible = visible,
                isDark = false,
                reduceMotion = true,
                isDeepResearchSelected = false,
                deepResearchAvailability = DeepResearchAvailability.AVAILABLE,
                isThinkHarderSelected = true,
                onDismiss = { visible = false },
                onPhotosClick = { photosClicked = true },
                onCameraClick = { cameraClicked = true },
                onFilesClick = { filesClicked = true },
                onCreateImageClick = { createImageClicked = true },
                onDeepResearchClick = { deepResearchClicked = true },
                onThinkHarderClick = { thinkHarderClicked = true },
                onPluginsClick = { pluginsClicked = true },
                onMoreToolsClick = { moreToolsClicked = true }
            )
        }

        composeRule.onNodeWithTag("chat_attach_popup_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("plus_workspace_drag_handle").assertIsDisplayed()
        composeRule.onNodeWithText("Add to chat").assertIsDisplayed()
        composeRule.onNodeWithText("Deep Research").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Multi-source research with verified citations").assertIsDisplayed()
        composeRule.onNodeWithText("On").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("plus_action_photos").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_camera").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_files").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_create_image").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_deep_research").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_think_harder").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_plugins").performScrollTo().performClick()
        composeRule.onNodeWithTag("plus_action_more_tools").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(photosClicked)
        assertTrue(cameraClicked)
        assertTrue(filesClicked)
        assertTrue(createImageClicked)
        assertTrue(deepResearchClicked)
        assertTrue(thinkHarderClicked)
        assertTrue(pluginsClicked)
        assertTrue(moreToolsClicked)

        // Dismiss via close button
        composeRule.onNodeWithTag("plus_workspace_close_button").performClick()
        composeRule.waitForIdle()
        assertFalse(visible)
        composeRule.onNodeWithTag("chat_attach_popup_menu").assertDoesNotExist()

        // Reopen and dismiss via scrim tap above the sheet
        visible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_attach_popup_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("plus_workspace_scrim").performTouchInput {
            click(Offset(centerX, 16f))
        }
        composeRule.waitForIdle()
        assertFalse(visible)
    }

    @Test
    fun `plus workspace displays honest Deep Research status for Active, Off in Settings, and Restricted`() {
        var availability by mutableStateOf(DeepResearchAvailability.AVAILABLE)
        var isSelected by mutableStateOf(true)

        composeRule.setContent {
            SparkPlusWorkspaceSheet(
                visible = true,
                isDark = true,
                reduceMotion = true,
                isDeepResearchSelected = isSelected,
                deepResearchAvailability = availability,
                isThinkHarderSelected = false,
                onDismiss = {},
                onPhotosClick = {},
                onCameraClick = {},
                onFilesClick = {},
                onCreateImageClick = {},
                onDeepResearchClick = {},
                onThinkHarderClick = {},
                onPluginsClick = {},
                onMoreToolsClick = {}
            )
        }

        composeRule.onNodeWithText("Active").assertIsDisplayed()

        isSelected = false
        availability = DeepResearchAvailability.DISABLED_IN_SETTINGS
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Off in Settings").assertIsDisplayed()
        composeRule.onNodeWithTag("plus_action_deep_research").assertIsNotEnabled()

        availability = DeepResearchAvailability.RESTRICTED
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Restricted").assertIsDisplayed()
        composeRule.onNodeWithTag("plus_action_deep_research").assertIsNotEnabled()
    }
}
