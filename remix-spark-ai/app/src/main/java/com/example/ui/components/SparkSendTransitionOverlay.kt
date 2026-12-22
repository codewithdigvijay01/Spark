package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.main.MarkdownBlock
import com.example.ui.screens.main.parseMarkdownBlocks
import com.example.ui.theme.LocalSparkTypography
import kotlin.math.max

/**
 * Stage label for the 3-Stage Signature Send-Flight Choreography (Prompt 2, Part 1):
 * - [DETACHMENT]: 0–80 ms — typed query lifts smoothly from its composer baseline as bubble surface begins forming.
 * - [FLIGHT]: 80–320 ms — query travels along a smooth upward-right quadratic Bézier arc with subtle scale & full legibility.
 * - [LANDING]: 320–420 ms — settles cleanly onto exact target bubble bounds while seamlessly crossfading into the real message.
 */
enum class SparkSendFlightStage {
    DETACHMENT,
    FLIGHT,
    LANDING
}

/**
 * Pure per-frame transform output for [SparkSendFlightChoreography.evaluateFrame].
 * Consumed strictly inside GPU `graphicsLayer` / `drawBehind` lambdas (zero per-frame layout passes).
 */
@Immutable
data class SparkSendFlightFrame(
    val stage: SparkSendFlightStage,
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val bubbleBgAlpha: Float,
    val bubbleCornerRadiusPx: Float,
    val overlayAlpha: Float,
    val realBubbleAlpha: Float
)

/**
 * Pure, unit-testable math engine for the 3-Stage Shared-Element Send-Flight Animation.
 *
 * Timeline (default 420 ms):
 * - Stage A — Detachment (0..80 ms, normalized `t in 0.00..0.1905`):
 *   - Lifts slightly off the composer text baseline (`-detachLiftPx`), starts nudging right (`+4%` of dx).
 *   - Bubble surface emerges smoothly behind the text (`bubbleBgAlpha: 0.00 -> 0.52`).
 *   - Subtle dimensional lift (`scale: 1.00 -> 1.022`).
 *   - Real message stays hidden (`realBubbleAlpha = 0f`) so zero duplicate text ever appears.
 * - Stage B — Curved Flight (80..320 ms, normalized `t in 0.1905..0.7619`):
 *   - Smooth emphasized-decelerate progress along a quadratic Bézier arc whose control point
 *     curves gently upward and rightward to match natural hand/eye motion without bounce or overshoot.
 *   - Bubble shape and background fully resolve (`bubbleBgAlpha: 0.52 -> 1.00`, corner radius `15dp -> 22dp`).
 *   - Scale settles gracefully (`1.022 -> 1.004`); query text stays 100% crisp and legible.
 * - Stage C — Seamless Landing (320..420 ms, normalized `t in 0.7619..1.00`):
 *   - Final micro-settle onto exact measured target coordinates (`scale: 1.004 -> 1.000`).
 *   - Complementary crossfade (`overlayAlpha: 1f -> 0f`, `realBubbleAlpha: 0f -> 1f`) so the
 *     real bubble takes over with zero jump, flicker, duplicate, or geometry shift.
 */
object SparkSendFlightChoreography {
    val DETACH_END_FRACTION: Float =
        SparkChatMotion.SEND_DETACH_END_MS.toFloat() / SparkChatMotion.SEND_FLIGHT_TOTAL_MS.toFloat()
    val FLIGHT_END_FRACTION: Float =
        SparkChatMotion.SEND_FLIGHT_END_MS.toFloat() / SparkChatMotion.SEND_FLIGHT_TOTAL_MS.toFloat()

    /**
     * Aligns the overlay bubble's starting top-left so its INNER text begins at the EXACT
     * on-screen pixel position of the user's typed text inside the composer (accounting for
     * the bubble's horizontal & vertical padding and clamping safely inside root bounds).
     */
    fun computeAlignedStartTopLeft(
        composerTextRect: Rect,
        bubblePaddingHorizontalPx: Float,
        bubblePaddingVerticalPx: Float,
        containerWidthPx: Float = 0f
    ): Offset {
        val rawX = composerTextRect.left - bubblePaddingHorizontalPx
        val rawY = composerTextRect.top - bubblePaddingVerticalPx
        val clampedX = if (containerWidthPx > 0f) {
            rawX.coerceIn(0f, containerWidthPx)
        } else {
            rawX.coerceAtLeast(0f)
        }
        return Offset(x = clampedX, y = rawY.coerceAtLeast(0f))
    }

    /**
     * Computes a dynamic fallback target top-left from actual measured viewport metrics & insets
     * (used only for the 1–2 frames before `LazyColumn` reports exact `targetBubbleRect`).
     */
    fun computeDynamicFallbackTarget(
        containerWidthPx: Float,
        topClearancePx: Float,
        estimatedBubbleWidthPx: Float,
        horizontalMarginPx: Float,
        isFromEmptyHome: Boolean,
        viewportBottomY: Float
    ): Offset {
        val safeWidth = containerWidthPx.coerceAtLeast(estimatedBubbleWidthPx + horizontalMarginPx * 2f)
        val rightAlignedX = (safeWidth - horizontalMarginPx - estimatedBubbleWidthPx).coerceAtLeast(horizontalMarginPx)
        val targetY = if (isFromEmptyHome) {
            topClearancePx
        } else {
            // For ongoing conversations, aim into the upper-middle landing zone above the composer
            max(topClearancePx, viewportBottomY * 0.38f)
        }
        return Offset(x = rightAlignedX, y = targetY)
    }

    /**
     * Evaluates the continuous 3-stage trajectory at normalized time [normalizedT] in `[0f, 1f]`.
     */
    fun evaluateFrame(
        normalizedT: Float,
        startTopLeft: Offset,
        endTopLeft: Offset,
        detachLiftPx: Float,
        startCornerRadiusPx: Float,
        endCornerRadiusPx: Float,
        arcLiftOverridePx: Float? = null
    ): SparkSendFlightFrame {
        val t = normalizedT.coerceIn(0f, 1f)
        val dx = endTopLeft.x - startTopLeft.x
        val dy = endTopLeft.y - startTopLeft.y

        // Anchor point at the end of Stage A (Detachment)
        val detachEndX = startTopLeft.x + dx * 0.045f
        val detachEndY = startTopLeft.y - detachLiftPx

        // Quadratic Bézier control point ~24–32 dp above the straight line between launch and landing
        // so short and long travels follow one coherent upward-right arc with zero overshoot.
        val travelDistanceY = kotlin.math.abs(endTopLeft.y - detachEndY)
        val chordLiftPx = arcLiftOverridePx?.coerceAtLeast(1f)
            ?: (travelDistanceY * 0.14f).coerceIn(18f, 84f)
        val flightEndXPreview = lerp(detachEndX, endTopLeft.x, 0.975f)
        val flightEndYPreview = lerp(detachEndY, endTopLeft.y, 0.975f)
        val controlX = lerp(detachEndX, flightEndXPreview, 0.56f)
        val controlY = ((detachEndY + flightEndYPreview) * 0.5f) - chordLiftPx

        return when {
            t <= DETACH_END_FRACTION -> {
                val localU = (t / DETACH_END_FRACTION).coerceIn(0f, 1f)
                val eased = SparkChatMotion.DetachLiftEasing.transform(localU)
                SparkSendFlightFrame(
                    stage = SparkSendFlightStage.DETACHMENT,
                    translationX = lerp(startTopLeft.x, detachEndX, eased),
                    translationY = lerp(startTopLeft.y, detachEndY, eased),
                    scale = lerp(1.0f, 1.022f, eased),
                    bubbleBgAlpha = lerp(0.06f, 0.54f, eased),
                    bubbleCornerRadiusPx = lerp(startCornerRadiusPx, lerp(startCornerRadiusPx, endCornerRadiusPx, 0.55f), eased),
                    overlayAlpha = 1f,
                    realBubbleAlpha = 0f
                )
            }
            t <= FLIGHT_END_FRACTION -> {
                val localU = ((t - DETACH_END_FRACTION) / (FLIGHT_END_FRACTION - DETACH_END_FRACTION)).coerceIn(0f, 1f)
                val eased = SparkChatMotion.EmphasizedDecelerate.transform(localU)
                // Quadratic Bézier evaluation: B(u) = (1-u)^2 P0 + 2(1-u)u Pc + u^2 P1
                // End of Stage B reaches 97.5% of final destination so Stage C completes the final gentle settle.
                val flightEndX = lerp(detachEndX, endTopLeft.x, 0.975f)
                val flightEndY = lerp(detachEndY, endTopLeft.y, 0.975f)
                val oneMinus = 1f - eased
                val curX = oneMinus * oneMinus * detachEndX +
                    2f * oneMinus * eased * controlX +
                    eased * eased * flightEndX
                val curY = oneMinus * oneMinus * detachEndY +
                    2f * oneMinus * eased * controlY +
                    eased * eased * flightEndY
                SparkSendFlightFrame(
                    stage = SparkSendFlightStage.FLIGHT,
                    translationX = curX,
                    translationY = curY,
                    scale = lerp(1.022f, 1.004f, eased),
                    bubbleBgAlpha = lerp(0.54f, 1.0f, (eased * 1.35f).coerceIn(0f, 1f)),
                    bubbleCornerRadiusPx = lerp(lerp(startCornerRadiusPx, endCornerRadiusPx, 0.55f), endCornerRadiusPx, eased),
                    overlayAlpha = 1f,
                    realBubbleAlpha = 0f
                )
            }
            else -> {
                val localU = ((t - FLIGHT_END_FRACTION) / (1f - FLIGHT_END_FRACTION)).coerceIn(0f, 1f)
                val eased = SparkChatMotion.StandardEasing.transform(localU)
                val flightEndX = lerp(detachEndX, endTopLeft.x, 0.975f)
                val flightEndY = lerp(detachEndY, endTopLeft.y, 0.975f)
                // Seamless landing handoff: real bubble fades 0 -> 1 across landing; overlay stays solid
                // during the first 35% of landing so combined opacity never dips, then fades out cleanly.
                val realAlpha = eased.coerceIn(0f, 1f)
                val overlayFade = if (localU < 0.35f) 1f else (1f - ((localU - 0.35f) / 0.65f)).coerceIn(0f, 1f)
                SparkSendFlightFrame(
                    stage = SparkSendFlightStage.LANDING,
                    translationX = lerp(flightEndX, endTopLeft.x, eased),
                    translationY = lerp(flightEndY, endTopLeft.y, eased),
                    scale = lerp(1.004f, 1.0f, eased),
                    bubbleBgAlpha = 1f,
                    bubbleCornerRadiusPx = endCornerRadiusPx,
                    overlayAlpha = overlayFade,
                    realBubbleAlpha = realAlpha
                )
            }
        }
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction
}

/**
 * Captured send-flight specification preserving the exact typed query, composer text bounds,
 * baseline offset, and whether the send originated from the empty Home screen.
 */
@Immutable
data class SparkFlyingBubbleSpec(
    val flightId: Long,
    val messageText: String,
    val sourceRect: Rect,
    val sourceBaselineOffsetPx: Float = 0f,
    val isFromEmptyHome: Boolean = false,
    val targetMessageId: String? = null
)

/**
 * Shared-element send transition controller (Prompt 1 + Prompt 2 Part 1).
 *
 * Orchestrates:
 * 1. Exact source capture (typed text rect + baseline inside composer).
 * 2. Exact destination binding (`targetBubbleRect` from `LazyColumn` user bubble `onGloballyPositioned`).
 * 3. Complementary landing crossfade (`realBubbleAlphaFor` reads `flightProgress` inside `graphicsLayer`
 *    with ZERO per-frame composable recomposition).
 * 4. Reduced-motion fade-only fallback (`reducedMotionFadeNonce` + `reducedMotionFadeText`).
 * 5. Complete interruptibility on rapid consecutive sends, stop, manual scroll, or session switch.
 */
@Stable
class SparkSendFlightController {
    var activeFlight by mutableStateOf<SparkFlyingBubbleSpec?>(null)
        private set

    var targetBubbleRect by mutableStateOf<Rect?>(null)
        private set

    var hiddenUserMessageText by mutableStateOf<String?>(null)
        private set

    var hiddenUserMessageId by mutableStateOf<String?>(null)
        private set

    /** Normalized flight timeline `[0f, 1f]` updated by the single overlay `Animatable`. */
    var flightProgress by mutableFloatStateOf(0f)
        private set

    /** Short fade-in token used when Reduce Motion is enabled (zero flying overlay). */
    var reducedMotionFadeText by mutableStateOf<String?>(null)
        private set

    var reducedMotionFadeId by mutableStateOf<Long>(0L)
        private set

    fun startFlight(
        text: String,
        sourceRect: Rect,
        reduceMotion: Boolean,
        sourceBaselineOffsetPx: Float = 0f,
        isFromEmptyHome: Boolean = false
    ) {
        if (text.isBlank()) {
            cancel()
            return
        }
        if (reduceMotion) {
            // Reduced-motion alternative: no flying overlay; mark target for crisp <=100ms fade-in
            cancel()
            reducedMotionFadeText = text.trim()
            reducedMotionFadeId = System.nanoTime()
            return
        }
        if (sourceRect == Rect.Zero) {
            cancel()
            return
        }
        val id = System.nanoTime()
        reducedMotionFadeText = null
        targetBubbleRect = null
        flightProgress = 0f
        hiddenUserMessageText = text
        hiddenUserMessageId = null
        activeFlight = SparkFlyingBubbleSpec(
            flightId = id,
            messageText = text,
            sourceRect = sourceRect,
            sourceBaselineOffsetPx = sourceBaselineOffsetPx,
            isFromEmptyHome = isFromEmptyHome
        )
    }

    fun updateProgress(flightId: Long, progress: Float) {
        if (activeFlight?.flightId == flightId) {
            flightProgress = progress.coerceIn(0f, 1f)
        }
    }

    fun bindTargetBubble(messageId: String, messageText: String, rectInRoot: Rect) {
        val flight = activeFlight ?: return
        if (rectInRoot == Rect.Zero) return
        val matches = (hiddenUserMessageId != null && hiddenUserMessageId == messageId) ||
            (hiddenUserMessageId == null && messageText.trim() == flight.messageText.trim())
        if (matches) {
            hiddenUserMessageId = messageId
            targetBubbleRect = rectInRoot
        }
    }

    fun shouldHideRealBubble(messageId: String, messageText: String, isLastUserMessage: Boolean): Boolean {
        val flight = activeFlight ?: return false
        if (!isLastUserMessage) return false
        val matches = if (hiddenUserMessageId != null) {
            hiddenUserMessageId == messageId
        } else {
            messageText.trim() == flight.messageText.trim()
        }
        return matches && flightProgress < SparkSendFlightChoreography.FLIGHT_END_FRACTION
    }

    /**
     * Real user bubble opacity during flight & Stage C landing crossfade.
     * Read strictly inside `graphicsLayer { alpha = ... }` for zero recomposition overhead.
     */
    fun realBubbleAlpha(messageId: String, messageText: String, isLastUserMessage: Boolean): Float {
        val flight = activeFlight ?: return 1f
        if (!isLastUserMessage) return 1f
        val matches = if (hiddenUserMessageId != null) {
            hiddenUserMessageId == messageId
        } else {
            messageText.trim() == flight.messageText.trim()
        }
        if (!matches) return 1f
        val t = flightProgress.coerceIn(0f, 1f)
        if (t <= SparkSendFlightChoreography.FLIGHT_END_FRACTION) return 0f
        val localU = ((t - SparkSendFlightChoreography.FLIGHT_END_FRACTION) /
            (1f - SparkSendFlightChoreography.FLIGHT_END_FRACTION)).coerceIn(0f, 1f)
        return SparkChatMotion.StandardEasing.transform(localU).coerceIn(0f, 1f)
    }

    fun consumeReducedMotionFade(messageText: String, isLastUserMessage: Boolean): Long {
        val target = reducedMotionFadeText ?: return 0L
        if (!isLastUserMessage) return 0L
        return if (messageText.trim() == target) reducedMotionFadeId else 0L
    }

    fun clearReducedMotionFade(id: Long) {
        if (reducedMotionFadeId == id) {
            reducedMotionFadeText = null
        }
    }

    fun complete(flightId: Long) {
        if (activeFlight?.flightId == flightId) {
            cancel()
        }
    }

    fun cancel() {
        activeFlight = null
        targetBubbleRect = null
        hiddenUserMessageText = null
        hiddenUserMessageId = null
        flightProgress = 0f
    }
}

/**
 * Single lightweight GPU-only overlay executing the 3-Stage Signature Send-Flight Animation:
 *   Stage A (0–80 ms): Detachment lift from exact composer text baseline + bubble formation.
 *   Stage B (80–320 ms): Smooth upward-right quadratic Bézier flight with full text legibility.
 *   Stage C (320–420 ms): Seamless crossfade handoff onto the real right-aligned user bubble.
 *
 * Strictly animates via `graphicsLayer` + `drawBehind` (zero per-frame layout re-measurement)
 * and removes itself immediately upon completion or cancellation.
 */
@Composable
fun SparkSendFlyingBubbleOverlay(
    controller: SparkSendFlightController,
    isDark: Boolean,
    reduceMotion: Boolean,
    fallbackTargetTopLeft: Offset,
    containerWidthDp: Dp = 360.dp,
    modifier: Modifier = Modifier
) {
    val flight = controller.activeFlight ?: return
    if (reduceMotion) {
        LaunchedEffect(flight.flightId) {
            controller.cancel()
        }
        return
    }

    val density = LocalDensity.current
    val palette = remember(isDark) { SparkChatColorTokens.resolve(isDark) }
    val sparkTypography = LocalSparkTypography.current
    val hasDevanagari = remember(flight.messageText) {
        flight.messageText.any { it in '\u0900'..'\u097F' }
    }
    val progress = remember(flight.flightId) { Animatable(0f) }

    LaunchedEffect(flight.flightId) {
        progress.snapTo(0f)
        controller.updateProgress(flight.flightId, 0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = SparkChatMotion.SEND_FLIGHT_TOTAL_MS,
                easing = LinearEasing // Stage-specific cubic-bezier easing is applied inside SparkSendFlightChoreography
            )
        ) {
            controller.updateProgress(flight.flightId, value)
        }
        controller.complete(flight.flightId)
    }

    val bubblePadHPx = with(density) { 16.dp.toPx() }
    val bubblePadVPx = with(density) { 11.dp.toPx() }
    val detachLiftPx = with(density) { 8.dp.toPx() }
    val arcLiftPx = with(density) { 28.dp.toPx() }
    val startCornerPx = with(density) { 14.dp.toPx() }
    val endCornerPx = with(density) { 22.dp.toPx() }
    val containerWidthPx = with(density) { containerWidthDp.toPx() }

    val startTopLeft = remember(flight.flightId, flight.sourceRect, containerWidthPx) {
        SparkSendFlightChoreography.computeAlignedStartTopLeft(
            composerTextRect = flight.sourceRect,
            bubblePaddingHorizontalPx = bubblePadHPx,
            bubblePaddingVerticalPx = bubblePadVPx,
            containerWidthPx = containerWidthPx
        )
    }

    val endRect = controller.targetBubbleRect
    val endTopLeft = if (endRect != null && endRect != Rect.Zero) {
        Offset(endRect.left, endRect.top)
    } else {
        fallbackTargetTopLeft
    }

    // Match the real user bubble's exact max-width (82% of chat width) so long/multiline queries
    // preserve identical line wrapping from launch to landing with zero geometry pop.
    val bubbleMaxWidthDp = remember(containerWidthDp, endRect) {
        if (endRect != null && endRect.width > 1f) {
            with(density) { endRect.width.toDp() }.coerceAtLeast(120.dp)
        } else {
            (containerWidthDp * 0.82f).coerceIn(220.dp, 460.dp)
        }
    }
    var hasFlightLineOverflow by remember(flight.flightId) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("spark_send_flying_bubble_overlay")
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val frame = SparkSendFlightChoreography.evaluateFrame(
                        normalizedT = progress.value,
                        startTopLeft = startTopLeft,
                        endTopLeft = endTopLeft,
                        detachLiftPx = detachLiftPx,
                        startCornerRadiusPx = startCornerPx,
                        endCornerRadiusPx = endCornerPx,
                        arcLiftOverridePx = arcLiftPx
                    )
                    translationX = frame.translationX
                    translationY = frame.translationY
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    scaleX = frame.scale
                    scaleY = frame.scale
                    alpha = frame.overlayAlpha
                }
                .widthIn(max = bubbleMaxWidthDp)
                .clip(RoundedCornerShape(22.dp))
                .drawBehind {
                    val frame = SparkSendFlightChoreography.evaluateFrame(
                        normalizedT = progress.value,
                        startTopLeft = startTopLeft,
                        endTopLeft = endTopLeft,
                        detachLiftPx = detachLiftPx,
                        startCornerRadiusPx = startCornerPx,
                        endCornerRadiusPx = endCornerPx,
                        arcLiftOverridePx = arcLiftPx
                    )
                    drawRoundRect(
                        color = palette.userBubbleBg.copy(alpha = frame.bubbleBgAlpha),
                        cornerRadius = CornerRadius(frame.bubbleCornerRadiusPx, frame.bubbleCornerRadiusPx)
                    )
                }
                .padding(horizontal = 16.dp, vertical = 11.dp)
        ) {
            val textLineHeightSp = if (hasDevanagari) {
                sparkTypography.userMessageSizeSp * 1.62f
            } else {
                sparkTypography.userMessageSizeSp * 1.45f
            }
            Text(
                text = flight.messageText,
                fontFamily = sparkTypography.primaryFontFamily,
                fontWeight = sparkTypography.weightPreference.bodyWeight,
                fontSize = sparkTypography.userMessageSizeSp.sp,
                lineHeight = textLineHeightSp.sp,
                color = palette.textPrimary,
                maxLines = 6,
                overflow = TextOverflow.Clip,
                onTextLayout = { result ->
                    val overflowed = result.hasVisualOverflow || result.lineCount > 6
                    if (overflowed != hasFlightLineOverflow) {
                        hasFlightLineOverflow = overflowed
                    }
                },
                modifier = if (hasFlightLineOverflow) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val h = size.height
                            if (h > 4f) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to Color.Black,
                                        0.68f to Color.Black,
                                        1.0f to Color.Transparent
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, h),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                } else {
                    Modifier
                }
            )
        }
    }
}

/**
 * Runway Spacer math (Phase 1.4):
 * Opens smooth blank runway space below the latest user + assistant turn so the newly sent
 * user bubble pins near the top of the viewport, and shrinks naturally to 0 as the answer grows.
 */
object SparkRunwaySpacerCalculator {
    fun computeRunwayHeightPx(
        viewportHeightPx: Int,
        topClearancePx: Int,
        dockHeightPx: Int,
        lastUserBubbleHeightPx: Int,
        lastAssistantHeightPx: Int,
        isTurnActive: Boolean
    ): Int {
        if (!isTurnActive || viewportHeightPx <= 0) return 0
        val usableViewport = (viewportHeightPx - topClearancePx - dockHeightPx).coerceAtLeast(0)
        val occupiedByLatestTurn = lastUserBubbleHeightPx.coerceAtLeast(0) + lastAssistantHeightPx.coerceAtLeast(0)
        return max(0, usableViewport - occupiedByLatestTurn)
    }
}

/**
 * Append-only streaming Markdown block cache (Performance Rule #4).
 *
 * Splits streaming markdown into:
 *   1. Completed prefix blocks (delimited by `\n\n` outside open code fences) — parsed ONCE
 *      and memoized in a bounded cache so they NEVER re-parse per streaming batch.
 *   2. Active tail block — the ONLY slice parsed as tokens append.
 *
 * Guarantees O(tail) work per streaming frame instead of O(full message) re-parsing.
 */
object SparkStreamingMarkdownCache {
    @Immutable
    data class SplitResult(
        val stableBlocks: List<MarkdownBlock>,
        val tailMarkdown: String,
        val tailBlocks: List<MarkdownBlock>,
        val stablePrefixBoundaryIndex: Int
    ) {
        val allBlocks: List<MarkdownBlock>
            get() = if (tailBlocks.isEmpty()) stableBlocks else stableBlocks + tailBlocks
    }

    private const val MAX_PREFIX_ENTRIES = 128
    private val parsedPrefixCache = object : LinkedHashMap<String, List<MarkdownBlock>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MarkdownBlock>>?): Boolean {
            return size > MAX_PREFIX_ENTRIES
        }
    }

    @Volatile
    var cacheHitsForDiagnostics: Long = 0L
        private set

    @Volatile
    var prefixParsesForDiagnostics: Long = 0L
        private set

    fun resetDiagnostics() {
        synchronized(parsedPrefixCache) {
            parsedPrefixCache.clear()
        }
        cacheHitsForDiagnostics = 0L
        prefixParsesForDiagnostics = 0L
    }

    /**
     * Finds the last safe block boundary (`\n\n`) that is NOT inside an open fenced code block
     * (` ``` `). Everything before this index is structurally immutable as tokens append.
     */
    fun findLastStableBlockBoundary(markdown: String): Int {
        if (markdown.length < 4) return 0
        var inCodeFence = false
        var lastSafeBoundary = 0
        var i = 0
        val len = markdown.length
        while (i < len) {
            val lineStart = i
            var lineEnd = markdown.indexOf('\n', i)
            if (lineEnd == -1) lineEnd = len
            val trimmedStart = markdown.substring(lineStart, lineEnd).trimStart()
            if (trimmedStart.startsWith("```") || trimmedStart.startsWith("~~~")) {
                inCodeFence = !inCodeFence
            } else if (!inCodeFence && trimmedStart.isEmpty() && lineStart > 0) {
                // Blank line outside a code fence marks a completed block boundary
                val boundary = (lineEnd + 1).coerceAtMost(len)
                if (boundary < len) {
                    lastSafeBoundary = boundary
                }
            }
            i = if (lineEnd < len) lineEnd + 1 else len
        }
        return lastSafeBoundary
    }

    /**
     * Parses [markdown] append-only: completed blocks are looked up from [parsedPrefixCache],
     * and only the active tail block is parsed on the fly.
     */
    fun parseIncremental(markdown: String, isStreaming: Boolean): SplitResult {
        if (!isStreaming) {
            val fullCached = synchronized(parsedPrefixCache) { parsedPrefixCache[markdown] }
            if (fullCached != null) {
                cacheHitsForDiagnostics++
                return SplitResult(
                    stableBlocks = fullCached,
                    tailMarkdown = "",
                    tailBlocks = emptyList(),
                    stablePrefixBoundaryIndex = markdown.length
                )
            }
            val parsed = parseMarkdownBlocks(markdown)
            prefixParsesForDiagnostics++
            synchronized(parsedPrefixCache) {
                parsedPrefixCache[markdown] = parsed
            }
            return SplitResult(
                stableBlocks = parsed,
                tailMarkdown = "",
                tailBlocks = emptyList(),
                stablePrefixBoundaryIndex = markdown.length
            )
        }

        val boundary = findLastStableBlockBoundary(markdown)
        val stableBlocks = if (boundary > 0) {
            val prefix = markdown.substring(0, boundary)
            val cached = synchronized(parsedPrefixCache) { parsedPrefixCache[prefix] }
            if (cached != null) {
                cacheHitsForDiagnostics++
                cached
            } else {
                // Incremental extension: check if an earlier prefix is already cached to avoid re-parsing the whole prefix!
                val earlierBoundary = findLastStableBlockBoundary(prefix.dropLast(1))
                val earlierPrefix = if (earlierBoundary > 0) prefix.substring(0, earlierBoundary) else null
                val earlierCached = earlierPrefix?.let { p ->
                    synchronized(parsedPrefixCache) { parsedPrefixCache[p] }
                }
                val computed = if (earlierCached != null && earlierBoundary > 0) {
                    cacheHitsForDiagnostics++
                    val deltaSlice = prefix.substring(earlierBoundary)
                    earlierCached + parseMarkdownBlocks(deltaSlice)
                } else {
                    prefixParsesForDiagnostics++
                    parseMarkdownBlocks(prefix)
                }
                synchronized(parsedPrefixCache) {
                    parsedPrefixCache[prefix] = computed
                }
                computed
            }
        } else {
            emptyList()
        }

        val tail = if (boundary < markdown.length) markdown.substring(boundary) else ""
        val tailBlocks = if (tail.isNotBlank()) parseMarkdownBlocks(tail) else emptyList()

        return SplitResult(
            stableBlocks = stableBlocks,
            tailMarkdown = tail,
            tailBlocks = tailBlocks,
            stablePrefixBoundaryIndex = boundary
        )
    }
}
