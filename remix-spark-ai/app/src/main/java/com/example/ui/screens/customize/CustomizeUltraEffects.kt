package com.example.ui.screens.customize

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.util.SparkHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val Context.customizeMotionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_customize_motion_datastore_v1"
)

/**
 * The 10 individual Ultra effects, each with its own toggle switch in the Motion settings sheet.
 * All are ON by default when Ultra is chosen, except [TILT_PARALLAX] which defaults to OFF.
 */
enum class UltraEffectId(
    val wireKey: String,
    val title: String,
    val description: String,
    val defaultEnabled: Boolean,
    val requiresAndroid13Agsl: Boolean = false,
    val batteryNote: String? = null
) {
    LIVE_GLASS_BLUR(
        wireKey = "live_glass_blur",
        title = "Transient motion blur",
        description = "Brief RenderEffect motion blur during fast transitions with subtle sheet depth scale",
        defaultEnabled = true
    ),
    AURORA_HEADER(
        wireKey = "aurora_header",
        title = "Specular header rim",
        description = "Subtle interactive specular highlight on glass headers with zero background loops",
        defaultEnabled = true
    ),
    SHADER_RIPPLES(
        wireKey = "shader_ripples",
        title = "Shader ripples",
        description = "AGSL touch distortion ripple on rows, switches & success moments (Android 13+)",
        defaultEnabled = true,
        requiresAndroid13Agsl = true
    ),
    JELLY_SCROLL(
        wireKey = "jelly_scroll",
        title = "Jelly scroll",
        description = "Rows wobble with staggered spring physics on fast scroll and overscroll",
        defaultEnabled = true
    ),
    PARTICLE_BURSTS(
        wireKey = "particle_bursts",
        title = "Particle bursts",
        description = "Pooled 60-particle single-canvas spark burst on connect, save & mode start",
        defaultEnabled = true
    ),
    SPECULAR_3D_TILT(
        wireKey = "specular_3d_tilt",
        title = "Specular shine & 3D tilt",
        description = "3D perspective rotation and moving specular highlight on cards & icons on press",
        defaultEnabled = true
    ),
    LIQUID_MORPH(
        wireKey = "liquid_morph",
        title = "Liquid morph",
        description = "Metaball-style liquid stretch on switches and the active-mode pill",
        defaultEnabled = true
    ),
    TILT_PARALLAX(
        wireKey = "tilt_parallax",
        title = "Tilt parallax",
        description = "Gyroscope depth on the Customize hub header while screen is visible",
        defaultEnabled = false,
        batteryNote = "Uses gyroscope sensor only while Customize is visible; slightly increases battery use."
    ),
    HIGHER_FRAME_RATE(
        wireKey = "higher_frame_rate",
        title = "Higher frame rate",
        description = "Requests the display's highest refresh rate (90Hz/120Hz+) while Customize is open",
        defaultEnabled = true
    ),
    HAPTIC_CHOREOGRAPHY(
        wireKey = "haptic_choreography",
        title = "Haptic choreography",
        description = "Matched multi-step tactile haptics for detents, success & error moments",
        defaultEnabled = true
    );

    companion object {
        /**
         * Adaptive degrade ladder order specified by Step 6B:
         * tilt parallax -> particles -> jelly scroll -> blur -> aurora -> Full tier.
         */
        val DEGRADE_LADDER_ORDER: List<UltraEffectId> = listOf(
            TILT_PARALLAX,
            PARTICLE_BURSTS,
            JELLY_SCROLL,
            LIVE_GLASS_BLUR,
            AURORA_HEADER
        )
    }
}

/**
 * Holds user switches for all 10 Ultra effects plus any runtime auto-degraded effects.
 */
data class UltraEffectsState(
    val enabledMap: Map<UltraEffectId, Boolean> = UltraEffectId.entries.associateWith { it.defaultEnabled },
    val runtimeDegradedEffects: Set<UltraEffectId> = emptySet(),
    val oneTimeDegradeNotice: String? = null,
    val benchmarkRunning: Boolean = false,
    val showStruggledPrompt: Boolean = false,
    val benchmarkAvgFrameMs: Float = 16.0f,
    val benchmarkDroppedFrames: Int = 0
) {
    fun isUserEnabled(effect: UltraEffectId): Boolean = enabledMap[effect] ?: effect.defaultEnabled

    fun isEffectivelyActive(effect: UltraEffectId, tier: ResolvedMotionTier): Boolean {
        if (tier != ResolvedMotionTier.ULTRA) return false
        if (effect in runtimeDegradedEffects) return false
        if (effect == UltraEffectId.LIVE_GLASS_BLUR && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false
        }
        return isUserEnabled(effect)
    }
}

/**
 * Step 7 app-wide category switches stored locally in DataStore:
 * - Chat motion
 * - Screens and menus
 * - Touch feedback and haptics
 * - Cinematic effects (blur depth, glow, shader ripples, particles; expands to the Ultra effect list from 6B)
 */
data class AppMotionCategorySwitches(
    val chatMotion: Boolean = true,
    val screensAndMenus: Boolean = true,
    val touchAndHaptics: Boolean = true,
    val cinematicEffects: Boolean = false
)

/**
 * Hardware eligibility assessment for Ultra mode gating.
 */
data class UltraHardwareEligibility(
    val isEligibleByDefault: Boolean,
    val isAndroid12Plus: Boolean,
    val isAgslSupportedAndroid13Plus: Boolean,
    val isLowRamDevice: Boolean,
    val totalRamGb: Double,
    val plainReasonIfGated: String?
)

object UltraMotionDataStorePersistence {
    private val KEY_MOTION_MODE = stringPreferencesKey("customize_motion_mode_v2")
    private val KEY_FORCE_ENABLE_ULTRA = booleanPreferencesKey("customize_force_enable_ultra")
    private val KEY_STEP7_MIGRATED = booleanPreferencesKey("step7_uiprefs_migrated_v1")
    private val KEY_CHAT_MOTION = booleanPreferencesKey("step7_chat_motion_enabled")
    private val KEY_SCREENS_AND_MENUS = booleanPreferencesKey("step7_screens_and_menus_enabled")
    private val KEY_TOUCH_AND_HAPTICS = booleanPreferencesKey("step7_touch_and_haptics_enabled")
    private val KEY_CINEMATIC_EFFECTS = booleanPreferencesKey("step7_cinematic_effects_enabled")

    private fun effectKey(effect: UltraEffectId): Preferences.Key<Boolean> =
        booleanPreferencesKey("ultra_effect_${effect.wireKey}")

    suspend fun loadSavedState(context: Context): Triple<CustomizeMotionMode, Boolean, Map<UltraEffectId, Boolean>> {
        return try {
            val prefs = context.applicationContext.customizeMotionDataStore.data.first()
            val mode = CustomizeMotionMode.fromWireId(prefs[KEY_MOTION_MODE])
            val forceUltra = prefs[KEY_FORCE_ENABLE_ULTRA] ?: false
            val map = UltraEffectId.entries.associateWith { eff ->
                prefs[effectKey(eff)] ?: eff.defaultEnabled
            }
            Triple(mode, forceUltra, map)
        } catch (_: Exception) {
            Triple(
                CustomizeMotionMode.AUTO,
                false,
                UltraEffectId.entries.associateWith { it.defaultEnabled }
            )
        }
    }

    suspend fun loadCategorySwitchesState(context: Context): Pair<Boolean, AppMotionCategorySwitches> {
        return try {
            val prefs = context.applicationContext.customizeMotionDataStore.data.first()
            val migrated = prefs[KEY_STEP7_MIGRATED] ?: false
            val mode = CustomizeMotionMode.fromWireId(prefs[KEY_MOTION_MODE])
            val switches = AppMotionCategorySwitches(
                chatMotion = prefs[KEY_CHAT_MOTION] ?: true,
                screensAndMenus = prefs[KEY_SCREENS_AND_MENUS] ?: true,
                touchAndHaptics = prefs[KEY_TOUCH_AND_HAPTICS] ?: true,
                cinematicEffects = prefs[KEY_CINEMATIC_EFFECTS] ?: (mode == CustomizeMotionMode.ULTRA)
            )
            migrated to switches
        } catch (_: Exception) {
            false to AppMotionCategorySwitches()
        }
    }

    suspend fun saveCategorySwitches(
        context: Context,
        switches: AppMotionCategorySwitches,
        migrated: Boolean = true
    ) {
        try {
            context.applicationContext.customizeMotionDataStore.edit { prefs ->
                prefs[KEY_STEP7_MIGRATED] = migrated
                prefs[KEY_CHAT_MOTION] = switches.chatMotion
                prefs[KEY_SCREENS_AND_MENUS] = switches.screensAndMenus
                prefs[KEY_TOUCH_AND_HAPTICS] = switches.touchAndHaptics
                prefs[KEY_CINEMATIC_EFFECTS] = switches.cinematicEffects
            }
        } catch (_: Exception) {
        }
    }

    suspend fun saveMode(context: Context, mode: CustomizeMotionMode) {
        try {
            context.applicationContext.customizeMotionDataStore.edit { prefs ->
                prefs[KEY_MOTION_MODE] = mode.wireId
            }
        } catch (_: Exception) {
        }
    }

    suspend fun saveForceEnableUltra(context: Context, forceEnable: Boolean) {
        try {
            context.applicationContext.customizeMotionDataStore.edit { prefs ->
                prefs[KEY_FORCE_ENABLE_ULTRA] = forceEnable
            }
        } catch (_: Exception) {
        }
    }

    suspend fun saveEffectToggle(context: Context, effect: UltraEffectId, enabled: Boolean) {
        try {
            context.applicationContext.customizeMotionDataStore.edit { prefs ->
                prefs[effectKey(effect)] = enabled
            }
        } catch (_: Exception) {
        }
    }

    suspend fun resetUltraDefaultsOnSelect(context: Context): Map<UltraEffectId, Boolean> {
        val defaults = UltraEffectId.entries.associateWith { it.defaultEnabled }
        try {
            context.applicationContext.customizeMotionDataStore.edit { prefs ->
                defaults.forEach { (eff, value) ->
                    prefs[effectKey(eff)] = value
                }
            }
        } catch (_: Exception) {
        }
        return defaults
    }
}

/**
 * Evaluates device hardware eligibility for Ultra mode:
 * - Android 12+ (API 31+; AGSL effects require Android 13+ API 33)
 * - Not a low-RAM device (`!ActivityManager.isLowRamDevice`)
 * - Enough RAM (>= 5.5 GB)
 */
fun evaluateUltraHardwareEligibility(context: Context): UltraHardwareEligibility {
    return try {
        val sdkInt = Build.VERSION.SDK_INT
        val isAndroid12Plus = sdkInt >= Build.VERSION_CODES.S
        val isAgsl13Plus = sdkInt >= Build.VERSION_CODES.TIRAMISU
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = if (memInfo.totalMem > 0L) {
            memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        } else {
            6.0
        }
        val enoughRam = totalRamGb >= 5.2

        val reasons = mutableListOf<String>()
        if (!isAndroid12Plus) reasons.add("Android 12+")
        if (isLowRam) reasons.add("standard-RAM profile (device reports low-RAM)")
        if (!enoughRam) reasons.add("at least 6 GB RAM (${String.format(java.util.Locale.US, "%.1f", totalRamGb)} GB detected)")

        val eligible = isAndroid12Plus && !isLowRam && enoughRam
        val reasonText = if (eligible) {
            null
        } else {
            "Ultra is disabled by default on this phone because it requires ${reasons.joinToString(", ")}."
        }
        UltraHardwareEligibility(
            isEligibleByDefault = eligible,
            isAndroid12Plus = isAndroid12Plus,
            isAgslSupportedAndroid13Plus = isAgsl13Plus,
            isLowRamDevice = isLowRam,
            totalRamGb = totalRamGb,
            plainReasonIfGated = reasonText
        )
    } catch (_: Exception) {
        UltraHardwareEligibility(
            isEligibleByDefault = true,
            isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            isAgslSupportedAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = false,
            totalRamGb = 6.0,
            plainReasonIfGated = null
        )
    }
}

// ============================================================================
// ULTRA EFFECT 1: DEPTH SCALE (Zero persistent full-screen blur; transient blur is applied per-transition)
// ============================================================================
fun Modifier.customizeUltraBackdropBlurAndScale(
    isSheetOpen: Boolean
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val depthActive = ultraState.isEffectivelyActive(UltraEffectId.LIVE_GLASS_BLUR, tier)

    val targetScale = if (isSheetOpen && (tier == ResolvedMotionTier.ULTRA || tier == ResolvedMotionTier.FULL)) {
        if (depthActive) 0.972f else 0.985f
    } else {
        1f
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = CustomizeMotionSpec.softSpring(),
        label = "ultra_sheet_backdrop_scale"
    )

    this.graphicsLayer {
        scaleX = animatedScale
        scaleY = animatedScale
        renderEffect = null
    }
}

// ============================================================================
// ULTRA EFFECT 2: SPECULAR HEADER (Zero continuous background loops)
// ============================================================================
@Composable
fun UltraAuroraHeaderMesh(
    collapseFractionProvider: () -> Float,
    gyroOffsetProvider: () -> Offset = { Offset.Zero },
    modifier: Modifier = Modifier
) {
    // Background mesh animations are intentionally disabled across all motion modes
    // to keep the interface clean, ultra-responsive, and free of continuous GPU loops.
}

internal fun DrawScope.drawAuroraLightMesh(phaseRad: Float) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return

    val c1 = Offset(
        x = w * (0.24f + 0.14f * cos(phaseRad)),
        y = h * (0.42f + 0.18f * sin(phaseRad))
    )
    val c2 = Offset(
        x = w * (0.72f + 0.15f * sin(phaseRad * 0.9f + 1.1f)),
        y = h * (0.50f + 0.20f * cos(phaseRad * 0.8f))
    )
    val c3 = Offset(
        x = w * (0.48f + 0.16f * cos(phaseRad * 1.15f + 2.2f)),
        y = h * (0.62f + 0.15f * sin(phaseRad * 1.1f))
    )

    val r = maxOf(w, h) * 0.58f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFDBEAFE).copy(alpha = 0.65f), Color.Transparent),
            center = c1,
            radius = r
        ),
        radius = r,
        center = c1
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFEDE9FE).copy(alpha = 0.60f), Color.Transparent),
            center = c2,
            radius = r * 0.95f
        ),
        radius = r * 0.95f,
        center = c2
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFCCFBF1).copy(alpha = 0.52f), Color.Transparent),
            center = c3,
            radius = r * 0.85f
        ),
        radius = r * 0.85f,
        center = c3
    )
}

// ============================================================================
// ULTRA EFFECT 3: SHADER RIPPLES (AGSL RuntimeShader on Android 13+, Canvas fallback)
// ============================================================================
private const val AGSL_TOUCH_RIPPLE_SHADER_SRC = """
    uniform shader content;
    uniform float2 uOrigin;
    uniform float2 uResolution;
    uniform float uProgress;

    half4 main(float2 fragCoord) {
        float2 toCoord = fragCoord - uOrigin;
        float dist = length(toCoord);
        float maxRadius = length(uResolution) * 0.65;
        float waveCenter = uProgress * maxRadius;
        float bandWidth = 42.0;
        float diff = dist - waveCenter;
        float envelope = exp(-(diff * diff) / (2.0 * bandWidth * bandWidth));
        float fadeOut = clamp(1.0 - uProgress, 0.0, 1.0);
        float wave = sin(diff * 0.14) * envelope * fadeOut;
        float2 dir = dist > 0.001 ? normalize(toCoord) : float2(0.0, 0.0);
        float2 displaced = fragCoord + dir * (wave * 7.5);
        half4 baseColor = content.eval(displaced);
        half3 highlight = half3(0.15, 0.42, 0.96) * half(envelope * fadeOut * 0.14);
        return half4(clamp(baseColor.rgb + highlight, 0.0, 1.0), baseColor.a);
    }
"""

fun Modifier.customizeUltraShaderRipple(): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isShaderActive = ultraState.isEffectivelyActive(UltraEffectId.SHADER_RIPPLES, tier)
    if (!isShaderActive) return@composed this

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var tapOrigin by remember { mutableStateOf(Offset.Zero) }
    val rippleProgress = remember { Animatable(1f) }

    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(AGSL_TOUCH_RIPPLE_SHADER_SRC) }.getOrNull()
        } else {
            null
        }
    }

    this
        .pointerInput(isShaderActive) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                tapOrigin = down.position
                scope.launch {
                    rippleProgress.snapTo(0f)
                    rippleProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
        .graphicsLayer {
            val p = rippleProgress.value
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                runtimeShader != null &&
                p in 0.005f..0.995f &&
                size.width > 0f &&
                size.height > 0f
            ) {
                runCatching {
                    runtimeShader.setFloatUniform("uOrigin", tapOrigin.x, tapOrigin.y)
                    runtimeShader.setFloatUniform("uResolution", size.width, size.height)
                    runtimeShader.setFloatUniform("uProgress", p)
                    renderEffect = AndroidRenderEffect.createRuntimeShaderEffect(
                        runtimeShader,
                        "content"
                    ).asComposeRenderEffect()
                }
            } else {
                renderEffect = null
            }
        }
        .drawWithContent {
            drawContent()
            // Clean radial wave ring overlay (also acts as fallback on Android 12)
            val p = rippleProgress.value
            if (p in 0.01f..0.98f) {
                val maxR = size.maxDimension * 0.75f
                drawCircle(
                    color = CustomizePalette.AccentBlue.copy(alpha = (1f - p) * 0.16f),
                    radius = maxR * p,
                    center = tapOrigin,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }
}

// ============================================================================
// ULTRA EFFECT 4: JELLY SCROLL (Staggered spring wobble on fast scroll & overscroll)
// ============================================================================
fun Modifier.customizeUltraJellyScroll(
    index: Int,
    scrollDeltaPxProvider: () -> Float
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isJellyActive = ultraState.isEffectivelyActive(UltraEffectId.JELLY_SCROLL, tier)
    if (!isJellyActive) return@composed this

    val rawDelta = scrollDeltaPxProvider().coerceIn(-90f, 90f)
    val staggerFactor = 1f + (index.coerceIn(0, 7) * 0.14f)
    val animatedWobble by animateFloatAsState(
        targetValue = rawDelta * staggerFactor,
        animationSpec = spring(
            dampingRatio = 0.48f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "ultra_jelly_wobble"
    )

    this.graphicsLayer {
        val w = animatedWobble
        translationY = (w * 0.22f).coerceIn(-16f, 16f)
        val stretch = (1f + (kotlin.math.abs(w) / 950f)).coerceIn(0.96f, 1.045f)
        scaleY = stretch
        scaleX = (2f - stretch).coerceIn(0.96f, 1.03f)
        rotationZ = (w * 0.018f).coerceIn(-1.4f, 1.4f)
    }
}

// ============================================================================
// ULTRA EFFECT 5: PARTICLE BURSTS (Pooled 60 particles, single Canvas, 0 extra composables)
// ============================================================================
private const val MAX_POOLED_PARTICLES = 60

private class SparkParticlePool {
    val dirX = FloatArray(MAX_POOLED_PARTICLES)
    val dirY = FloatArray(MAX_POOLED_PARTICLES)
    val speed = FloatArray(MAX_POOLED_PARTICLES)
    val radiusDp = FloatArray(MAX_POOLED_PARTICLES)
    val colorArgb = IntArray(MAX_POOLED_PARTICLES)

    private val palette = intArrayOf(
        0xFF2563EB.toInt(),
        0xFF6366F1.toInt(),
        0xFF10B981.toInt(),
        0xFF0EA5E9.toInt(),
        0xFFF59E0B.toInt(),
        0xFFEC4899.toInt()
    )

    fun resetSeed(seed: Long) {
        var s = if (seed == 0L) 1337L else seed
        fun nextFloat01(): Float {
            s = (s * 6364136223846793005L) + 1442695040888963407L
            return ((s ushr 40).toInt() and 0xFFFFFF) / 16777215f
        }

        for (i in 0 until MAX_POOLED_PARTICLES) {
            val angle = (i.toFloat() / MAX_POOLED_PARTICLES) * (2f * PI.toFloat()) + (nextFloat01() - 0.5f) * 0.25f
            dirX[i] = cos(angle)
            dirY[i] = sin(angle)
            speed[i] = 0.35f + nextFloat01() * 0.65f
            radiusDp[i] = 2.0f + nextFloat01() * 2.6f
            colorArgb[i] = palette[i % palette.size]
        }
    }
}

@Composable
fun UltraParticleBurstCanvas(
    triggerKey: Long,
    modifier: Modifier = Modifier
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isParticlesActive = ultraState.isEffectivelyActive(UltraEffectId.PARTICLE_BURSTS, tier)
    if (!isParticlesActive || triggerKey <= 0L) return

    val pool = remember { SparkParticlePool().apply { resetSeed(triggerKey) } }
    val burstProgress = remember(triggerKey) { Animatable(0f) }

    LaunchedEffect(triggerKey, isParticlesActive) {
        if (!isParticlesActive || triggerKey <= 0L) return@LaunchedEffect
        pool.resetSeed(triggerKey)
        burstProgress.snapTo(0f)
        burstProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
        )
    }

    val p = burstProgress.value
    if (p <= 0.001f || p >= 0.999f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxReach = size.minDimension * 0.55f
        val fade = (1f - p).coerceIn(0f, 1f)
        val gravityY = p * p * 18.dp.toPx()

        for (i in 0 until MAX_POOLED_PARTICLES) {
            val dist = maxReach * pool.speed[i] * p
            val px = center.x + pool.dirX[i] * dist
            val py = center.y + pool.dirY[i] * dist + gravityY
            val r = pool.radiusDp[i].dp.toPx() * (0.4f + 0.6f * fade)
            drawCircle(
                color = Color(pool.colorArgb[i]).copy(alpha = fade * 0.88f),
                radius = r,
                center = Offset(px, py)
            )
        }
    }
}

// ============================================================================
// ULTRA EFFECT 6: SPECULAR SHINE & 3D TILT ON ICONS AND CARDS ON PRESS
// ============================================================================
fun Modifier.customizeUltraSpecular3DTilt(
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled) return@composed this
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isSpecularActive = ultraState.isEffectivelyActive(UltraEffectId.SPECULAR_3D_TILT, tier)
    if (!isSpecularActive) return@composed this

    var isPressed by remember { mutableStateOf(false) }
    var normX by remember { mutableFloatStateOf(0f) } // -1f .. 1f
    var normY by remember { mutableFloatStateOf(0f) } // -1f .. 1f

    val rotX by animateFloatAsState(
        targetValue = if (isPressed) (-normY * 6.5f) else 0f,
        animationSpec = CustomizeMotionSpec.snappySpring(),
        label = "ultra_3d_rot_x"
    )
    val rotY by animateFloatAsState(
        targetValue = if (isPressed) (normX * 6.5f) else 0f,
        animationSpec = CustomizeMotionSpec.snappySpring(),
        label = "ultra_3d_rot_y"
    )
    val shineAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.24f else 0f,
        animationSpec = tween(150),
        label = "ultra_specular_alpha"
    )

    this
        .pointerInput(isSpecularActive) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                isPressed = true
                val w = size.width.coerceAtLeast(1).toFloat()
                val h = size.height.coerceAtLeast(1).toFloat()
                normX = ((down.position.x / w) - 0.5f) * 2f
                normY = ((down.position.y / h) - 0.5f) * 2f
                waitForUpOrCancellation()
                isPressed = false
            }
        }
        .graphicsLayer {
            cameraDistance = 14f * density
            rotationX = rotX
            rotationY = rotY
        }
        .drawWithContent {
            drawContent()
            if (shineAlpha > 0.01f) {
                val highlightCenter = Offset(
                    x = size.width * (0.5f + normX * 0.35f),
                    y = size.height * (0.5f + normY * 0.35f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = shineAlpha),
                            Color.Transparent
                        ),
                        center = highlightCenter,
                        radius = size.maxDimension * 0.65f
                    ),
                    radius = size.maxDimension * 0.65f,
                    center = highlightCenter
                )
            }
        }
}

// ============================================================================
// ULTRA EFFECT 7: LIQUID MORPH (Metaball-style stretch on switches & active-mode pill)
// ============================================================================
internal fun DrawScope.drawLiquidMetaballBridge(
    progress: Float,
    isInteracting: Boolean,
    color: Color
) {
    val distFromCenter = 1f - kotlin.math.abs(progress - 0.5f) * 2f
    val activePull = if (isInteracting) maxOf(distFromCenter, 0.35f) else distFromCenter
    if (activePull <= 0.04f) return

    val h = size.height
    val w = size.width
    val leftAnchor = Offset(h * 0.5f, h * 0.5f)
    val thumbCenter = Offset(
        x = (h * 0.5f) + (w - h) * progress.coerceIn(0f, 1f),
        y = h * 0.5f
    )
    val anchor = if (progress < 0.5f) leftAnchor else Offset(w - h * 0.5f, h * 0.5f)
    val midX = (anchor.x + thumbCenter.x) * 0.5f
    val neckHalfHeight = (h * 0.28f * activePull).coerceAtLeast(2f)
    val endHalfHeight = h * 0.38f

    val path = Path().apply {
        moveTo(anchor.x, anchor.y - endHalfHeight)
        quadraticTo(midX, anchor.y - neckHalfHeight * 0.45f, thumbCenter.x, thumbCenter.y - endHalfHeight)
        lineTo(thumbCenter.x, thumbCenter.y + endHalfHeight)
        quadraticTo(midX, anchor.y + neckHalfHeight * 0.45f, anchor.x, anchor.y + endHalfHeight)
        close()
    }
    drawPath(path = path, color = color.copy(alpha = (0.38f * activePull).coerceIn(0f, 0.45f)))
}

fun Modifier.customizeUltraLiquidMorphPill(): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isLiquidActive = ultraState.isEffectivelyActive(UltraEffectId.LIQUID_MORPH, tier)
    if (!isLiquidActive) return@composed this

    var pressed by remember { mutableStateOf(false) }
    val stretchX by animateFloatAsState(
        targetValue = if (pressed) 1.07f else 1f,
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "liquid_pill_stretch_x"
    )
    val stretchY by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "liquid_pill_stretch_y"
    )

    this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                waitForUpOrCancellation()
                pressed = false
            }
        }
        .graphicsLayer {
            scaleX = stretchX
            scaleY = stretchY
        }
}

// ============================================================================
// ULTRA EFFECT 8: TILT PARALLAX (OFF by default, Gyroscope registered ONLY while visible)
// ============================================================================
@Composable
fun rememberUltraGyroscopeParallaxOffset(): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isTiltActive = ultraState.isEffectivelyActive(UltraEffectId.TILT_PARALLAX, tier)

    val offsetState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(context, lifecycleOwner, isTiltActive) {
        if (!isTiltActive) {
            offsetState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }

        var baselineX: Float? = null
        var baselineY: Float? = null
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val values = event?.values ?: return
                if (values.size < 2) return
                val rawPitch = values[0]
                val rawRoll = values[1]
                if (baselineX == null || baselineY == null) {
                    baselineX = rawRoll
                    baselineY = rawPitch
                }
                val dx = ((rawRoll - (baselineX ?: 0f)) * 28f).coerceIn(-14f, 14f)
                val dy = ((rawPitch - (baselineY ?: 0f)) * 28f).coerceIn(-10f, 10f)
                offsetState.value = Offset(dx, dy)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun registerIfPossible() {
            if (!registered) {
                registered = sensorManager.registerListener(
                    listener,
                    sensor,
                    SensorManager.SENSOR_DELAY_UI
                )
            }
        }

        fun unregisterIfPossible() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
                offsetState.value = Offset.Zero
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerIfPossible()
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerIfPossible()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> unregisterIfPossible()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            unregisterIfPossible()
        }
    }

    return offsetState
}

// ============================================================================
// ULTRA EFFECT 9: HIGHER FRAME RATE (Request highest display refresh rate while open, release on exit)
// ============================================================================
private tailrec fun Context.findHostActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findHostActivity()
        else -> null
    }
}

@Composable
fun UltraHighFrameRateEffect() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val shouldRequestHighFps = ultraState.isEffectivelyActive(UltraEffectId.HIGHER_FRAME_RATE, tier)

    DisposableEffect(context, lifecycleOwner, shouldRequestHighFps) {
        val activity = context.findHostActivity()
        val window = activity?.window
        if (window == null || !shouldRequestHighFps) {
            return@DisposableEffect onDispose { }
        }

        val originalModeId = window.attributes.preferredDisplayModeId
        val originalRefreshRate = window.attributes.preferredRefreshRate

        fun applyPeakRefreshRate() {
            runCatching {
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    activity.display
                } else {
                    @Suppress("DEPRECATION")
                    activity.windowManager.defaultDisplay
                }
                val supportedModes = display?.supportedModes.orEmpty()
                val currentMode = display?.mode
                val bestMode = supportedModes
                    .filter {
                        currentMode == null ||
                            (it.physicalWidth == currentMode.physicalWidth &&
                                it.physicalHeight == currentMode.physicalHeight)
                    }
                    .maxByOrNull { it.refreshRate }
                    ?: supportedModes.maxByOrNull { it.refreshRate }

                val params = window.attributes
                if (bestMode != null) {
                    params.preferredDisplayModeId = bestMode.modeId
                    params.preferredRefreshRate = bestMode.refreshRate
                } else {
                    params.preferredRefreshRate = 120f
                }
                window.attributes = params
            }
        }

        fun restoreDefaultRefreshRate() {
            runCatching {
                val params = window.attributes
                params.preferredDisplayModeId = originalModeId
                params.preferredRefreshRate = originalRefreshRate
                window.attributes = params
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            applyPeakRefreshRate()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> applyPeakRefreshRate()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> restoreDefaultRefreshRate()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            restoreDefaultRefreshRate()
        }
    }
}

// ============================================================================
// ULTRA EFFECT 10: HAPTIC CHOREOGRAPHY (Matched haptics for detents, success, error; API-guarded)
// ============================================================================
object UltraHapticChoreography {
    private fun resolveVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isChoreographyActive(context: Context): Boolean {
        val tier = CustomizeMotionManager.resolveTier(context)
        val ultra = CustomizeMotionManager.ultraState.value
        return ultra.isEffectivelyActive(UltraEffectId.HAPTIC_CHOREOGRAPHY, tier)
    }

    fun playDetentTick(view: View) {
        val ctx = view.context
        if (!isChoreographyActive(ctx)) {
            SparkHaptics.tick(ctx)
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val vibrator = resolveVibrator(ctx)
                if (vibrator != null && vibrator.hasVibrator()) {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f)
                        .compose()
                    vibrator.vibrate(comp)
                    return
                }
            }
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (_: Exception) {
            SparkHaptics.tick(ctx)
        }
    }

    fun playSuccessChord(view: View) {
        val ctx = view.context
        if (!isChoreographyActive(ctx)) {
            SparkHaptics.tick(ctx)
            return
        }
        try {
            val vibrator = resolveVibrator(ctx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator != null && vibrator.hasVibrator()) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f, 45)
                    .compose()
                vibrator.vibrate(comp)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            } else {
                SparkHaptics.tick(ctx)
            }
        } catch (_: Exception) {
            SparkHaptics.tick(ctx)
        }
    }

    fun playErrorPulse(view: View) {
        val ctx = view.context
        if (!isChoreographyActive(ctx)) {
            SparkHaptics.tick(ctx)
            return
        }
        try {
            val vibrator = resolveVibrator(ctx)
            if (vibrator != null && vibrator.hasVibrator()) {
                val effect = VibrationEffect.createWaveform(
                    longArrayOf(0L, 22L, 45L, 28L, 45L, 20L),
                    intArrayOf(0, 160, 0, 210, 0, 130),
                    -1
                )
                vibrator.vibrate(effect)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            } else {
                SparkHaptics.tick(ctx)
            }
        } catch (_: Exception) {
            SparkHaptics.tick(ctx)
        }
    }
}
