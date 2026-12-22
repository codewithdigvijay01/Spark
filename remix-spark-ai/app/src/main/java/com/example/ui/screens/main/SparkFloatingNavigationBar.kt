package com.example.ui.screens.main

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.GlassLevel
import com.example.ui.components.HazeState
import com.example.ui.components.hazeEffect
import com.example.ui.theme.InterFont
import com.example.ui.theme.sparkLayeredShadow
import com.example.util.LiquidGlassSettings
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Real AI generation lifecycle states driving the lower-edge ambient wave inside the
 * floating bottom navigation capsule.
 */
enum class NavAmbientState {
    IDLE,
    THINKING,
    TOOL_EXECUTION,
    COMPLETED,
    ERROR
}

/**
 * Reasoning effort levels shaping the lower-edge wave animation intensity inside the
 * floating navigation capsule (LOW = minimal slow wave, MEDIUM = balanced flow, HIGH = richer flow).
 */
enum class NavReasoningIntensity {
    LOW,
    MEDIUM,
    HIGH
}

data class NavWaveSpec(
    val layerCount: Int,
    val amplitudeFraction: Float,
    val cycleDurationMs: Int,
    val maxAlpha: Float
)

/**
 * Deterministically maps real AI ambient state + reasoning effort to lower-edge wave dynamics.
 */
fun resolveNavWaveSpec(
    ambientState: NavAmbientState,
    reasoningIntensity: NavReasoningIntensity
): NavWaveSpec {
    return when (ambientState) {
        NavAmbientState.IDLE -> NavWaveSpec(
            layerCount = 0,
            amplitudeFraction = 0f,
            cycleDurationMs = 3600,
            maxAlpha = 0f
        )
        NavAmbientState.COMPLETED -> NavWaveSpec(
            layerCount = 2,
            amplitudeFraction = 0.08f,
            cycleDurationMs = 2800,
            maxAlpha = 0.22f
        )
        NavAmbientState.ERROR -> NavWaveSpec(
            layerCount = 2,
            amplitudeFraction = 0.10f,
            cycleDurationMs = 2600,
            maxAlpha = 0.36f
        )
        NavAmbientState.TOOL_EXECUTION -> NavWaveSpec(
            layerCount = 4,
            amplitudeFraction = 0.20f,
            cycleDurationMs = 2200,
            maxAlpha = 0.44f
        )
        NavAmbientState.THINKING -> when (reasoningIntensity) {
            NavReasoningIntensity.LOW -> NavWaveSpec(
                layerCount = 2,
                amplitudeFraction = 0.11f,
                cycleDurationMs = 3800,
                maxAlpha = 0.28f
            )
            NavReasoningIntensity.MEDIUM -> NavWaveSpec(
                layerCount = 3,
                amplitudeFraction = 0.15f,
                cycleDurationMs = 3000,
                maxAlpha = 0.36f
            )
            NavReasoningIntensity.HIGH -> NavWaveSpec(
                layerCount = 4,
                amplitudeFraction = 0.20f,
                cycleDurationMs = 2300,
                maxAlpha = 0.44f
            )
        }
    }
}

/**
 * Single source of truth for floating navigation scroll visibility.
 *
 * Eliminates the 1-second flicker bug by:
 * - Removing all competing auto-restore timers.
 * - Tracking cumulative scroll delta + direction + hysteresis thresholds (hide = 56px, show = 40px)
 *   so minor scroll jitter never toggles visibility.
 * - Staying cleanly hidden while the user continues scrolling down or pauses to read.
 * - Restoring immediately on intentional upward scroll, reaching top, tab switch, or AI thinking.
 */
@Stable
class SparkNavScrollController(
    val hideThresholdPx: Float = 56f,
    val showThresholdPx: Float = 40f
) {
    var isHiddenByScroll by mutableStateOf(false)
        private set

    var lastScrollInteractionMs by mutableLongStateOf(0L)
        private set

    private var cumulativeDeltaPx by mutableFloatStateOf(0f)

    /**
     * Feeds continuous vertical scroll deltas (positive = scrolling down through content,
     * negative = scrolling back up toward top). Applies direction reset + hysteresis.
     */
    fun onScrollDelta(deltaY: Float, isAiThinking: Boolean, isAtTop: Boolean = false) {
        if (isAiThinking || isAtTop) {
            cumulativeDeltaPx = 0f
            if (isHiddenByScroll) {
                isHiddenByScroll = false
                lastScrollInteractionMs = System.currentTimeMillis()
            }
            return
        }
        // Ignore sub-threshold micro jitter
        if (abs(deltaY) < 2.5f) return

        // Reset accumulator cleanly whenever scroll direction reverses
        if ((deltaY > 0f && cumulativeDeltaPx < 0f) || (deltaY < 0f && cumulativeDeltaPx > 0f)) {
            cumulativeDeltaPx = 0f
        }
        cumulativeDeltaPx += deltaY

        if (cumulativeDeltaPx >= hideThresholdPx) {
            if (!isHiddenByScroll) {
                isHiddenByScroll = true
                lastScrollInteractionMs = System.currentTimeMillis()
            }
            cumulativeDeltaPx = 0f
        } else if (cumulativeDeltaPx <= -showThresholdPx) {
            if (isHiddenByScroll) {
                isHiddenByScroll = false
                lastScrollInteractionMs = System.currentTimeMillis()
            }
            cumulativeDeltaPx = 0f
        }
    }

    /**
     * Direction-based hook for screens that already compute hysteresis from LazyListState.
     * Never schedules any auto-restore timer.
     */
    fun onScrollDirection(isScrollingDown: Boolean, isAiThinking: Boolean) {
        cumulativeDeltaPx = 0f
        val nextHidden = if (isAiThinking) false else isScrollingDown
        lastScrollInteractionMs = System.currentTimeMillis()
        if (isHiddenByScroll != nextHidden) {
            isHiddenByScroll = nextHidden
        }
    }

    fun restore() {
        cumulativeDeltaPx = 0f
        isHiddenByScroll = false
    }
}

@Composable
fun rememberSparkNavScrollController(): SparkNavScrollController {
    return remember { SparkNavScrollController() }
}

// Refined lower-edge wave ambient palette: soft lavender, warm peach, subtle pink, gentle cyan, warm white
private val AmbientLavender = Color(0xFFA78BFA)
private val AmbientPeach = Color(0xFFFDBA8C)
private val AmbientPink = Color(0xFFF4A5C8)
private val AmbientCyan = Color(0xFF7DD3E8)
private val AmbientWarmWhite = Color(0xFFFFF7ED)
private val AmbientErrorCoral = Color(0xFFEF7A6D)
private val AmbientErrorAmber = Color(0xFFF5B971)

/**
 * Refined Spark AI Floating Four-Tab Navigation Capsule:
 * 1. Chat  2. Projects  3. Research  4. Settings
 *
 * Key visual upgrades:
 * - Compact height (54dp) positioned comfortably lower above the Android system gesture area.
 * - Inactive tabs render ONLY a crisp, slightly bold icon (no label clutter).
 * - Active tab smoothly expands horizontally to reveal [ Icon + Label ] inside a traveling pill
 *   that tracks the active slot's exact width & position without jumping or clipping.
 * - Multi-layer lower-edge wave-inspired ambient animation driven by real AI thinking state &
 *   reasoning intensity (LOW / MEDIUM / HIGH), never washing over or obscuring icons/labels.
 */
@Composable
fun SparkFloatingFourTabNavBar(
    selectedTab: MainTab,
    pagerState: PagerState,
    hazeState: HazeState,
    isDark: Boolean,
    ambientState: NavAmbientState,
    isVisible: Boolean,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    reasoningIntensity: NavReasoningIntensity = NavReasoningIntensity.MEDIUM
) {
    val tabs = remember { MainTab.entries }
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val isLiteGlass = prefs.liteGlass ||
        LiquidGlassSettings.isSystemBatterySaver(context) ||
        LiquidGlassSettings.isLowRamDevice(context) ||
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    // Pause continuous ambient waves when backgrounded
    var isAppForeground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isAppForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isAppForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Smooth single-source visibility transition (translateY + opacity + subtle scale)
    val visibilityProgress by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = if (reduceMotion) {
            tween(120)
        } else {
            spring(
                dampingRatio = 0.86f,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "floating_nav_visibility"
    )

    // Brief completion wave settle before fading to clean idle
    var showCompletionFade by remember { mutableStateOf(false) }
    LaunchedEffect(ambientState) {
        if (ambientState == NavAmbientState.COMPLETED) {
            showCompletionFade = true
            delay(550L)
            showCompletionFade = false
        } else {
            showCompletionFade = false
        }
    }

    val effectiveAmbientState = when {
        ambientState == NavAmbientState.COMPLETED && !showCompletionFade -> NavAmbientState.IDLE
        else -> ambientState
    }
    val waveSpec = remember(effectiveAmbientState, reasoningIntensity) {
        resolveNavWaveSpec(effectiveAmbientState, reasoningIntensity)
    }

    val ambientStrength by animateFloatAsState(
        targetValue = if (!isAppForeground || waveSpec.layerCount == 0) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (waveSpec.layerCount == 0) 420 else 280,
            easing = FastOutSlowInEasing
        ),
        label = "nav_ambient_wave_strength"
    )

    // Run continuous wave phase ONLY while ambient wave is visibly active and app is foregrounded
    val wavePhase = if (ambientStrength > 0.01f && !reduceMotion && isAppForeground) {
        val infinite = rememberInfiniteTransition(label = "nav_lower_wave")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = waveSpec.cycleDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "nav_lower_wave_phase"
        )
        p
    } else {
        0.2f
    }

    // Long-press tooltip state
    var tooltipTab by remember { mutableStateOf<MainTab?>(null) }
    LaunchedEffect(tooltipTab) {
        if (tooltipTab != null) {
            delay(1300L)
            tooltipTab = null
        }
    }

    // Independent Dark & Light Theme Palettes
    val useTranslucent = prefs.translucentBackground && !isLiteGlass
    val capsuleBgColor by animateColorAsState(
        targetValue = if (isDark) {
            if (useTranslucent) Color(0xFF14151B).copy(alpha = 0.88f) else Color(0xFF131419)
        } else {
            if (useTranslucent) Color(0xFFFFFFFF).copy(alpha = 0.92f) else Color(0xFFFFFFFF)
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nav_capsule_bg"
    )
    val capsuleBorderColor by animateColorAsState(
        targetValue = if (isDark) {
            Color.White.copy(alpha = 0.11f)
        } else {
            Color(0xFFE2E4EC)
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nav_capsule_border"
    )

    val activePillTop by animateColorAsState(
        targetValue = if (isDark) Color(0xFF282A33) else Color(0xFFF1F2F7),
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "nav_active_pill_top"
    )
    val activePillBottom by animateColorAsState(
        targetValue = if (isDark) Color(0xFF1F2129) else Color(0xFFE7EAF2),
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "nav_active_pill_bottom"
    )
    val activePillBorder by animateColorAsState(
        targetValue = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFDADEE8),
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "nav_active_pill_border"
    )

    val activeTint by animateColorAsState(
        targetValue = if (isDark) Color(0xFFFFFFFF) else Color(0xFF16171C),
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "nav_active_tint"
    )
    val inactiveTint by animateColorAsState(
        targetValue = if (isDark) Color(0xFF9195A1) else Color(0xFF6B6F7C),
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "nav_inactive_tint"
    )

    val capsuleShape = RoundedCornerShape(28.dp)
    val indicatorShape = RoundedCornerShape(22.dp)
    val navHeight = 54.dp
    val hideTranslateYPx = with(density) { 74.dp.toPx() }

    if (visibilityProgress <= 0.01f && !isVisible) {
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .graphicsLayer {
                translationY = (1f - visibilityProgress) * hideTranslateYPx
                alpha = visibilityProgress.coerceIn(0f, 1f)
                val s = 0.95f + (0.05f * visibilityProgress.coerceIn(0f, 1f))
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        // Optional long-press tooltip above the capsule
        val currentTooltip = tooltipTab
        AnimatedVisibility(
            visible = currentTooltip != null && isVisible,
            enter = fadeIn(tween(130)) + scaleIn(initialScale = 0.92f, animationSpec = tween(130)),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.92f, animationSpec = tween(110)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-36).dp)
        ) {
            if (currentTooltip != null) {
                Box(
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isDark) Color(0xFF1F2128) else Color(0xFF16181E))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("bottom_bar_tooltip")
                ) {
                    Text(
                        text = currentTooltip.label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = Color.White
                    )
                }
            }
        }

        // Compact Floating Four-Tab Capsule with Lower-Edge Ambient Wave
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 248.dp, max = 384.dp)
                .height(navHeight)
                .sparkLayeredShadow(
                    shape = capsuleShape,
                    isDark = isDark,
                    shadowColor = if (isDark) Color.Black.copy(alpha = 0.44f) else Color(0x140F172A)
                )
                .clip(capsuleShape)
                .then(
                    if (!useTranslucent) {
                        Modifier.background(capsuleBgColor)
                    } else {
                        Modifier.hazeEffect(
                            state = hazeState,
                            tintColor = capsuleBgColor,
                            level = GlassLevel.REGULAR,
                            blurRadius = 22.dp
                        )
                    }
                )
                // Multi-layer lower-edge ambient wave clipped strictly inside the bottom portion of the capsule
                .drawWithContent {
                    val w = size.width
                    val h = size.height
                    val cr = CornerRadius(h / 2f, h / 2f)

                    // Subtle top architectural highlight
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = if (isDark) {
                                listOf(Color.White.copy(alpha = 0.055f), Color.Transparent)
                            } else {
                                listOf(Color.White.copy(alpha = 0.78f), Color(0xFFF6F7FB).copy(alpha = 0.22f))
                            }
                        ),
                        cornerRadius = cr
                    )

                    // Draw active-tab indicator + icons/labels first so text remains razor sharp
                    drawContent()

                    // Lower-edge flowing wave ribbons (strictly confined to lower ~38% of capsule height)
                    if (ambientStrength > 0.01f && waveSpec.layerCount > 0) {
                        val basePhase = wavePhase * 2f * PI.toFloat()
                        val themeScale = if (isDark) 1f else 0.85f
                        val effectiveAlpha = waveSpec.maxAlpha * ambientStrength * themeScale
                        val maxWaveH = h * waveSpec.amplitudeFraction.coerceIn(0.06f, 0.24f)
                        val waveColors = if (effectiveAmbientState == NavAmbientState.ERROR) {
                            listOf(
                                listOf(AmbientErrorCoral, AmbientErrorAmber, AmbientErrorCoral),
                                listOf(AmbientErrorAmber, AmbientWarmWhite, AmbientErrorCoral)
                            )
                        } else {
                            listOf(
                                listOf(AmbientLavender, AmbientPink, AmbientPeach, AmbientCyan),
                                listOf(AmbientPeach, AmbientWarmWhite, AmbientLavender, AmbientPink),
                                listOf(AmbientCyan, AmbientLavender, AmbientPeach, AmbientWarmWhite),
                                listOf(AmbientPink, AmbientWarmWhite, AmbientCyan, AmbientLavender)
                            )
                        }

                        val steps = 32
                        for (layer in 0 until waveSpec.layerCount.coerceAtMost(waveColors.size)) {
                            val layerFrac = (layer + 1).toFloat() / waveSpec.layerCount.toFloat()
                            val freq = 1.6f + layer * 0.55f
                            val phaseShift = basePhase * (1f + layer * 0.28f) + layer * 1.45f
                            val layerAmp = maxWaveH * (0.55f + 0.45f * layerFrac)
                            val baselineY = h - (h * (0.14f + 0.06f * (waveSpec.layerCount - 1 - layer)))

                            val fillPath = Path()
                            val crestPath = Path()
                            for (i in 0..steps) {
                                val t = i.toFloat() / steps.toFloat()
                                val x = t * w
                                // Soft horizontal envelope so waves taper gracefully at rounded capsule ends
                                val edgeTaper = sin(t * PI.toFloat())
                                val waveY = baselineY -
                                    (sin(t * freq * 2f * PI.toFloat() + phaseShift) * layerAmp * edgeTaper) -
                                    (cos(t * (freq * 1.5f) * 2f * PI.toFloat() - phaseShift * 0.7f) * layerAmp * 0.35f * edgeTaper)
                                if (i == 0) {
                                    fillPath.moveTo(0f, h)
                                    fillPath.lineTo(x, waveY)
                                    crestPath.moveTo(x, waveY)
                                } else {
                                    fillPath.lineTo(x, waveY)
                                    crestPath.lineTo(x, waveY)
                                }
                            }
                            fillPath.lineTo(w, h)
                            fillPath.close()

                            val palette = waveColors[layer]
                            val layerAlpha = effectiveAlpha * (0.52f - layer * 0.07f).coerceAtLeast(0.22f)
                            drawPath(
                                path = fillPath,
                                brush = Brush.horizontalGradient(
                                    colors = palette.map { it.copy(alpha = layerAlpha) }
                                )
                            )
                            // Delicate luminous wave crest line
                            drawPath(
                                path = crestPath,
                                brush = Brush.horizontalGradient(
                                    colors = palette.map { it.copy(alpha = (layerAlpha * 1.45f).coerceAtMost(0.75f)) }
                                ),
                                style = Stroke(width = 1.1.dp.toPx())
                            )
                        }

                        // Subtle lower-rim glow anchor
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Transparent,
                                    (if (effectiveAmbientState == NavAmbientState.ERROR) AmbientErrorAmber else AmbientLavender)
                                        .copy(alpha = 0.24f * ambientStrength)
                                )
                            ),
                            topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                            size = Size(w - 1.dp.toPx(), h - 1.dp.toPx()),
                            cornerRadius = cr,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                .border(
                    width = 0.9.dp,
                    color = capsuleBorderColor,
                    shape = capsuleShape
                )
                .padding(horizontal = 5.dp, vertical = 4.5.dp)
                .testTag("floating_bottom_bar")
        ) {
            val innerWidth = maxWidth
            val innerWidthPx = with(density) { innerWidth.toPx() }

            // Active tab smoothly expands to hold [ Icon + Label ]; inactive tabs stay compact icon-only
            val activeSlotWeight = 1.72f
            val inactiveSlotWeight = 1.0f
            val weightAnimSpec = if (reduceMotion) {
                tween<Float>(0)
            } else {
                spring(dampingRatio = 0.80f, stiffness = 360f)
            }
            val animatedWeights = tabs.map { tab ->
                animateFloatAsState(
                    targetValue = if (tab == selectedTab) activeSlotWeight else inactiveSlotWeight,
                    animationSpec = weightAnimSpec,
                    label = "nav_slot_weight_${tab.name}"
                ).value
            }
            val totalWeight = animatedWeights.sum().coerceAtLeast(1f)

            // Exact traveling active pill bounds derived from animated slot weights (never misaligned)
            val activeOrdinal = selectedTab.ordinal
            val targetPillStartPx = run {
                var sumBefore = 0f
                for (i in 0 until activeOrdinal) {
                    sumBefore += animatedWeights[i]
                }
                (sumBefore / totalWeight) * innerWidthPx
            }
            val targetPillWidthPx = (animatedWeights[activeOrdinal] / totalWeight) * innerWidthPx

            val animatedPillStartPx by animateFloatAsState(
                targetValue = targetPillStartPx,
                animationSpec = if (reduceMotion) {
                    tween(0)
                } else {
                    spring(dampingRatio = 0.78f, stiffness = 350f)
                },
                label = "nav_pill_start_px"
            )
            val animatedPillWidthPx by animateFloatAsState(
                targetValue = targetPillWidthPx,
                animationSpec = if (reduceMotion) {
                    tween(0)
                } else {
                    spring(dampingRatio = 0.80f, stiffness = 360f)
                },
                label = "nav_pill_width_px"
            )

            val pillWidthDp = with(density) { animatedPillWidthPx.toDp() }

            // Traveling active pill indicator clipped cleanly inside the capsule
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = animatedPillStartPx.roundToInt(),
                            y = 0
                        )
                    }
                    .width(pillWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val travelRatio = (abs(targetPillStartPx - animatedPillStartPx) / max(innerWidthPx, 1f))
                            .coerceIn(0f, 1f)
                        val arc = sin(travelRatio * PI.toFloat())
                        scaleX = if (reduceMotion) 1f else 1f + (arc * 0.08f)
                        scaleY = if (reduceMotion) 1f else 1f - (arc * 0.04f)
                    }
                    .clip(indicatorShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(activePillTop, activePillBottom)
                        )
                    )
                    .border(
                        width = 0.8.dp,
                        color = activePillBorder,
                        shape = indicatorShape
                    )
                    .testTag("floating_pill_sliding_capsule")
            )

            // Four navigation destinations: inactive = crisp icon only; active = icon + label inline
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("floating_bottom_pill"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = tab == selectedTab
                    val slotWeight = animatedWeights[index]

                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.04f else 0.98f,
                        animationSpec = if (reduceMotion) {
                            tween(0)
                        } else {
                            spring(dampingRatio = 0.70f, stiffness = 420f)
                        },
                        label = "nav_icon_scale_${tab.name}"
                    )

                    val itemTint by animateColorAsState(
                        targetValue = if (isSelected) activeTint else inactiveTint,
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        label = "nav_item_tint_${tab.name}"
                    )

                    SparkFloatingNavSlot(
                        onClick = {
                            SparkHaptics.tick(context)
                            onTabSelected(tab)
                        },
                        onLongPress = {
                            SparkHaptics.tick(context)
                            tooltipTab = tab
                        },
                        talkBackDescription = buildTabTalkBackDescription(tab, isSelected),
                        isSelected = isSelected,
                        reduceMotion = reduceMotion,
                        modifier = Modifier
                            .weight(slotWeight)
                            .fillMaxHeight()
                            .testTag("bottom_tab_${tab.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = if (isSelected) 10.dp else 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null,
                                tint = itemTint,
                                modifier = Modifier
                                    .size(if (isSelected) 20.dp else 21.5.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            AnimatedVisibility(
                                visible = isSelected,
                                enter = fadeIn(tween(150)) + expandHorizontally(
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    expandFrom = Alignment.Start
                                ),
                                exit = fadeOut(tween(100)) + shrinkHorizontally(
                                    animationSpec = tween(150, easing = FastOutSlowInEasing),
                                    shrinkTowards = Alignment.Start
                                )
                            ) {
                                Text(
                                    text = tab.label,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    lineHeight = 14.sp,
                                    letterSpacing = (-0.15).sp,
                                    color = itemTint,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier
                                        .padding(start = 6.dp)
                                        .testTag("bottom_tab_active_label_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SparkFloatingNavSlot(
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    talkBackDescription: String,
    isSelected: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1.0f,
        animationSpec = if (reduceMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 480f)
        },
        label = "floating_nav_slot_press"
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 46.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics(mergeDescendants = true) {
                contentDescription = talkBackDescription
                role = Role.Tab
                selected = isSelected
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}
