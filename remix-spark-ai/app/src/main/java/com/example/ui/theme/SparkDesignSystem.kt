package com.example.ui.theme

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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// 1. CENTRALIZED DESIGN TOKENS (FROZEN v2.0 FOUNDATION)
// ============================================================================

@Immutable
object SparkSpacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 48.dp
    val minTouchTarget: Dp = 48.dp
}

@Immutable
object SparkRadius {
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val chip: Dp = 14.dp
    val card: Dp = 18.dp
    val sheet: Dp = 26.dp
    val composer: Dp = 28.dp
    val capsule: Dp = 32.dp
    val pill: Dp = 999.dp
}

@Immutable
object SparkElevation {
    val none: Dp = 0.dp
    val subtle: Dp = 2.dp
    val card: Dp = 4.dp
    val floating: Dp = 10.dp
    val sheet: Dp = 16.dp
}

// ============================================================================
// 1B. CENTRALIZED MOTION, PHYSICS, BLUR & 70% DISMISSAL POLICY TOKENS
// ============================================================================

@Immutable
object SparkMotionTokens {
    // Durations (ms)
    const val DURATION_MICRO_MS: Int = 110
    const val DURATION_QUICK_MS: Int = 180
    const val DURATION_STANDARD_MS: Int = 260
    const val DURATION_EMPHASIZED_MS: Int = 340
    const val DURATION_REDUCED_MS: Int = 90

    // Controlled springs (no artificial rubber-band over-bounce)
    const val SPRING_DAMPING_SNAPPY: Float = 0.84f
    const val SPRING_STIFFNESS_SNAPPY: Float = 380f
    const val SPRING_DAMPING_SMOOTH: Float = 0.88f
    const val SPRING_STIFFNESS_SMOOTH: Float = 320f
    const val SPRING_DAMPING_PRESS: Float = 0.78f
    const val SPRING_STIFFNESS_PRESS: Float = 420f

    // Scale, translation, opacity, and transient blur bounds
    const val PRESS_SCALE_CARD: Float = 0.975f
    const val PRESS_SCALE_BUTTON: Float = 0.955f
    const val PRESS_SCALE_CHIP: Float = 0.965f
    const val PARALLAX_MAX_OFFSET_DP: Float = 10f
    const val MAX_TRANSIENT_BLUR_DP: Float = 4f
    const val SCRIM_ALPHA_DARK: Float = 0.58f
    const val SCRIM_ALPHA_LIGHT: Float = 0.34f

    fun <T> snappySpring() = spring<T>(
        dampingRatio = SPRING_DAMPING_SNAPPY,
        stiffness = SPRING_STIFFNESS_SNAPPY
    )

    fun <T> smoothSpring() = spring<T>(
        dampingRatio = SPRING_DAMPING_SMOOTH,
        stiffness = SPRING_STIFFNESS_SMOOTH
    )

    fun effectiveDurationMs(baseMs: Int, reduceMotion: Boolean): Int =
        if (reduceMotion) DURATION_REDUCED_MS else baseMs

    fun resolveTransientBlurDp(progress: Float, reduceMotion: Boolean, liteGlass: Boolean): Float {
        if (reduceMotion || liteGlass) return 0f
        if (progress !in 0.06f..0.94f) return 0f
        val peak = 1f - kotlin.math.abs(progress - 0.5f) * 2f
        return (peak * MAX_TRANSIENT_BLUR_DP).coerceIn(0f, MAX_TRANSIENT_BLUR_DP)
    }
}

/**
 * Deliberate, non-accidental swipe dismissal physics for Sidebar and draggable Bottom Sheets.
 *
 * Rules (Part 3):
 * - Let W be the visible sidebar width (or H be the sheet height).
 * - Drag <= 35%: always spring back open.
 * - Drag 35%..70%: always spring back open (partial release must NEVER dismiss).
 * - Drag > 70% (strictly beyond 0.70f): commit smooth dismissal.
 * - Velocity informs animation smoothness only; a fast short half-swipe NEVER bypasses the 70% distance rule.
 */
object SparkDismissalPolicy {
    const val SIDEBAR_COMMIT_THRESHOLD: Float = 0.70f
    const val SHEET_COMMIT_THRESHOLD: Float = 0.70f
    const val SIDEBAR_SNAP_BACK_ZONE_LOW: Float = 0.35f

    /**
     * @param draggedClosedFraction Fraction of visible sidebar width dragged toward closed (`0f` = fully open, `1f` = fully closed).
     * @param velocityPxPerSec Gesture velocity (used for motion smoothing only — never bypasses distance rule).
     */
    fun shouldDismissSidebar(
        draggedClosedFraction: Float,
        @Suppress("UNUSED_PARAMETER") velocityPxPerSec: Float = 0f
    ): Boolean {
        val clamped = draggedClosedFraction.coerceIn(0f, 1f)
        return clamped > SIDEBAR_COMMIT_THRESHOLD
    }

    /**
     * Convenience helper from drawer openProgress (`1f` = open, `0f` = closed).
     */
    fun shouldDismissSidebarFromOpenProgress(
        openProgress: Float,
        velocityPxPerSec: Float = 0f
    ): Boolean {
        val draggedClosedFraction = (1f - openProgress.coerceIn(0f, 1f))
        return shouldDismissSidebar(draggedClosedFraction, velocityPxPerSec)
    }

    /**
     * @param draggedDownFraction Fraction of sheet height dragged downward (`0f` = resting, `1f` = off-screen).
     * @param velocityPxPerSec Gesture velocity (used for motion smoothing only — never bypasses distance rule).
     */
    fun shouldDismissBottomSheet(
        draggedDownFraction: Float,
        @Suppress("UNUSED_PARAMETER") velocityPxPerSec: Float = 0f
    ): Boolean {
        val clamped = draggedDownFraction.coerceIn(0f, 1f)
        return clamped > SHEET_COMMIT_THRESHOLD
    }

    fun resolveSidebarScrimAlpha(openProgress: Float, maxAlpha: Float): Float =
        (openProgress.coerceIn(0f, 1f) * maxAlpha).coerceIn(0f, maxAlpha)

    fun resolveSheetScrimAlpha(draggedDownFraction: Float, maxAlpha: Float): Float =
        ((1f - draggedDownFraction.coerceIn(0f, 1f)) * maxAlpha).coerceIn(0f, maxAlpha)
}

enum class SparkSurfaceRole {
    CARD,
    FLOATING_NAV,
    BOTTOM_SHEET,
    CONTEXT_MENU,
    COMPOSER,
    SIDEBAR,
    SETTINGS_SECTION,
    TOOL_PANEL,
    CODING_WORKSPACE
}

/**
 * Reusable Spark Surface system providing uniform radius, graphite/white tone,
 * fine hairline border, and restrained elevation across all primary app roles.
 */
@Composable
fun SparkSurface(
    role: SparkSurfaceRole,
    modifier: Modifier = Modifier,
    isDark: Boolean = LocalSparkTokens.current.isDark,
    content: @Composable () -> Unit
) {
    val cornerRadius = when (role) {
        SparkSurfaceRole.CARD, SparkSurfaceRole.SETTINGS_SECTION, SparkSurfaceRole.TOOL_PANEL -> SparkRadius.card
        SparkSurfaceRole.FLOATING_NAV -> SparkRadius.capsule
        SparkSurfaceRole.BOTTOM_SHEET -> SparkRadius.sheet
        SparkSurfaceRole.CONTEXT_MENU -> SparkRadius.card
        SparkSurfaceRole.COMPOSER -> SparkRadius.composer
        SparkSurfaceRole.SIDEBAR -> SparkRadius.composer
        SparkSurfaceRole.CODING_WORKSPACE -> SparkRadius.sm
    }
    val shape = RoundedCornerShape(cornerRadius)
    val bgColor = when (role) {
        SparkSurfaceRole.CARD, SparkSurfaceRole.SETTINGS_SECTION ->
            if (isDark) Color(0xFF121317) else Color(0xFFFFFFFF)
        SparkSurfaceRole.FLOATING_NAV ->
            if (isDark) Color(0xE8131419) else Color(0xF5FFFFFF)
        SparkSurfaceRole.BOTTOM_SHEET ->
            if (isDark) Color(0xF5121216) else Color(0xFAFFFFFF)
        SparkSurfaceRole.CONTEXT_MENU ->
            if (isDark) Color(0xF416171C) else Color(0xFAFFFFFF)
        SparkSurfaceRole.COMPOSER ->
            if (isDark) Color(0xFF14151A) else Color(0xFFFFFFFF)
        SparkSurfaceRole.SIDEBAR ->
            if (isDark) Color(0xFF0A0A0C) else Color(0xFFFAFAFC)
        SparkSurfaceRole.TOOL_PANEL ->
            if (isDark) Color(0xFF16181F) else Color(0xFFF6F7FA)
        SparkSurfaceRole.CODING_WORKSPACE ->
            if (isDark) Color(0xFF0E1015) else Color(0xFFF8F9FC)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.085f) else Color(0xFFE5E7EF)

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor, shape)
            .border(0.75.dp, borderColor, shape)
    ) {
        content()
    }
}

@Immutable
object SparkTypographyScale {
    val display = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    )
    val headline = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    )
    val title = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.15).sp
    )
    val body = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    )
    val label = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.05).sp
    )
    val caption = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.05.sp
    )
    val sectionHeader = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.9.sp
    )
}

/**
 * Adaptive layout metrics tuned for compact (<360dp), regular (360-430dp),
 * and wide/foldable (>430dp) displays so Home spacing remains optically balanced.
 */
@Immutable
data class AdaptiveHomeMetrics(
    val horizontalMargin: Dp,
    val orbSize: Dp,
    val sectionGap: Dp,
    val suggestionGap: Dp,
    val isCompactDevice: Boolean
)

fun resolveAdaptiveHomeMetrics(availableWidthDp: Dp): AdaptiveHomeMetrics {
    return when {
        availableWidthDp < 360.dp -> AdaptiveHomeMetrics(
            horizontalMargin = 12.dp,
            orbSize = 88.dp,
            sectionGap = 10.dp,
            suggestionGap = 7.dp,
            isCompactDevice = true
        )
        availableWidthDp > 460.dp -> AdaptiveHomeMetrics(
            horizontalMargin = 20.dp,
            orbSize = 112.dp,
            sectionGap = 16.dp,
            suggestionGap = 10.dp,
            isCompactDevice = false
        )
        else -> AdaptiveHomeMetrics(
            horizontalMargin = 16.dp,
            orbSize = 102.dp,
            sectionGap = 12.dp,
            suggestionGap = 9.dp,
            isCompactDevice = false
        )
    }
}

// ============================================================================
// 2. COHESIVE AMBIENT GRADIENT & MOTION ENGINE
// ============================================================================

/**
 * Unified 8-state motion lifecycle shared across Spark Orb, Composer Focus Lighting,
 * Floating Navigation Capsule, and Live Task Timeline.
 */
enum class SparkMotionState {
    IDLE,
    FOCUS,
    LISTENING,
    THINKING,
    TOOL_EXECUTION,
    STREAMING,
    COMPLETED,
    ERROR
}

@Immutable
data class SparkAmbientColors(
    val base: Color,
    val lavender: Color,
    val peach: Color,
    val pink: Color,
    val cyan: Color,
    val warmWhite: Color,
    val neutral: Color,
    val errorAccent: Color
)

object SparkAmbientPalette {
    val Dark = SparkAmbientColors(
        base = Color(0xFF07080C),       // Deep black
        lavender = Color(0xFFA78BFA),   // Muted lavender
        peach = Color(0xFFFDBA8C),      // Warm peach
        pink = Color(0xFFF4A5C8),       // Soft pink
        cyan = Color(0xFF7DD3E8),       // Restrained cyan
        warmWhite = Color(0xFFFFF7ED),  // Warm white
        neutral = Color(0xFF6B7280),
        errorAccent = Color(0xFFEF7A6D)
    )

    val Light = SparkAmbientColors(
        base = Color(0xFFFFFFFF),       // Premium white
        lavender = Color(0xFFC4B5FD),   // Very soft lavender
        peach = Color(0xFFFED7AA),      // Warm peach
        pink = Color(0xFFFBCFE8),       // Blush pink
        cyan = Color(0xFFA5E8F5),       // Subtle cyan
        warmWhite = Color(0xFFFFFBF5),
        neutral = Color(0xFF94A3B8),    // Neutral grey
        errorAccent = Color(0xFFDC6B63)
    )

    fun forTheme(isDark: Boolean): SparkAmbientColors = if (isDark) Dark else Light
}

/**
 * Pure helper mapping real AI & interaction signals into the canonical [SparkMotionState].
 * Guarantees rapid transitions remain deterministic without state flicker.
 */
fun resolveSparkMotionState(
    isError: Boolean,
    isToolExecuting: Boolean,
    isStreaming: Boolean,
    isThinking: Boolean,
    isListening: Boolean,
    isCompletedFlash: Boolean,
    isComposerFocused: Boolean
): SparkMotionState {
    return when {
        isError -> SparkMotionState.ERROR
        isToolExecuting -> SparkMotionState.TOOL_EXECUTION
        isStreaming -> SparkMotionState.STREAMING
        isThinking -> SparkMotionState.THINKING
        isListening -> SparkMotionState.LISTENING
        isCompletedFlash -> SparkMotionState.COMPLETED
        isComposerFocused -> SparkMotionState.FOCUS
        else -> SparkMotionState.IDLE
    }
}

/**
 * Reusable lifecycle-aware ambient gradient surface.
 * - Uses GPU-friendly radial + linear gradient layers inside a single Canvas pass.
 * - Automatically pauses infinite loops when app is backgrounded or when [motionState] is IDLE.
 * - Honors system/app reduced-motion settings cleanly.
 */
@Composable
fun SparkAmbientGradientLayer(
    motionState: SparkMotionState,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    audioLevel: Float = 0f,
    cornerRadiusDp: Dp = SparkRadius.capsule
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { UiPrefs.shouldReduceMotionOrBatterySaver(context) }
    val palette = remember(isDark) { SparkAmbientPalette.forTheme(isDark) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isAnimatedState = motionState == SparkMotionState.THINKING ||
        motionState == SparkMotionState.TOOL_EXECUTION ||
        motionState == SparkMotionState.STREAMING ||
        motionState == SparkMotionState.LISTENING

    val targetIntensity = when (motionState) {
        SparkMotionState.IDLE -> 0f
        SparkMotionState.FOCUS -> if (isDark) 0.24f else 0.18f
        SparkMotionState.LISTENING -> (0.34f + audioLevel.coerceIn(0f, 1f) * 0.32f)
        SparkMotionState.THINKING -> if (isDark) 0.48f else 0.34f
        SparkMotionState.TOOL_EXECUTION -> if (isDark) 0.56f else 0.40f
        SparkMotionState.STREAMING -> if (isDark) 0.34f else 0.24f
        SparkMotionState.COMPLETED -> if (isDark) 0.22f else 0.16f
        SparkMotionState.ERROR -> if (isDark) 0.42f else 0.30f
    }

    val intensity by animateFloatAsState(
        targetValue = targetIntensity,
        animationSpec = tween(durationMillis = if (targetIntensity == 0f) 420 else 280, easing = FastOutSlowInEasing),
        label = "ambient_intensity"
    )

    if (intensity <= 0.005f) return

    val phase = if (isAnimatedState && isForeground && !reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "spark_ambient_engine")
        val durationMs = when (motionState) {
            SparkMotionState.TOOL_EXECUTION -> 2400
            SparkMotionState.LISTENING -> 2100
            SparkMotionState.STREAMING -> 3800
            else -> 3400
        }
        val animatedPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambient_phase"
        )
        animatedPhase
    } else {
        0.25f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val rad = cornerRadiusDp.toPx()
        val angle = phase * 2.0 * PI

        if (motionState == SparkMotionState.ERROR) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        palette.errorAccent.copy(alpha = 0.06f * intensity),
                        palette.errorAccent.copy(alpha = 0.52f * intensity),
                        palette.peach.copy(alpha = 0.36f * intensity),
                        palette.errorAccent.copy(alpha = 0.06f * intensity)
                    )
                ),
                cornerRadius = CornerRadius(rad, rad)
            )
            return@Canvas
        }

        // Layer 1: Soft violet / lavender floating orb
        val x1 = w * (0.28f + 0.34f * sin(angle).toFloat())
        val y1 = h * (0.48f + 0.20f * cos(angle).toFloat())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.lavender.copy(alpha = 0.62f * intensity),
                    palette.pink.copy(alpha = 0.24f * intensity),
                    Color.Transparent
                ),
                center = Offset(x1, y1),
                radius = maxOf(w * 0.42f, h * 1.4f)
            ),
            radius = maxOf(w * 0.42f, h * 1.4f),
            center = Offset(x1, y1)
        )

        // Layer 2: Warm peach + warm white breathing counterweight
        val x2 = w * (0.72f - 0.32f * cos(angle * 0.85).toFloat())
        val y2 = h * (0.52f - 0.18f * sin(angle * 0.85).toFloat())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.peach.copy(alpha = 0.54f * intensity),
                    palette.warmWhite.copy(alpha = 0.20f * intensity),
                    Color.Transparent
                ),
                center = Offset(x2, y2),
                radius = maxOf(w * 0.38f, h * 1.3f)
            ),
            radius = maxOf(w * 0.38f, h * 1.3f),
            center = Offset(x2, y2)
        )

        // Layer 3: Tool execution / streaming traveling cyan highlight
        if (motionState == SparkMotionState.TOOL_EXECUTION || motionState == SparkMotionState.STREAMING || motionState == SparkMotionState.LISTENING) {
            val travelX = w * phase
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.cyan.copy(alpha = 0.68f * intensity),
                        palette.warmWhite.copy(alpha = 0.28f * intensity),
                        Color.Transparent
                    ),
                    center = Offset(travelX, h * 0.5f),
                    radius = maxOf(w * 0.24f, h * 1.15f)
                ),
                radius = maxOf(w * 0.24f, h * 1.15f),
                center = Offset(travelX, h * 0.5f)
            )
        }
    }
}

/**
 * Premium composer focus & lifecycle rim lighting.
 * GPU-friendly drawWithContent stroke (no RenderEffect blur overhead).
 */
fun Modifier.sparkComposerFocusLighting(
    motionState: SparkMotionState,
    isDark: Boolean,
    cornerRadius: Dp = SparkRadius.composer
): Modifier = composed {
    val palette = remember(isDark) { SparkAmbientPalette.forTheme(isDark) }
    val showGlow = motionState != SparkMotionState.IDLE
    val glowAlpha by animateFloatAsState(
        targetValue = when (motionState) {
            SparkMotionState.IDLE -> 0f
            SparkMotionState.FOCUS -> if (isDark) 0.52f else 0.42f
            SparkMotionState.LISTENING -> 0.72f
            SparkMotionState.THINKING -> 0.62f
            SparkMotionState.TOOL_EXECUTION -> 0.74f
            SparkMotionState.STREAMING -> 0.42f
            SparkMotionState.COMPLETED -> 0.28f
            SparkMotionState.ERROR -> 0.68f
        },
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "composer_focus_glow_alpha"
    )

    if (!showGlow && glowAlpha <= 0.01f) {
        this
    } else {
        this.drawWithContent {
            drawContent()
            if (glowAlpha > 0.01f) {
                val r = cornerRadius.toPx()
                val strokePx = 1.35.dp.toPx()
                val brush = when (motionState) {
                    SparkMotionState.ERROR -> Brush.horizontalGradient(
                        listOf(
                            palette.errorAccent.copy(alpha = glowAlpha),
                            palette.peach.copy(alpha = glowAlpha * 0.75f),
                            palette.errorAccent.copy(alpha = glowAlpha)
                        )
                    )
                    SparkMotionState.TOOL_EXECUTION -> Brush.horizontalGradient(
                        listOf(
                            palette.cyan.copy(alpha = glowAlpha),
                            palette.lavender.copy(alpha = glowAlpha * 0.85f),
                            palette.peach.copy(alpha = glowAlpha * 0.75f)
                        )
                    )
                    else -> Brush.horizontalGradient(
                        listOf(
                            palette.lavender.copy(alpha = glowAlpha * 0.88f),
                            palette.peach.copy(alpha = glowAlpha * 0.78f),
                            palette.pink.copy(alpha = glowAlpha * 0.70f),
                            palette.cyan.copy(alpha = glowAlpha * 0.78f)
                        )
                    )
                }
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

/**
 * Subtle touch-responsive surface sheen that illuminates around the press coordinate.
 */
fun Modifier.sparkTouchResponsiveGlow(
    isDark: Boolean,
    cornerRadius: Dp = SparkRadius.card
): Modifier = composed {
    val palette = remember(isDark) { SparkAmbientPalette.forTheme(isDark) }
    var touchOffset by remember { mutableStateOf<Offset?>(null) }
    val alpha by animateFloatAsState(
        targetValue = if (touchOffset != null) (if (isDark) 0.22f else 0.14f) else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "touch_glow_alpha"
    )
    this
        .pointerInput(Unit) {
            detectTapGestures(
                onPress = { offset ->
                    touchOffset = offset
                    tryAwaitRelease()
                    touchOffset = null
                }
            )
        }
        .drawBehind {
            val center = touchOffset
            if (center != null && alpha > 0.005f) {
                val r = maxOf(size.width, size.height) * 0.65f
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.lavender.copy(alpha = alpha),
                            palette.peach.copy(alpha = alpha * 0.45f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r.coerceAtLeast(1f)
                    ),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
            }
        }
}

// ============================================================================
// 3. MICRO-INTERACTION LIBRARY, SKELETONS, EMPTY STATES, UNDO & NETWORK UI
// ============================================================================

/**
 * Consistent tactile press micro-interaction with optional haptic feedback.
 */
fun Modifier.sparkPressScale(
    pressedScale: Float = 0.965f,
    enableHaptic: Boolean = true,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "spark_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = {
                if (enableHaptic) SparkHaptics.tick(context)
                onClick()
            }
        )
}

/**
 * Reusable shimmer skeleton block honoring Reduce Motion and Dark/Light themes.
 */
@Composable
fun SparkSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SparkRadius.sm),
    isDark: Boolean = LocalSparkTokens.current.isDark
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { UiPrefs.shouldReduceMotionOrBatterySaver(context) }
    val baseColor = if (isDark) Color(0xFF1A1B22) else Color(0xFFECEEF3)
    val highlightColor = if (isDark) Color(0xFF282B36) else Color(0xFFF7F8FB)

    val shimmerAlpha = if (!reduceMotion) {
        val transition = rememberInfiniteTransition(label = "spark_skeleton")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
        value
    } else {
        0.65f
    }

    val color by animateColorAsState(
        targetValue = androidx.compose.ui.graphics.lerp(baseColor, highlightColor, shimmerAlpha),
        animationSpec = tween(120),
        label = "skeleton_color"
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(color)
    )
}

@Composable
fun SparkSkeletonListCard(
    modifier: Modifier = Modifier,
    isDark: Boolean = LocalSparkTokens.current.isDark
) {
    val cardBg = if (isDark) Color(0xFF121318) else Color(0xFFFFFFFF)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE7E9F0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SparkRadius.card))
            .background(cardBg)
            .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.card))
            .padding(SparkSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SparkSpacing.sm)
    ) {
        SparkSkeletonBox(modifier = Modifier.size(38.dp), shape = CircleShape, isDark = isDark)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SparkSkeletonBox(modifier = Modifier.fillMaxWidth(0.68f).height(13.dp), isDark = isDark)
            SparkSkeletonBox(modifier = Modifier.fillMaxWidth(0.92f).height(11.dp), isDark = isDark)
        }
    }
}

/**
 * Useful, high-craft empty state with icon, guidance copy, and optional primary action.
 */
@Composable
fun SparkEmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val tokens = LocalSparkTokens.current
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F8) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9398A6) else Color(0xFF646A78)
    val iconContainer = if (tokens.isDark) Color(0xFF181A22) else Color(0xFFF3F4F8)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SparkSpacing.lg, vertical = SparkSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(iconContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = secondaryText,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(SparkSpacing.sm))
        Text(
            text = title,
            style = SparkTypographyScale.title,
            color = primaryText,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = SparkTypographyScale.label,
            color = secondaryText,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Spacer(modifier = Modifier.height(SparkSpacing.md))
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = SparkSpacing.minTouchTarget)
                    .clip(RoundedCornerShape(SparkRadius.pill))
                    .background(if (tokens.isDark) Color(0xFF232530) else Color(0xFF111216))
                    .sparkPressScale(onClick = onActionClick)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    style = SparkTypographyScale.label.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }
    }
}

@Immutable
data class SparkUndoBannerState(
    val id: String,
    val message: String,
    val actionLabel: String = "Undo",
    val onUndo: () -> Unit
)

/**
 * Floating recoverable-action Undo pill positioned safely above the composer.
 */
@Composable
fun SparkUndoBanner(
    state: SparkUndoBannerState?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    AnimatedVisibility(
        visible = state != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier
    ) {
        if (state != null) {
            val bg = if (tokens.isDark) Color(0xFF1B1D26) else Color(0xFF16181F)
            val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.08f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SparkSpacing.md)
                    .clip(RoundedCornerShape(SparkRadius.chip))
                    .background(bg)
                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("spark_undo_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = state.message,
                    style = SparkTypographyScale.label,
                    color = Color(0xFFF3F4F8),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFACC15).copy(alpha = 0.16f))
                        .sparkPressScale(
                            onClick = {
                                state.onUndo()
                                onDismiss()
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("spark_undo_banner_action"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.actionLabel,
                        style = SparkTypographyScale.label.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFFACC15)
                    )
                }
            }
        }
    }
}

/**
 * Compact network status pill: communicates Offline Workspace mode cleanly and confirms reconnect.
 */
@Composable
fun SparkNetworkStatusPill(
    isOffline: Boolean,
    justReconnected: Boolean,
    onOpenOfflineWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val visible = isOffline || justReconnected
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
        modifier = modifier
    ) {
        val pillShape = RoundedCornerShape(SparkRadius.pill)
        val bg = when {
            isOffline && tokens.isDark -> Color(0xFF231817)
            isOffline -> Color(0xFFFFF3F1)
            tokens.isDark -> Color(0xFF13221A)
            else -> Color(0xFFECFDF5)
        }
        val border = when {
            isOffline -> Color(0xFFEF7A6D).copy(alpha = 0.36f)
            else -> Color(0xFF22C55E).copy(alpha = 0.34f)
        }
        val fg = when {
            isOffline && tokens.isDark -> Color(0xFFFCA5A5)
            isOffline -> Color(0xFFB91C1C)
            tokens.isDark -> Color(0xFF86EFAC)
            else -> Color(0xFF15803D)
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(bg)
                .border(0.8.dp, border, pillShape)
                .then(
                    if (isOffline) {
                        Modifier.sparkPressScale(onClick = onOpenOfflineWorkspace)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag(if (isOffline) "network_offline_pill" else "network_reconnected_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isOffline) Icons.Outlined.CloudOff else Icons.Outlined.CloudDone,
                contentDescription = if (isOffline) "Offline" else "Online",
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (isOffline) {
                    "Offline · Local drafts & prompts ready"
                } else {
                    "Back online"
                },
                style = SparkTypographyScale.caption.copy(fontWeight = FontWeight.Medium),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isOffline) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Open offline workspace",
                    tint = fg.copy(alpha = 0.8f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
