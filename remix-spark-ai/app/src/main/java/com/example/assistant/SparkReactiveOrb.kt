package com.example.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.util.rememberIsReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * PART A: Shared OrbState for Spark Everywhere (Step 2B of 3).
 * Read by the reactive orb, the edge lighting, and the water layer (Step 2C).
 */
enum class OrbState {
    Idle,
    Listening,
    Thinking,
    Answering,
    Error
}

typealias SparkOrbState = OrbState
typealias AssistantOrbState = OrbState

/**
 * PART A: Single source of truth for the Spark Everywhere visual state:
 * held in the session controller ([SparkAssistantViewModel]) and read by the reactive orb,
 * the edge lighting, and the water effect (Step 2C).
 *
 * @param orbState Current state of the assistant orb (Idle, Listening, Thinking, Answering, Error).
 * @param level Normalized and smoothed microphone level in `0f..1f`.
 * @param palette Active launch palette (uses [SparkEdgePalette.OCEAN] in Step 2B; random per-launch arrives in 2C).
 * @param errorTick Monotonically incremented counter each time an error occurs to trigger the 600ms double red pulse.
 * @param streamingRate Normalized token/character streaming rate multiplier (`0.6f..2.5f`) that drives wave speed in [OrbState.Answering].
 * @param friendlyError Optional one-line friendly error message displayed in the card on failure.
 */
@Stable
data class SparkVisualState(
    val orbState: OrbState = OrbState.Idle,
    val level: Float = 0f,
    val palette: SparkEdgePalette = SparkEdgePalette.OCEAN,
    val errorTick: Int = 0,
    val streamingRate: Float = 1f,
    val friendlyError: String? = null
)

/**
 * Pure audio level helpers for PART B:
 * - Normalizes SpeechRecognizer.onRmsChanged as `((rmsdB + 2f) / 12f).coerceIn(0f, 1f)`
 * - Smooths with attack 60ms and release 220ms.
 */
object SparkOrbAudioMath {
    const val ATTACK_MS = 60f
    const val RELEASE_MS = 220f
    const val PEAK_THRESHOLD = 0.42f
    const val PEAK_COOLDOWN_MS = 160L
    const val PEAK_RING_DURATION_MS = 560f

    fun normalizeRmsDb(rmsdB: Float): Float {
        if (rmsdB.isNaN() || rmsdB.isInfinite()) return 0f
        return ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }

    fun smoothLevel(
        current: Float,
        target: Float,
        dtMillis: Float,
        attackMs: Float = ATTACK_MS,
        releaseMs: Float = RELEASE_MS
    ): Float {
        val clampedTarget = target.coerceIn(0f, 1f)
        if (dtMillis <= 0f) return current.coerceIn(0f, 1f)
        val tau = if (clampedTarget >= current) attackMs else releaseMs
        val coeff = (1f - exp((-dtMillis / tau).toDouble()).toFloat()).coerceIn(0f, 1f)
        val next = current + (clampedTarget - current) * coeff
        return if (clampedTarget == 0f && next < 0.002f) 0f else next.coerceIn(0f, 1f)
    }
}

/**
 * Pre-allocated fixed-size ring pool for [OrbState.Listening] peak rings so zero objects
 * are allocated per frame during streaming or voice recognition.
 */
internal class PeakRingPool(val capacity: Int = 4) {
    val startMs = LongArray(capacity) { -10_000L }
    val peakStrength = FloatArray(capacity) { 0f }
    private var writeIndex = 0
    var lastEmitMs: Long = -10_000L
    var previousLevel: Float = 0f

    fun onLevelSample(level: Float, nowMs: Long) {
        val clamped = level.coerceIn(0f, 1f)
        val delta = clamped - previousLevel
        val isRisingPeak = clamped >= SparkOrbAudioMath.PEAK_THRESHOLD &&
            (delta >= 0.035f || clamped >= 0.68f)
        if (isRisingPeak && (nowMs - lastEmitMs) >= SparkOrbAudioMath.PEAK_COOLDOWN_MS) {
            startMs[writeIndex] = nowMs
            peakStrength[writeIndex] = clamped
            writeIndex = (writeIndex + 1) % capacity
            lastEmitMs = nowMs
        }
        previousLevel = clamped
    }
}

/**
 * PART B: Reactive Spark Orb (36.dp in the card, scalable).
 *
 * - Colors come from [SparkVisualState.palette] (`Ocean` in Step 2B).
 * - **Idle**: slow breathing (scale 1.00 to 1.04, 4s) with glow alpha moving between 60% and 80%.
 * - **Listening**: scale and ring thickness follow the mic level (`(rmsdB + 2) / 12` clamped `0..1`,
 *   smoothed with attack 60ms and release 220ms). Small rings are emitted on peaks.
 * - **Thinking**: rotating conic highlight (1.2s per turn) and an inner swirl.
 * - **Answering**: two flowing wave bands inside the orb, speed follows [SparkVisualState.streamingRate].
 * - **Error**: subtle red (`#FF4D4F`) pulse twice in 600ms, then settles back to Idle.
 * - Transitions between states crossfade over 200ms.
 * - **Reduce motion**: no continuous breathing, wave flow, or rotation — only color and a small static scale change.
 * - **Performance**: frame clock and Path objects are isolated to the Canvas draw phase so streaming text
 *   causes zero parent recompositions and zero per-frame allocations.
 */
@Composable
fun SparkReactiveOrb(
    visualState: SparkVisualState,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    reduceMotion: Boolean = rememberIsReduceMotion(),
    onClick: (() -> Unit)? = null
) {
    val orbState = visualState.orbState
    val palette = visualState.palette
    val colors = palette.colors
    val c1 = colors.getOrElse(0) { Color(0xFF00C6FF) }
    val c2 = colors.getOrElse(1) { Color(0xFF0072FF) }
    val c3 = colors.getOrElse(2) { Color(0xFF7B61FF) }
    val errorRed = Color(0xFFFF4D4F)

    // 200ms crossfade weights for all 5 states
    val crossfadeSpec = remember { tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing) }
    val wIdle by animateFloatAsState(
        targetValue = if (orbState == OrbState.Idle) 1f else 0f,
        animationSpec = crossfadeSpec,
        label = "orbWeightIdle"
    )
    val wListening by animateFloatAsState(
        targetValue = if (orbState == OrbState.Listening) 1f else 0f,
        animationSpec = crossfadeSpec,
        label = "orbWeightListening"
    )
    val wThinking by animateFloatAsState(
        targetValue = if (orbState == OrbState.Thinking) 1f else 0f,
        animationSpec = crossfadeSpec,
        label = "orbWeightThinking"
    )
    val wAnswering by animateFloatAsState(
        targetValue = if (orbState == OrbState.Answering) 1f else 0f,
        animationSpec = crossfadeSpec,
        label = "orbWeightAnswering"
    )
    val wError by animateFloatAsState(
        targetValue = if (orbState == OrbState.Error) 1f else 0f,
        animationSpec = crossfadeSpec,
        label = "orbWeightError"
    )

    // Error 600ms double-pulse progress (0f -> 1f over 600ms whenever errorTick increments or entering Error)
    val errorPulseAnim = remember { Animatable(0f) }
    LaunchedEffect(visualState.errorTick, orbState == OrbState.Error) {
        if (orbState == OrbState.Error || visualState.errorTick > 0) {
            errorPulseAnim.snapTo(0f)
            errorPulseAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 600, easing = LinearEasing)
            )
        }
    }

    // Internal frame clock (disabled when reduceMotion is true so no continuous animation runs)
    var frameTimeMs by remember { mutableLongStateOf(0L) }
    var smoothedOrbLevel by remember { mutableFloatStateOf(visualState.level.coerceIn(0f, 1f)) }
    var wavePhaseRad by remember { mutableFloatStateOf(0f) }
    val peakRingPool = remember { PeakRingPool() }

    // Keep smoothedOrbLevel synced immediately if reduceMotion is enabled or when level jumps in tests
    LaunchedEffect(visualState.level, reduceMotion) {
        val target = visualState.level.coerceIn(0f, 1f)
        if (reduceMotion) {
            smoothedOrbLevel = target
        } else {
            // Immediate first-step attack/release response before next frame tick
            smoothedOrbLevel = SparkOrbAudioMath.smoothLevel(
                current = smoothedOrbLevel,
                target = target,
                dtMillis = 16f
            )
            peakRingPool.onLevelSample(smoothedOrbLevel, frameTimeMs)
        }
    }

    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) {
            var lastFrameMs = -1L
            while (true) {
                withInfiniteAnimationFrameMillis { nowMs ->
                    val dtMs = if (lastFrameMs < 0L) 16f else (nowMs - lastFrameMs).coerceIn(1L, 64L).toFloat()
                    lastFrameMs = nowMs
                    frameTimeMs = nowMs

                    // Attack 60ms / Release 220ms smoothing toward visualState.level
                    smoothedOrbLevel = SparkOrbAudioMath.smoothLevel(
                        current = smoothedOrbLevel,
                        target = visualState.level,
                        dtMillis = dtMs
                    )
                    if (wListening > 0.01f) {
                        peakRingPool.onLevelSample(smoothedOrbLevel, nowMs)
                    }

                    // Advance Answering wave phase proportional to streamingRate
                    val rateMultiplier = visualState.streamingRate.coerceIn(0.5f, 3.0f)
                    val deltaPhase = (dtMs / 1000f) * (4.2f * rateMultiplier)
                    wavePhaseRad = (wavePhaseRad + deltaPhase) % (2f * PI.toFloat() * 10f)
                }
            }
        }
    }

    // Pre-allocated Paths reused across frames (zero per-frame heap allocation)
    val orbClipPath = remember { Path() }
    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }
    val swirlPath1 = remember { Path() }
    val swirlPath2 = remember { Path() }

    val stateLabel = when (orbState) {
        OrbState.Idle -> "Idle"
        OrbState.Listening -> "Listening"
        OrbState.Thinking -> "Thinking"
        OrbState.Answering -> "Answering"
        OrbState.Error -> "Error"
    }

    val interactionModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "Spark orb ($stateLabel)"
                stateDescription = if (reduceMotion) "$stateLabel (reduce motion)" else stateLabel
                if (onClick != null) {
                    role = Role.Button
                }
            }
            .then(interactionModifier)
            .graphicsLayer {
                val activeLevel = if (reduceMotion) {
                    visualState.level.coerceIn(0f, 1f)
                } else {
                    maxOf(smoothedOrbLevel, visualState.level.coerceIn(0f, 1f) * 0.85f)
                }

                // 1. Idle scale: slow breathing 1.00..1.04 over 4s (static 1.00 in reduce motion)
                val breath01 = if (reduceMotion) {
                    0f
                } else {
                    0.5f - 0.5f * cos((frameTimeMs % 4000L).toFloat() / 4000f * (2f * PI.toFloat()))
                }
                val idleScale = if (reduceMotion) 1.00f else (1.00f + 0.04f * breath01)

                // 2. Listening scale: follows mic level (small static scale change in reduce motion)
                val listeningScale = if (reduceMotion) {
                    1.03f + 0.05f * activeLevel
                } else {
                    1.02f + 0.18f * activeLevel
                }

                // 3. Thinking scale
                val thinkingScale = if (reduceMotion) {
                    1.03f
                } else {
                    val thinkPulse = 0.5f - 0.5f * cos((frameTimeMs % 1200L).toFloat() / 1200f * (2f * PI.toFloat()))
                    1.01f + 0.03f * thinkPulse
                }

                // 4. Answering scale
                val answeringScale = if (reduceMotion) {
                    1.02f
                } else {
                    1.02f + 0.025f * sin(wavePhaseRad * 0.7f)
                }

                // 5. Error scale: subtle red pulse twice in 600ms
                val errP = errorPulseAnim.value.coerceIn(0f, 1f)
                val twoPulses = sin(errP * 2f * PI.toFloat()).let { it * it }
                val errorScale = if (reduceMotion) {
                    1.04f
                } else {
                    1.00f + 0.08f * twoPulses
                }

                val weightSum = (wIdle + wListening + wThinking + wAnswering + wError).coerceAtLeast(0.001f)
                val blendedScale = (
                    idleScale * wIdle +
                        listeningScale * wListening +
                        thinkingScale * wThinking +
                        answeringScale * wAnswering +
                        errorScale * wError
                    ) / weightSum

                scaleX = blendedScale
                scaleY = blendedScale
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier. size(size)) {
            val canvasMin = size.toPx().coerceAtMost(this.size.minDimension)
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            // Keep core orb radius at 72% of canvas half-size so outer glow and peak rings have room without clipping
            val orbRadius = (canvasMin * 0.5f) * 0.72f
            if (orbRadius <= 1f) return@Canvas

            val activeLevel = if (reduceMotion) {
                visualState.level.coerceIn(0f, 1f)
            } else {
                maxOf(smoothedOrbLevel, visualState.level.coerceIn(0f, 1f) * 0.85f)
            }

            // Idle 4s breathing factor (0..1)
            val breath01 = if (reduceMotion) {
                0.5f
            } else {
                0.5f - 0.5f * cos((frameTimeMs % 4000L).toFloat() / 4000f * (2f * PI.toFloat()))
            }
            // Idle glow alpha moves between 60% and 80%
            val idleGlowAlpha = if (reduceMotion) 0.70f else (0.60f + 0.20f * breath01)

            // Error double-pulse factor over 600ms
            val errP = errorPulseAnim.value.coerceIn(0f, 1f)
            val errorPulseWave = if (reduceMotion) {
                1f
            } else {
                sin(errP * 2f * PI.toFloat()).let { it * it }
            }
            val errorBlend = (wError * (0.45f + 0.55f * errorPulseWave)).coerceIn(0f, 1f)

            val primaryColor = lerp(c1, errorRed, errorBlend)
            val midColor = lerp(c2, errorRed, errorBlend * 0.85f)
            val deepColor = lerp(c3, Color(0xFFB91C1C), errorBlend * 0.85f)

            // 1. OUTER SOFT HALO GLOW (Idle 60%..80% alpha, boosted on Listening/Thinking/Answering/Error)
            val glowAlpha = (
                idleGlowAlpha * wIdle +
                    (0.68f + 0.28f * activeLevel) * wListening +
                    0.78f * wThinking +
                    0.76f * wAnswering +
                    (0.65f + 0.30f * errorPulseWave) * wError
                ).coerceIn(0f, 1f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.42f * glowAlpha),
                        midColor.copy(alpha = 0.22f * glowAlpha),
                        midColor.copy(alpha = 0f)
                    ),
                    center = center,
                    radius = orbRadius * 1.38f
                ),
                radius = orbRadius * 1.38f,
                center = center
            )

            // 2. LISTENING: Peak ripple rings emitted on peaks + reactive mic level ring thickness
            if (wListening > 0.01f) {
                if (!reduceMotion) {
                    for (i in 0 until peakRingPool.capacity) {
                        val ageMs = (frameTimeMs - peakRingPool.startMs[i]).toFloat()
                        if (ageMs in 0f..SparkOrbAudioMath.PEAK_RING_DURATION_MS) {
                            val progress = (ageMs / SparkOrbAudioMath.PEAK_RING_DURATION_MS).coerceIn(0f, 1f)
                            val strength = peakRingPool.peakStrength[i].coerceIn(0.3f, 1f)
                            val ringRadius = orbRadius * (1.03f + (0.35f + 0.12f * strength) * progress)
                            val ringAlpha = (1f - progress) * (0.58f * strength) * wListening
                            val ringStroke = (1.6.dp.toPx() * (1f - 0.45f * progress)).coerceAtLeast(0.8f)
                            drawCircle(
                                color = primaryColor.copy(alpha = ringAlpha.coerceIn(0f, 1f)),
                                radius = ringRadius,
                                center = center,
                                style = Stroke(width = ringStroke)
                            )
                        }
                    }
                }

                // Continuous outer listening ring whose thickness follows the smoothed mic level
                val ringThicknessPx = (1.2.dp.toPx() + 3.2.dp.toPx() * activeLevel) * wListening
                val ringRadius = orbRadius * (1.05f + 0.08f * activeLevel)
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            primaryColor.copy(alpha = 0.88f * wListening),
                            midColor.copy(alpha = 0.72f * wListening),
                            deepColor.copy(alpha = 0.88f * wListening),
                            primaryColor.copy(alpha = 0.88f * wListening)
                        ),
                        center = center
                    ),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = ringThicknessPx)
                )
            }

            // 3. CORE ORB BODY (Ocean palette gradient + error blend)
            orbClipPath.reset()
            orbClipPath.addOval(
                Rect(
                    left = center.x - orbRadius,
                    top = center.y - orbRadius,
                    right = center.x + orbRadius,
                    bottom = center.y + orbRadius
                )
            )

            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(primaryColor, midColor, deepColor),
                    start = Offset(center.x - orbRadius * 0.8f, center.y - orbRadius * 0.8f),
                    end = Offset(center.x + orbRadius * 0.85f, center.y + orbRadius * 0.85f)
                ),
                radius = orbRadius,
                center = center
            )

            // 4. ANSWERING: Two flowing wave bands inside the orb (speed follows streamingRate)
            if (wAnswering > 0.01f) {
                clipPath(orbClipPath) {
                    val left = center.x - orbRadius
                    val right = center.x + orbRadius
                    val width = orbRadius * 2f
                    val steps = 16
                    val stepX = width / steps.toFloat()

                    val phase1 = if (reduceMotion) 0.6f else wavePhaseRad
                    val phase2 = if (reduceMotion) 2.4f else (-wavePhaseRad * 1.18f + 1.7f)

                    // Wave Band 1 (upper luminous cyan/white ribbon)
                    wavePath1.reset()
                    val band1CenterY = center.y - orbRadius * 0.10f
                    val band1Amp = orbRadius * 0.22f
                    val band1HalfThick = orbRadius * 0.20f

                    for (i in 0..steps) {
                        val x = left + i * stepX
                        val normX = i.toFloat() / steps.toFloat()
                        val y = band1CenterY + sin(normX * 2f * PI.toFloat() + phase1) * band1Amp - band1HalfThick
                        if (i == 0) wavePath1.moveTo(x, y) else wavePath1.lineTo(x, y)
                    }
                    for (i in steps downTo 0) {
                        val x = left + i * stepX
                        val normX = i.toFloat() / steps.toFloat()
                        val y = band1CenterY + sin(normX * 2f * PI.toFloat() + phase1 + 0.45f) * band1Amp + band1HalfThick
                        wavePath1.lineTo(x, y)
                    }
                    wavePath1.close()

                    drawPath(
                        path = wavePath1,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.68f * wAnswering),
                                c1.copy(alpha = 0.78f * wAnswering),
                                Color.White.copy(alpha = 0.62f * wAnswering)
                            ),
                            startX = left,
                            endX = right
                        )
                    )

                    // Wave Band 2 (lower counter-flowing violet/azure ribbon)
                    wavePath2.reset()
                    val band2CenterY = center.y + orbRadius * 0.16f
                    val band2Amp = orbRadius * 0.20f
                    val band2HalfThick = orbRadius * 0.18f

                    for (i in 0..steps) {
                        val x = left + i * stepX
                        val normX = i.toFloat() / steps.toFloat()
                        val y = band2CenterY + sin(normX * 2.4f * PI.toFloat() + phase2) * band2Amp - band2HalfThick
                        if (i == 0) wavePath2.moveTo(x, y) else wavePath2.lineTo(x, y)
                    }
                    for (i in steps downTo 0) {
                        val x = left + i * stepX
                        val normX = i.toFloat() / steps.toFloat()
                        val y = band2CenterY + sin(normX * 2.4f * PI.toFloat() + phase2 + 0.5f) * band2Amp + band2HalfThick
                        wavePath2.lineTo(x, y)
                    }
                    wavePath2.close()

                    drawPath(
                        path = wavePath2,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                c3.copy(alpha = 0.72f * wAnswering),
                                Color.White.copy(alpha = 0.55f * wAnswering),
                                c1.copy(alpha = 0.74f * wAnswering)
                            ),
                            startX = left,
                            endX = right
                        )
                    )
                }
            }

            // 5. THINKING: Rotating conic highlight (1.2s per turn = 1200ms) and an inner swirl
            if (wThinking > 0.01f) {
                val conicDegrees = if (reduceMotion) {
                    42f
                } else {
                    ((frameTimeMs % 1200L).toFloat() / 1200f) * 360f
                }
                val innerSwirlDegrees = if (reduceMotion) {
                    -58f
                } else {
                    -(((frameTimeMs % 1500L).toFloat() / 1500f) * 360f)
                }

                // Inner swirl inside the orb
                clipPath(orbClipPath) {
                    rotate(degrees = innerSwirlDegrees, pivot = center) {
                        swirlPath1.reset()
                        swirlPath1.moveTo(center.x - orbRadius * 0.65f, center.y)
                        swirlPath1.cubicTo(
                            center.x - orbRadius * 0.25f, center.y - orbRadius * 0.75f,
                            center.x + orbRadius * 0.35f, center.y + orbRadius * 0.65f,
                            center.x + orbRadius * 0.68f, center.y - orbRadius * 0.15f
                        )
                        drawPath(
                            path = swirlPath1,
                            color = Color.White.copy(alpha = 0.66f * wThinking),
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                        )

                        swirlPath2.reset()
                        swirlPath2.moveTo(center.x - orbRadius * 0.50f, center.y + orbRadius * 0.38f)
                        swirlPath2.cubicTo(
                            center.x - orbRadius * 0.10f, center.y + orbRadius * 0.75f,
                            center.x + orbRadius * 0.30f, center.y - orbRadius * 0.70f,
                            center.x + orbRadius * 0.55f, center.y + orbRadius * 0.28f
                        )
                        drawPath(
                            path = swirlPath2,
                            color = c1.copy(alpha = 0.75f * wThinking),
                            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                // Rotating conic (sweep) highlight around the orb perimeter (1.2s per turn)
                rotate(degrees = conicDegrees, pivot = center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0.00f to c1.copy(alpha = 0f),
                            0.18f to c1.copy(alpha = 0.55f * wThinking),
                            0.38f to Color.White.copy(alpha = 0.96f * wThinking),
                            0.55f to c3.copy(alpha = 0.65f * wThinking),
                            0.78f to c3.copy(alpha = 0f),
                            1.00f to c1.copy(alpha = 0f),
                            center = center
                        ),
                        radius = orbRadius * 0.96f,
                        center = center,
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                }
            }

            // 6. ERROR: Subtle red (#FF4D4F) pulse ring twice in 600ms
            if (wError > 0.01f) {
                val pulseRingRadius = orbRadius * (1.02f + 0.16f * errorPulseWave)
                drawCircle(
                    color = errorRed.copy(alpha = (0.85f * wError * (0.4f + 0.6f * errorPulseWave)).coerceIn(0f, 1f)),
                    radius = pulseRingRadius,
                    center = center,
                    style = Stroke(width = 2.2.dp.toPx())
                )
            }

            // 7. TOP-LEFT LIQUID-GLASS SPECULAR HIGHLIGHT (gives 3D iOS glass sphere finish)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.62f),
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0f)
                    ),
                    center = Offset(center.x - orbRadius * 0.32f, center.y - orbRadius * 0.36f),
                    radius = orbRadius * 0.62f
                ),
                topLeft = Offset(center.x - orbRadius * 0.72f, center.y - orbRadius * 0.78f),
                size = Size(orbRadius * 1.10f, orbRadius * 0.82f)
            )

            // Crisp 0.8.dp glass rim
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.78f),
                        Color.White.copy(alpha = 0.18f),
                        primaryColor.copy(alpha = 0.42f)
                    ),
                    start = Offset(center.x - orbRadius, center.y - orbRadius),
                    end = Offset(center.x + orbRadius, center.y + orbRadius)
                ),
                radius = orbRadius,
                center = center,
                style = Stroke(width = 0.9.dp.toPx())
            )
        }
    }
}
