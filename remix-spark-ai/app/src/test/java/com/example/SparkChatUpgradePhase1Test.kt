package com.example

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.gemini.WebSourceChip
import com.example.ui.components.ActivityUiStyle
import com.example.ui.components.ComposerExpandTrigger
import com.example.ui.components.SparkActivityPresentationBuilder
import com.example.ui.components.SparkActivityUiConfig
import com.example.ui.components.SparkChatActivityTimeline
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkComposerConfig
import com.example.ui.components.SparkComposerMetrics
import com.example.ui.components.SparkComposerState
import com.example.ui.components.SparkComposerStateController
import com.example.ui.components.SparkDrawerGesturePolicy
import com.example.ui.components.SparkRunwaySpacerCalculator
import com.example.ui.components.SparkSendFlightController
import com.example.ui.components.SparkStreamingMarkdownCache
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.SparkTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatUpgradePhase1Test {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun restoreDefaults() {
        SparkComposerConfig.EXPAND_TRIGGER = ComposerExpandTrigger.FIRST_INPUT
        SparkActivityUiConfig.ACTIVITY_STYLE = ActivityUiStyle.INLINE
        SparkStreamingMarkdownCache.resetDiagnostics()
    }

    @Test
    fun colorTokens_unifyBgAppSurfaceAndSurfaceTintAcrossLightDarkAmoled() {
        val light = SparkChatColorTokens.resolve(isDark = false)
        assertEquals(Color(0xFFF6F4EF), light.bgApp)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFEDEAE3), light.surfaceTint)
        // Composer surface is lighter than bgApp; user bubble tint is darker than bgApp
        assertTrue(light.surface.red > light.bgApp.red)
        assertTrue(light.surfaceTint.red < light.bgApp.red)

        val dark = SparkChatColorTokens.resolve(isDark = true, isAmoled = false)
        assertEquals(Color(0xFF141416), dark.bgApp)
        assertNotEquals(dark.bgApp, dark.surface)
        assertNotEquals(dark.bgApp, dark.surfaceTint)

        val amoled = SparkChatColorTokens.resolve(isDark = true, isAmoled = true)
        assertEquals(Color(0xFF000000), amoled.bgApp)
        assertNotEquals(amoled.bgApp, amoled.surface)
    }

    @Test
    fun motionTokens_respectReducedMotionAndDurationBudgets() {
        assertEquals(SparkChatMotion.REDUCED_MOTION_CAP_MS, SparkChatMotion.duration(SparkChatMotion.SEND_FLY_MS, reduceMotion = true))
        assertTrue(SparkChatMotion.PRESS_MS in 110..180)
        assertTrue(SparkChatMotion.SEND_FLY_MS in 250..340)
        assertTrue(SparkChatMotion.DRAWER_SETTLE_MS in 250..340)
    }

    @Test
    fun composerStateMachine_firstInputVsFocusTriggerAndBlurCollapseRules() = runTest {
        // Default FIRST_INPUT: focus alone enters COMPACT; first character enters EXPANDED
        SparkComposerConfig.EXPAND_TRIGGER = ComposerExpandTrigger.FIRST_INPUT
        val ctrl = SparkComposerStateController()
        assertEquals(SparkComposerState.MINI, ctrl.state)

        ctrl.activateFromMini(hasMultilineOrAttachments = false, hasTypedText = false)
        assertEquals(SparkComposerState.COMPACT, ctrl.state)

        ctrl.onContentMetricsChanged(lineCount = 1, hasNewline = false, hasAttachmentsOrTool = false, hasTypedText = true)
        assertEquals(SparkComposerState.EXPANDED, ctrl.state)

        // Blur with draft keeps EXPANDED
        ctrl.onFocusLost(hasDraftOrAttachments = true, scope = this, reduceMotion = true)
        assertEquals(SparkComposerState.EXPANDED, ctrl.state)

        // Blur when empty returns to MINI
        ctrl.onFocusLost(hasDraftOrAttachments = false, scope = this, reduceMotion = true)
        assertEquals(SparkComposerState.MINI, ctrl.state)

        // FOCUS trigger expands immediately on focus
        SparkComposerConfig.EXPAND_TRIGGER = ComposerExpandTrigger.FOCUS
        val ctrlFocus = SparkComposerStateController()
        ctrlFocus.activateFromMini(hasMultilineOrAttachments = false, hasTypedText = false)
        assertEquals(SparkComposerState.EXPANDED, ctrlFocus.state)

        // Corner radii match spec: 26dp pill -> 24dp expanded card
        assertEquals(26f, SparkComposerMetrics.MINI_CORNER_RADIUS.value, 0.1f)
        assertEquals(24f, SparkComposerMetrics.EXPANDED_CORNER_RADIUS.value, 0.1f)
    }

    @Test
    fun sendFlightController_tracksTargetHidesRealBubbleAndIsInterruptible() {
        val controller = SparkSendFlightController()
        val srcRect = Rect(24f, 1800f, 800f, 1880f)

        controller.startFlight("Hello Spark", srcRect, reduceMotion = false)
        val active = controller.activeFlight
        assertNotNull(active)
        assertTrue(controller.shouldHideRealBubble("msg_u1", "Hello Spark", isLastUserMessage = true))
        assertFalse(controller.shouldHideRealBubble("msg_u0", "Hello Spark", isLastUserMessage = false))

        val targetRect = Rect(300f, 220f, 1020f, 300f)
        controller.bindTargetBubble("msg_u1", "Hello Spark", targetRect)
        assertEquals(targetRect, controller.targetBubbleRect)

        // Interrupt immediately reveals real bubble & clears overlay
        controller.cancel()
        assertNull(controller.activeFlight)
        assertFalse(controller.shouldHideRealBubble("msg_u1", "Hello Spark", isLastUserMessage = true))

        // Reduce motion skips flight entirely
        controller.startFlight("Fast send", srcRect, reduceMotion = true)
        assertNull(controller.activeFlight)
    }

    @Test
    fun runwaySpacer_opensBlankSpaceForNewTurnAndShrinksToZeroAsAnswerGrows() {
        val initial = SparkRunwaySpacerCalculator.computeRunwayHeightPx(
            viewportHeightPx = 1600,
            topClearancePx = 180,
            dockHeightPx = 220,
            lastUserBubbleHeightPx = 120,
            lastAssistantHeightPx = 80,
            isTurnActive = true
        )
        assertEquals(1000, initial)

        val midStream = SparkRunwaySpacerCalculator.computeRunwayHeightPx(
            viewportHeightPx = 1600,
            topClearancePx = 180,
            dockHeightPx = 220,
            lastUserBubbleHeightPx = 120,
            lastAssistantHeightPx = 700,
            isTurnActive = true
        )
        assertEquals(380, midStream)

        val fullAnswer = SparkRunwaySpacerCalculator.computeRunwayHeightPx(
            viewportHeightPx = 1600,
            topClearancePx = 180,
            dockHeightPx = 220,
            lastUserBubbleHeightPx = 120,
            lastAssistantHeightPx = 1400,
            isTurnActive = true
        )
        assertEquals(0, fullAnswer)
    }

    @Test
    fun streamingMarkdownCache_parsesPrefixOnceAndOnlyReparsesTailBlock() {
        SparkStreamingMarkdownCache.resetDiagnostics()

        val p1 = "# Architecture Overview\n\nThis paragraph is finalized and immutable.\n\n"
        val p2 = "```kotlin\nval x = 42\n```\n\n"
        val p3 = "- Item one\n- Item two\n\n"

        // Simulate 15 streaming token batches appending into the tail paragraph
        var tail = "Streaming"
        for (step in 1..15) {
            tail += " token$step"
            val result = SparkStreamingMarkdownCache.parseIncremental(p1 + p2 + p3 + tail, isStreaming = true)
            assertTrue(result.stableBlocks.isNotEmpty())
            assertTrue(result.tailBlocks.isNotEmpty())
            assertTrue(result.allBlocks.size > result.stableBlocks.size)
        }

        // Prefix was parsed ONCE and served from cache for the remaining 14 token flushes!
        assertEquals(1L, SparkStreamingMarkdownCache.prefixParsesForDiagnostics)
        assertEquals(14L, SparkStreamingMarkdownCache.cacheHitsForDiagnostics)

        // Open code fence must NOT be split prematurely inside a blank line
        val openFence = "Intro\n\n```kotlin\nfun a() {\n\n    return\n"
        val boundary = SparkStreamingMarkdownCache.findLastStableBlockBoundary(openFence)
        assertEquals("Intro\n\n".length, boundary)
    }

    @Test
    fun activityTimeline_stripsPreparingAndSparkLabelsAndSupportsInlineAndSheetConcepts() {
        val searchingMsg = ChatMessage(
            id = "ai_1",
            text = "",
            isUser = false,
            isStreaming = true,
            isSearchingWeb = true,
            usedWebSearch = true,
            webSearchQueries = listOf("Redmi 14C 120Hz specs"),
            groundingSources = listOf(
                WebSourceChip(title = "GSMArena", domain = "gsmarena.com", uri = "https://gsmarena.com/redmi-14c"),
                WebSourceChip(title = "Xiaomi Global", domain = "mi.com", uri = "https://mi.com/redmi-14c")
            ),
            activityEvents = listOf(
                ActivityEvent(
                    eventId = "ev1",
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "Researcher",
                    toolName = "web_search",
                    operation = "Preparing",
                    status = ExecutionStatus.COMPLETED
                ),
                ActivityEvent(
                    eventId = "ev2",
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "Researcher",
                    toolName = "web_search",
                    operation = "Reading 2 sources",
                    status = ExecutionStatus.RUNNING
                )
            )
        )

        val livePresentation = SparkActivityPresentationBuilder.build(searchingMsg, elapsedMs = 4000L)
        assertFalse(livePresentation.liveActionLabel.contains("Preparing", ignoreCase = true))
        assertFalse(livePresentation.liveActionLabel.contains("Spark", ignoreCase = true))
        assertEquals("Reading 2 sources", livePresentation.liveActionLabel)
        assertFalse(livePresentation.steps.any { it.narration.contains("Preparing", ignoreCase = true) })

        val finishedMsg = searchingMsg.copy(isStreaming = false, isSearchingWeb = false, text = "Done.", workStartedAtMs = 1000L, workCompletedAtMs = 7000L)
        val donePresentation = SparkActivityPresentationBuilder.build(finishedMsg, elapsedMs = 6000L)
        assertEquals("Worked for 6s · 2 sources", donePresentation.collapsedSummaryLabel)

        val stoppedMsg = searchingMsg.copy(isStreaming = false, isSearchingWeb = false, status = "interrupted")
        val stoppedPresentation = SparkActivityPresentationBuilder.build(stoppedMsg, elapsedMs = 3000L)
        assertEquals("Stopped after 3s", stoppedPresentation.collapsedSummaryLabel)

        val offlineMsg = searchingMsg.copy(
            isStreaming = false,
            isSearchingWeb = false,
            groundingSources = emptyList(),
            activityEvents = listOf(
                ActivityEvent(
                    eventId = "err1",
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "Researcher",
                    toolName = "web_search",
                    operation = "Offline network error",
                    status = ExecutionStatus.FAILED
                )
            )
        )
        val offlinePresentation = SparkActivityPresentationBuilder.build(offlineMsg, elapsedMs = 2000L)
        assertTrue(offlinePresentation.isSearchFailedOffline)
        assertEquals("Web search failed", offlinePresentation.collapsedSummaryLabel)

        // Render Concept A (INLINE) and verify expansion toggles cleanly
        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                SparkChatActivityTimeline(
                    message = finishedMsg,
                    isDark = false,
                    reduceMotion = true,
                    style = ActivityUiStyle.INLINE
                )
            }
        }
        composeRule.onNodeWithTag("spark_activity_inline_row").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("spark_activity_timeline_expanded").assertIsDisplayed()
        composeRule.onNodeWithText("Web activity").assertIsDisplayed()
    }

    @Test
    fun drawerGesturePolicy_enforcesVelocityDistanceAndMainSurfaceScaleRules() {
        // Velocity > 500 dp/s opens even with minimal progress
        assertTrue(
            SparkDrawerGesturePolicy.shouldCompleteOpen(
                currentProgress = 0.02f,
                velocityDpPerSec = 600f
            )
        )
        // Distance >= 12% opens even at 0 velocity
        assertTrue(
            SparkDrawerGesturePolicy.shouldCompleteOpen(
                currentProgress = 0.14f,
                velocityDpPerSec = 0f
            )
        )
        // Short slow drag snaps back closed
        assertFalse(
            SparkDrawerGesturePolicy.shouldCompleteOpen(
                currentProgress = 0.05f,
                velocityDpPerSec = 40f
            )
        )

        // Main surface scales smoothly 1.0 -> 0.96 and shifts subtly; reduced motion disables scale/shift
        val fullOpen = SparkDrawerGesturePolicy.computeMainSurfaceTransform(drawerProgress = 1f, reduceMotion = false)
        assertEquals(0.96f, fullOpen.scale, 0.001f)
        assertTrue(fullOpen.translationXFraction > 0f)
        assertEquals(0.18f, fullOpen.scrimAlpha, 0.001f)

        val reduced = SparkDrawerGesturePolicy.computeMainSurfaceTransform(drawerProgress = 1f, reduceMotion = true)
        assertEquals(1f, reduced.scale, 0.001f)
        assertEquals(0f, reduced.translationXFraction, 0.001f)
    }

    @Test
    fun streamingMarkdownCache_appendOnlyParseMeasuresFasterThanFullReparse() {
        SparkStreamingMarkdownCache.resetDiagnostics()
        val largePrefix = buildString {
            repeat(18) { i ->
                append("## Section $i\n\n")
                append("Paragraph $i explains **streaming performance** with `graphicsLayer` transforms and [links](https://example.com/$i).\n\n")
                append("- Bullet A for section $i\n- Bullet B for section $i\n\n")
            }
        }
        val batches = (1..40).map { step ->
            largePrefix + "Tail streaming sentence with token batch $step " + "word ".repeat(step % 6 + 1)
        }

        // Warmup
        batches.take(3).forEach { com.example.ui.screens.main.parseMarkdownBlocks(it) }
        batches.take(3).forEach { SparkStreamingMarkdownCache.parseIncremental(it, isStreaming = true) }
        SparkStreamingMarkdownCache.resetDiagnostics()

        val fullStartNs = System.nanoTime()
        batches.forEach { com.example.ui.screens.main.parseMarkdownBlocks(it) }
        val fullDurationMs = (System.nanoTime() - fullStartNs) / 1_000_000.0

        val incStartNs = System.nanoTime()
        batches.forEach { SparkStreamingMarkdownCache.parseIncremental(it, isStreaming = true) }
        val incDurationMs = (System.nanoTime() - incStartNs) / 1_000_000.0

        println(
            "SPARK_BENCHMARK_MARKDOWN: fullReparse40BatchesMs=${"%.2f".format(fullDurationMs)} " +
                "appendOnly40BatchesMs=${"%.2f".format(incDurationMs)} " +
                "prefixParses=${SparkStreamingMarkdownCache.prefixParsesForDiagnostics} " +
                "cacheHits=${SparkStreamingMarkdownCache.cacheHitsForDiagnostics}"
        )
        assertEquals(1L, SparkStreamingMarkdownCache.prefixParsesForDiagnostics)
        assertEquals(39L, SparkStreamingMarkdownCache.cacheHitsForDiagnostics)
        assertTrue(
            "Expected append-only parse ($incDurationMs ms) to beat full re-parse ($fullDurationMs ms)",
            incDurationMs < fullDurationMs
        )
    }
}
