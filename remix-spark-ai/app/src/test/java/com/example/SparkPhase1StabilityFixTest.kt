package com.example

import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.WebSearchFailedException
import com.example.data.workspace.AttachmentQueueStatus
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.ui.components.ChatGenerationStatus
import com.example.ui.components.SparkComposerMetrics
import com.example.ui.components.SparkComposerSendControl
import com.example.ui.components.SparkComposerState
import com.example.ui.components.SparkComposerStateController
import com.example.ui.components.resolveAuthoritativeGenerationStatus
import com.example.ui.screens.customize.rememberBatchedStreamingText
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.HomeAttachment
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkPhase1StabilityFixTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun composerMetrics_guaranteeDistinctVisualHierarchy_miniSmallerThanCompactSmallerThanExpanded() {
        assertTrue(
            "MINI height (${SparkComposerMetrics.MINI_MIN_HEIGHT}) must be visibly smaller than COMPACT (${SparkComposerMetrics.COMPACT_MIN_HEIGHT})",
            SparkComposerMetrics.MINI_MIN_HEIGHT < SparkComposerMetrics.COMPACT_MIN_HEIGHT
        )
        assertTrue(
            "COMPACT height (${SparkComposerMetrics.COMPACT_MIN_HEIGHT}) must be visibly smaller than EXPANDED (${SparkComposerMetrics.EXPANDED_MIN_HEIGHT})",
            SparkComposerMetrics.COMPACT_MIN_HEIGHT < SparkComposerMetrics.EXPANDED_MIN_HEIGHT
        )
        assertTrue(
            "MINI control size must be smaller than active COMPACT/EXPANDED control size",
            SparkComposerMetrics.MINI_CONTROL_SIZE < SparkComposerMetrics.ACTIVE_CONTROL_SIZE
        )
        assertTrue(
            "Expanded input max height must allow multi-line scrolling above min height",
            SparkComposerMetrics.EXPANDED_INPUT_MAX_HEIGHT > SparkComposerMetrics.EXPANDED_INPUT_MIN_HEIGHT
        )
    }

    @Test
    fun composerStateMachine_wrapsToExpandedWithoutNewline_andPreservesDraftAcrossCollapse() = runTest {
        val controller = SparkComposerStateController(
            initialState = SparkComposerState.MINI,
            collapseDurationMs = 150L
        )
        assertEquals(SparkComposerState.MINI, controller.state)
        assertFalse(controller.shouldHideBottomNavigation)

        // Focus/tap transitions MINI -> COMPACT (not directly to EXPANDED on single line)
        assertTrue(controller.activateFromMini(hasMultilineOrAttachments = false))
        assertEquals(SparkComposerState.COMPACT, controller.state)
        assertTrue(controller.shouldHideBottomNavigation)

        // Long wrapped text (lineCount = 2, hasNewline = false) MUST auto-expand without requiring artificial Enter/space
        controller.onContentMetricsChanged(
            lineCount = 2,
            hasNewline = false,
            hasAttachmentsOrTool = false
        )
        assertEquals(SparkComposerState.EXPANDED, controller.state)
        assertTrue(controller.isExpandedSurface)

        // Deleting back to 1 line returns cleanly to COMPACT
        controller.onContentMetricsChanged(
            lineCount = 1,
            hasNewline = false,
            hasAttachmentsOrTool = false
        )
        assertEquals(SparkComposerState.COMPACT, controller.state)

        // Explicit newline expands again
        controller.onContentMetricsChanged(
            lineCount = 1,
            hasNewline = true,
            hasAttachmentsOrTool = false
        )
        assertEquals(SparkComposerState.EXPANDED, controller.state)

        // Collapse enters COLLAPSING transitional state -> settles to MINI
        var keyboardHidden = false
        var settledToMini = false
        controller.beginCollapse(
            scope = this,
            reduceMotion = false,
            onHideKeyboard = { keyboardHidden = true },
            onSettledToMini = { settledToMini = true }
        )
        assertTrue(keyboardHidden)
        assertEquals(SparkComposerState.COLLAPSING, controller.state)
        assertFalse(controller.shouldHideBottomNavigation)

        advanceTimeBy(160L)
        assertEquals(SparkComposerState.MINI, controller.state)
        assertTrue(settledToMini)
    }

    @Test
    fun composerSubmitGuard_blocksDoubleSend_andPreservesEditingStateOnFailure() {
        val controller = SparkComposerStateController(initialState = SparkComposerState.COMPACT)
        assertTrue(controller.tryBeginSubmit(canSubmit = true))
        assertFalse("Duplicate concurrent submit must be blocked", controller.tryBeginSubmit(canSubmit = true))

        // Failed submit keeps COMPACT editing state so draft is never lost
        controller.finishSubmit(accepted = false)
        assertFalse(controller.isSubmitting)
        assertEquals(SparkComposerState.COMPACT, controller.state)

        // Accepted submit collapses cleanly back to MINI
        assertTrue(controller.tryBeginSubmit(canSubmit = true))
        controller.finishSubmit(accepted = true, reduceMotion = true)
        assertFalse(controller.isSubmitting)
        assertEquals(SparkComposerState.MINI, controller.state)
    }

    @Test
    fun textFieldValueSaver_preservesUnicodeDevanagariDraftCursorAndSelection() {
        val devanagariDraft = "नमस्ते Spark! 🚀 यह एक लंबा संदेश है\nLine 2 with selection"
        val selection = TextRange(start = 7, end = 13)
        val original = TextFieldValue(text = devanagariDraft, selection = selection)

        val saved = with(TextFieldValue.Saver) {
            androidx.compose.runtime.saveable.SaverScope { true }.save(original)
        }
        assertNotNull("TextFieldValue.Saver must serialize non-null state", saved)
        val restored = TextFieldValue.Saver.restore(saved!!)
        assertNotNull("TextFieldValue.Saver must restore state cleanly", restored)
        assertEquals(devanagariDraft, restored!!.text)
        assertEquals(selection, restored.selection)
    }

    @Test
    fun composerSendControl_rendersSingleSendAction_andInvokesSendWithoutDuplicateButtons() {
        var sendCount = 0
        composeTestRule.setContent {
            SparkComposerSendControl(
                canSend = true,
                isGenerating = false,
                hasActiveInlineCodingTask = false,
                isSubmitting = false,
                isDark = false,
                reduceMotion = true,
                onSendClick = { sendCount++ },
                onStopClick = {},
                onVoiceModeClick = {},
                controlSize = SparkComposerMetrics.ACTIVE_CONTROL_SIZE
            )
        }

        assertEquals(1, composeTestRule.onAllNodesWithTag("chat_send_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("chat_send_button").assertIsDisplayed().performClick()
        assertEquals(1, sendCount)
    }

    @Test
    fun batchedStreamingText_emitsFirstTokenImmediately_andNeverFreezesOnFastTokenBursts() {
        var incomingText by mutableStateOf("")
        var streaming by mutableStateOf(true)

        composeTestRule.setContent {
            val rendered = rememberBatchedStreamingText(
                rawText = incomingText,
                isStreaming = streaming,
                batchMs = 32L
            )
            Text(text = rendered, modifier = Modifier.testTag("streaming_text_output"))
        }

        // First token arrives -> must render immediately without any user interaction
        composeTestRule.runOnIdle {
            incomingText = "Hello"
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("streaming_text_output").assertTextEquals("Hello")

        // Simulate rapid burst of chunks arriving faster than batchMs -> must flush latest snapshot without starving
        composeTestRule.runOnIdle { incomingText = "Hello world" }
        composeTestRule.mainClock.advanceTimeBy(10L)
        composeTestRule.runOnIdle { incomingText = "Hello world from" }
        composeTestRule.mainClock.advanceTimeBy(10L)
        composeTestRule.runOnIdle { incomingText = "Hello world from Spark!" }
        composeTestRule.mainClock.advanceTimeBy(60L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("streaming_text_output").assertTextEquals("Hello world from Spark!")

        // Stream finishes -> exact final text stays displayed
        composeTestRule.runOnIdle {
            incomingText = "Hello world from Spark! Complete."
            streaming = false
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("streaming_text_output").assertTextEquals("Hello world from Spark! Complete.")
    }

    @Test
    fun authoritativeGenerationStatus_separatesSearchReadingGenerationCompletionAndFailure() {
        // 1. Preparing (accepted request, no search or tokens yet)
        val preparingMsg = ChatMessage(
            id = "m1",
            isUser = false,
            text = "",
            isStreaming = true,
            isSearchingWeb = false
        )
        assertEquals(ChatGenerationStatus.Preparing, resolveAuthoritativeGenerationStatus(preparingMsg))

        // 2. Searching (only when real web_search is running)
        val searchingMsg = ChatMessage(
            id = "m2",
            isUser = false,
            text = "",
            isStreaming = true,
            isSearchingWeb = true,
            thinkingStageText = "Searching the web"
        )
        assertTrue(resolveAuthoritativeGenerationStatus(searchingMsg) is ChatGenerationStatus.Searching)

        // 3. ReadingPages (distinct from Searching when inspecting pages)
        val readingMsg = ChatMessage(
            id = "m3",
            isUser = false,
            text = "",
            isStreaming = true,
            isSearchingWeb = false,
            activityEvents = listOf(
                ActivityEvent(
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "BrowserAgent",
                    toolName = "browser_inspect",
                    operation = "Reading docs.kotlinlang.org",
                    status = ExecutionStatus.RUNNING
                )
            )
        )
        val readingStatus = resolveAuthoritativeGenerationStatus(readingMsg)
        assertTrue(readingStatus is ChatGenerationStatus.ReadingPages)
        assertEquals("Reading docs.kotlinlang.org", readingStatus.label)

        // 4. Generating (streaming actual answer tokens)
        val generatingMsg = ChatMessage(
            id = "m4",
            isUser = false,
            text = "Kotlin coroutines let you...",
            isStreaming = true,
            isSearchingWeb = false
        )
        assertEquals(ChatGenerationStatus.Generating, resolveAuthoritativeGenerationStatus(generatingMsg))

        // 5. Failed (errorText MUST override searching/streaming/completed — never contradictory!)
        val failedSearchMsg = ChatMessage(
            id = "m5",
            isUser = false,
            text = "",
            isStreaming = false,
            isSearchingWeb = true,
            errorText = "Web search failed. Tap Retry to try again.",
            status = "failed"
        )
        val failedStatus = resolveAuthoritativeGenerationStatus(failedSearchMsg)
        assertTrue(failedStatus is ChatGenerationStatus.Failed)
        assertEquals("Response failed", failedStatus.label)

        // 6. Completed
        val completedMsg = ChatMessage(
            id = "m6",
            isUser = false,
            text = "Final answer",
            isStreaming = false,
            isSearchingWeb = false,
            status = "done"
        )
        assertEquals(ChatGenerationStatus.Completed, resolveAuthoritativeGenerationStatus(completedMsg))
    }

    @Test
    fun webSearchFailedException_preservesRealProviderErrorMessage() {
        val ex = WebSearchFailedException(
            message = "Web search failed (HTTP 503). Tap Retry to try again.",
            providerError = "HTTP 503"
        )
        assertEquals("HTTP 503", ex.providerError)
        assertTrue(ex.message!!.contains("Retry"))
    }

    @Test
    fun screenshotAttachment_registersImmediatelyReadyForLocalPreviewWithoutVisionApi() {
        val context = RuntimeEnvironment.getApplication()
        val tempShot = File(context.cacheDir, "test_local_screenshot_${System.currentTimeMillis()}.jpg")
        tempShot.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        try {
            val attachment = HomeAttachment(
                id = "shot_local_preview_1",
                uri = Uri.fromFile(tempShot),
                name = tempShot.name,
                isImage = true,
                mimeType = "image/jpeg",
                sizeBytes = tempShot.length(),
                localFilePath = tempShot.absolutePath
            )
            SparkAttachmentQueueManager.enqueue(context, attachment)
            val entry = SparkAttachmentQueueManager.entries.value[attachment.id]
            assertNotNull("Locally saved screenshot must immediately appear in queue entries", entry)
            assertEquals(AttachmentQueueStatus.READY, entry!!.status)
            assertEquals(tempShot.absolutePath, entry.stagedFilePath)
            assertEquals(tempShot.length(), entry.resolvedSizeBytes)
            SparkAttachmentQueueManager.remove(attachment.id)
        } finally {
            tempShot.delete()
        }
    }
}
