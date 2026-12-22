package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkComposerState
import com.example.ui.components.SparkComposerStateController
import com.example.ui.components.SparkHomeEmptyState2
import com.example.ui.components.SparkSendFlightChoreography
import com.example.ui.components.SparkSendFlightController
import com.example.ui.components.SparkSendFlightStage
import com.example.ui.components.SparkSendFlyingBubbleOverlay
import com.example.ui.components.SparkStreamingMarkdownCache
import com.example.ui.screens.main.MarkdownBlock
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.SparkBlockRevealPolicy
import com.example.ui.screens.main.parseMarkdownBlocks
import com.example.ui.theme.SparkTheme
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
@Config(sdk = [36])
class SparkChatUpgradePrompt2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        SparkStreamingMarkdownCache.resetDiagnostics()
    }

    @Test
    fun sendFlightChoreography_executesThreeDistinctStagesWithCurvedArcAndSeamlessHandoff() {
        val start = Offset(48f, 1780f)
        val end = Offset(340f, 240f)
        val detachLift = 24f

        // Stage A: Detachment (0..80 ms)
        val f0 = SparkSendFlightChoreography.evaluateFrame(0.0f, start, end, detachLift, 42f, 66f)
        val fDetachMid = SparkSendFlightChoreography.evaluateFrame(0.12f, start, end, detachLift, 42f, 66f)
        assertEquals(SparkSendFlightStage.DETACHMENT, f0.stage)
        assertEquals(SparkSendFlightStage.DETACHMENT, fDetachMid.stage)
        assertTrue("Query must visibly lift off baseline during detachment", fDetachMid.translationY < start.y)
        assertTrue("Bubble surface must emerge progressively during detachment", fDetachMid.bubbleBgAlpha > f0.bubbleBgAlpha)
        assertEquals("Real bubble stays hidden during detachment (zero duplicates)", 0f, fDetachMid.realBubbleAlpha, 0.001f)

        // Stage B: Curved Flight (80..320 ms)
        val fFlightMid = SparkSendFlightChoreography.evaluateFrame(0.45f, start, end, detachLift, 42f, 66f)
        assertEquals(SparkSendFlightStage.FLIGHT, fFlightMid.stage)
        assertTrue("Query moves rightward toward right-aligned user bubble", fFlightMid.translationX > start.x)
        assertTrue("Query travels upward toward conversation", fFlightMid.translationY < start.y - detachLift)
        assertEquals("Query remains 100% opaque & legible during flight", 1f, fFlightMid.overlayAlpha, 0.001f)
        assertEquals("Real bubble remains hidden during flight", 0f, fFlightMid.realBubbleAlpha, 0.001f)
        assertTrue("Scale remains restrained and dimensional", fFlightMid.scale in 1.0f..1.03f)

        // Verify curve deviates subtly from a rigid straight line (genuine Bézier arc)
        val linearT = (fFlightMid.translationX - start.x) / (end.x - start.x)
        val linearYAtSameX = start.y + (end.y - start.y) * linearT
        assertNotEquals("Flight path must follow a curved arc, not a rigid straight line", linearYAtSameX, fFlightMid.translationY, 2f)

        // Stage C: Seamless Landing (320..420 ms)
        val fLandingEarly = SparkSendFlightChoreography.evaluateFrame(0.80f, start, end, detachLift, 42f, 66f)
        val fLandingMid = SparkSendFlightChoreography.evaluateFrame(0.90f, start, end, detachLift, 42f, 66f)
        val fLandingEnd = SparkSendFlightChoreography.evaluateFrame(1.00f, start, end, detachLift, 42f, 66f)
        assertEquals(SparkSendFlightStage.LANDING, fLandingEarly.stage)
        assertEquals(SparkSendFlightStage.LANDING, fLandingEnd.stage)
        // Combined visual coverage during landing never dips into a blank flicker
        assertTrue(
            "Combined overlay + real bubble coverage must stay continuous during handoff",
            (fLandingEarly.overlayAlpha + fLandingEarly.realBubbleAlpha) >= 0.99f
        )
        assertTrue("Real bubble fades in during landing", fLandingMid.realBubbleAlpha > 0.3f)
        assertEquals("Landing finishes at exact target X", end.x, fLandingEnd.translationX, 0.01f)
        assertEquals("Landing finishes at exact target Y", end.y, fLandingEnd.translationY, 0.01f)
        assertEquals("Overlay clears completely at end of landing", 0f, fLandingEnd.overlayAlpha, 0.001f)
        assertEquals("Real bubble is 100% opaque at end of landing", 1f, fLandingEnd.realBubbleAlpha, 0.001f)
        assertEquals("Final scale settles exactly at 1.0", 1.0f, fLandingEnd.scale, 0.001f)
    }

    @Test
    fun sendFlightSourceAndDestination_alignToQueryTextBoundsAndComputeDynamicTargets() {
        val textRect = Rect(left = 112f, top = 1820f, right = 780f, bottom = 1890f)
        val alignedStart = SparkSendFlightChoreography.computeAlignedStartTopLeft(
            composerTextRect = textRect,
            bubblePaddingHorizontalPx = 48f,
            bubblePaddingVerticalPx = 33f,
            containerWidthPx = 1080f
        )
        // Inner text top-left matches exact composer text top-left (64 + 48 = 112, 1787 + 33 = 1820)
        assertEquals(64f, alignedStart.x, 0.01f)
        assertEquals(1787f, alignedStart.y, 0.01f)

        val emptyHomeTarget = SparkSendFlightChoreography.computeDynamicFallbackTarget(
            containerWidthPx = 1080f,
            topClearancePx = 220f,
            estimatedBubbleWidthPx = 540f,
            horizontalMarginPx = 48f,
            isFromEmptyHome = true,
            viewportBottomY = 1900f
        )
        assertEquals(492f, emptyHomeTarget.x, 0.01f)
        assertEquals(220f, emptyHomeTarget.y, 0.01f)

        val ongoingTarget = SparkSendFlightChoreography.computeDynamicFallbackTarget(
            containerWidthPx = 1080f,
            topClearancePx = 220f,
            estimatedBubbleWidthPx = 540f,
            horizontalMarginPx = 48f,
            isFromEmptyHome = false,
            viewportBottomY = 1900f
        )
        assertEquals(492f, ongoingTarget.x, 0.01f)
        assertTrue("Ongoing chat target sits below top clearance", ongoingTarget.y > 220f)
    }

    @Test
    fun sendFlightController_handlesRapidConsecutiveSendsCancellationAndReducedMotionAlternative() {
        val ctrl = SparkSendFlightController()
        val src = Rect(100f, 1700f, 700f, 1760f)

        // First send
        ctrl.startFlight("First query", src, reduceMotion = false, isFromEmptyHome = true)
        val id1 = ctrl.activeFlight!!.flightId
        assertEquals(0f, ctrl.realBubbleAlpha("u1", "First query", isLastUserMessage = true), 0.001f)

        // Rapid second send supersedes first cleanly with zero leaked state
        ctrl.startFlight("Second query", src, reduceMotion = false, isFromEmptyHome = false)
        val id2 = ctrl.activeFlight!!.flightId
        assertNotEquals(id1, id2)
        assertEquals("Second query", ctrl.activeFlight?.messageText)
        assertEquals(1f, ctrl.realBubbleAlpha("u1", "First query", isLastUserMessage = false), 0.001f)
        assertEquals(0f, ctrl.realBubbleAlpha("u2", "Second query", isLastUserMessage = true), 0.001f)

        // Completing stale flightId does NOT interfere with active second flight
        ctrl.complete(id1)
        assertNotNull(ctrl.activeFlight)

        // Progress into Stage C landing crossfades real bubble smoothly
        ctrl.updateProgress(id2, 0.90f)
        assertTrue(ctrl.realBubbleAlpha("u2", "Second query", isLastUserMessage = true) > 0.3f)

        // Completing active flight removes overlay and restores full real-bubble opacity
        ctrl.complete(id2)
        assertNull(ctrl.activeFlight)
        assertEquals(1f, ctrl.realBubbleAlpha("u2", "Second query", isLastUserMessage = true), 0.001f)

        // Reduced motion skips flying overlay and issues a short fade-in token instead
        ctrl.startFlight("Accessible send", src, reduceMotion = true)
        assertNull(ctrl.activeFlight)
        val fadeToken = ctrl.consumeReducedMotionFade("Accessible send", isLastUserMessage = true)
        assertTrue("Reduced motion should provide a fade-in alternative token", fadeToken != 0L)
        ctrl.clearReducedMotionFade(fadeToken)
        assertEquals(0L, ctrl.consumeReducedMotionFade("Accessible send", isLastUserMessage = true))

        // Failed send preserves composer draft/editing state cleanly
        val composerCtrl = SparkComposerStateController()
        composerCtrl.activateFromMini(hasTypedText = true)
        assertEquals(SparkComposerState.EXPANDED, composerCtrl.state)
        assertTrue(composerCtrl.tryBeginSubmit(canSubmit = true))
        composerCtrl.finishSubmit(accepted = false)
        assertEquals(SparkComposerState.EXPANDED, composerCtrl.state)
    }

    @Test
    fun sendFlyingBubbleOverlay_rendersMultilineQueryAndClearsCleanlyAfterCompletion() {
        val controller = SparkSendFlightController()
        val multilineQuery = "Explain how Android RenderThread schedules 120 Hz frames.\nInclude Choreographer VSYNC details\nand Compose graphicsLayer advantages."
        controller.startFlight(
            text = multilineQuery,
            sourceRect = Rect(80f, 1400f, 820f, 1520f),
            reduceMotion = false,
            isFromEmptyHome = true
        )
        controller.bindTargetBubble("u_long", multilineQuery, Rect(180f, 180f, 980f, 340f))

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                Box(modifier = Modifier.size(390.dp, 844.dp)) {
                    SparkSendFlyingBubbleOverlay(
                        controller = controller,
                        isDark = true,
                        reduceMotion = false,
                        fallbackTargetTopLeft = Offset(180f, 180f),
                        containerWidthDp = 390.dp
                    )
                }
            }
        }

        // Mid-flight: overlay is active and query text is legible
        composeRule.mainClock.advanceTimeBy(180L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_send_flying_bubble_overlay").assertIsDisplayed()
        composeRule.onNodeWithText(multilineQuery).assertIsDisplayed()

        // After 420 ms completion: overlay automatically removes itself (zero leak)
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()
        assertNull(controller.activeFlight)
        composeRule.onNodeWithTag("spark_send_flying_bubble_overlay").assertDoesNotExist()
    }

    @Test
    fun homeEmptyState_supportsFontScalingSmallLargeScreensAndSmoothExitToConversation() {
        var exiting by mutableStateOf(false)
        var learnActive by mutableStateOf(false)
        var proActive by mutableStateOf(false)
        var webActive by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density = baseDensity.density, fontScale = 1.4f)) {
                SparkTheme(darkTheme = false) {
                    Box(modifier = Modifier.size(320.dp, 460.dp)) {
                        SparkHomeEmptyState2(
                            firstName = "Digvijay",
                            activeProjectName = null,
                            pinnedHomeProjects = emptyList(),
                            onOpenPinnedProject = {},
                            isDark = false,
                            isKeyboardOpen = false,
                            reduceMotion = false,
                            bottomNavClearanceDp = 64.dp,
                            isLearnActive = learnActive,
                            isSparkProActive = proActive,
                            isWebSearchActive = webActive,
                            isExitingToConversation = exiting,
                            onLearnClick = { learnActive = !learnActive; proActive = false; webActive = false },
                            onSparkProClick = { proActive = !proActive; learnActive = false; webActive = false },
                            onWebSearchClick = { webActive = !webActive; learnActive = false; proActive = false }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("spark_orb_canvas").assertDoesNotExist()
        composeRule.onNodeWithTag("chat_home_greeting").assertIsDisplayed()
        composeRule.onNodeWithText("What can I help with?").assertIsDisplayed()

        for (tag in listOf("home_mode_chip_learn", "home_mode_chip_spark_pro", "home_mode_chip_web_search",
            "chat_home_suggestions_column", "chat_home_sliding_indicator")) {
            composeRule.onNodeWithTag(tag).assertDoesNotExist()
        }
        composeRule.onNodeWithTag("chat_home_ideas").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        // Switch across all three modes under 1.4x font scale
        composeRule.onNodeWithTag("home_mode_chip_learn").performClick()
        composeRule.waitForIdle()
        assertTrue(learnActive)
        composeRule.onNodeWithTag("chat_home_sliding_indicator").assertIsDisplayed()

        composeRule.onNodeWithTag("home_mode_chip_spark_pro").performClick()
        composeRule.waitForIdle()
        assertTrue(proActive)

        composeRule.onNodeWithTag("home_mode_chip_web_search").performClick()
        composeRule.waitForIdle()
        assertTrue(webActive)

        // Trigger smooth exit into conversation
        exiting = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_home_empty_state").assertExists()
    }

    @Test
    fun progressiveBlockRevealPolicy_differentiatesBlockTypesAndRendersStreamingMarkdownCleanly() {
        val headingSpec = SparkBlockRevealPolicy.specFor(MarkdownBlock.Heading(2, "Overview"))
        val paraSpec = SparkBlockRevealPolicy.specFor(MarkdownBlock.Paragraph("Body text"))
        val listSpec = SparkBlockRevealPolicy.specFor(MarkdownBlock.BulletList(listOf("One", "Two")))
        val codeSpec = SparkBlockRevealPolicy.specFor(MarkdownBlock.CodeBlock("kotlin", "val a = 1"))

        assertEquals(SparkChatMotion.BLOCK_HEADING_REVEAL_MS, headingSpec.durationMs)
        assertEquals(SparkChatMotion.BLOCK_PARAGRAPH_REVEAL_MS, paraSpec.durationMs)
        assertEquals(SparkChatMotion.LIST_ITEM_STAGGER_MS, listSpec.itemStaggerMs)
        assertEquals("Code block enters as pure fade without layout rise", 0f, codeSpec.riseDp, 0.001f)
        assertEquals("Code block enters without scale distortion", 1f, codeSpec.initialScale, 0.001f)
        assertEquals(
            "Long list stagger is capped cleanly at 6 items (index 5)",
            (5 * SparkChatMotion.LIST_ITEM_STAGGER_MS).toLong(),
            SparkBlockRevealPolicy.computeItemStaggerDelayMs(10, SparkChatMotion.LIST_ITEM_STAGGER_MS)
        )

        // Reduced motion disables rise, scale, and stagger
        val reducedCode = SparkBlockRevealPolicy.specFor(MarkdownBlock.CodeBlock("kotlin", "val a = 1"), reduceMotion = true)
        assertEquals(0f, reducedCode.riseDp, 0.001f)
        assertEquals(1f, reducedCode.initialScale, 0.001f)
        assertEquals(0, reducedCode.itemStaggerMs)

        // Render progressive streaming markdown with heading + paragraph + list + code block
        val streamingMd = """
            ## Frame Pacing Summary

            GPU transforms stay strictly on RenderThread.

            - Single temporary flying overlay
            - Cached markdown prefix blocks

            ```kotlin
            val durationMs = 420
            ```
        """.trimIndent()

        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                MarkdownTextContent(
                    markdown = streamingMd,
                    isStreaming = true,
                    enhancedAnimation = true,
                    isLightTheme = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Frame Pacing Summary").assertIsDisplayed()
        composeRule.onNodeWithText("Single temporary flying overlay").assertIsDisplayed()
    }

    @Test
    fun lightAndDarkColorTokens_maintainClearSurfaceHierarchyWithoutHardInversion() {
        val light = SparkChatColorTokens.resolve(isDark = false)
        val dark = SparkChatColorTokens.resolve(isDark = true, isAmoled = false)

        // Light: surface > bgApp > surfaceTint (neutral warm white hierarchy)
        assertTrue(light.surface.red > light.bgApp.red)
        assertTrue(light.bgApp.red > light.surfaceTint.red)
        // Dark: surfaceTint > surface > bgApp (elevated slate hierarchy, never harsh pure inversion)
        assertTrue(dark.surface.red > dark.bgApp.red)
        assertTrue(dark.surfaceTint.red > dark.surface.red)
        assertTrue(dark.composerBorder.alpha >= 0.12f)
        assertTrue(light.composerBorder.alpha >= 0.10f)
    }

    @Test
    fun performanceBenchmark_sendFlightFrameMathAndStreamingMarkdownStayWellUnder8msBudget() {
        // 1. Measure 10,000 Send-Flight per-frame GPU evaluations
        val start = Offset(48f, 1800f)
        val end = Offset(340f, 220f)
        var sink = 0f
        // Warmup
        repeat(500) { i ->
            sink += SparkSendFlightChoreography.evaluateFrame(i / 500f, start, end, 24f, 42f, 66f).translationY
        }
        val flightStartNs = System.nanoTime()
        repeat(10_000) { i ->
            val f = SparkSendFlightChoreography.evaluateFrame((i % 1000) / 1000f, start, end, 24f, 42f, 66f)
            sink += f.translationX + f.translationY + f.overlayAlpha + f.realBubbleAlpha
        }
        val flightTotalMs = (System.nanoTime() - flightStartNs) / 1_000_000.0
        val flightPerFrameUs = (flightTotalMs * 1000.0) / 10_000.0

        // 2. Measure 60-batch streaming markdown parse on a 24-section long response
        SparkStreamingMarkdownCache.resetDiagnostics()
        val longPrefix = buildString {
            repeat(24) { i ->
                append("## Section $i\n\n")
                append("Detailed paragraph $i covering **frame pacing**, `graphicsLayer`, and streaming block caching.\n\n")
                append("- Point A for section $i\n- Point B for section $i\n\n")
            }
        }
        val batches = (1..60).map { step ->
            longPrefix + "Live streaming chunk $step " + "token ".repeat(step % 8 + 1)
        }
        // Warmup
        batches.take(3).forEach { parseMarkdownBlocks(it) }
        batches.take(3).forEach { SparkStreamingMarkdownCache.parseIncremental(it, isStreaming = true) }
        SparkStreamingMarkdownCache.resetDiagnostics()

        val fullStartNs = System.nanoTime()
        batches.forEach { parseMarkdownBlocks(it) }
        val fullMs = (System.nanoTime() - fullStartNs) / 1_000_000.0

        val cachedStartNs = System.nanoTime()
        batches.forEach { SparkStreamingMarkdownCache.parseIncremental(it, isStreaming = true) }
        val cachedMs = (System.nanoTime() - cachedStartNs) / 1_000_000.0

        println(
            "SPARK_PROMPT2_BENCHMARK: sendFlight10kFramesMs=${"%.2f".format(flightTotalMs)} " +
                "perFrameUs=${"%.3f".format(flightPerFrameUs)} " +
                "markdownFull60BatchesMs=${"%.2f".format(fullMs)} " +
                "markdownCached60BatchesMs=${"%.2f".format(cachedMs)} " +
                "prefixParses=${SparkStreamingMarkdownCache.prefixParsesForDiagnostics} " +
                "cacheHits=${SparkStreamingMarkdownCache.cacheHitsForDiagnostics} sink=${sink.toInt()}"
        )

        assertTrue("Per-frame send-flight math must stay well under 50 microseconds", flightPerFrameUs < 50.0)
        assertEquals(1L, SparkStreamingMarkdownCache.prefixParsesForDiagnostics)
        assertEquals(59L, SparkStreamingMarkdownCache.cacheHitsForDiagnostics)
        assertTrue("Append-only cached parse ($cachedMs ms) must significantly outperform full reparse ($fullMs ms)", cachedMs < fullMs * 0.4)
    }
}
