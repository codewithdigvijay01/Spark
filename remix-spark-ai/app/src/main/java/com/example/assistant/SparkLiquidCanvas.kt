package com.example.assistant

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import com.example.ui.theme.surface
import com.example.util.rememberIsReduceMotion
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.main.PressScaleBox
import com.example.ui.theme.PlusJakartaSans
import com.example.util.UiPrefs
import com.example.util.rememberIsReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * NEVER fade a gradient to `Color.Transparent` (`0x00000000`, transparent black) because
 * interpolating premultiplied/sRGB channels toward black leaves a muddy dark-gray fringe.
 * Always fade a color to the SAME RGB color with `alpha = 0f`.
 */
fun Color.fadeToSameRgbZeroAlpha(): Color = this.copy(alpha = 0f)

/**
 * Builds a radial gradient fading from [centerColor] at [peakAlpha] to the exact same RGB
 * color with `alpha = 0f` (never `Color.Transparent`).
 */
fun sameColorRadialStops(
    baseColor: Color,
    peakAlpha: Float,
    midAlphaRatio: Float = 0.44f
): List<Color> {
    val clampedPeak = peakAlpha.coerceIn(0f, 1f)
    val rgbOnly = Color(baseColor.red, baseColor.green, baseColor.blue, 1f)
    return listOf(
        rgbOnly.copy(alpha = clampedPeak),
        rgbOnly.copy(alpha = (clampedPeak * midAlphaRatio).coerceIn(0f, 1f)),
        rgbOnly.copy(alpha = 0f)
    )
}

/**
 * Pastel Watercolor Pigments (Part C — White Theme):
 * - Rose `#FFC8DD`
 * - Peach `#FFD6A5`
 * - Lavender `#CDB4FF`
 * - Sky `#A2D2FF`
 * - Mint `#B9FBC0`
 */
object SparkWatercolorPigments {
    val Rose = Color(0xFFFFC8DD)
    val Peach = Color(0xFFFFD6A5)
    val Lavender = Color(0xFFCDB4FF)
    val Sky = Color(0xFFA2D2FF)
    val Mint = Color(0xFFB9FBC0)

    val ALL: List<Color> = listOf(Rose, Peach, Lavender, Sky, Mint)

    /**
     * Slightly darker / more saturated pigment rim where the wet watercolor bleeds at organic edges.
     */
    fun pigmentRimColor(pigment: Color): Color {
        return Color(
            red = (pigment.red * 0.84f).coerceIn(0f, 1f),
            green = (pigment.green * 0.82f).coerceIn(0f, 1f),
            blue = (pigment.blue * 0.86f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }
}

/**
 * PART A & D: Launch Choreography, State Math, and Photosensitivity / Low-End Safety.
 *
 * Launch choreography:
 * - `0 to 0.9s` (`0..900ms`): The glow blooms from the bottom center and a bright comet
 *   travels ONCE (`cometProgress` `0f..1f`) around the whole screen perimeter (`0.9s`).
 * - `0.9 to 3.8s` (`900..3800ms`): Settles to a flowing idle at `35%` (`0.35f`).
 * - `3.8 to 5.0s` (`3800..5000ms`): Smoothly fades to `14%` (`0.14f`) after `5s`.
 * - `>= 5.0s`: Steady `14%` (`0.14f`) idle; frame clock pauses at `5.0s` (`5000ms`) idle.
 * - Reduce motion or battery saver: static soft aurora at `25%` (`0.25f`), no spray, no wash movement.
 */
data class EdgeLightFrameSpec(
    val intensity: Float,
    val thicknessMultiplier: Float,
    val rotationSpeedMultiplier: Float,
    val cometProgress01: Float?,
    val bottomBloom01: Float,
    val sprayIntensity01: Float,
    val answeringWaveAngleDeg: Float?,
    val isErrorRedPulse: Boolean,
    val orbState: OrbState = OrbState.Idle
)

object EdgeLightTimelineMath {
    const val BLOOM_PEAK_MS = 380L
    const val COMET_DURATION_MS = 900L
    const val SWELL_END_MS = 900L
    const val FLOW_END_MS = 3800L
    const val FADE_END_MS = 5000L
    const val IDLE_PAUSE_MS = 5000L

    const val FLOWING_IDLE_ALPHA = 0.35f
    const val FAINT_IDLE_ALPHA = 0.14f
    const val STATIC_REDUCE_MOTION_ALPHA = 0.25f

    const val ANSWERING_LAP_MS = 6000L
    const val WATERCOLOR_LOOP_MS = 20_000L

    // Layer 1 & 2 stroke specs from Part A
    const val CORE_STROKE_DP = 2f
    const val FALLOFF_1_DP = 8f
    const val FALLOFF_2_DP = 20f
    const val FALLOFF_3_DP = 44f

    const val FALLOFF_1_ALPHA = 0.50f
    const val FALLOFF_2_ALPHA = 0.25f
    const val FALLOFF_3_ALPHA = 0.12f

    // Photosensitivity safety: Listening pulses at most 1.5Hz (strictly < 3Hz limit)
    const val MAX_LISTENING_PULSE_HZ = 1.5f
    const val PHOTOSENSITIVITY_HARD_LIMIT_HZ = 3.0f

    fun computeCometProgress(elapsedMs: Long): Float? {
        if (elapsedMs < 0L || elapsedMs > COMET_DURATION_MS) return null
        val t = (elapsedMs.toFloat() / COMET_DURATION_MS.toFloat()).coerceIn(0f, 1f)
        // Smooth ease-out-in so comet glides briskly around the corners and lands smoothly at bottom center
        return (t * (2f - t) * 0.35f + t * 0.65f).coerceIn(0f, 1f)
    }

    fun computeBottomBloomProgress(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        if (elapsedMs >= COMET_DURATION_MS) return 1f
        val t = (elapsedMs.toFloat() / BLOOM_PEAK_MS.toFloat()).coerceIn(0f, 1f)
        val inv = 1f - t
        return (1f - inv * inv * inv).coerceIn(0f, 1f)
    }

    fun computeLaunchTimelineIntensity(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        return when {
            elapsedMs < BLOOM_PEAK_MS -> {
                // 0..380ms: bloom from bottom center up to 1.0
                val t = (elapsedMs.toFloat() / BLOOM_PEAK_MS.toFloat()).coerceIn(0f, 1f)
                val inv = 1f - t
                (1f - inv * inv).coerceIn(0f, 1f)
            }
            elapsedMs < COMET_DURATION_MS -> {
                // 380..900ms: comet completes its single perimeter lap, settling toward 35%
                val t = ((elapsedMs - BLOOM_PEAK_MS).toFloat() /
                    (COMET_DURATION_MS - BLOOM_PEAK_MS).toFloat()).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                (1.0f + (FLOWING_IDLE_ALPHA - 1.0f) * (smooth * 0.72f)).coerceIn(FLOWING_IDLE_ALPHA, 1f)
            }
            elapsedMs < FLOW_END_MS -> {
                // 0.9s..3.8s: settles to flowing idle at ~35% (0.35f)
                val settleT = ((elapsedMs - COMET_DURATION_MS).toFloat() / 450f).coerceIn(0f, 1f)
                val baseFromComet = (0.55f + (FLOWING_IDLE_ALPHA - 0.55f) * settleT)
                val phaseSec = (elapsedMs - COMET_DURATION_MS).toFloat() / 1000f
                // Slow 0.8Hz gentle breathing around 0.35f
                val breath = 0.025f * sin(phaseSec * (2f * PI.toFloat() * 0.8f))
                (baseFromComet + breath).coerceIn(FAINT_IDLE_ALPHA, 1f)
            }
            elapsedMs < FADE_END_MS -> {
                // 3.8s..5.0s: smooth ease-in-out fade from 35% (0.35f) to 14% (0.14f)
                val t = ((elapsedMs - FLOW_END_MS).toFloat() /
                    (FADE_END_MS - FLOW_END_MS).toFloat()).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                (FLOWING_IDLE_ALPHA + (FAINT_IDLE_ALPHA - FLOWING_IDLE_ALPHA) * smooth)
                    .coerceIn(FAINT_IDLE_ALPHA, 1f)
            }
            else -> FAINT_IDLE_ALPHA
        }
    }

    fun computeEdgeLightSpec(
        elapsedSinceLaunchMs: Long,
        visualState: SparkVisualState,
        errorPulse01: Float = 0f
    ): EdgeLightFrameSpec {
        val level = visualState.level.coerceIn(0f, 1f)
        val comet = computeCometProgress(elapsedSinceLaunchMs)
        val bloom = computeBottomBloomProgress(elapsedSinceLaunchMs)

        return when (visualState.orbState) {
            OrbState.Idle -> {
                val launchIntensity = computeLaunchTimelineIntensity(elapsedSinceLaunchMs)
                EdgeLightFrameSpec(
                    intensity = launchIntensity,
                    thicknessMultiplier = 1f,
                    rotationSpeedMultiplier = 1f,
                    cometProgress01 = comet,
                    bottomBloom01 = bloom,
                    sprayIntensity01 = (launchIntensity * 0.85f).coerceIn(0f, 1f),
                    answeringWaveAngleDeg = null,
                    isErrorRedPulse = false,
                    orbState = OrbState.Idle
                )
            }
            OrbState.Listening -> {
                // Listening: brightness and spray follow voice level, pulses at most 1.5Hz
                val timeSec = elapsedSinceLaunchMs.coerceAtLeast(0L).toFloat() / 1000f
                val pulseHz = MAX_LISTENING_PULSE_HZ.coerceAtMost(PHOTOSENSITIVITY_HARD_LIMIT_HZ)
                val slowPulse = 0.5f + 0.5f * sin(timeSec * 2f * PI.toFloat() * pulseHz)
                val intensity = (0.42f + 0.50f * level + 0.08f * slowPulse * level).coerceIn(0.42f, 1f)
                val thickness = (1.0f + 0.55f * level).coerceIn(1f, 1.55f)
                EdgeLightFrameSpec(
                    intensity = intensity,
                    thicknessMultiplier = thickness,
                    rotationSpeedMultiplier = 1.25f + 0.45f * level,
                    cometProgress01 = comet,
                    bottomBloom01 = 1f,
                    sprayIntensity01 = (0.38f + 0.62f * level).coerceIn(0.38f, 1f),
                    answeringWaveAngleDeg = null,
                    isErrorRedPulse = false,
                    orbState = OrbState.Listening
                )
            }
            OrbState.Thinking -> {
                // Thinking: blobs orbit faster and mix colors
                EdgeLightFrameSpec(
                    intensity = 0.86f,
                    thicknessMultiplier = 1.15f,
                    rotationSpeedMultiplier = 2.6f,
                    cometProgress01 = comet,
                    bottomBloom01 = 1f,
                    sprayIntensity01 = 0.78f,
                    answeringWaveAngleDeg = null,
                    isErrorRedPulse = false,
                    orbState = OrbState.Thinking
                )
            }
            OrbState.Answering -> {
                // Answering: slow wave (6s per lap)
                val lapAngle = ((elapsedSinceLaunchMs.coerceAtLeast(0L) % ANSWERING_LAP_MS).toFloat() /
                    ANSWERING_LAP_MS.toFloat()) * 360f
                EdgeLightFrameSpec(
                    intensity = 0.78f,
                    thicknessMultiplier = 1.08f,
                    rotationSpeedMultiplier = 0.65f,
                    cometProgress01 = null,
                    bottomBloom01 = 1f,
                    sprayIntensity01 = 0.55f,
                    answeringWaveAngleDeg = lapAngle,
                    isErrorRedPulse = false,
                    orbState = OrbState.Answering
                )
            }
            OrbState.Error -> {
                // Error: one warm red pulse
                val pulse = errorPulse01.coerceIn(0f, 1f)
                EdgeLightFrameSpec(
                    intensity = (0.45f + 0.55f * pulse).coerceIn(0.45f, 1f),
                    thicknessMultiplier = 1.0f + 0.32f * pulse,
                    rotationSpeedMultiplier = 0.85f,
                    cometProgress01 = null,
                    bottomBloom01 = 1f,
                    sprayIntensity01 = 0.30f * pulse,
                    answeringWaveAngleDeg = null,
                    isErrorRedPulse = true,
                    orbState = OrbState.Error
                )
            }
        }
    }

    fun shouldPauseFrameClock(
        idleDurationMs: Long,
        orbState: OrbState,
        hasActiveRipples: Boolean,
        isHidden: Boolean,
        isLowPowerOrReduceMotion: Boolean
    ): Boolean {
        if (isHidden || isLowPowerOrReduceMotion) return true
        return orbState == OrbState.Idle && !hasActiveRipples && idleDurationMs >= IDLE_PAUSE_MS
    }

    /**
     * Smooths frame-to-frame brightness transitions so luminance never jumps abruptly (Part D).
     */
    fun smoothBrightness(current: Float, target: Float, dtMs: Float, tauMs: Float = 95f): Float {
        if (dtMs <= 0f) return current.coerceIn(0f, 1f)
        val alpha = (1f - exp((-dtMs / tauMs).toDouble()).toFloat()).coerceIn(0f, 1f)
        return (current + (target - current) * alpha).coerceIn(0f, 1f)
    }

    /**
     * Detects low-end devices (no AGSL support or low RAM) so we limit rendering to
     * Layers 1-3 and 2 blobs only (Part D).
     */
    fun isLowEndDevice(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isLowRam = am?.isLowRamDevice == true
            val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
            isLowRam || maxHeapMb < 192L
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Liquid Ripple Controller (preserved for session open & send ripples).
 */
@Stable
class RippleController(val maxBursts: Int = 6) {
    companion object {
        const val RIPPLE_DURATION_MS = 1050L
        const val RINGS_PER_BURST = 3
    }

    internal val originX = FloatArray(maxBursts) { Float.NaN }
    internal val originY = FloatArray(maxBursts) { Float.NaN }
    internal val burstStrength = FloatArray(maxBursts) { 0f }
    internal val startUptimeMs = LongArray(maxBursts) { -20_000L }

    private var writeIndex = 0

    var triggerCount: Int = 0
        private set

    var lastStrength: Float = 0f
        private set

    var lastOrigin: Offset = Offset.Unspecified
        private set

    var wakeupTick by mutableIntStateOf(0)
        private set

    fun trigger(
        origin: Offset = Offset.Unspecified,
        strength: Float = 1f,
        nowUptimeMs: Long = SystemClock.uptimeMillis()
    ) {
        val clampedStrength = strength.coerceIn(0.15f, 1.5f)
        originX[writeIndex] = if (origin != Offset.Unspecified) origin.x else Float.NaN
        originY[writeIndex] = if (origin != Offset.Unspecified) origin.y else Float.NaN
        burstStrength[writeIndex] = clampedStrength
        startUptimeMs[writeIndex] = nowUptimeMs
        writeIndex = (writeIndex + 1) % maxBursts

        triggerCount += 1
        lastStrength = clampedStrength
        lastOrigin = origin
        wakeupTick += 1
    }

    fun hasActiveRipples(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean {
        for (i in 0 until maxBursts) {
            val age = nowUptimeMs - startUptimeMs[i]
            if (age in 0L..RIPPLE_DURATION_MS && burstStrength[i] > 0f) {
                return true
            }
        }
        return false
    }

    fun clear() {
        for (i in 0 until maxBursts) {
            startUptimeMs[i] = -20_000L
            burstStrength[i] = 0f
        }
    }
}

/**
 * Pre-computed 64x64 tileable noise & paper-grain Bitmap shaders so gradients have zero banding
 * (4% alpha dither in Part A) and watercolor washes have authentic paper granulation (Part C).
 * Allocated once per process and reused across all frames with zero GC churn.
 */
internal object SparkNoiseDitherCache {
    private const val TILE_SIZE = 64

    val fineNoisePaint: Paint by lazy {
        val bmp = createFineNoiseBitmap(TILE_SIZE)
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            // 4% alpha fine noise dither (0.04 * 255 ≈ 10)
            alpha = 10
        }
    }

    val paperGrainPaint: Paint by lazy {
        val bmp = createPaperGrainBitmap(TILE_SIZE)
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = 14
        }
    }

    private fun createFineNoiseBitmap(size: Int): Bitmap {
        val pixels = IntArray(size * size)
        var seed = 0x5F3759DF
        for (i in pixels.indices) {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 17)
            seed = seed xor (seed shl 5)
            val v = (seed and 0xFF)
            // High-luminance neutral dither pixel (never black)
            val channel = 210 + (v % 46)
            val a = 120 + ((seed ushr 8) and 0x7F)
            pixels[i] = android.graphics.Color.argb(a, channel, channel, channel)
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun createPaperGrainBitmap(size: Int): Bitmap {
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val h1 = pseudoNoise(x * 0.35f, y * 0.35f)
                val h2 = pseudoNoise(x * 0.85f + 11.3f, y * 0.85f + 7.1f)
                val fiber = (h1 * 0.65f + h2 * 0.35f).coerceIn(0f, 1f)
                // Warm cream paper fiber tone (#F8F4EC .. #FFFFFF)
                val r = (244 + (fiber * 11f).toInt()).coerceIn(235, 255)
                val g = (240 + (fiber * 13f).toInt()).coerceIn(230, 255)
                val b = (234 + (fiber * 16f).toInt()).coerceIn(225, 255)
                val a = (80 + (fiber * 120f).toInt()).coerceIn(40, 210)
                pixels[y * size + x] = android.graphics.Color.argb(a, r, g, b)
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun pseudoNoise(x: Float, y: Float): Float {
        val s = sin(x * 12.9898f + y * 78.233f) * 43758.5453f
        return s - kotlin.math.floor(s)
    }
}

/**
 * Pre-allocated pool of 48 tiny glowing spray dots (Part A Layer 4: 40-60 dots)
 * that drift inward from the screen edge with smooth twinkle (<= 1.5Hz).
 * Zero allocations during `onDrawBehind`.
 */
internal class SprayDotPool(val count: Int = 48) {
    val perimeterS = FloatArray(count)
    val driftSpeed = FloatArray(count)
    val phaseOffset = FloatArray(count)
    val twinkleHz = FloatArray(count)
    val maxInwardDp = FloatArray(count)
    val dotRadiusDp = FloatArray(count)
    val colorIndex = IntArray(count)

    init {
        var seed = 0x13579BDF
        for (i in 0 until count) {
            fun next01(): Float {
                seed = seed xor (seed shl 13)
                seed = seed xor (seed ushr 17)
                seed = seed xor (seed shl 5)
                return ((seed and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()).coerceIn(0f, 1f)
            }
            // Bias 65% of spray dots toward bottom and lower-40% left/right edges
            val rawS = next01()
            perimeterS[i] = if (i % 3 != 0) {
                // Bottom & lower 40% sides correspond roughly to s in [0.0..0.28] U [0.72..1.0]
                if (rawS < 0.5f) rawS * 0.56f else 0.72f + (rawS - 0.5f) * 0.56f
            } else {
                rawS
            }
            driftSpeed[i] = 0.16f + 0.24f * next01()
            phaseOffset[i] = next01() * 10f
            // Twinkle strictly <= 1.45Hz (photosensitivity safe)
            twinkleHz[i] = 0.45f + 0.95f * next01()
            maxInwardDp[i] = 14f + 30f * next01()
            dotRadiusDp[i] = 1.2f + 1.9f * next01()
            colorIndex[i] = i % 6
        }
    }
}

/**
 * Corner-aware screen perimeter parametrization starting from Bottom-Center (`s = 0f`),
 * proceeding clockwise (Bottom-Center -> Bottom-Left -> Left -> Top-Left -> Top -> Top-Right -> Right -> Bottom-Right -> Bottom-Center).
 * Evaluates exact `(x, y)` on the rounded rectangle of [ScreenShape] and inward normal `(nx, ny)`.
 */
internal object ScreenPerimeterGeometry {
    data class PerimeterSample(
        val x: Float,
        val y: Float,
        val inwardNx: Float,
        val inwardNy: Float
    )

    fun sampleAt(
        sInput: Float,
        width: Float,
        height: Float,
        cornerRadiusPx: Float,
        insetPx: Float = 0f
    ): PerimeterSample {
        val s = ((sInput % 1f) + 1f) % 1f
        val left = insetPx
        val top = insetPx
        val right = (width - insetPx).coerceAtLeast(left + 4f)
        val bottom = (height - insetPx).coerceAtLeast(top + 4f)
        val w = right - left
        val h = bottom - top
        val r = cornerRadiusPx.coerceIn(4f, min(w, h) * 0.45f)

        val straightBottomHalf = (w * 0.5f - r).coerceAtLeast(1f)
        val straightSide = (h - 2f * r).coerceAtLeast(1f)
        val straightTop = (w - 2f * r).coerceAtLeast(1f)
        val arcLen = (0.5f * PI.toFloat() * r).coerceAtLeast(1f)
        val totalLen = 2f * straightBottomHalf + 2f * straightSide + straightTop + 4f * arcLen

        var d = s * totalLen

        // 1. Bottom-center to Bottom-Left corner start
        if (d <= straightBottomHalf) {
            val x = (left + w * 0.5f) - d
            return PerimeterSample(x = x, y = bottom, inwardNx = 0f, inwardNy = -1f)
        }
        d -= straightBottomHalf

        // 2. Bottom-Left corner arc (angle 90° -> 180° in screen coords)
        if (d <= arcLen) {
            val frac = d / arcLen
            val angle = (0.5f * PI.toFloat()) + frac * (0.5f * PI.toFloat())
            val cx = left + r
            val cy = bottom - r
            val cosA = cos(angle)
            val sinA = sin(angle)
            return PerimeterSample(
                x = cx + r * cosA,
                y = cy + r * sinA,
                inwardNx = -cosA,
                inwardNy = -sinA
            )
        }
        d -= arcLen

        // 3. Left edge (bottom to top)
        if (d <= straightSide) {
            val y = (bottom - r) - d
            return PerimeterSample(x = left, y = y, inwardNx = 1f, inwardNy = 0f)
        }
        d -= straightSide

        // 4. Top-Left corner arc (180° -> 270°)
        if (d <= arcLen) {
            val frac = d / arcLen
            val angle = PI.toFloat() + frac * (0.5f * PI.toFloat())
            val cx = left + r
            val cy = top + r
            val cosA = cos(angle)
            val sinA = sin(angle)
            return PerimeterSample(
                x = cx + r * cosA,
                y = cy + r * sinA,
                inwardNx = -cosA,
                inwardNy = -sinA
            )
        }
        d -= arcLen

        // 5. Top edge (left to right)
        if (d <= straightTop) {
            val x = (left + r) + d
            return PerimeterSample(x = x, y = top, inwardNx = 0f, inwardNy = 1f)
        }
        d -= straightTop

        // 6. Top-Right corner arc (270° -> 360°)
        if (d <= arcLen) {
            val frac = d / arcLen
            val angle = (1.5f * PI.toFloat()) + frac * (0.5f * PI.toFloat())
            val cx = right - r
            val cy = top + r
            val cosA = cos(angle)
            val sinA = sin(angle)
            return PerimeterSample(
                x = cx + r * cosA,
                y = cy + r * sinA,
                inwardNx = -cosA,
                inwardNy = -sinA
            )
        }
        d -= arcLen

        // 7. Right edge (top to bottom)
        if (d <= straightSide) {
            val y = (top + r) + d
            return PerimeterSample(x = right, y = y, inwardNx = -1f, inwardNy = 0f)
        }
        d -= straightSide

        // 8. Bottom-Right corner arc (0° -> 90°)
        if (d <= arcLen) {
            val frac = d / arcLen
            val angle = frac * (0.5f * PI.toFloat())
            val cx = right - r
            val cy = bottom - r
            val cosA = cos(angle)
            val sinA = sin(angle)
            return PerimeterSample(
                x = cx + r * cosA,
                y = cy + r * sinA,
                inwardNx = -cosA,
                inwardNy = -sinA
            )
        }
        d -= arcLen

        // 9. Bottom-Right corner end back to Bottom-Center
        val x = (right - r) - d.coerceIn(0f, straightBottomHalf)
        return PerimeterSample(x = x, y = bottom, inwardNx = 0f, inwardNy = -1f)
    }

    /**
     * Vertical envelope weight for Layer 3 perimeter blobs:
     * Strongest at the bottom edge (`1.0f`) and rising on the left and right edges
     * to about 40% of the height from the bottom (`y >= 0.60 * h`), softer above that.
     */
    fun bottomAndLowerSidesEnvelope(y: Float, height: Float, isFullOrbitState: Boolean): Float {
        if (height <= 1f) return 1f
        val normY = (y / height).coerceIn(0f, 1f) // 0 = top, 1 = bottom
        return if (isFullOrbitState) {
            // During Thinking or Comet launch, blobs stay vibrant all around while still richest at bottom
            (0.58f + 0.42f * normY).coerceIn(0.58f, 1f)
        } else {
            // Strongest at bottom (normY = 1.0 -> 1.0) and lower 40% of height (normY in 0.60..1.0 -> 0.55..1.0)
            when {
                normY >= 0.60f -> {
                    val t = ((normY - 0.60f) / 0.40f).coerceIn(0f, 1f)
                    0.52f + 0.48f * (t * t * (3f - 2f * t))
                }
                else -> {
                    val t = (normY / 0.60f).coerceIn(0f, 1f)
                    0.18f + 0.34f * (t * t)
                }
            }
        }
    }
}

/**
 * PART A & C (Android 13+ / API 33+):
 * AGSL RuntimeShader for:
 * 1) Aurora Edge Light + Edge Watercolor Bleed (30-60dp inward pastel wash with organic domain-warped fbm edges)
 * 2) Card Interior Watercolor Wash (domain-warped fbm noise, pigment rims, paper grain, 20s slow drift loop)
 * 3) Liquid Ripple distortion
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object SparkAgslShaders {
    // Domain-warped FBM Watercolor Wash shader (Part C)
    // Renders pastel pigments (rose #FFC8DD, peach #FFD6A5, lavender #CDB4FF, sky #A2D2FF, mint #B9FBC0)
    // with irregular organic edges, slightly darker pigment rims where color bleeds, paper grain, and 20s loop.
    private const val AGSL_WATERCOLOR_WASH_SRC = """
        uniform float2 uResolution;
        uniform float uTimeSec;
        uniform float uAlpha;

        float hash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float noise2D(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float fbm(float2 p) {
            float v = 0.0;
            float amp = 0.5;
            for (int i = 0; i < 3; i++) {
                v += amp * noise2D(p);
                p = p * 2.03 + float2(1.7, 9.2);
                amp *= 0.5;
            }
            return v;
        }

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
            // 20s slow continuous drift loop
            float phase = (uTimeSec / 20.0) * 6.2831853;
            float2 drift = float2(cos(phase) * 0.45, sin(phase) * 0.35);

            // Domain-warped fbm coordinates
            float2 q = float2(
                fbm(uv * 2.6 + drift),
                fbm(uv * 2.6 + drift + float2(5.2, 1.3))
            );
            float warp = fbm(uv * 3.0 + 1.8 * q - drift * 0.6);

            // Pastel pigments (Rose, Peach, Lavender, Sky, Mint)
            half3 rose = half3(1.000, 0.784, 0.867);
            half3 peach = half3(1.000, 0.839, 0.647);
            half3 lavender = half3(0.804, 0.706, 1.000);
            half3 sky = half3(0.635, 0.824, 1.000);
            half3 mint = half3(0.725, 0.984, 0.753);

            float t1 = clamp(q.x * 1.25, 0.0, 1.0);
            float t2 = clamp(q.y * 1.25, 0.0, 1.0);
            float t3 = clamp(warp * 1.3, 0.0, 1.0);

            half3 mixA = mix(rose, peach, half(t1));
            half3 mixB = mix(lavender, sky, half(t2));
            half3 basePigment = mix(mixA, mixB, half(t3));
            basePigment = mix(basePigment, mint, half(clamp((warp - 0.52) * 2.1, 0.0, 0.65)));

            // Organic wash mask + slightly darker pigment rim where the wash bleeds
            float washField = smoothstep(0.24, 0.68, warp);
            float rimBand = smoothstep(0.32, 0.46, warp) * (1.0 - smoothstep(0.46, 0.62, warp));
            // Darken pigment slightly along the wet rim
            half3 rimDarkened = basePigment * half(1.0 - 0.16 * rimBand);

            // Fine paper granulation
            float grain = (hash21(fragCoord * 0.5) - 0.5) * 0.06;
            half finalAlpha = half(clamp((washField * 0.85 + rimBand * 0.35 + grain) * uAlpha, 0.0, 1.0));

            // Premultiplied output (never darkens toward black)
            return half4(rimDarkened * finalAlpha, finalAlpha);
        }
    """

    // Edge Aurora + Edge Watercolor Bleed AGSL Shader (Part A & Part C)
    private const val AGSL_EDGE_AURORA_BLEED_SRC = """
        uniform float2 uResolution;
        uniform float uCornerRadius;
        uniform float uBleedDepthPx;
        uniform float uTimeSec;
        uniform float uIntensity;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.12);
            return fract(p.x * p.y);
        }

        float noise2D(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x),
                mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x),
                u.y
            );
        }

        float sdRoundBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + r;
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 fragCoord) {
            float2 halfRes = uResolution * 0.5;
            float2 p = fragCoord - halfRes;
            float distToEdge = -sdRoundBox(p, halfRes, uCornerRadius);
            if (distToEdge < 0.0 || distToEdge > uBleedDepthPx * 1.45) {
                return half4(0.0);
            }

            float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
            float phase = (uTimeSec / 20.0) * 6.2831853;
            float n1 = noise2D(uv * 5.5 + float2(cos(phase), sin(phase)) * 0.8);
            float n2 = noise2D(uv * 11.0 - float2(sin(phase), cos(phase)) * 0.6);
            float organic = n1 * 0.68 + n2 * 0.32;

            // Organic bleed extent 30..60dp inward
            float dynamicDepth = uBleedDepthPx * (0.55 + 0.65 * organic);
            float normDist = clamp(distToEdge / max(dynamicDepth, 1.0), 0.0, 1.0);
            float washFalloff = (1.0 - normDist) * (1.0 - normDist);

            // Slightly darker/richer pigment rim right at the organic outer boundary (normDist ~ 0.68..0.92)
            float rim = smoothstep(0.55, 0.78, normDist) * (1.0 - smoothstep(0.78, 0.98, normDist));

            // Pastel pigments cycled around perimeter
            half3 rose = half3(1.000, 0.784, 0.867);
            half3 peach = half3(1.000, 0.839, 0.647);
            half3 lavender = half3(0.804, 0.706, 1.000);
            half3 sky = half3(0.635, 0.824, 1.000);
            half3 mint = half3(0.725, 0.984, 0.753);

            float angle01 = fract(atan(p.y, p.x) / 6.2831853 + 0.5 + uTimeSec * 0.03);
            half3 pigment = mix(
                mix(rose, peach, half(clamp(angle01 * 2.5, 0.0, 1.0))),
                mix(lavender, mix(sky, mint, half(organic)), half(clamp((angle01 - 0.35) * 2.0, 0.0, 1.0))),
                half(smoothstep(0.25, 0.85, angle01))
            );
            pigment = pigment * half(1.0 - 0.12 * rim);

            half a = half(clamp((washFalloff * 0.26 + rim * 0.09) * uIntensity, 0.0, 0.42));
            return half4(pigment * a, a);
        }
    """

    private var cachedWashShader: RuntimeShader? = null
    private val washShaderPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    private var cachedEdgeBleedShader: RuntimeShader? = null
    private val edgeBleedPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    fun obtainWatercolorWashPaintOrNull(
        widthPx: Float,
        heightPx: Float,
        timeSec: Float,
        alpha: Float
    ): Paint? {
        if (widthPx <= 2f || heightPx <= 2f || alpha <= 0.002f) return null
        return try {
            val shader = cachedWashShader ?: RuntimeShader(AGSL_WATERCOLOR_WASH_SRC).also {
                cachedWashShader = it
            }
            shader.setFloatUniform("uResolution", widthPx, heightPx)
            shader.setFloatUniform("uTimeSec", timeSec)
            shader.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
            washShaderPaint.shader = shader
            washShaderPaint
        } catch (_: Throwable) {
            null
        }
    }

    fun obtainEdgeBleedPaintOrNull(
        widthPx: Float,
        heightPx: Float,
        cornerRadiusPx: Float,
        bleedDepthPx: Float,
        timeSec: Float,
        intensity: Float
    ): Paint? {
        if (widthPx <= 2f || heightPx <= 2f || intensity <= 0.005f) return null
        return try {
            val shader = cachedEdgeBleedShader ?: RuntimeShader(AGSL_EDGE_AURORA_BLEED_SRC).also {
                cachedEdgeBleedShader = it
            }
            shader.setFloatUniform("uResolution", widthPx, heightPx)
            shader.setFloatUniform("uCornerRadius", cornerRadiusPx)
            shader.setFloatUniform("uBleedDepthPx", bleedDepthPx)
            shader.setFloatUniform("uTimeSec", timeSec)
            shader.setFloatUniform("uIntensity", intensity.coerceIn(0f, 1f))
            edgeBleedPaint.shader = shader
            edgeBleedPaint
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * PART A, C, D:
 * Aurora Edge Light (brighter than iOS) + Edge Watercolor Bleed.
 *
 * - Single Canvas pass with `CompositingStrategy.Offscreen` and additive/screen blending
 *   (`BlendMode.Plus` / `BlendMode.Screen`) so the light brightens what is behind it and never darkens it.
 * - Zero gradients fade to `Color.Transparent` (transparent black); every gradient fades to the
 *   SAME color with `alpha = 0f`.
 * - Follows real `ScreenShape` corner radii.
 * - Layers:
 *   (0) Edge Watercolor Bleed: pastel wash with organic edges spreading 30-60dp inward behind the aurora core.
 *   (1) Bright 2dp core line with rotating sweep gradient.
 *   (2) Soft falloff of 3 stacked strokes (8dp, 20dp, and 44dp at alpha 0.5, 0.25, and 0.12).
 *   (3) 5 large soft color blobs (radial gradients, 90-140dp radius) traveling along the perimeter at
 *       different speeds, strongest at the bottom edge and rising on the left and right edges to ~40% height
 *       (2 blobs only on low-end devices).
 *   (4) Spray of 40-60 tiny glowing dots drifting inward from the edge with random twinkle + fine noise
 *       dither (tiled noise bitmap at 4% alpha) so there is no banding.
 */
@Composable
fun SparkEdgeWaterRippleCanvas(
    visualState: SparkVisualState,
    screenShape: ScreenShape,
    rippleController: RippleController,
    launchSessionId: Int,
    cardCenterOffset: Offset,
    isHidden: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduceMotion = rememberIsReduceMotion()
    val isBatterySaver = remember(context, launchSessionId) {
        UiPrefs.isSystemBatterySaver(context)
    }
    val isStaticLowPowerMode = isReduceMotion || isBatterySaver
    val isLowEndDevice = remember(context) {
        EdgeLightTimelineMath.isLowEndDevice(context)
    }

    // Single warm red pulse for Error state
    val errorEdgePulse = remember { Animatable(0f) }
    LaunchedEffect(visualState.errorTick, visualState.orbState == OrbState.Error) {
        if (visualState.orbState == OrbState.Error || visualState.errorTick > 0) {
            errorEdgePulse.snapTo(1f)
            errorEdgePulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        }
    }

    var launchStartUptimeMs by remember(launchSessionId) {
        mutableLongStateOf(SystemClock.uptimeMillis())
    }
    var idleStateStartUptimeMs by remember(launchSessionId) {
        mutableLongStateOf(SystemClock.uptimeMillis())
    }
    var frameUptimeMs by remember {
        mutableLongStateOf(SystemClock.uptimeMillis())
    }
    var smoothedBrightness by remember(launchSessionId) {
        mutableFloatStateOf(0f)
    }
    var isClockPaused by remember { mutableStateOf(false) }

    val uiPrefsState by UiPrefs.stateFlow.collectAsState()
    val isFullPreset = uiPrefsState.edgeLightPreset.equals("full", ignoreCase = true)
    val isEffectDisabled = isStaticLowPowerMode ||
        uiPrefsState.batteryFriendlyMode ||
        uiPrefsState.animationIntensity == "off"

    val sprayPool = remember { SprayDotPool(count = 48) }

    LaunchedEffect(visualState.orbState, launchSessionId) {
        val now = SystemClock.uptimeMillis()
        idleStateStartUptimeMs = now
        isClockPaused = false
    }

    // Single 60fps frame clock that pauses after 5s idle or when hidden or in reduceMotion/batterySaver
    LaunchedEffect(
        launchSessionId,
        visualState.orbState,
        rippleController.wakeupTick,
        isHidden,
        isEffectDisabled
    ) {
        if (isHidden || isEffectDisabled) {
            isClockPaused = true
            return@LaunchedEffect
        }
        isClockPaused = false
        var prevFrameMs = SystemClock.uptimeMillis()
        while (true) {
            withInfiniteAnimationFrameMillis {
                val now = SystemClock.uptimeMillis()
                val dtMs = (now - prevFrameMs).coerceIn(1L, 48L).toFloat()
                prevFrameMs = now
                frameUptimeMs = now

                val elapsedSinceLaunch = (now - launchStartUptimeMs).coerceAtLeast(0L)
                val rawSpec = EdgeLightTimelineMath.computeEdgeLightSpec(
                    elapsedSinceLaunchMs = elapsedSinceLaunch,
                    visualState = visualState,
                    errorPulse01 = errorEdgePulse.value
                )
                smoothedBrightness = EdgeLightTimelineMath.smoothBrightness(
                    current = smoothedBrightness,
                    target = rawSpec.intensity,
                    dtMs = dtMs
                )

                val idleDuration = if (visualState.orbState == OrbState.Idle) {
                    (now - idleStateStartUptimeMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                val activeRipples = rippleController.hasActiveRipples(now)
                if (EdgeLightTimelineMath.shouldPauseFrameClock(
                        idleDurationMs = idleDuration,
                        orbState = visualState.orbState,
                        hasActiveRipples = activeRipples,
                        isHidden = isHidden,
                        isLowPowerOrReduceMotion = isStaticLowPowerMode
                    )
                ) {
                    isClockPaused = true
                }
            }
            if (isClockPaused) {
                break
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // Offscreen compositing layer so BlendMode.Plus / BlendMode.Screen brightens and never darkens
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val tlPx = screenShape.topLeftRadius.toPx().coerceAtLeast(16f)
                val trPx = screenShape.topRightRadius.toPx().coerceAtLeast(16f)
                val blPx = screenShape.bottomLeftRadius.toPx().coerceAtLeast(16f)
                val brPx = screenShape.bottomRightRadius.toPx().coerceAtLeast(16f)
                val avgCornerPx = (tlPx + trPx + blPx + brPx) * 0.25f

                // Perimeter RoundRect path following real ScreenShape corners
                val insetPx = 1.dp.toPx()
                val perimeterPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            rect = Rect(
                                insetPx,
                                insetPx,
                                (w - insetPx).coerceAtLeast(insetPx + 1f),
                                (h - insetPx).coerceAtLeast(insetPx + 1f)
                            ),
                            topLeft = CornerRadius(tlPx, tlPx),
                            topRight = CornerRadius(trPx, trPx),
                            bottomRight = CornerRadius(brPx, brPx),
                            bottomLeft = CornerRadius(blPx, blPx)
                        )
                    )
                }

                // Stroke widths:
                // Light preset (default): 2dp rotating sweep ring + 2 soft strokes (8dp, 20dp) + 3 soft blobs
                // Full preset: adds 44dp stroke, 5 blobs, AGSL bleed, and spray particles
                val coreStrokePx = EdgeLightTimelineMath.CORE_STROKE_DP.dp.toPx()
                val falloff8Px = EdgeLightTimelineMath.FALLOFF_1_DP.dp.toPx()
                val falloff20Px = EdgeLightTimelineMath.FALLOFF_2_DP.dp.toPx()
                val falloff44Px = EdgeLightTimelineMath.FALLOFF_3_DP.dp.toPx()

                val edgeBleed36Px = 36.dp.toPx()
                val edgeBleed54Px = 54.dp.toPx()

                val blobRadiiPx = floatArrayOf(
                    94.dp.toPx(),
                    108.dp.toPx(),
                    120.dp.toPx(),
                    132.dp.toPx(),
                    140.dp.toPx()
                )
                val blobSpeeds = floatArrayOf(0.065f, -0.052f, 0.082f, -0.071f, 0.044f)
                val blobBaseOffsets = floatArrayOf(0.00f, 0.14f, 0.86f, 0.24f, 0.76f)

                val dp1Px = 1.dp.toPx()

                fun sampleRotatedSweepColors(
                    paletteColors: List<Color>,
                    phase: Float,
                    alphaScale: Float,
                    samples: Int = 24
                ): List<Color> {
                    val count = paletteColors.size.coerceAtLeast(1)
                    val clampedAlpha = alphaScale.coerceIn(0f, 1f)
                    return List(samples + 1) { index ->
                        val rawFraction = (index.toFloat() / samples.toFloat() - phase).mod(1f)
                        val f = if (rawFraction < 0f) rawFraction + 1f else rawFraction
                        val scaled = f * count
                        val idx0 = scaled.toInt() % count
                        val idx1 = (idx0 + 1) % count
                        val localT = scaled - scaled.toInt()
                        val blended = lerp(paletteColors[idx0], paletteColors[idx1], localT)
                        blended.copy(alpha = clampedAlpha)
                    }
                }

                onDrawBehind {
                    if (isHidden || w <= 2f || h <= 2f) return@onDrawBehind

                    val now = frameUptimeMs
                    val elapsedMs = (now - launchStartUptimeMs).coerceAtLeast(0L)
                    val timeSec = if (isStaticLowPowerMode) 0f else (elapsedMs.toFloat() / 1000f)

                    val spec = EdgeLightTimelineMath.computeEdgeLightSpec(
                        elapsedSinceLaunchMs = elapsedMs,
                        visualState = visualState,
                        errorPulse01 = errorEdgePulse.value
                    )

                    val effectiveIntensity = if (isStaticLowPowerMode) {
                        EdgeLightTimelineMath.STATIC_REDUCE_MOTION_ALPHA
                    } else {
                        max(smoothedBrightness, spec.intensity * 0.88f).coerceIn(0.08f, 1f)
                    }

                    val thickMult = if (isStaticLowPowerMode) 1f else spec.thicknessMultiplier.coerceIn(0.9f, 1.55f)

                    // Active RGB palette hues (4-6 bright colors; warm red pulse on Error)
                    val activeHues = when {
                        spec.isErrorRedPulse -> listOf(
                            Color(0xFFFF4D4D),
                            Color(0xFFFF7A59),
                            Color(0xFFFF5252),
                            Color(0xFFFF9F43),
                            Color(0xFFFF4D4D)
                        )
                        spec.orbState == OrbState.Thinking -> {
                            val base = visualState.palette.colors.ifEmpty { SparkEdgePalette.SPECTRUM.colors }
                            base + SparkEdgePalette.SPECTRUM.colors.take(3)
                        }
                        else -> visualState.palette.colors.ifEmpty { SparkEdgePalette.SPECTRUM.colors }
                    }

                    val phase = when {
                        isStaticLowPowerMode -> 0.12f
                        spec.answeringWaveAngleDeg != null -> (spec.answeringWaveAngleDeg / 360f).mod(1f)
                        spec.orbState == OrbState.Thinking -> (timeSec * 0.42f).mod(1f)
                        spec.orbState == OrbState.Listening -> (timeSec * 0.22f).mod(1f)
                        else -> (timeSec * 0.14f * spec.rotationSpeedMultiplier).mod(1f)
                    }

                    val screenCenter = Offset(w * 0.5f, h * 0.5f)

                    // =========================================================================
                    // FULL PRESET ONLY: AGSL Edge Bleed (Skipped in Light default preset)
                    // =========================================================================
                    if (isFullPreset) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isLowEndDevice) {
                            val bleedPaint = SparkAgslShaders.obtainEdgeBleedPaintOrNull(
                                widthPx = w,
                                heightPx = h,
                                cornerRadiusPx = avgCornerPx,
                                bleedDepthPx = edgeBleed54Px,
                                timeSec = timeSec,
                                intensity = effectiveIntensity
                            )
                            if (bleedPaint != null) {
                                drawIntoCanvas { canvas ->
                                    canvas.nativeCanvas.drawRect(0f, 0f, w, h, bleedPaint)
                                }
                            }
                        } else {
                            val pastelSweep = sampleRotatedSweepColors(
                                paletteColors = SparkWatercolorPigments.ALL,
                                phase = (timeSec / 20f).mod(1f),
                                alphaScale = (0.20f * effectiveIntensity).coerceIn(0f, 0.28f),
                                samples = 20
                            )
                            drawPath(
                                path = perimeterPath,
                                brush = Brush.sweepGradient(pastelSweep, screenCenter),
                                style = Stroke(
                                    width = edgeBleed36Px * 2f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                ),
                                blendMode = BlendMode.Screen
                            )
                        }
                    }

                    // =========================================================================
                    // SOFT BLOBS ON THE SCREEN EDGE (Light default: 3 soft blobs; Full: 5)
                    // Additive blending (BlendMode.Plus), fading to same RGB color with alpha 0.
                    // =========================================================================
                    val blobCount = when {
                        isLowEndDevice -> 2
                        isFullPreset -> 5
                        else -> 3
                    }
                    val isFullOrbit = spec.orbState == OrbState.Thinking || spec.cometProgress01 != null
                    for (bIdx in 0 until blobCount) {
                        val speed = blobSpeeds[bIdx] * spec.rotationSpeedMultiplier
                        val rawS = if (isStaticLowPowerMode) {
                            blobBaseOffsets[bIdx]
                        } else if (isFullOrbit) {
                            (blobBaseOffsets[bIdx] + timeSec * speed * 1.6f).mod(1f)
                        } else {
                            val swing = sin(timeSec * (speed * 8.5f) + bIdx * 1.3f) * 0.24f
                            (blobBaseOffsets[bIdx] + swing).mod(1f)
                        }

                        val sample = ScreenPerimeterGeometry.sampleAt(
                            sInput = rawS,
                            width = w,
                            height = h,
                            cornerRadiusPx = avgCornerPx,
                            insetPx = insetPx
                        )
                        val heightWeight = ScreenPerimeterGeometry.bottomAndLowerSidesEnvelope(
                            y = sample.y,
                            height = h,
                            isFullOrbitState = isFullOrbit
                        )
                        val baseColor = activeHues[bIdx % activeHues.size]
                        val nextColor = activeHues[(bIdx + 1) % activeHues.size]
                        val blobColor = if (spec.orbState == OrbState.Thinking) {
                            val mixT = 0.5f + 0.5f * sin(timeSec * 3.2f + bIdx)
                            lerp(baseColor, nextColor, mixT)
                        } else {
                            baseColor
                        }

                        val radiusPx = blobRadiiPx[bIdx] * thickMult
                        val blobPeakAlpha = (0.42f * effectiveIntensity * heightWeight * spec.bottomBloom01)
                            .coerceIn(0f, 0.68f)

                        if (blobPeakAlpha > 0.005f) {
                            val center = Offset(sample.x, sample.y)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = sameColorRadialStops(
                                        baseColor = blobColor,
                                        peakAlpha = blobPeakAlpha,
                                        midAlphaRatio = 0.45f
                                    ),
                                    center = center,
                                    radius = radiusPx
                                ),
                                radius = radiusPx,
                                center = center,
                                blendMode = BlendMode.Plus
                            )
                        }
                    }

                    // =========================================================================
                    // SOFT STROKES ON THE SCREEN EDGE
                    // Light default: 2 soft strokes (20dp and 8dp) with additive blending.
                    // Full preset: adds the 3rd wide stroke (44dp).
                    // =========================================================================
                    if (isFullPreset) {
                        val sweep44 = sampleRotatedSweepColors(
                            paletteColors = activeHues,
                            phase = phase,
                            alphaScale = EdgeLightTimelineMath.FALLOFF_3_ALPHA * effectiveIntensity
                        )
                        drawPath(
                            path = perimeterPath,
                            brush = Brush.sweepGradient(sweep44, screenCenter),
                            style = Stroke(
                                width = falloff44Px * thickMult,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            ),
                            blendMode = BlendMode.Screen
                        )
                    }

                    val sweep20 = sampleRotatedSweepColors(
                        paletteColors = activeHues,
                        phase = phase,
                        alphaScale = EdgeLightTimelineMath.FALLOFF_2_ALPHA * effectiveIntensity
                    )
                    drawPath(
                        path = perimeterPath,
                        brush = Brush.sweepGradient(sweep20, screenCenter),
                        style = Stroke(
                            width = falloff20Px * thickMult,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        ),
                        blendMode = BlendMode.Plus
                    )

                    val sweep8 = sampleRotatedSweepColors(
                        paletteColors = activeHues,
                        phase = phase,
                        alphaScale = EdgeLightTimelineMath.FALLOFF_1_ALPHA * effectiveIntensity
                    )
                    drawPath(
                        path = perimeterPath,
                        brush = Brush.sweepGradient(sweep8, screenCenter),
                        style = Stroke(
                            width = falloff8Px * thickMult,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        ),
                        blendMode = BlendMode.Plus
                    )

                    // =========================================================================
                    // 2DP ROTATING SWEEP RING ON THE SCREEN EDGE (Additive blending)
                    // =========================================================================
                    val coreSweep = sampleRotatedSweepColors(
                        paletteColors = activeHues.map { lerp(it, Color.White, 0.28f) },
                        phase = phase,
                        alphaScale = (0.98f * effectiveIntensity).coerceIn(0f, 1f)
                    )
                    drawPath(
                        path = perimeterPath,
                        brush = Brush.sweepGradient(coreSweep, screenCenter),
                        style = Stroke(
                            width = coreStrokePx * thickMult,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        ),
                        blendMode = BlendMode.Plus
                    )

                    // =========================================================================
                    // FULL PRESET ONLY: SPRAY PARTICLES & NOISE DITHER (No spray in Light preset)
                    // =========================================================================
                    if (isFullPreset && !isStaticLowPowerMode && !isLowEndDevice) {
                        val sprayMasterAlpha = (spec.sprayIntensity01 * effectiveIntensity).coerceIn(0f, 1f)
                        if (sprayMasterAlpha > 0.02f) {
                            for (i in 0 until sprayPool.count) {
                                val driftCycle = (timeSec * sprayPool.driftSpeed[i] + sprayPool.phaseOffset[i]).mod(1f)
                                val inwardDistPx = driftCycle * sprayPool.maxInwardDp[i] * dp1Px
                                val pt = ScreenPerimeterGeometry.sampleAt(
                                    sInput = sprayPool.perimeterS[i],
                                    width = w,
                                    height = h,
                                    cornerRadiusPx = avgCornerPx,
                                    insetPx = insetPx
                                )
                                val dotX = pt.x + pt.inwardNx * inwardDistPx
                                val dotY = pt.y + pt.inwardNy * inwardDistPx

                                val twinkle = 0.5f + 0.5f * sin(
                                    timeSec * 2f * PI.toFloat() * sprayPool.twinkleHz[i] + sprayPool.phaseOffset[i]
                                )
                                val lifeEnvelope = sin(driftCycle * PI.toFloat()).coerceIn(0f, 1f)
                                val dotAlpha = (0.72f * sprayMasterAlpha * twinkle * lifeEnvelope).coerceIn(0f, 0.85f)

                                if (dotAlpha > 0.02f) {
                                    val dotColor = lerp(
                                        activeHues[sprayPool.colorIndex[i] % activeHues.size],
                                        Color.White,
                                        0.38f
                                    )
                                    val dotRadiusPx = sprayPool.dotRadiusDp[i] * dp1Px * (0.85f + 0.35f * twinkle)
                                    val dotCenter = Offset(dotX, dotY)
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = sameColorRadialStops(
                                                baseColor = dotColor,
                                                peakAlpha = dotAlpha,
                                                midAlphaRatio = 0.50f
                                            ),
                                            center = dotCenter,
                                            radius = dotRadiusPx * 2.2f
                                        ),
                                        radius = dotRadiusPx * 2.2f,
                                        center = dotCenter,
                                        blendMode = BlendMode.Plus
                                    )
                                }
                            }
                        }

                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawRect(0f, 0f, w, h, SparkNoiseDitherCache.fineNoisePaint)
                        }
                    }

                    // =========================================================================
                    // LIQUID RIPPLES (open & send concentric light rings, fading to same RGB alpha 0)
                    // =========================================================================
                    if (!isStaticLowPowerMode) {
                        val rippleMaxR = max(w, h) * 0.42f
                        for (b in 0 until rippleController.maxBursts) {
                            val ageMs = now - rippleController.startUptimeMs[b]
                            val strength = rippleController.burstStrength[b]
                            if (ageMs in 0L..RippleController.RIPPLE_DURATION_MS && strength > 0f) {
                                val progress = (ageMs.toFloat() / RippleController.RIPPLE_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                                val ox = rippleController.originX[b].let {
                                    if (it.isNaN()) {
                                        if (cardCenterOffset != Offset.Unspecified) cardCenterOffset.x else w * 0.5f
                                    } else it
                                }
                                val oy = rippleController.originY[b].let {
                                    if (it.isNaN()) {
                                        if (cardCenterOffset != Offset.Unspecified) cardCenterOffset.y else h * 0.82f
                                    } else it
                                }
                                val origin = Offset(ox, oy)
                                val ringColor = activeHues[b % activeHues.size]
                                for (rIdx in 0 until RippleController.RINGS_PER_BURST) {
                                    val ringProgress = (progress - rIdx * 0.11f).coerceIn(0f, 1f)
                                    if (ringProgress > 0f && ringProgress < 1f) {
                                        val ease = 1f - (1f - ringProgress) * (1f - ringProgress)
                                        val radius = 24.dp.toPx() + ease * rippleMaxR * (0.65f + 0.35f * strength)
                                        val alpha = (1f - ringProgress) * (1f - ringProgress) * 0.28f * strength
                                        val strokeW = (2.4.dp.toPx() * (1f - 0.65f * ringProgress)).coerceAtLeast(0.8f)
                                        drawCircle(
                                            color = ringColor.copy(alpha = alpha.coerceIn(0f, 0.45f)),
                                            radius = radius,
                                            center = origin,
                                            style = Stroke(width = strokeW),
                                            blendMode = BlendMode.Plus
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .testTag("spark_edge_water_ripple_canvas")
    )
}

/**
 * PART B: CHAT OUTER AURA (24-32dp falloff)
 * Around the card: an outer aura (24-32dp falloff) in the same palette that flows with
 * the edge light and brightens while listening. Fades every color to the SAME color with alpha 0.
 */
@Composable
fun SparkCardOuterAura(
    visualState: SparkVisualState,
    cardCornerRadius: Dp,
    auraFalloffDp: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val isReduceMotion = rememberIsReduceMotion()
    var timeSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isReduceMotion, visualState.orbState) {
        if (isReduceMotion) return@LaunchedEffect
        val startMs = SystemClock.uptimeMillis()
        while (true) {
            withInfiniteAnimationFrameMillis {
                val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L)
                timeSec = elapsed.toFloat() / 1000f
            }
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val cornerPx = cardCornerRadius.toPx()
                val falloffPx = auraFalloffDp.toPx().coerceIn(24.dp.toPx(), 32.dp.toPx())
                val stroke1Px = falloffPx * 0.42f
                val stroke2Px = falloffPx * 0.85f
                val stroke3Px = falloffPx * 1.35f

                val cardRectPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            rect = Rect(0f, 0f, size.width, size.height),
                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                        )
                    )
                }

                onDrawBehind {
                    if (size.width <= 2f || size.height <= 2f) return@onDrawBehind
                    val paletteColors = visualState.palette.colors.ifEmpty { SparkEdgePalette.SPECTRUM.colors }
                    val level = visualState.level.coerceIn(0f, 1f)
                    val baseAuraAlpha = when (visualState.orbState) {
                        OrbState.Listening -> (0.38f + 0.36f * level).coerceIn(0.38f, 0.74f)
                        OrbState.Thinking -> 0.48f
                        OrbState.Answering -> 0.40f
                        OrbState.Error -> 0.52f
                        OrbState.Idle -> if (isReduceMotion) 0.22f else 0.28f
                    }

                    val phase = if (isReduceMotion) 0f else (timeSec * 0.16f).mod(1f)
                    val count = paletteColors.size
                    val shifted = List(16) { idx ->
                        val f = ((idx.toFloat() / 15f) - phase).mod(1f).let { if (it < 0f) it + 1f else it }
                        val scaled = f * count
                        val i0 = scaled.toInt() % count
                        val i1 = (i0 + 1) % count
                        lerp(paletteColors[i0], paletteColors[i1], scaled - scaled.toInt())
                    }
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)

                    // Outer 32dp soft aura halo
                    drawPath(
                        path = cardRectPath,
                        brush = Brush.sweepGradient(
                            shifted.map { it.copy(alpha = (baseAuraAlpha * 0.22f).coerceIn(0f, 1f)) },
                            center = center
                        ),
                        style = Stroke(width = stroke3Px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = BlendMode.Screen
                    )
                    // Mid 20dp aura halo
                    drawPath(
                        path = cardRectPath,
                        brush = Brush.sweepGradient(
                            shifted.map { it.copy(alpha = (baseAuraAlpha * 0.40f).coerceIn(0f, 1f)) },
                            center = center
                        ),
                        style = Stroke(width = stroke2Px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = BlendMode.Plus
                    )
                    // Inner 10dp luminous rim
                    drawPath(
                        path = cardRectPath,
                        brush = Brush.sweepGradient(
                            shifted.map { it.copy(alpha = (baseAuraAlpha * 0.62f).coerceIn(0f, 1f)) },
                            center = center
                        ),
                        style = Stroke(width = stroke1Px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = BlendMode.Plus
                    )
                }
            }
            .testTag("spark_card_outer_aura")
    )
}

/**
 * PART C: WATERCOLOR WASH (white theme, inside the card behind text at 10-16% alpha)
 * - Pastel pigments: rose #FFC8DD, peach #FFD6A5, lavender #CDB4FF, sky #A2D2FF, mint #B9FBC0.
 * - Look: soft washes with irregular organic edges and slightly darker pigment rims where the
 *   color bleeds, paper grain, and a slow drift (20s loop).
 * - Implementation: AGSL with domain-warped fbm noise for the wash edges and granulation on API 33+;
 *   fallback: 4-5 blurred/soft blobs drawn from smoothed random organic polygon paths plus a
 *   tiled paper-grain bitmap.
 */
@Composable
fun SparkCardWatercolorWash(
    washAlpha: Float = 0.13f,
    isStaticMode: Boolean = false,
    cardShape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduceMotion = rememberIsReduceMotion()
    val isBatterySaver = remember(context) { UiPrefs.isSystemBatterySaver(context) }
    val staticWash = isStaticMode || isReduceMotion || isBatterySaver

    // Coerce alpha strictly into 10-16% (0.10f..0.16f) per Part B & C so text contrast is always AA
    val targetAlpha = washAlpha.coerceIn(0.10f, 0.16f)

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(staticWash) {
        if (staticWash) return@LaunchedEffect
        val startMs = SystemClock.uptimeMillis()
        while (true) {
            withInfiniteAnimationFrameMillis {
                val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L)
                // 20s continuous loop
                timeSec = (elapsed % EdgeLightTimelineMath.WATERCOLOR_LOOP_MS).toFloat() / 1000f
            }
        }
    }

    val organicBlobPaths = remember { Array(5) { Path() } }

    Box(
        modifier = modifier
            .clip(cardShape)
            .drawWithCache {
                val w = size.width
                val h = size.height

                val outline = cardShape.createOutline(size, layoutDirection, this)
                val cardPath = when (outline) {
                    is androidx.compose.ui.graphics.Outline.Generic -> outline.path
                    is androidx.compose.ui.graphics.Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
                    is androidx.compose.ui.graphics.Outline.Rectangle -> Path().apply { addRect(outline.rect) }
                }

                onDrawBehind {
                    if (w <= 2f || h <= 2f) return@onDrawBehind

                    val currentSec = if (staticWash) 2.5f else timeSec

                    // 1. Try AGSL domain-warped FBM watercolor shader on Android 13+ (API 33+)
                    var drawnWithAgsl = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val paint = SparkAgslShaders.obtainWatercolorWashPaintOrNull(
                            widthPx = w,
                            heightPx = h,
                            timeSec = currentSec,
                            alpha = targetAlpha
                        )
                        if (paint != null) {
                            drawIntoCanvas { canvas ->
                                canvas.save()
                                canvas.clipPath(cardPath)
                                canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
                                canvas.restore()
                            }
                            drawnWithAgsl = true
                        }
                    }

                    // 2. Fallback (or subtle organic pigment rim reinforcement):
                    // 5 smoothed random organic polygon paths + slightly darker pigment rims + tiled paper grain
                    if (!drawnWithAgsl) {
                        drawIntoCanvas { canvas ->
                            canvas.save()
                            canvas.clipPath(cardPath)
                        }
                        drawFallbackOrganicWatercolorBlobs(
                            width = w,
                            height = h,
                            timeSec = currentSec,
                            washAlpha = targetAlpha,
                            reusablePaths = organicBlobPaths
                        )
                        drawIntoCanvas { canvas ->
                            canvas.restore()
                        }
                    }

                    // Paper grain texture overlay (strictly clipped to cardPath)
                    drawIntoCanvas { canvas ->
                        canvas.save()
                        canvas.clipPath(cardPath)
                        canvas.nativeCanvas.drawRect(0f, 0f, w, h, SparkNoiseDitherCache.paperGrainPaint)
                        canvas.restore()
                    }
                }
            }
            .testTag("spark_card_watercolor_wash")
    )
}

private fun DrawScope.drawFallbackOrganicWatercolorBlobs(
    width: Float,
    height: Float,
    timeSec: Float,
    washAlpha: Float,
    reusablePaths: Array<Path>
) {
    val pigments = SparkWatercolorPigments.ALL
    val loopPhase = (timeSec / 20f) * (2f * PI.toFloat())
    val baseCentersX = floatArrayOf(0.18f, 0.48f, 0.82f, 0.30f, 0.72f)
    val baseCentersY = floatArrayOf(0.28f, 0.68f, 0.32f, 0.78f, 0.62f)
    val baseRadiiRatio = floatArrayOf(0.36f, 0.42f, 0.38f, 0.34f, 0.40f)
    val baseRadius = max(width, height)

    val vertexCount = 10
    val vx = FloatArray(vertexCount)
    val vy = FloatArray(vertexCount)

    for (i in 0 until 5) {
        val pigment = pigments[i % pigments.size]
        val rimColor = SparkWatercolorPigments.pigmentRimColor(pigment)

        val cx = width * (baseCentersX[i] + 0.08f * cos(loopPhase + i * 1.2f))
        val cy = height * (baseCentersY[i] + 0.07f * sin(loopPhase * 0.9f + i * 1.7f))
        val rBase = baseRadius * baseRadiiRatio[i]

        for (v in 0 until vertexCount) {
            val angle = (v.toFloat() / vertexCount.toFloat()) * (2f * PI.toFloat())
            val wobble = 1.0f +
                0.18f * sin(angle * 3f + loopPhase + i * 0.9f) +
                0.11f * cos(angle * 4f - loopPhase * 0.8f + i * 2.1f)
            val r = rBase * wobble
            vx[v] = cx + r * cos(angle)
            vy[v] = cy + r * sin(angle)
        }

        val path = reusablePaths[i]
        path.reset()
        val firstMidX = (vx[vertexCount - 1] + vx[0]) * 0.5f
        val firstMidY = (vy[vertexCount - 1] + vy[0]) * 0.5f
        path.moveTo(firstMidX, firstMidY)
        for (v in 0 until vertexCount) {
            val next = (v + 1) % vertexCount
            val midX = (vx[v] + vx[next]) * 0.5f
            val midY = (vy[v] + vy[next]) * 0.5f
            path.quadraticTo(vx[v], vy[v], midX, midY)
        }
        path.close()

        val center = Offset(cx, cy)
        // Soft pastel wash interior fading to SAME pigment with alpha 0 (never black)
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colors = listOf(
                    pigment.copy(alpha = (washAlpha * 0.95f).coerceIn(0f, 1f)),
                    pigment.copy(alpha = (washAlpha * 0.72f).coerceIn(0f, 1f)),
                    pigment.copy(alpha = 0f)
                ),
                center = center,
                radius = rBase * 1.25f
            )
        )

        // Slightly darker pigment rim where the wet watercolor bleeds along the organic edge
        drawPath(
            path = path,
            color = rimColor.copy(alpha = (washAlpha * 0.55f).coerceIn(0f, 1f)),
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * First-Run Intro Banner ("Spark Everywhere")
 */
@Composable
fun SparkEverywhereIntroBanner(
    visible: Boolean,
    visualState: SparkVisualState,
    cardFillColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    onAskMiniChipClick: () -> Unit,
    onSnapMiniChipClick: () -> Unit,
    onLiveMiniChipClick: () -> Unit,
    onDismissIntro: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> -fullHeight - 40 },
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 240)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> -fullHeight - 40 },
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180)),
        modifier = modifier
    ) {
        val c1 = visualState.palette.colors.getOrElse(0) { Color(0xFF36D1FF) }
        val c2 = visualState.palette.colors.getOrElse(1) { Color(0xFF3B82F6) }

        val bannerShape = RoundedCornerShape(24.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 16.dp)
                .surface(
                    shape = bannerShape,
                    fill = cardFillColor,
                    border = BorderStroke(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.88f),
                                c1.copy(alpha = 0.36f),
                                Color.White.copy(alpha = 0.25f)
                            )
                        )
                    ),
                    shadowElevation = 10.dp
                )
                .clickable(enabled = true, onClick = {})
                .testTag("spark_everywhere_intro_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SparkReactiveOrb(
                            visualState = visualState,
                            size = 20.dp
                        )
                        Text(
                            text = "Spark Everywhere",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = textColor
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0B0B0F).copy(alpha = 0.06f))
                            .clickable(onClick = onDismissIntro)
                            .testTag("everywhere_intro_close"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss intro",
                            tint = secondaryTextColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Hold the power button anywhere to ask about your screen, snap it, or go Live and talk while Spark watches.",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = secondaryTextColor
                )

                Spacer(modifier = Modifier.height(9.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IntroMiniChip(
                        label = "Ask",
                        accentColor = c2,
                        textColor = textColor,
                        testTag = "intro_mini_chip_ask",
                        onClick = onAskMiniChipClick
                    )
                    IntroMiniChip(
                        label = "Snap",
                        accentColor = c1,
                        textColor = textColor,
                        testTag = "intro_mini_chip_snap",
                        onClick = onSnapMiniChipClick
                    )
                    IntroMiniChip(
                        label = "Live",
                        accentColor = visualState.palette.colors.getOrElse(2) { Color(0xFF8F6BFF) },
                        textColor = textColor,
                        testTag = "intro_mini_chip_live",
                        onClick = onLiveMiniChipClick
                    )
                }
            }
        }
    }
}

@Composable
private fun IntroMiniChip(
    label: String,
    accentColor: Color,
    textColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    PressScaleBox(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .border(
                    width = 1.dp,
                    color = accentColor.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(999.dp)
                )
                .padding(horizontal = 11.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = label,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = textColor
                )
            }
        }
    }
}
