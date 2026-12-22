package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.ui.components.ChatGenerationStatus
import com.example.ui.components.SparkChatHomeGreetingHelper
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.components.SparkComposerSendControl
import com.example.ui.components.SparkComposerState
import com.example.ui.components.SparkComposerStateController
import com.example.ui.components.SparkHomeQuickAction
import com.example.ui.components.SparkHomeQuickActionsRow
import com.example.ui.components.resolveAuthoritativeGenerationStatus
import com.example.ui.screens.main.ChatMessage
import com.example.util.UiPrefs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatExperience2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun greetingHelper_respectsLocalTimeAndOmitsGuestOrBlankName() {
        assertEquals(
            "Good morning, Digvijay",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "Digvijay", hourOfDay = 9)
        )
        assertEquals(
            "Good afternoon, Priya",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "  Priya  ", hourOfDay = 14)
        )
        assertEquals(
            "Good evening, Aarav",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "Aarav", hourOfDay = 19)
        )
        assertEquals(
            "Hello, Kabir",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "Kabir", hourOfDay = 23)
        )

        // Missing or placeholder names must never print awkward "Guest" / "User" labels
        assertEquals(
            "Good morning",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = null, hourOfDay = 8)
        )
        assertEquals(
            "Good afternoon",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "Guest", hourOfDay = 13)
        )
        assertEquals(
            "Good evening",
            SparkChatHomeGreetingHelper.buildGreeting(displayName = "   ", hourOfDay = 18)
        )
    }

    @Test
    fun surfacePalette_lightAndDarkMaintainSubtleNeutralHierarchyWithoutYellowCast() {
        val light = SparkChatSurfacePalette.forTheme(isDark = false)
        assertEquals(com.example.ui.components.SparkDesignTokens2.LightCanvas, light.canvasBackground)
        assertEquals(com.example.ui.components.SparkDesignTokens2.LightSurfaceElevated, light.composerSurface)
        assertNotEquals(light.canvasBackground, light.composerSurface)
        // Warm-white neutral paper canvas (subtle warmth without harsh yellow cast)
        assertEquals(Color(0xFFF6F4EF), light.canvasBackground)
        assertTrue(light.canvasBackground.red - light.canvasBackground.blue < 0.035f)
        // Restrained primary send button is never bright yellow (#FACC15)
        assertNotEquals(Color(0xFFFACC15), light.sendButtonBg)

        val dark = SparkChatSurfacePalette.forTheme(isDark = true)
        assertEquals(com.example.ui.components.SparkDesignTokens2.DarkCanvas, dark.canvasBackground)
        assertEquals(com.example.ui.components.SparkDesignTokens2.DarkSurfaceElevated, dark.composerSurface)
        assertNotEquals(dark.canvasBackground, dark.composerSurface)
        assertNotEquals(Color(0xFFFACC15), dark.sendButtonBg)
    }

    @Test
    fun homeQuickActions_strictlyContainsOnlyThreeActionsAndHonorsIndependentVisibility() {
        assertEquals(
            listOf(
                SparkHomeQuickAction.LEARN,
                SparkHomeQuickAction.SPARK_PRO,
                SparkHomeQuickAction.WEB_SEARCH
            ),
            SparkHomeQuickAction.entries
        )

        var learnEnabled by mutableStateOf(true)
        var sparkProEnabled by mutableStateOf(true)
        var webSearchEnabled by mutableStateOf(true)
        var learnClicks = 0
        var sparkProClicks = 0
        var webSearchClicks = 0

        composeRule.setContent {
            SparkHomeQuickActionsRow(
                learnEnabled = learnEnabled,
                sparkProEnabled = sparkProEnabled,
                webSearchEnabled = webSearchEnabled,
                isLearnActive = false,
                isSparkProActive = true,
                isWebSearchActive = false,
                isDark = false,
                reduceMotion = true,
                onLearnClick = { learnClicks++ },
                onSparkProClick = { sparkProClicks++ },
                onWebSearchClick = { webSearchClicks++ }
            )
        }

        composeRule.onNodeWithTag("chat_home_quick_actions_row").assertIsDisplayed()
        composeRule.onNodeWithTag("home_quick_action_learn").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_quick_action_spark_pro").assertIsDisplayed().assertIsSelected().performClick()
        composeRule.onNodeWithTag("home_quick_action_web_search").assertIsDisplayed().performClick()
        assertEquals(1, learnClicks)
        assertEquals(1, sparkProClicks)
        assertEquals(1, webSearchClicks)

        // Ensure banned clutter actions are absent
        composeRule.onNodeWithText("Write").assertDoesNotExist()
        composeRule.onNodeWithText("Explain").assertDoesNotExist()
        composeRule.onNodeWithText("Code").assertDoesNotExist()
        composeRule.onNodeWithText("Research").assertDoesNotExist()

        // Independently disable Spark Pro -> remaining two remain cleanly rendered
        composeRule.runOnUiThread { sparkProEnabled = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_quick_action_spark_pro").assertDoesNotExist()
        composeRule.onNodeWithTag("home_quick_action_learn").assertIsDisplayed()
        composeRule.onNodeWithTag("home_quick_action_web_search").assertIsDisplayed()

        // Disable all three -> entire container collapses without empty gaps
        composeRule.runOnUiThread {
            learnEnabled = false
            webSearchEnabled = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_home_quick_actions_row").assertDoesNotExist()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun composerStateController_followsStrictFourStateTransitionsAndPreservesDraftOnFailure() = runTest {
        val controller = SparkComposerStateController(
            initialState = SparkComposerState.MINI,
            collapseDurationMs = 200L
        )
        assertEquals(SparkComposerState.MINI, controller.state)
        assertFalse(controller.shouldHideBottomNavigation)

        // MINI -> COMPACT when user taps/focuses single-line input (never expands merely for keyboard)
        assertTrue(controller.activateFromMini(hasMultilineOrAttachments = false))
        assertEquals(SparkComposerState.COMPACT, controller.state)
        assertTrue(controller.shouldHideBottomNavigation)

        // Single line stays COMPACT
        controller.onContentMetricsChanged(lineCount = 1, hasNewline = false, hasAttachmentsOrTool = false)
        assertEquals(SparkComposerState.COMPACT, controller.state)

        // Multiline content drives COMPACT -> EXPANDED
        controller.onContentMetricsChanged(lineCount = 2, hasNewline = false, hasAttachmentsOrTool = false)
        assertEquals(SparkComposerState.EXPANDED, controller.state)
        assertTrue(controller.isExpandedSurface)

        // Trimming back to single line drives EXPANDED -> COMPACT
        controller.onContentMetricsChanged(lineCount = 1, hasNewline = false, hasAttachmentsOrTool = false)
        assertEquals(SparkComposerState.COMPACT, controller.state)

        // Explicit newline drives COMPACT -> EXPANDED again
        controller.onContentMetricsChanged(lineCount = 1, hasNewline = true, hasAttachmentsOrTool = false)
        assertEquals(SparkComposerState.EXPANDED, controller.state)

        // Failed submit preserves editing state and re-enables submitting
        assertTrue(controller.tryBeginSubmit(canSubmit = true))
        assertFalse(controller.tryBeginSubmit(canSubmit = true)) // Double-send guard
        controller.finishSubmit(accepted = false)
        assertFalse(controller.isSubmitting)
        assertEquals(SparkComposerState.EXPANDED, controller.state)

        // Explicit collapse enters COLLAPSING -> restores nav immediately -> hides keyboard -> settles into MINI
        var keyboardHiddenCount = 0
        var settledCount = 0
        controller.beginCollapse(
            scope = this,
            reduceMotion = false,
            onHideKeyboard = { keyboardHiddenCount++ },
            onSettledToMini = { settledCount++ }
        )
        assertEquals(SparkComposerState.COLLAPSING, controller.state)
        assertFalse(controller.shouldHideBottomNavigation)
        assertEquals(1, keyboardHiddenCount)
        assertEquals(0, settledCount)

        // Rapid re-tap during COLLAPSING cleanly cancels collapse back into COMPACT
        assertTrue(controller.activateFromMini(hasMultilineOrAttachments = false))
        assertEquals(SparkComposerState.COMPACT, controller.state)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(SparkComposerState.COMPACT, controller.state)
        assertEquals(0, settledCount)

        // Accepted submit cleanly triggers COLLAPSING -> MINI
        assertTrue(controller.tryBeginSubmit(canSubmit = true))
        controller.finishSubmit(
            accepted = true,
            scope = this,
            reduceMotion = false,
            onHideKeyboard = { keyboardHiddenCount++ }
        )
        assertEquals(SparkComposerState.COLLAPSING, controller.state)
        advanceTimeBy(250L)
        runCurrent()
        assertEquals(SparkComposerState.MINI, controller.state)
        assertFalse(controller.shouldHideBottomNavigation)
    }

    @Test
    fun sendControl_morphsBetweenVoiceSendAndStopWithoutDuplicateControls() {
        var canSend by mutableStateOf(false)
        var isGenerating by mutableStateOf(false)
        var voiceClicks = 0
        var sendClicks = 0
        var stopClicks = 0

        composeRule.setContent {
            SparkComposerSendControl(
                canSend = canSend,
                isGenerating = isGenerating,
                hasActiveInlineCodingTask = false,
                isSubmitting = false,
                isDark = false,
                reduceMotion = true,
                onSendClick = { sendClicks++ },
                onStopClick = { stopClicks++ },
                onVoiceModeClick = { voiceClicks++ }
            )
        }

        // Empty -> Voice mode
        composeRule.onNodeWithTag("chat_send_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Start voice conversation")
            .performClick()
        assertEquals(1, voiceClicks)

        // Non-empty -> Send
        composeRule.runOnUiThread { canSend = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_send_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Send message")
            .performClick()
        assertEquals(1, sendClicks)

        // Generating -> Stop
        composeRule.runOnUiThread {
            canSend = false
            isGenerating = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_stop_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Stop generating")
            .performClick()
        assertEquals(1, stopClicks)
    }

    @Test
    fun generationStatus_resolvesSingleAuthoritativeStateAndNeverFakesSearch() {
        val preparingMsg = ChatMessage(id = "m1", text = "", isUser = false, isStreaming = true)
        assertEquals(ChatGenerationStatus.Preparing, resolveAuthoritativeGenerationStatus(preparingMsg))

        val searchingMsg = ChatMessage(
            id = "m2",
            text = "",
            isUser = false,
            isStreaming = true,
            isSearchingWeb = true
        )
        assertTrue(resolveAuthoritativeGenerationStatus(searchingMsg) is ChatGenerationStatus.Searching)

        val toolMsg = ChatMessage(
            id = "m3",
            text = "",
            isUser = false,
            isStreaming = true,
            activityEvents = listOf(
                ActivityEvent(
                    eventId = "ev1",
                    conversationId = "conv1",
                    researchTaskId = "task1",
                    agentName = "Coder",
                    toolName = "code_runner",
                    operation = "Running Kotlin verification",
                    status = ExecutionStatus.RUNNING
                )
            )
        )
        val toolStatus = resolveAuthoritativeGenerationStatus(toolMsg)
        assertTrue(toolStatus is ChatGenerationStatus.ToolExecution)
        assertEquals("Running Kotlin verification", toolStatus.label)

        val generatingMsg = ChatMessage(id = "m4", text = "Here is the answer", isUser = false, isStreaming = true)
        assertEquals(ChatGenerationStatus.Generating, resolveAuthoritativeGenerationStatus(generatingMsg))

        val completedMsg = ChatMessage(id = "m5", text = "Final answer", isUser = false, isStreaming = false)
        assertEquals(ChatGenerationStatus.Completed, resolveAuthoritativeGenerationStatus(completedMsg))
        assertEquals("Spark", resolveAuthoritativeGenerationStatus(completedMsg).label)

        val failedMsg = ChatMessage(id = "m6", text = "", isUser = false, isStreaming = false, errorText = "Network timeout")
        assertTrue(resolveAuthoritativeGenerationStatus(failedMsg) is ChatGenerationStatus.Failed)
    }

    @Test
    fun uiPrefs_persistsThreeIndependentHomeQuickActionToggles() {
        val context = RuntimeEnvironment.getApplication()
        UiPrefs.init(context)

        UiPrefs.setHomeQuickActionLearnEnabled(context, true)
        UiPrefs.setHomeQuickActionSparkProEnabled(context, true)
        UiPrefs.setHomeQuickActionWebSearchEnabled(context, true)
        assertTrue(UiPrefs.stateFlow.value.homeQuickActionLearnEnabled)
        assertTrue(UiPrefs.stateFlow.value.homeQuickActionSparkProEnabled)
        assertTrue(UiPrefs.stateFlow.value.homeQuickActionWebSearchEnabled)

        UiPrefs.setHomeQuickActionLearnEnabled(context, false)
        assertFalse(UiPrefs.stateFlow.value.homeQuickActionLearnEnabled)
        assertTrue(UiPrefs.stateFlow.value.homeQuickActionSparkProEnabled)
        assertTrue(UiPrefs.stateFlow.value.homeQuickActionWebSearchEnabled)

        UiPrefs.setHomeQuickActionSparkProEnabled(context, false)
        UiPrefs.setHomeQuickActionWebSearchEnabled(context, false)
        assertFalse(UiPrefs.stateFlow.value.homeQuickActionSparkProEnabled)
        assertFalse(UiPrefs.stateFlow.value.homeQuickActionWebSearchEnabled)

        // Restore defaults cleanly
        UiPrefs.setHomeQuickActionLearnEnabled(context, true)
        UiPrefs.setHomeQuickActionSparkProEnabled(context, true)
        UiPrefs.setHomeQuickActionWebSearchEnabled(context, true)
    }
}
