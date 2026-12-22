package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.privacy.SparkPrivateSessionState
import com.example.ui.components.SparkHomeEmptyState2
import com.example.ui.components.SparkHomeEmptyStatePolicy
import com.example.ui.components.SparkHomeQuickMode
import com.example.ui.components.SparkPrivateSessionOverlay
import com.example.ui.components.SparkPrivateSessionPullTrigger
import com.example.ui.theme.SparkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatUpgradePhase2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeEmptyStatePolicy_formatsTimeGreetingAndComposerPlaceholders() {
        assertEquals("Good morning, Alex", SparkHomeEmptyStatePolicy.timeOfDayGreeting(9, "Alex"))
        assertEquals("Good afternoon, Alex", SparkHomeEmptyStatePolicy.timeOfDayGreeting(14, "Alex"))
        assertEquals("Good evening, Alex", SparkHomeEmptyStatePolicy.timeOfDayGreeting(19, "Alex"))
        assertEquals("Good night, Alex", SparkHomeEmptyStatePolicy.timeOfDayGreeting(22, "Alex"))
        assertEquals("Hi", SparkHomeEmptyStatePolicy.timeOfDayGreeting(20, "Guest"))
        assertEquals("Hi", SparkHomeEmptyStatePolicy.timeOfDayGreeting(9, "   "))

        assertEquals(
            "What do you want to learn?",
            SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
                isLearnActive = true,
                isWebSearchActive = false,
                isSparkProExplicitlySelected = false
            )
        )
        assertEquals(
            "Search the web…",
            SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
                isLearnActive = false,
                isWebSearchActive = true,
                isSparkProExplicitlySelected = false
            )
        )
        assertEquals(
            "Ask anything",
            SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
                isLearnActive = false,
                isWebSearchActive = false,
                isSparkProExplicitlySelected = true
            )
        )
        assertEquals(
            "Ask anything",
            SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
                isLearnActive = false,
                isWebSearchActive = false,
                isSparkProExplicitlySelected = false
            )
        )
        assertNull(
            SparkHomeEmptyStatePolicy.resolveActiveMode(
                isLearnActive = false,
                isWebSearchActive = false,
                isSparkProExplicitlySelected = false
            )
        )
        assertEquals(
            SparkHomeQuickMode.WEB_SEARCH,
            SparkHomeEmptyStatePolicy.resolveActiveMode(
                isLearnActive = false,
                isWebSearchActive = true,
                isSparkProExplicitlySelected = false
            )
        )
    }

    @Test
    fun homeEmptyState2_rendersWithoutOrbAndSwitchesSlidingModeChipSelection() {
        var learnClicks = 0
        var proClicks = 0
        var webClicks = 0

        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                SparkHomeEmptyState2(
                    firstName = "Aarav",
                    activeProjectName = null,
                    pinnedHomeProjects = emptyList(),
                    onOpenPinnedProject = {},
                    isDark = false,
                    isKeyboardOpen = false,
                    reduceMotion = true,
                    bottomNavClearanceDp = 64.dp,
                    isLearnActive = false,
                    isSparkProActive = true,
                    isWebSearchActive = false,
                    onLearnClick = { learnClicks++ },
                    onSparkProClick = { proClicks++ },
                    onWebSearchClick = { webClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("chat_home_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_home_greeting").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_home_heading").assertIsDisplayed()
        composeRule.onNodeWithText("What can I help with?").assertIsDisplayed()
        for (tag in listOf("home_mode_chip_learn", "home_mode_chip_spark_pro", "home_mode_chip_web_search",
            "chat_home_suggestions_column", "chat_home_sliding_indicator")) {
            composeRule.onNodeWithTag(tag).assertDoesNotExist()
        }
        composeRule.onNodeWithTag("chat_home_ideas").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_home_sliding_indicator").assertIsDisplayed()

        // Confirm zero orb exists on Home empty state
        composeRule.onNodeWithTag("spark_orb_canvas").assertDoesNotExist()

        composeRule.onNodeWithTag("home_mode_chip_learn").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_mode_chip_spark_pro").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_mode_chip_web_search").assertIsDisplayed().performClick()

        assertEquals(1, learnClicks)
        assertEquals(1, proClicks)
        assertEquals(1, webClicks)
    }

    @Test
    fun privateSessionUi_displaysAccurateEphemeralCopy() {
        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkPrivateSessionPullTrigger(
                    isDark = true,
                    onActivatePrivateSession = {}
                )
            }
        }
        composeRule.onNodeWithTag("private_session_pull_trigger").assertIsDisplayed()
        composeRule.onNodeWithText("Not saved to history · Ends when you close").assertIsDisplayed()
    }

    @Test
    fun privateSessionOverlay_rendersMinimalOledChromeHonestDisclosureAndExit() {
        var exited = false
        val state = SparkPrivateSessionState(
            isActive = true,
            sessionId = "priv_test_1"
        )
        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkPrivateSessionOverlay(
                    state = state,
                    onSendMessage = {},
                    onExitPrivateSession = { exited = true },
                    reduceMotion = true
                )
            }
        }
        composeRule.onNodeWithTag("private_session_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("Private Session").assertIsDisplayed()
        composeRule.onNodeWithText("Not saved to your Spark history").assertIsDisplayed()

        composeRule.onNodeWithTag("private_session_info_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("private_session_info_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Not saved to your Spark chat history", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("encrypted over HTTPS", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("private_session_exit_button").performClick()
        assertTrue(exited)
    }
}
