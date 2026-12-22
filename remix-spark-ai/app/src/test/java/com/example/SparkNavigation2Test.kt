package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.ui.navigation.DestinationLoadState
import com.example.ui.navigation.SparkHubScreen
import com.example.data.navigation.SparkPlace
import com.example.ui.navigation.SparkBottomNavMetrics
import com.example.ui.navigation.SparkBottomNavVisibilityPolicy
import com.example.ui.navigation.SparkBottomNavigationBar
import com.example.ui.navigation.SparkDestinationLoadingOverlay
import com.example.ui.navigation.SparkNavigationController
import com.example.ui.navigation.SparkNavigationIcons
import com.example.ui.navigation.SparkNavigationRegistry
import com.example.ui.screens.main.ChatSidebarDrawer
import com.example.ui.screens.main.MainTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkNavigation2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `registry preserves four main screens separately from optional shortcuts`() {
        val destinations = SparkNavigationRegistry.destinations
        assertEquals(4, destinations.size)
        assertEquals(
            listOf(MainTab.CHAT, MainTab.PROJECTS, MainTab.CODE, MainTab.HUB),
            destinations.map { it.tab }
        )
        assertEquals(
            listOf("Chat", "Projects", "Spark Code", "Spark Hub"),
            destinations.map { it.accessibilityLabel }
        )
        assertFalse(destinations.any { it.accessibilityLabel.equals("Settings", ignoreCase = true) })
        assertFalse(destinations.any { it.accessibilityLabel.equals("Research", ignoreCase = true) })
    }

    @Test
    fun `custom vector icon family provides distinct active and inactive icons for all four slots`() {
        MainTab.entries.forEach { tab ->
            val activeIcon = SparkNavigationIcons.iconFor(tab, isSelected = true)
            val inactiveIcon = SparkNavigationIcons.iconFor(tab, isSelected = false)
            assertNotEquals("Active and inactive icons must differ for $tab", activeIcon, inactiveIcon)
        }
    }

    @Test
    fun `visibility policy hides bottom nav ONLY for expanded Chat composer or blocking overlay`() {
        // Visible on all 4 tabs by default
        MainTab.entries.forEach { tab ->
            assertTrue(
                SparkBottomNavVisibilityPolicy.shouldShowBottomNav(
                    activeTab = tab,
                    isChatComposerExpandedFocused = false,
                    isBlockingOverlayOpen = false
                )
            )
        }

        // Intentional single exception: Chat composer expanded/focused hides bottom nav
        assertFalse(
            SparkBottomNavVisibilityPolicy.shouldShowBottomNav(
                activeTab = MainTab.CHAT,
                isChatComposerExpandedFocused = true,
                isBlockingOverlayOpen = false
            )
        )

        // Switching to Projects/Code/Artifacts restores bottom nav even if stale flag was true
        assertTrue(
            SparkBottomNavVisibilityPolicy.shouldShowBottomNav(
                activeTab = MainTab.PROJECTS,
                isChatComposerExpandedFocused = true,
                isBlockingOverlayOpen = false
            )
        )

        // Blocking full-screen overlay (Settings, Research, etc.) hides bottom nav
        assertFalse(
            SparkBottomNavVisibilityPolicy.shouldShowBottomNav(
                activeTab = MainTab.CHAT,
                isChatComposerExpandedFocused = false,
                isBlockingOverlayOpen = true
            )
        )
    }

    @Test
    fun `rapid destination switching cancels obsolete loads and lets latest destination always win`() = runTest {
        val controller = SparkNavigationController(initialTab = MainTab.CHAT)
        val projectsDeferred = CompletableDeferred<Unit>()
        val codeDeferred = CompletableDeferred<Unit>()
        var projectsCompleted = false
        var codeCompleted = false

        // Rapid sequence: Chat -> Projects -> Code -> Chat -> Projects
        controller.selectDestination(MainTab.PROJECTS, this) {
            projectsDeferred.await()
            projectsCompleted = true
        }
        assertEquals(MainTab.PROJECTS, controller.activeTab)
        assertTrue(controller.isActiveDestinationLoading())

        // Immediately switch to Code before Projects finishes
        controller.selectDestination(MainTab.CODE, this) {
            codeDeferred.await()
            codeCompleted = true
        }
        assertEquals(MainTab.CODE, controller.activeTab)
        assertTrue(controller.isActiveDestinationLoading())

        // Switch back to cached Chat (zero loading indicator)
        controller.selectDestination(MainTab.CHAT, this)
        assertEquals(MainTab.CHAT, controller.activeTab)
        assertFalse(controller.isActiveDestinationLoading())

        // Complete stale deferreds — neither may overwrite activeTab!
        projectsDeferred.complete(Unit)
        codeDeferred.complete(Unit)
        advanceUntilIdle()

        assertEquals(MainTab.CHAT, controller.activeTab)
        assertFalse("Cancelled Projects warmup must not commit", projectsCompleted)
        assertFalse("Cancelled Code warmup must not commit", codeCompleted)

        // Now load Projects cleanly and verify subsequent visit is cached with zero spinner
        controller.selectDestination(MainTab.PROJECTS, this) {
            // Instant real warmup
        }
        advanceUntilIdle()
        assertEquals(MainTab.PROJECTS, controller.activeTab)
        assertTrue(controller.isDestinationCached(MainTab.PROJECTS))
        assertFalse(controller.isActiveDestinationLoading())

        // Re-visiting cached Projects after Chat shows zero loading
        controller.selectDestination(MainTab.CHAT, this)
        controller.selectDestination(MainTab.PROJECTS, this) {
            error("Cached destination must not re-run warmup")
        }
        assertEquals(MainTab.PROJECTS, controller.activeTab)
        assertEquals(DestinationLoadState.Ready, controller.loadStateFor(MainTab.PROJECTS))
    }

    @Test
    fun `destination back returns to Chat from secondary tabs and yields on Chat`() {
        val controller = SparkNavigationController(initialTab = MainTab.CHAT)
        assertFalse(controller.handleDestinationBack())

        controller.selectDestination(MainTab.CODE)
        assertEquals(MainTab.CODE, controller.activeTab)
        assertTrue(controller.handleDestinationBack())
        assertEquals(MainTab.CHAT, controller.activeTab)

        controller.selectDestination(MainTab.HUB)
        assertTrue(controller.handleDestinationBack())
        assertEquals(MainTab.CHAT, controller.activeTab)
    }

    @Test
    fun `default bottom navigation renders four compact icon-only slots with capsule and zero text labels`() {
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
        composeRule.onNodeWithTag("spark_nav_item_chat").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("spark_nav_item_projects").assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_item_code").assertIsDisplayed()
        composeRule.onNodeWithTag("spark_nav_item_hub").assertIsDisplayed()

        // Icon-only requirement: zero permanent text labels in bottom nav
        composeRule.onNodeWithText("Chat").assertDoesNotExist()
        composeRule.onNodeWithText("Projects").assertDoesNotExist()
        composeRule.onNodeWithText("Spark Code").assertDoesNotExist()
        composeRule.onNodeWithText("Spark Hub").assertDoesNotExist()
        composeRule.onNodeWithText("Settings").assertDoesNotExist()
        composeRule.onNodeWithText("Research").assertDoesNotExist()

        // Tap each destination and verify single source of truth updates cleanly
        composeRule.onNodeWithTag("spark_nav_item_projects").performClick()
        composeRule.waitForIdle()
        assertEquals(MainTab.PROJECTS, selectedTab)
        composeRule.onNodeWithTag("spark_nav_item_projects").assertIsSelected()

        composeRule.onNodeWithTag("spark_nav_item_code").performClick()
        composeRule.waitForIdle()
        assertEquals(MainTab.CODE, selectedTab)
        composeRule.onNodeWithTag("spark_nav_item_code").assertIsSelected()

        composeRule.onNodeWithTag("spark_nav_item_hub").performClick()
        composeRule.waitForIdle()
        assertEquals(MainTab.HUB, selectedTab)
        composeRule.onNodeWithTag("spark_nav_item_hub").assertIsSelected()

        // Sizing guardrails match spec
        assertTrue(SparkBottomNavMetrics.BarContentHeight.value in 60f..76f)
        assertTrue(SparkBottomNavMetrics.IconVisualSize.value in 22f..24f)
        assertTrue(SparkBottomNavMetrics.MinTouchTarget.value >= 48f)
    }

    @Test
    fun `Spark Hub replaces the placeholder and opens the same sidebar and Chat`() {
        var sidebarOpened = false
        var destination: SparkPlace? = null
        composeRule.setContent {
            SparkHubScreen(onOpenSidebar = { sidebarOpened = true },
                onOpen = { destination = it }, onReorder = {}, onChange = {})
        }
        composeRule.onNodeWithTag("spark_hub").assertIsDisplayed()
        composeRule.onNodeWithText("Spark Hub").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_sidebar").performClick()
        assertTrue(sidebarOpened)
        composeRule.onNodeWithTag("hub_chat").performClick()
        assertEquals(SparkPlace.CHAT, destination)
    }

    @Test
    fun `single contextual destination loading overlay toggles cleanly`() {
        var isLoading by mutableStateOf(true)

        composeRule.setContent {
            SparkDestinationLoadingOverlay(visible = isLoading, isDark = false)
        }

        composeRule.onNodeWithTag("spark_destination_loading_indicator").assertIsDisplayed()

        isLoading = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_destination_loading_indicator").assertDoesNotExist()
    }

    @Test
    fun `sidebar exposes relocated Research and Settings destinations and dismisses cleanly via close button`() {
        var isOpen by mutableStateOf(true)
        var researchOpened = false
        var settingsOpened = false

        composeRule.setContent {
            ChatSidebarDrawer(
                isOpen = isOpen,
                sessions = emptyList(),
                currentSessionId = null,
                pinnedSessionIds = emptySet(),
                pendingUndoSession = null,
                onClose = { isOpen = false },
                onOpen = { isOpen = true },
                onNavigateResearch = { researchOpened = true },
                onNavigateSettings = { settingsOpened = true }
            )
        }

        composeRule.onNodeWithTag("chat_sidebar_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_close_button").assertIsDisplayed()

        // Tap Settings -> invokes callback and dismisses sidebar
        composeRule.onNodeWithTag("sidebar_nav_settings", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(settingsOpened)
        assertFalse(isOpen)

        // Reopen and tap Research -> invokes callback and dismisses sidebar
        isOpen = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sidebar_nav_research", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(researchOpened)
        assertFalse(isOpen)

        // Reopen and tap Close button -> dismisses cleanly
        isOpen = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sidebar_close_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertFalse(isOpen)

        // Reopen and tap Scrim -> dismisses cleanly
        isOpen = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sidebar_scrim").performClick()
        composeRule.waitForIdle()
        assertFalse(isOpen)
    }
}
