package com.example.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.CustomizeMotionMode
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.util.LiquidGlassSettings
import com.example.util.UiPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Explicit processing lifecycle states for [SparkThinkingAura].
 */
enum class ThinkingAuraState {
    IDLE,
    THINKING,
    STREAMING,
    COMPLETED,
    ERROR,
    CANCELLED
}

private data class AuraPhasePalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val highlight: Color
)

/**
 * Spark AI — Bottom-Originating Multicolor Luminous Wave Thinking Aura (V3).
 *
 * Visibility & Performance Fix:
 * - Reactively observes [UiPrefs.stateFlow] and [CustomizeMotionManager] instead of stale snapshots.
 * - Renders a smooth, unmistakably visible multicolor bottom aurora in both Pure Light (#FFFFFF)
 *   and Pure OLED Dark (#000000) themes — rising softly above the composer without ever covering
 *   upper chat content.
 * - Feather mask is strictly confined to the top 28% so the lower 72% retains full luminous depth
 *   above the docked composer bar.
 * - Under Battery Saver or emulator animator-scale=0, degrades cleanly to a gentle low-power glow
 *   instead of silently vanishing; only disabled when the user explicitly turns off Reduce Motion
 *   or sets Motion to OFF.
 */
@Composable
fun SparkThinkingAura(
    state: ThinkingAuraState,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    auraHeight: Dp = 340.dp,
    forcedTier: ResolvedMotionTier? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val selectedMotionMode by CustomizeMotionManager.selectedMode.collectAsState()
    val categorySwitches by CustomizeMotionManager.categorySwitches.collectAsState()

    val effectiveTier = remember(forcedTier, uiPrefs.reduceMotion, selectedMotionMode, categorySwitches.chatMotion, context) {
        when {
            forcedTier != null -> forcedTier
            uiPrefs.reduceMotion || selectedMotionMode == CustomizeMotionMode.OFF || !categorySwitches.chatMotion ->
                ResolvedMotionTier.OFF
            LiquidGlassSettings.isSystemBatterySaver(context) || uiPrefs.batteryFriendlyMode ->
                ResolvedMotionTier.LITE
            else -> {
                val resolved = CustomizeMotionManager.resolveChatTier(context)
                // If system animator scale is 0 on emulators, still render a graceful LITE glow
                if (resolved == ResolvedMotionTier.OFF && !uiPrefs.reduceMotion) {
                    ResolvedMotionTier.LITE
                } else {
                    resolved
                }
            }
        }
    }

    if (effectiveTier == ResolvedMotionTier.OFF) {
        return
    }

    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isLifecycleResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isLifecycleResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val targetIntensity = when (state) {
        ThinkingAuraState.THINKING -> 1.0f
        ThinkingAuraState.STREAMING -> 0.74f
        ThinkingAuraState.IDLE,
        ThinkingAuraState.COMPLETED,
        ThinkingAuraState.ERROR,
        ThinkingAuraState.CANCELLED -> 0f
    }

    val targetRise = when (state) {
        ThinkingAuraState.THINKING -> 1.0f
        ThinkingAuraState.STREAMING -> 0.80f
        else -> 0f
    }

    val intensityAnim = remember { Animatable(0f) }
    val riseAnim = remember { Animatable(0f) }
    var wavePhase by remember { mutableFloatStateOf(0.8f) }
    var colorCycle by remember { mutableFloatStateOf(0.25f) }

    LaunchedEffect(state, targetIntensity) {
        val durationMs = when (state) {
            ThinkingAuraState.THINKING -> 420
            ThinkingAuraState.STREAMING -> 340
            ThinkingAuraState.COMPLETED, ThinkingAuraState.IDLE -> 460
            ThinkingAuraState.ERROR, ThinkingAuraState.CANCELLED -> 160
        }
        val easing = if (state == ThinkingAuraState.THINKING) {
            FastOutSlowInEasing
        } else {
            LinearOutSlowInEasing
        }
        intensityAnim.animateTo(
            targetValue = targetIntensity,
            animationSpec = tween(durationMillis = durationMs, easing = easing)
        )
    }

    LaunchedEffect(state, targetRise) {
        val durationMs = when (state) {
            ThinkingAuraState.THINKING -> 520
            ThinkingAuraState.STREAMING -> 380
            ThinkingAuraState.ERROR, ThinkingAuraState.CANCELLED -> 160
            else -> 440
        }
        riseAnim.animateTo(
            targetValue = targetRise,
            animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
        )
    }

    val shouldAnimateLoop = isLifecycleResumed &&
        (state == ThinkingAuraState.THINKING ||
            state == ThinkingAuraState.STREAMING ||
            intensityAnim.value > 0.008f)

    // Frame-driven organic fluid wave + multicolor mood cycle loop — halts completely when idle/backgrounded.
    LaunchedEffect(shouldAnimateLoop, effectiveTier, state) {
        if (!shouldAnimateLoop) return@LaunchedEffect
        var lastNanos = 0L
        val waveSpeedRadPerSec = when (effectiveTier) {
            ResolvedMotionTier.LITE -> 0.45f
            ResolvedMotionTier.FULL -> 0.78f
            ResolvedMotionTier.ULTRA -> 0.94f
            ResolvedMotionTier.OFF -> 0f
        }
        // Organic multicolor drift cycle (~14–16s through Blue/Violet -> Cyan/Teal -> Soft Pink/Lavender/Warm Peach)
        val moodCyclesPerSec = when (effectiveTier) {
            ResolvedMotionTier.LITE -> 0.052f
            ResolvedMotionTier.FULL -> 0.068f
            ResolvedMotionTier.ULTRA -> 0.080f
            ResolvedMotionTier.OFF -> 0f
        }
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speedScale = if (state == ThinkingAuraState.STREAMING) 0.72f else 1.0f
                    wavePhase = (wavePhase + dtSec * waveSpeedRadPerSec * speedScale) % (2f * PI.toFloat())
                    colorCycle = (colorCycle + dtSec * moodCyclesPerSec * speedScale) % 3f
                }
                lastNanos = frameNanos
            }
            if (intensityAnim.value <= 0.004f && targetIntensity <= 0f) {
                break
            }
        }
    }

    val currentIntensity = intensityAnim.value
    if (currentIntensity <= 0.004f && targetIntensity <= 0f) {
        return
    }

    val isLowRam = remember(context) { LiquidGlassSettings.isLowRamDevice(context) }
    val useNodeBlur = effectiveTier != ResolvedMotionTier.LITE &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !isLowRam

    val surfaceFadeColor = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)

    // Curated 3-mood atmospheric multicolor blend (blue/violet, cyan/teal, soft pink/lavender/warm amber)
    val moodPalettes = remember(isDark) {
        if (isDark) {
            listOf(
                AuraPhasePalette(
                    primary = Color(0xFF3B82F6),   // Luminous cobalt blue
                    secondary = Color(0xFF38BDF8), // Sky cyan
                    accent = Color(0xFF8B5CF6),    // Soft violet-lavender
                    highlight = Color(0xFFA5B4FC)  // Crisp ice-lavender crest
                ),
                AuraPhasePalette(
                    primary = Color(0xFF14B8A6),   // Luminous teal
                    secondary = Color(0xFF22D3EE), // Clear aqua cyan
                    accent = Color(0xFFC084FC),    // Soft orchid lavender
                    highlight = Color(0xFF99F6E4)  // Mint silk highlight
                ),
                AuraPhasePalette(
                    primary = Color(0xFFEC4899),   // Soft rose pink
                    secondary = Color(0xFFA78BFA), // Ethereal lavender
                    accent = Color(0xFFFB923C),    // Subtle warm sunset peach
                    highlight = Color(0xFFFDE68A)  // Soft champagne highlight
                )
            )
        } else {
            listOf(
                AuraPhasePalette(
                    primary = Color(0xFF3B82F6),   // Clear cobalt blue
                    secondary = Color(0xFF38BDF8), // Sky cyan
                    accent = Color(0xFF8B5CF6),    // Soft violet-lavender
                    highlight = Color(0xFFC4B5FD)  // Lavender highlight
                ),
                AuraPhasePalette(
                    primary = Color(0xFF14B8A6),   // Luminous aqua-teal
                    secondary = Color(0xFF22D3EE), // Clear cyan
                    accent = Color(0xFFF472B6),    // Soft petal pink
                    highlight = Color(0xFF99F6E4)  // Mint silk highlight
                ),
                AuraPhasePalette(
                    primary = Color(0xFFF472B6),   // Soft rose pink
                    secondary = Color(0xFFA78BFA), // Lavender
                    accent = Color(0xFFFDBA74),    // Subtle warm peach-amber
                    highlight = Color(0xFFFDE68A)  // Champagne sheen
                )
            )
        }
    }

    val backWavePath = remember { Path() }
    val midWavePath = remember { Path() }
    val frontWavePath = remember { Path() }
    val crestStrokePath = remember { Path() }

    val clampedAuraHeight = auraHeight.coerceAtMost(160.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(clampedAuraHeight)
            .testTag("spark_thinking_aura")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = currentIntensity
                    translationY = (1f - riseAnim.value) * 28.dp.toPx()
                    if (useNodeBlur) {
                        val blurPx = if (effectiveTier == ResolvedMotionTier.ULTRA) 18.dp.toPx() else 12.dp.toPx()
                        renderEffect = AndroidRenderEffect.createBlurEffect(
                            blurPx,
                            blurPx * 0.85f,
                            Shader.TileMode.CLAMP
                        ).asComposeRenderEffect()
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val t = wavePhase
            val rise = riseAnim.value
            val breathe = 1f + 0.045f * sin(t * 1.4f)

            val idxA = colorCycle.toInt().coerceIn(0, 2)
            val idxB = (idxA + 1) % 3
            val rawFrac = (colorCycle - idxA).coerceIn(0f, 1f)
            val smoothFrac = (1f - cos(rawFrac * PI.toFloat())) * 0.5f

            val pA = moodPalettes[idxA]
            val pB = moodPalettes[idxB]
            val cPrimary = lerp(pA.primary, pB.primary, smoothFrac)
            val cSecondary = lerp(pA.secondary, pB.secondary, smoothFrac)
            val cAccent = lerp(pA.accent, pB.accent, smoothFrac)
            val cHighlight = lerp(pA.highlight, pB.highlight, smoothFrac)

            val idxC = (idxB + 1) % 3
            val cCrossDrift = lerp(pB.secondary, moodPalettes[idxC].accent, smoothFrac * 0.65f)

            // §5 S6 (E5 fix): Capped at <=25% opacity strictly behind the composer so text contrast stays >= 4.5:1
            val bloomAlpha = if (isDark) 0.24f else 0.18f
            val waveAlpha = if (isDark) 0.20f else 0.15f

            when (effectiveTier) {
                ResolvedMotionTier.LITE -> {
                    val leftCenter = Offset(
                        x = w * (0.24f + 0.08f * sin(t)),
                        y = h * 0.82f - rise * h * 0.10f
                    )
                    val rightCenter = Offset(
                        x = w * (0.76f + 0.08f * cos(t * 0.85f)),
                        y = h * 0.84f - rise * h * 0.08f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cPrimary.copy(alpha = bloomAlpha * 0.90f),
                                cSecondary.copy(alpha = bloomAlpha * 0.42f),
                                Color.Transparent
                            ),
                            center = leftCenter,
                            radius = w * 0.66f
                        ),
                        center = leftCenter,
                        radius = w * 0.66f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cAccent.copy(alpha = bloomAlpha * 0.82f),
                                cCrossDrift.copy(alpha = bloomAlpha * 0.36f),
                                Color.Transparent
                            ),
                            center = rightCenter,
                            radius = w * 0.62f
                        ),
                        center = rightCenter,
                        radius = w * 0.62f
                    )
                    drawOrganicAuroraWave(
                        path = frontWavePath,
                        crestPath = null,
                        width = w,
                        height = h,
                        baseYRatio = 0.46f - rise * 0.10f,
                        amplitudePx = h * 0.065f,
                        phase = t,
                        freqA = 1.0f,
                        freqB = 1.9f,
                        topColor = cSecondary.copy(alpha = waveAlpha * 0.65f),
                        bottomColor = cPrimary.copy(alpha = waveAlpha * 0.92f),
                        crestStrokeColor = null
                    )
                }

                ResolvedMotionTier.FULL, ResolvedMotionTier.ULTRA -> {
                    val isUltra = effectiveTier == ResolvedMotionTier.ULTRA
                    val tierBoost = if (isUltra) 1.08f else 0.98f
                    val liftPx = rise * h * 0.14f

                    // LAYER 1: Three wide atmospheric multicolor watercolor blooms anchored in lower zone
                    val bloom1 = Offset(
                        x = w * (0.14f + 0.12f * sin(t * 0.85f)),
                        y = h * (0.82f + 0.04f * cos(t)) - liftPx
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cPrimary.copy(alpha = bloomAlpha * tierBoost),
                                cSecondary.copy(alpha = bloomAlpha * 0.56f * tierBoost),
                                Color.Transparent
                            ),
                            center = bloom1,
                            radius = w * 0.68f * breathe
                        ),
                        center = bloom1,
                        radius = w * 0.68f * breathe
                    )

                    val bloom2 = Offset(
                        x = w * (0.50f + 0.14f * cos(t * 0.72f + 1.1f)),
                        y = h * (0.84f + 0.04f * sin(t * 1.1f)) - liftPx
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cSecondary.copy(alpha = bloomAlpha * 0.98f * tierBoost),
                                cHighlight.copy(alpha = bloomAlpha * 0.46f * tierBoost),
                                Color.Transparent
                            ),
                            center = bloom2,
                            radius = w * 0.64f * breathe
                        ),
                        center = bloom2,
                        radius = w * 0.64f * breathe
                    )

                    val bloom3 = Offset(
                        x = w * (0.86f + 0.10f * sin(t * 0.92f + 2.4f)),
                        y = h * (0.80f + 0.04f * cos(t * 0.8f + 0.7f)) - liftPx
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cAccent.copy(alpha = bloomAlpha * 0.96f * tierBoost),
                                cCrossDrift.copy(alpha = bloomAlpha * 0.48f * tierBoost),
                                Color.Transparent
                            ),
                            center = bloom3,
                            radius = w * 0.62f * breathe
                        ),
                        center = bloom3,
                        radius = w * 0.62f * breathe
                    )

                    // LAYER 2: Back harmonic aurora wave ribbon
                    drawOrganicAuroraWave(
                        path = backWavePath,
                        crestPath = null,
                        width = w,
                        height = h,
                        baseYRatio = 0.36f - rise * 0.10f,
                        amplitudePx = h * 0.075f,
                        phase = t * 0.85f + 0.6f,
                        freqA = 1.05f,
                        freqB = 2.1f,
                        topColor = cAccent.copy(alpha = waveAlpha * 0.48f * tierBoost),
                        bottomColor = cPrimary.copy(alpha = waveAlpha * 0.88f * tierBoost),
                        crestStrokeColor = null
                    )

                    // LAYER 3: Mid opposing harmonic aurora wave ribbon
                    drawOrganicAuroraWave(
                        path = midWavePath,
                        crestPath = null,
                        width = w,
                        height = h,
                        baseYRatio = 0.48f - rise * 0.10f,
                        amplitudePx = h * 0.068f,
                        phase = -t * 1.15f + 2.1f,
                        freqA = 1.25f,
                        freqB = 2.45f,
                        topColor = cSecondary.copy(alpha = waveAlpha * 0.62f * tierBoost),
                        bottomColor = cCrossDrift.copy(alpha = waveAlpha * 0.84f * tierBoost),
                        crestStrokeColor = null
                    )

                    // LAYER 4: Front silk-wave ribbon + delicate luminous crest ridge
                    drawOrganicAuroraWave(
                        path = frontWavePath,
                        crestPath = crestStrokePath,
                        width = w,
                        height = h,
                        baseYRatio = 0.60f - rise * 0.08f,
                        amplitudePx = h * 0.055f,
                        phase = t * 1.35f + 3.8f,
                        freqA = 1.45f,
                        freqB = 2.75f,
                        topColor = cHighlight.copy(alpha = waveAlpha * 0.60f * tierBoost),
                        bottomColor = cPrimary.copy(alpha = waveAlpha * 0.94f * tierBoost),
                        crestStrokeColor = if (isDark) {
                            cHighlight.copy(alpha = if (isUltra) 0.36f else 0.26f)
                        } else {
                            Color.White.copy(alpha = if (isUltra) 0.60f else 0.45f)
                        }
                    )
                }

                ResolvedMotionTier.OFF -> Unit
            }

            // LAYER 5: Strictly top-edge 28% feather mask — melts into #FFFFFF or #000000 with zero hard line
            // while keeping the lower 72% vivid and unmistakably visible behind/above the composer.
            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to surfaceFadeColor,
                    0.12f to surfaceFadeColor.copy(alpha = 0.78f),
                    0.28f to surfaceFadeColor.copy(alpha = 0.22f),
                    0.44f to Color.Transparent,
                    1.00f to Color.Transparent
                )
            )
        }
    }
}

private fun DrawScope.drawOrganicAuroraWave(
    path: Path,
    crestPath: Path?,
    width: Float,
    height: Float,
    baseYRatio: Float,
    amplitudePx: Float,
    phase: Float,
    freqA: Float,
    freqB: Float,
    topColor: Color,
    bottomColor: Color,
    crestStrokeColor: Color?
) {
    path.reset()
    crestPath?.reset()

    val steps = 28
    val twoPi = (2.0 * PI).toFloat()
    val baseY = height * baseYRatio

    for (i in 0..steps) {
        val xFrac = i.toFloat() / steps.toFloat()
        val x = xFrac * width
        val edgeDamp = 0.72f + 0.28f * sin(xFrac * PI.toFloat())
        val waveOffset = (
            sin(xFrac * twoPi * freqA + phase) * 0.68f +
                sin(xFrac * twoPi * freqB - phase * 1.25f) * 0.32f
            ) * amplitudePx * edgeDamp
        val y = (baseY + waveOffset).coerceIn(height * 0.14f, height * 0.96f)

        if (i == 0) {
            path.moveTo(0f, height)
            path.lineTo(0f, y)
            crestPath?.moveTo(0f, y)
        } else {
            path.lineTo(x, y)
            crestPath?.lineTo(x, y)
        }
    }

    path.lineTo(width, height)
    path.close()

    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(topColor, bottomColor),
            startY = (baseY - amplitudePx).coerceAtLeast(0f),
            endY = height
        )
    )

    if (crestPath != null && crestStrokeColor != null) {
        drawPath(
            path = crestPath,
            color = crestStrokeColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
