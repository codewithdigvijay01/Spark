package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.privacy.PrivateChatRepository
import com.example.data.privacy.SparkPrivateMessage
import com.example.data.privacy.SparkPrivateSessionManager
import com.example.data.security.SparkReliabilityMonitor
import com.example.ui.components.SparkHomeEmptyState2
import com.example.ui.components.SparkHomeEmptyStatePolicy
import com.example.ui.components.SparkSendFlightChoreography
import com.example.ui.components.SparkSendFlightController
import com.example.ui.components.SparkSendFlyingBubbleOverlay
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.SparkMarkdownRevealState
import com.example.ui.theme.SparkTheme
import com.example.util.UiPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatPrompt2FinalTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun markdownRevealState_persistsAcrossSimulatedDetachReattachWithoutReAnimatingCompletedBlocks() {
        val revealState = SparkMarkdownRevealState()
        val msgId = "msg_stream_persist_1"

        // First mount during streaming registers cutoff = 0
        assertEquals(0, revealState.resolveInitialBlockCutoff(msgId, isStreaming = true))
        revealState.markCompleted(msgId, "b_0_Heading")
        revealState.markCompleted(msgId, "b_1_Paragraph")

        var showMessage by mutableStateOf(true)
        val md = "## Section\n\nStable paragraph that already finished entering.\n\nTail block"

        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                if (showMessage) {
                    MarkdownTextContent(
                        markdown = md,
                        isStreaming = true,
                        enhancedAnimation = true,
                        isLightTheme = true,
                        messageId = msgId,
                        revealState = revealState
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(revealState.isCompleted(msgId, "b_0_Heading"))
        assertTrue(revealState.isCompleted(msgId, "b_1_Paragraph"))

        // Simulate LazyColumn detach / bottom-tab switch away and back
        composeRule.runOnUiThread { showMessage = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { showMessage = true }
        composeRule.waitForIdle()

        // Completed keys survive detach/reattach and cutoff stays 0 rather than resetting to MAX_VALUE
        assertEquals(0, revealState.resolveInitialBlockCutoff(msgId, isStreaming = false))
        assertTrue(revealState.isCompleted(msgId, "b_0_Heading"))
        assertTrue(revealState.isCompleted(msgId, "b_1_Paragraph"))

        // Reset clears cleanly
        revealState.clearAll()
        assertFalse(revealState.isCompleted(msgId, "b_0_Heading"))
    }

    @Test
    fun homeEmptyState2_startersFillOnlyNoLoopingEntranceAndFadeSecondaryOnTypingOrKeyboard() {
        var typedText by mutableStateOf("")
        var isKeyboardOpen by mutableStateOf(false)
        var hasPlayedEntrance by mutableStateOf(true)
        var privateClicks = 0
        var entranceMarked = 0

        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                Box(modifier = Modifier.size(390.dp, 844.dp)) {
                    SparkHomeEmptyState2(
                        firstName = "",
                        activeProjectName = null,
                        pinnedHomeProjects = emptyList(),
                        onOpenPinnedProject = {},
                        isDark = false,
                        isKeyboardOpen = isKeyboardOpen,
                        reduceMotion = false,
                        bottomNavClearanceDp = 64.dp,
                        isLearnActive = false,
                        isSparkProActive = false,
                        isWebSearchActive = false,
                        onLearnClick = {},
                        onSparkProClick = {},
                        onWebSearchClick = {},
                        hasPlayedEntrance = hasPlayedEntrance,
                        onMarkEntrancePlayed = { entranceMarked++ },
                        hasTypedText = typedText.isNotBlank(),
                        onSuggestionClick = { typedText = it },
                        onEnterPrivateSession = { privateClicks++ }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Already played entrance: does not re-trigger entrance mark
        assertEquals(0, entranceMarked)
        // Blank name falls back cleanly to "Hi"
        composeRule.onNodeWithText("Hi").assertIsDisplayed()
        // Starter suggestion is visible and populates draft on click without auto-sending
        for (tag in listOf("home_mode_chip_learn", "home_mode_chip_spark_pro", "home_mode_chip_web_search",
            "chat_home_suggestions_column", "chat_home_sliding_indicator")) {
            composeRule.onNodeWithTag(tag).assertDoesNotExist()
        }
        composeRule.onNodeWithTag("chat_home_ideas").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_home_suggestions_column").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_home_starter_0").performClick()
        composeRule.waitForIdle()
        assertEquals(SparkHomeEmptyStatePolicy.defaultStarters.first(), typedText)

        // When user has typed text or keyboard opens, secondary suggestions and bottom Private Session launcher fade out
        composeRule.onNodeWithTag("chat_home_suggestions_column").assertDoesNotExist()
        composeRule.onNodeWithTag("home_private_session_button").assertDoesNotExist()

        // Clear typed text and keep keyboard closed -> Private Session launcher restores and responds to click
        composeRule.runOnUiThread {
            typedText = ""
            isKeyboardOpen = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_private_session_button").assertIsDisplayed().performClick()
        assertEquals(1, privateClicks)
    }

    @Test
    fun sendFlightOverlay_supportsLongMultilineOverflowClipAndContinuousBezierArc() {
        val start = Offset(40f, 1600f)
        val end = Offset(320f, 180f)
        val f1 = SparkSendFlightChoreography.evaluateFrame(0.35f, start, end, 22f, 38f, 60f, arcLiftOverridePx = 78f)
        val f2 = SparkSendFlightChoreography.evaluateFrame(0.65f, start, end, 22f, 38f, 60f, arcLiftOverridePx = 78f)
        assertNotEquals(f1.translationY, f2.translationY, 0.5f)
        assertTrue(f2.translationY < f1.translationY)

        val longMultiline = (1..10).joinToString("\n") { "Line $it of a long prompt that clips cleanly at 6 lines." }
        val ctrl = SparkSendFlightController()
        ctrl.startFlight(
            text = longMultiline,
            sourceRect = Rect(60f, 1200f, 780f, 1420f),
            reduceMotion = false,
            isFromEmptyHome = true
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                Box(modifier = Modifier.size(390.dp, 844.dp)) {
                    SparkSendFlyingBubbleOverlay(
                        controller = ctrl,
                        isDark = false,
                        reduceMotion = false,
                        fallbackTargetTopLeft = Offset(120f, 160f),
                        containerWidthDp = 390.dp
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(140L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_send_flying_bubble_overlay").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(360L)
        composeRule.waitForIdle()
        assertNull(ctrl.activeFlight)
        composeRule.onNodeWithTag("spark_send_flying_bubble_overlay").assertDoesNotExist()
    }

    @Test
    fun statelessPrivateSession_supportsStopRetryCrashRedactionAndPrivacyPref() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        UiPrefs.init(context)
        assertTrue(UiPrefs.stateFlow.value.hidePrivateSessionInRecents)

        try {
            UiPrefs.setHidePrivateSessionInRecents(context, false)
            assertFalse(UiPrefs.stateFlow.value.hidePrivateSessionInRecents)
            UiPrefs.setHidePrivateSessionInRecents(context, true)
            assertTrue(UiPrefs.stateFlow.value.hidePrivateSessionInRecents)

            // Verify stateless history builder skips errors & blank entries
            val turns = PrivateChatRepository.buildStatelessHistory(
                listOf(
                    SparkPrivateMessage(isUser = true, text = "Hello"),
                    SparkPrivateMessage(isUser = false, text = "", errorText = "Timeout"),
                    SparkPrivateMessage(isUser = true, text = "Second turn")
                )
            )
            assertEquals(2, turns.size)
            assertEquals("Hello", turns[0].text)
            assertEquals("Second turn", turns[1].text)

            var attempt = 0
            PrivateChatRepository.streamFactoryForTesting = { _, _ ->
                attempt++
                flow {
                    if (attempt == 1) {
                        emit(GeminiStreamEvent.TextChunk("Partial...", "Partial...", emptyList(), emptyList()))
                        delay(5_000L)
                    } else if (attempt == 2) {
                        throw RuntimeException("Simulated transient error")
                    } else {
                        emit(GeminiStreamEvent.TextChunk("Recovered reply", "Recovered reply", emptyList(), emptyList()))
                        emit(GeminiStreamEvent.Completed("Recovered reply", emptyList(), emptyList(), usedWebSearch = false))
                    }
                }
            }

            SparkPrivateSessionManager.startSession(context)
            SparkPrivateSessionManager.sendMessage(context, "UltraSecretPhrase99")

            // Crash-report / log redaction MUST scrub active Private Session message text
            val scrubbed = SparkReliabilityMonitor.redactSensitiveText("Crash dump saw UltraSecretPhrase99 here")
            assertFalse(scrubbed.contains("UltraSecretPhrase99"))
            assertTrue(scrubbed.contains("[REDACTED_PRIVATE_SESSION]"))

            // Wait for partial token then stopGeneration()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                SparkPrivateSessionManager.state.value.messages.lastOrNull()?.text == "Partial..."
            }
            val stopped = SparkPrivateSessionManager.stopGeneration()
            assertFalse(stopped.isGenerating)
            assertFalse(stopped.messages.last().isStreaming)

            // Second send triggers error, then retry recovers
            SparkPrivateSessionManager.sendMessage(context, "Retry this prompt")
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                SparkPrivateSessionManager.state.value.messages.lastOrNull()?.errorText != null
            }
            SparkPrivateSessionManager.retryLastMessage(context)
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                val st = SparkPrivateSessionManager.state.value
                !st.isGenerating && st.messages.lastOrNull()?.text == "Recovered reply"
            }

            val ended = SparkPrivateSessionManager.endSession(context)
            assertFalse(ended.isActive)
            assertTrue(ended.messages.isEmpty())
            // After exit, activeSensitiveStringsSnapshot is empty
            assertTrue(SparkPrivateSessionManager.activeSensitiveStringsSnapshot().isEmpty())
        } finally {
            PrivateChatRepository.streamFactoryForTesting = null
            SparkPrivateSessionManager.endSession(context)
        }
    }
}
