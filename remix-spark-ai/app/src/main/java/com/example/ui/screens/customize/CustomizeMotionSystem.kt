package com.example.ui.screens.customize

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Choreographer
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.BuildConfig
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * User-selectable Customize Motion preference:
 * Segmented control order: `Auto | Off | Lite | Full | Ultra`.
 * Tier order: `Off / Lite / Full / Ultra`, plus `Auto` (which may pick only `Lite` or `Full`, never `Ultra`).
 */
enum class CustomizeMotionMode(
    val wireId: String,
    val label: String,
    val description: String,
    val impactLabel: String,
    val impactLevelBars: Int // 1 = Low, 2 = Medium, 3 = High, 4 = Very high
) {
    AUTO(
        wireId = "auto",
        label = "Auto",
        description = "Automatically picks Lite or Full based on RAM, Battery Saver & frame pacing (never Ultra).",
        impactLabel = "Medium",
        impactLevelBars = 2
    ),
    OFF(
        wireId = "off",
        label = "Off",
        description = "Instant fades only. Respects Reduce Motion with zero spring or shader overhead.",
        impactLabel = "Low",
        impactLevelBars = 1
    ),
    LITE(
        wireId = "lite",
        label = "Lite",
        description = "Crisp scale and fade transitions tuned for budget phones and Battery Saver.",
        impactLabel = "Low",
        impactLevelBars = 1
    ),
    FULL(
        wireId = "full",
        label = "Full",
        description = "Staggered springs, shared icon morphs, predictive back & glass-capsule stretch physics.",
        impactLabel = "High",
        impactLevelBars = 3
    ),
    ULTRA(
        wireId = "ultra",
        label = "Ultra",
        description = "Transient motion blur, AGSL shader ripples, jelly scroll, 3D specular tilt & particle bursts.",
        impactLabel = "Very high",
        impactLevelBars = 4
    );

    companion object {
        fun fromWireId(raw: String?): CustomizeMotionMode {
            return entries.firstOrNull { it.wireId.equals(raw, ignoreCase = true) } ?: AUTO
        }
    }
}

fun SparkHaptics.lightTap(view: android.view.View) {
    SparkHaptics.tick(view.context)
}

fun SparkHaptics.selectionTick(view: android.view.View) {
    UltraHapticChoreography.playDetentTick(view)
}

/**
 * Effective runtime motion tier in ascending order: `Off` / `Lite` / `Full` / `Ultra`.
 */
enum class ResolvedMotionTier(val label: String, val rank: Int) {
    OFF("Off", 0),
    LITE("Lite", 1),
    FULL("Full", 2),
    ULTRA("Ultra", 3);

    val isFullOrUltra: Boolean
        get() = this == FULL || this == ULTRA
}

data class FrameMonitorTelemetry(
    val avgFrameTimeMs: Float = 16.0f,
    val maxFrameTimeMs: Float = 16.0f,
    val droppedFramesInWindow: Int = 0,
    val autoDowngradedTo: ResolvedMotionTier? = null,
    val thermalStatus: Int = 0
)

typealias CustomizeMotionTier = ResolvedMotionTier

/**
 * Shared MotionSpec presets for Customize and app-wide screens (Step 6 + Step 6B + Step 7 extensible spec):
 * - Off / Lite / Full animate only transform and alpha via `graphicsLayer`.
 * - Ultra is the one authorised exception when explicitly selected by the user.
 */
object CustomizeMotionSpec {
    const val MAX_STAGGER_ITEMS = 8
    const val STAGGER_STEP_MS = 28L
    const val MAX_TOTAL_STAGGER_MS = 224L
    const val FAST_FADE_MS = 140
    const val STANDARD_DURATION_MS = 220
    const val ULTRA_RIPPLE_DURATION_MS = 520
    const val ULTRA_PARTICLE_DURATION_MS = 560

    fun quickDurationMs(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): Int = when (tier) {
        ResolvedMotionTier.OFF -> 90
        ResolvedMotionTier.LITE -> 150
        ResolvedMotionTier.FULL, ResolvedMotionTier.ULTRA -> 200
    }

    fun panelDurationMs(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): Int = when (tier) {
        ResolvedMotionTier.OFF -> 110
        ResolvedMotionTier.LITE -> 220
        ResolvedMotionTier.FULL, ResolvedMotionTier.ULTRA -> 285
    }

    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> snappySpring(tier: ResolvedMotionTier): SpringSpec<T> = when (tier) {
        ResolvedMotionTier.OFF -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessHigh
        )
        ResolvedMotionTier.LITE -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessMedium
        )
        ResolvedMotionTier.FULL -> spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow
        )
        ResolvedMotionTier.ULTRA -> spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    fun snappySpringIntOffset(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): SpringSpec<IntOffset> =
        snappySpring(tier)

    fun <T> softSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessLow
    )

    fun <T> softSpring(tier: ResolvedMotionTier): SpringSpec<T> = when (tier) {
        ResolvedMotionTier.OFF -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessHigh
        )
        ResolvedMotionTier.LITE -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessMediumLow
        )
        ResolvedMotionTier.FULL, ResolvedMotionTier.ULTRA -> spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessLow
        )
    }

    fun softSpringIntSize(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): SpringSpec<androidx.compose.ui.unit.IntSize> =
        softSpring(tier)

    fun <T> bouncySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> bouncyIconSpring(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): SpringSpec<T> = when (tier) {
        ResolvedMotionTier.OFF -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessHigh
        )
        ResolvedMotionTier.LITE -> spring(
            dampingRatio = 1.0f,
            stiffness = Spring.StiffnessMedium
        )
        ResolvedMotionTier.FULL, ResolvedMotionTier.ULTRA -> spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessMedium
        )
    }

    fun fadeSpec(tier: ResolvedMotionTier = ResolvedMotionTier.FULL): androidx.compose.animation.core.TweenSpec<Float> =
        tween(
            durationMillis = quickDurationMs(tier),
            easing = FastOutSlowInEasing
        )

    fun <T> ultraLiquidSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.54f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> jellyScrollSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.48f,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Manages Customize motion preferences (persisted locally via Jetpack DataStore),
 * hardware eligibility gating, 3-second Ultra frame benchmark, adaptive degrade ladder,
 * and shared-element icon morph state.
 */
object CustomizeMotionManager {
    private const val PREFS_MIRROR_NAME = "spark_customize_motion_prefs_v1"
    private const val KEY_MODE = "customize_motion_mode"
    private const val KEY_FORCE_ULTRA = "customize_force_enable_ultra"
    private const val KEY_STEP7_MIGRATED = "step7_uiprefs_migrated_v1"
    private const val KEY_CHAT_MOTION = "step7_chat_motion_enabled"
    private const val KEY_SCREENS_AND_MENUS = "step7_screens_and_menus_enabled"
    private const val KEY_TOUCH_AND_HAPTICS = "step7_touch_and_haptics_enabled"
    private const val KEY_CINEMATIC_EFFECTS = "step7_cinematic_effects_enabled"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var benchmarkJob: Job? = null

    private val _selectedMode = MutableStateFlow(CustomizeMotionMode.AUTO)
    val selectedMode: StateFlow<CustomizeMotionMode> = _selectedMode.asStateFlow()

    private val _categorySwitches = MutableStateFlow(AppMotionCategorySwitches())
    val categorySwitches: StateFlow<AppMotionCategorySwitches> = _categorySwitches.asStateFlow()

    private val _forceEnableUltra = MutableStateFlow(false)
    val forceEnableUltra: StateFlow<Boolean> = _forceEnableUltra.asStateFlow()

    private val _hardwareEligibility = MutableStateFlow(
        UltraHardwareEligibility(
            isEligibleByDefault = true,
            isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            isAgslSupportedAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = false,
            totalRamGb = 6.0,
            plainReasonIfGated = null
        )
    )
    val hardwareEligibility: StateFlow<UltraHardwareEligibility> = _hardwareEligibility.asStateFlow()

    private val _ultraState = MutableStateFlow(UltraEffectsState())
    val ultraState: StateFlow<UltraEffectsState> = _ultraState.asStateFlow()

    private val _telemetry = MutableStateFlow(FrameMonitorTelemetry())
    val telemetry: StateFlow<FrameMonitorTelemetry> = _telemetry.asStateFlow()

    private val _hasPlayedHubEntryThisOpen = MutableStateFlow(false)
    val hasPlayedHubEntryThisOpen: StateFlow<Boolean> = _hasPlayedHubEntryThisOpen.asStateFlow()

    private val _lastTappedItemKey = MutableStateFlow<String?>(null)
    val lastTappedItemKey: StateFlow<String?> = _lastTappedItemKey.asStateFlow()

    // Tracks if any Customize bottom sheet is open so Effect 1 (Live glass blur + background depth scale) can react
    private val _activeSheetCount = MutableStateFlow(0)
    val isAnyCustomizeSheetOpen: StateFlow<Boolean> = MutableStateFlow(false)

    private var initialized = false
    private var benchmarkSamples = mutableListOf<Float>()
    private var benchmarkDroppedCount = 0

    fun init(context: Context) {
        val appCtx = context.applicationContext ?: context
        _hardwareEligibility.value = evaluateUltraHardwareEligibility(appCtx)
        if (initialized) return
        initialized = true
        UiPrefs.init(appCtx)

        // Instant synchronous read from mirror SharedPreferences for first frame + one-time migration from UiPrefs
        try {
            val sp = appCtx.getSharedPreferences(PREFS_MIRROR_NAME, Context.MODE_PRIVATE)
            val alreadyMigrated = sp.getBoolean(KEY_STEP7_MIGRATED, false)
            val hasExplicitMode = sp.contains(KEY_MODE)
            val uiState = UiPrefs.stateFlow.value

            val initialMode = if (!alreadyMigrated && !hasExplicitMode) {
                when {
                    uiState.reduceMotion || uiState.animationIntensity.equals("off", ignoreCase = true) ->
                        CustomizeMotionMode.OFF
                    uiState.batteryFriendlyMode || uiState.liteGlass ->
                        CustomizeMotionMode.LITE
                    uiState.animationIntensity.equals("dynamic", ignoreCase = true) ->
                        CustomizeMotionMode.FULL
                    else ->
                        CustomizeMotionMode.AUTO
                }
            } else {
                CustomizeMotionMode.fromWireId(sp.getString(KEY_MODE, CustomizeMotionMode.AUTO.wireId))
            }

            val savedForce = sp.getBoolean(KEY_FORCE_ULTRA, false)
            val map = UltraEffectId.entries.associateWith { eff ->
                sp.getBoolean("ultra_eff_${eff.wireKey}", eff.defaultEnabled)
            }
            val initialSwitches = if (!alreadyMigrated) {
                val notOff = !uiState.reduceMotion && !uiState.animationIntensity.equals("off", ignoreCase = true)
                AppMotionCategorySwitches(
                    chatMotion = uiState.enhancedResponseAnimation && notOff,
                    screensAndMenus = notOff,
                    touchAndHaptics = uiState.haptics,
                    cinematicEffects = (initialMode == CustomizeMotionMode.ULTRA)
                )
            } else {
                AppMotionCategorySwitches(
                    chatMotion = sp.getBoolean(KEY_CHAT_MOTION, true),
                    screensAndMenus = sp.getBoolean(KEY_SCREENS_AND_MENUS, true),
                    touchAndHaptics = sp.getBoolean(KEY_TOUCH_AND_HAPTICS, true),
                    cinematicEffects = sp.getBoolean(KEY_CINEMATIC_EFFECTS, initialMode == CustomizeMotionMode.ULTRA)
                )
            }

            _selectedMode.value = initialMode
            _forceEnableUltra.value = savedForce
            _ultraState.value = _ultraState.value.copy(enabledMap = map)
            _categorySwitches.value = initialSwitches

            if (!alreadyMigrated) {
                sp.edit()
                    .putBoolean(KEY_STEP7_MIGRATED, true)
                    .putString(KEY_MODE, initialMode.wireId)
                    .putBoolean(KEY_CHAT_MOTION, initialSwitches.chatMotion)
                    .putBoolean(KEY_SCREENS_AND_MENUS, initialSwitches.screensAndMenus)
                    .putBoolean(KEY_TOUCH_AND_HAPTICS, initialSwitches.touchAndHaptics)
                    .putBoolean(KEY_CINEMATIC_EFFECTS, initialSwitches.cinematicEffects)
                    .apply()
                scope.launch(Dispatchers.IO) {
                    UltraMotionDataStorePersistence.saveMode(appCtx, initialMode)
                    UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, initialSwitches, migrated = true)
                }
            }
        } catch (_: Exception) {
        }

        // Canonical async load from Jetpack DataStore
        scope.launch(Dispatchers.IO) {
            val (dsMode, dsForce, dsMap) = UltraMotionDataStorePersistence.loadSavedState(appCtx)
            val (dsMigrated, dsSwitches) = UltraMotionDataStorePersistence.loadCategorySwitchesState(appCtx)
            scope.launch {
                if (dsMigrated) {
                    _selectedMode.value = dsMode
                    _forceEnableUltra.value = dsForce
                    _ultraState.value = _ultraState.value.copy(enabledMap = dsMap)
                    _categorySwitches.value = dsSwitches
                } else {
                    // Save the migrated state into DataStore
                    val modeToPersist = _selectedMode.value
                    val switchesToPersist = _categorySwitches.value
                    scope.launch(Dispatchers.IO) {
                        UltraMotionDataStorePersistence.saveMode(appCtx, modeToPersist)
                        UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, switchesToPersist, migrated = true)
                    }
                }
            }
        }
    }

    fun canSelectUltra(context: Context): Boolean {
        init(context)
        return _hardwareEligibility.value.isEligibleByDefault || _forceEnableUltra.value
    }

    fun enableUltraAnywayOnWeakDevice(context: Context) {
        val appCtx = context.applicationContext ?: context
        _forceEnableUltra.value = true
        try {
            appCtx.getSharedPreferences(PREFS_MIRROR_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FORCE_ULTRA, true)
                .apply()
        } catch (_: Exception) {
        }
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveForceEnableUltra(appCtx, true)
        }
        setMode(appCtx, CustomizeMotionMode.ULTRA)
    }

    fun setMode(context: Context, mode: CustomizeMotionMode) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        if (mode == CustomizeMotionMode.ULTRA && !canSelectUltra(appCtx)) {
            return
        }

        val previousMode = _selectedMode.value
        _selectedMode.value = mode
        _telemetry.value = _telemetry.value.copy(autoDowngradedTo = null)

        // Keep legacy UiPrefs keys in sync so any existing callers/tests observe the unified level
        syncLegacyUiPrefsForMode(appCtx, mode)

        if (mode == CustomizeMotionMode.ULTRA) {
            // Reset all Ultra switches to default (all ON except tilt parallax OFF) when choosing Ultra
            val defaults = UltraEffectId.entries.associateWith { it.defaultEnabled }
            _ultraState.value = _ultraState.value.copy(
                enabledMap = if (previousMode != CustomizeMotionMode.ULTRA) defaults else _ultraState.value.enabledMap,
                runtimeDegradedEffects = emptySet(),
                oneTimeDegradeNotice = null,
                showStruggledPrompt = false
            )
            val updatedSwitches = _categorySwitches.value.copy(cinematicEffects = true)
            _categorySwitches.value = updatedSwitches
            saveMirrorPrefs(appCtx, mode, _ultraState.value.enabledMap, updatedSwitches)
            scope.launch(Dispatchers.IO) {
                UltraMotionDataStorePersistence.saveMode(appCtx, mode)
                UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updatedSwitches)
                if (previousMode != CustomizeMotionMode.ULTRA) {
                    UltraMotionDataStorePersistence.resetUltraDefaultsOnSelect(appCtx)
                }
            }
            startThreeSecondUltraBenchmark()
        } else {
            benchmarkJob?.cancel()
            _ultraState.value = _ultraState.value.copy(
                benchmarkRunning = false,
                showStruggledPrompt = false,
                runtimeDegradedEffects = emptySet(),
                oneTimeDegradeNotice = null
            )
            val updatedSwitches = if (mode == CustomizeMotionMode.OFF || mode == CustomizeMotionMode.LITE) {
                _categorySwitches.value.copy(cinematicEffects = false)
            } else {
                _categorySwitches.value
            }
            _categorySwitches.value = updatedSwitches
            saveMirrorPrefs(appCtx, mode, _ultraState.value.enabledMap, updatedSwitches)
            scope.launch(Dispatchers.IO) {
                UltraMotionDataStorePersistence.saveMode(appCtx, mode)
                UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updatedSwitches)
            }
        }
    }

    private fun syncLegacyUiPrefsForMode(context: Context, mode: CustomizeMotionMode) {
        try {
            when (mode) {
                CustomizeMotionMode.OFF -> {
                    UiPrefs.setReduceMotion(context, true)
                    UiPrefs.setAnimationIntensity(context, "off")
                    UiPrefs.setAnimatedBackground(context, false)
                }
                CustomizeMotionMode.LITE -> {
                    UiPrefs.setReduceMotion(context, false)
                    UiPrefs.setLiteGlass(context, true)
                    UiPrefs.setBatteryFriendlyMode(context, true)
                    UiPrefs.setAnimationIntensity(context, "standard")
                    UiPrefs.setAnimatedBackground(context, false)
                }
                CustomizeMotionMode.FULL -> {
                    UiPrefs.setReduceMotion(context, false)
                    UiPrefs.setLiteGlass(context, false)
                    UiPrefs.setBatteryFriendlyMode(context, false)
                    UiPrefs.setAnimationIntensity(context, "dynamic")
                    UiPrefs.setAnimatedBackground(context, false)
                }
                CustomizeMotionMode.ULTRA -> {
                    UiPrefs.setReduceMotion(context, false)
                    UiPrefs.setLiteGlass(context, false)
                    UiPrefs.setBatteryFriendlyMode(context, false)
                    UiPrefs.setAnimationIntensity(context, "dynamic")
                    UiPrefs.setAnimatedBackground(context, false)
                }
                CustomizeMotionMode.AUTO -> {
                    UiPrefs.setReduceMotion(context, false)
                    UiPrefs.setLiteGlass(context, false)
                    UiPrefs.setBatteryFriendlyMode(context, false)
                    UiPrefs.setAnimationIntensity(context, "standard")
                    UiPrefs.setAnimatedBackground(context, false)
                }
            }
        } catch (_: Exception) {
        }
    }

    fun setChatMotionEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        val updated = _categorySwitches.value.copy(chatMotion = enabled)
        _categorySwitches.value = updated
        UiPrefs.setEnhancedResponseAnimation(appCtx, enabled)
        saveMirrorPrefs(appCtx, _selectedMode.value, _ultraState.value.enabledMap, updated)
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updated)
        }
    }

    fun setScreensAndMenusEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        val updated = _categorySwitches.value.copy(screensAndMenus = enabled)
        _categorySwitches.value = updated
        saveMirrorPrefs(appCtx, _selectedMode.value, _ultraState.value.enabledMap, updated)
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updated)
        }
    }

    fun setTouchAndHapticsEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        val updated = _categorySwitches.value.copy(touchAndHaptics = enabled)
        _categorySwitches.value = updated
        UiPrefs.setHaptics(appCtx, enabled)
        saveMirrorPrefs(appCtx, _selectedMode.value, _ultraState.value.enabledMap, updated)
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updated)
        }
    }

    fun setCinematicEffectsEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        val updated = _categorySwitches.value.copy(cinematicEffects = enabled)
        _categorySwitches.value = updated
        // Never enable continuous background loops even when cinematic effects are active
        UiPrefs.setAnimatedBackground(appCtx, false)
        UiPrefs.setEdgeLightingEnabled(appCtx, enabled)
        if (enabled && _selectedMode.value != CustomizeMotionMode.ULTRA && canSelectUltra(appCtx)) {
            setMode(appCtx, CustomizeMotionMode.ULTRA)
        } else if (!enabled && _selectedMode.value == CustomizeMotionMode.ULTRA) {
            setMode(appCtx, CustomizeMotionMode.FULL)
        } else {
            saveMirrorPrefs(appCtx, _selectedMode.value, _ultraState.value.enabledMap, updated)
            scope.launch(Dispatchers.IO) {
                UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, updated)
            }
        }
    }

    fun resetToRecommended(context: Context) {
        val appCtx = context.applicationContext ?: context
        init(appCtx)
        val recommendedSwitches = AppMotionCategorySwitches(
            chatMotion = true,
            screensAndMenus = true,
            touchAndHaptics = true,
            cinematicEffects = false
        )
        val defaults = UltraEffectId.entries.associateWith { it.defaultEnabled }
        _categorySwitches.value = recommendedSwitches
        _ultraState.value = _ultraState.value.copy(
            enabledMap = defaults,
            runtimeDegradedEffects = emptySet(),
            oneTimeDegradeNotice = null,
            showStruggledPrompt = false,
            benchmarkRunning = false
        )
        UiPrefs.setHaptics(appCtx, true)
        UiPrefs.setEnhancedResponseAnimation(appCtx, true)
        UiPrefs.setEdgeLightingEnabled(appCtx, true)
        setMode(appCtx, CustomizeMotionMode.AUTO)
        saveMirrorPrefs(appCtx, CustomizeMotionMode.AUTO, defaults, recommendedSwitches)
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveMode(appCtx, CustomizeMotionMode.AUTO)
            UltraMotionDataStorePersistence.saveCategorySwitches(appCtx, recommendedSwitches, migrated = true)
            UltraMotionDataStorePersistence.resetUltraDefaultsOnSelect(appCtx)
        }
    }

    fun setUltraEffectEnabled(context: Context, effect: UltraEffectId, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        val updatedMap = _ultraState.value.enabledMap.toMutableMap().apply {
            put(effect, enabled)
        }
        val updatedDegraded = if (enabled) {
            _ultraState.value.runtimeDegradedEffects - effect
        } else {
            _ultraState.value.runtimeDegradedEffects
        }
        _ultraState.value = _ultraState.value.copy(
            enabledMap = updatedMap,
            runtimeDegradedEffects = updatedDegraded
        )
        saveMirrorPrefs(appCtx, _selectedMode.value, updatedMap, _categorySwitches.value)
        scope.launch(Dispatchers.IO) {
            UltraMotionDataStorePersistence.saveEffectToggle(appCtx, effect, enabled)
        }
    }

    fun dismissStruggledPromptAndKeepUltra() {
        _ultraState.value = _ultraState.value.copy(showStruggledPrompt = false)
    }

    fun switchFromStruggledUltraToFull(context: Context) {
        _ultraState.value = _ultraState.value.copy(showStruggledPrompt = false)
        setMode(context, CustomizeMotionMode.FULL)
    }

    fun clearOneTimeDegradeNotice() {
        _ultraState.value = _ultraState.value.copy(oneTimeDegradeNotice = null)
    }

    private fun startThreeSecondUltraBenchmark() {
        benchmarkJob?.cancel()
        benchmarkSamples.clear()
        benchmarkDroppedCount = 0
        _ultraState.value = _ultraState.value.copy(
            benchmarkRunning = true,
            showStruggledPrompt = false
        )
        benchmarkJob = scope.launch {
            delay(3_000L)
            val samples = benchmarkSamples.toList()
            val dropped = benchmarkDroppedCount
            val avg = if (samples.isNotEmpty()) samples.average().toFloat() else 16.0f
            val struggled = dropped >= 7 || avg > 24.5f
            _ultraState.value = _ultraState.value.copy(
                benchmarkRunning = false,
                showStruggledPrompt = struggled,
                benchmarkAvgFrameMs = avg,
                benchmarkDroppedFrames = dropped
            )
        }
    }

    internal fun recordFrameForBenchmark(deltaMs: Float) {
        if (!_ultraState.value.benchmarkRunning) return
        benchmarkSamples.add(deltaMs)
        if (deltaMs > 24.0f) {
            benchmarkDroppedCount++
        }
    }

    private fun saveMirrorPrefs(
        context: Context,
        mode: CustomizeMotionMode,
        effectMap: Map<UltraEffectId, Boolean>,
        switches: AppMotionCategorySwitches = _categorySwitches.value
    ) {
        try {
            val editor = context.getSharedPreferences(PREFS_MIRROR_NAME, Context.MODE_PRIVATE).edit()
            editor.putBoolean(KEY_STEP7_MIGRATED, true)
            editor.putString(KEY_MODE, mode.wireId)
            editor.putBoolean(KEY_CHAT_MOTION, switches.chatMotion)
            editor.putBoolean(KEY_SCREENS_AND_MENUS, switches.screensAndMenus)
            editor.putBoolean(KEY_TOUCH_AND_HAPTICS, switches.touchAndHaptics)
            editor.putBoolean(KEY_CINEMATIC_EFFECTS, switches.cinematicEffects)
            effectMap.forEach { (eff, value) ->
                editor.putBoolean("ultra_eff_${eff.wireKey}", value)
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    fun notifySheetOpened() {
        _activeSheetCount.value = (_activeSheetCount.value + 1).coerceAtLeast(1)
        (isAnyCustomizeSheetOpen as MutableStateFlow).value = true
    }

    fun notifySheetClosed() {
        val next = (_activeSheetCount.value - 1).coerceAtLeast(0)
        _activeSheetCount.value = next
        (isAnyCustomizeSheetOpen as MutableStateFlow).value = next > 0
    }

    fun markHubSessionOpened() {
        _hasPlayedHubEntryThisOpen.value = false
        _telemetry.value = FrameMonitorTelemetry()
    }

    fun markHubEntryPlayed() {
        _hasPlayedHubEntryThisOpen.value = true
    }

    fun recordRowTapForSharedMorph(itemKey: String) {
        _lastTappedItemKey.value = itemKey
    }

    fun resolveChatTier(context: Context): ResolvedMotionTier {
        val base = resolveTier(context)
        return if (!_categorySwitches.value.chatMotion) ResolvedMotionTier.OFF else base
    }

    fun resolveScreensAndMenusTier(context: Context): ResolvedMotionTier {
        val base = resolveTier(context)
        return if (!_categorySwitches.value.screensAndMenus) ResolvedMotionTier.OFF else base
    }

    fun isTouchAndHapticsEnabled(): Boolean = _categorySwitches.value.touchAndHaptics

    fun isCinematicEffectsExpanded(): Boolean =
        _categorySwitches.value.cinematicEffects || _selectedMode.value == CustomizeMotionMode.ULTRA

    /**
     * Resolves the active motion tier.
     * - Reduce Motion / animator scale 0 ALWAYS overrides to [ResolvedMotionTier.OFF].
     * - [CustomizeMotionMode.AUTO] picks ONLY [ResolvedMotionTier.LITE] or [ResolvedMotionTier.FULL], never [ResolvedMotionTier.ULTRA].
     */
    fun resolveTier(context: Context): ResolvedMotionTier {
        init(context)
        val uiState = UiPrefs.stateFlow.value
        val animatorScale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        } catch (_: Exception) {
            1.0f
        }

        // Reduce Motion / animator scale 0 always overrides to Off
        if (uiState.reduceMotion || animatorScale <= 0.01f) {
            return ResolvedMotionTier.OFF
        }

        return when (_selectedMode.value) {
            CustomizeMotionMode.OFF -> ResolvedMotionTier.OFF
            CustomizeMotionMode.LITE -> {
                val downgraded = _telemetry.value.autoDowngradedTo
                if (downgraded == ResolvedMotionTier.OFF) ResolvedMotionTier.OFF else ResolvedMotionTier.LITE
            }
            CustomizeMotionMode.FULL -> {
                val downgraded = _telemetry.value.autoDowngradedTo
                if (downgraded != null && downgraded.rank < ResolvedMotionTier.FULL.rank) {
                    downgraded
                } else {
                    ResolvedMotionTier.FULL
                }
            }
            CustomizeMotionMode.ULTRA -> {
                if (!canSelectUltra(context)) {
                    return ResolvedMotionTier.FULL
                }
                val downgraded = _telemetry.value.autoDowngradedTo
                if (downgraded != null && downgraded.rank < ResolvedMotionTier.ULTRA.rank) {
                    downgraded
                } else {
                    ResolvedMotionTier.ULTRA
                }
            }
            CustomizeMotionMode.AUTO -> {
                val downgraded = _telemetry.value.autoDowngradedTo
                if (downgraded != null && downgraded.rank <= ResolvedMotionTier.FULL.rank) {
                    return downgraded
                }
                // Auto picks ONLY Lite or Full, never Ultra
                detectHardwareTierForAuto(context, uiState.batteryFriendlyMode || uiState.liteGlass)
            }
        }
    }

    private fun detectHardwareTierForAuto(context: Context, batteryOrLitePref: Boolean): ResolvedMotionTier {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isPowerSaveMode == true || batteryOrLitePref) {
                return ResolvedMotionTier.LITE
            }
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am?.isLowRamDevice == true) {
                return ResolvedMotionTier.LITE
            }
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            if (totalRamGb in 0.1..4.2 || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                ResolvedMotionTier.LITE
            } else {
                ResolvedMotionTier.FULL
            }
        } catch (_: Exception) {
            ResolvedMotionTier.FULL
        }
    }

    /**
     * Executes one step along the Ultra Adaptive Degrade Ladder:
     * `tilt parallax → particles → jelly scroll → blur → aurora → Full tier`
     * Triggered on sustained jank, Battery Saver, or thermal status >= MODERATE.
     */
    internal fun stepUltraAdaptiveDegradeLadder(reasonLabel: String) {
        val currentUltra = _ultraState.value
        val activeUserMap = currentUltra.enabledMap
        val alreadyDegraded = currentUltra.runtimeDegradedEffects

        val nextEffectToDegrade = UltraEffectId.DEGRADE_LADDER_ORDER.firstOrNull { eff ->
            (activeUserMap[eff] == true) && (eff !in alreadyDegraded)
        }

        if (nextEffectToDegrade != null) {
            val updatedDegraded = alreadyDegraded + nextEffectToDegrade
            val notice = currentUltra.oneTimeDegradeNotice
                ?: "Dialed down ${nextEffectToDegrade.title} ($reasonLabel) to keep animations smooth."
            _ultraState.value = currentUltra.copy(
                runtimeDegradedEffects = updatedDegraded,
                oneTimeDegradeNotice = notice
            )
        } else {
            // All ladder effects already dialed down -> step down to Full tier
            if (_telemetry.value.autoDowngradedTo != ResolvedMotionTier.FULL) {
                _telemetry.value = _telemetry.value.copy(autoDowngradedTo = ResolvedMotionTier.FULL)
                val notice = currentUltra.oneTimeDegradeNotice
                    ?: "Switched to Full motion tier ($reasonLabel) to keep frame pacing smooth."
                _ultraState.value = currentUltra.copy(oneTimeDegradeNotice = notice)
            }
        }
    }

    internal fun updateFrameTelemetry(
        context: Context,
        avgMs: Float,
        maxMs: Float,
        droppedCount: Int,
        currentTier: ResolvedMotionTier,
        thermalStatus: Int
    ) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatterySaverOn = pm?.isPowerSaveMode == true
        val isThermalModerateOrHigher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE

        if (currentTier == ResolvedMotionTier.ULTRA) {
            when {
                isThermalModerateOrHigher -> stepUltraAdaptiveDegradeLadder("device warm")
                isBatterySaverOn -> stepUltraAdaptiveDegradeLadder("Battery Saver")
                droppedCount >= 9 -> stepUltraAdaptiveDegradeLadder("frame drops detected")
            }
        }

        val currentDowngrade = _telemetry.value.autoDowngradedTo
        val nextDowngrade = when {
            droppedCount >= 10 && currentTier == ResolvedMotionTier.FULL -> ResolvedMotionTier.LITE
            droppedCount >= 16 && currentTier == ResolvedMotionTier.LITE -> ResolvedMotionTier.OFF
            else -> currentDowngrade
        }
        _telemetry.value = FrameMonitorTelemetry(
            avgFrameTimeMs = avgMs,
            maxFrameTimeMs = maxMs,
            droppedFramesInWindow = droppedCount,
            autoDowngradedTo = nextDowngrade,
            thermalStatus = thermalStatus
        )
    }
}

@Composable
fun rememberResolvedCustomizeMotionTier(): ResolvedMotionTier {
    val context = LocalContext.current
    val mode by CustomizeMotionManager.selectedMode.collectAsState()
    val forceUltra by CustomizeMotionManager.forceEnableUltra.collectAsState()
    val telemetry by CustomizeMotionManager.telemetry.collectAsState()
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    return remember(
        mode,
        forceUltra,
        telemetry.autoDowngradedTo,
        uiPrefs.reduceMotion,
        uiPrefs.batteryFriendlyMode,
        uiPrefs.liteGlass
    ) {
        CustomizeMotionManager.resolveTier(context)
    }
}

@Composable
fun rememberActiveCustomizeMotionTier(): ResolvedMotionTier = rememberResolvedCustomizeMotionTier()

@Composable
fun CustomizeFrameDropMonitorEffect() = CustomizeFrameMonitorEffect()

@Composable
fun UltraHighRefreshRateWindowEffect() = UltraHighFrameRateEffect()

/**
 * Lightweight Choreographer frame monitor + thermal/battery listener + Peak Refresh Rate controller
 * active ONLY while a Customize screen is visible. Stops completely when paused or disposed.
 */
@Composable
fun CustomizeFrameMonitorEffect() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Also manage Ultra Effect 9 (Higher frame rate) while Customize is open
    UltraHighFrameRateEffect()

    DisposableEffect(context, lifecycleOwner) {
        CustomizeMotionManager.init(context)
        val choreographer = Choreographer.getInstance()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var currentThermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else {
            0
        }

        val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            PowerManager.OnThermalStatusChangedListener { status ->
                currentThermalStatus = status
                if (status >= PowerManager.THERMAL_STATUS_MODERATE &&
                    CustomizeMotionManager.resolveTier(context) == ResolvedMotionTier.ULTRA
                ) {
                    CustomizeMotionManager.stepUltraAdaptiveDegradeLadder("thermal status")
                }
            }
        } else {
            null
        }

        var lastFrameTimeNs = 0L
        var sampleCount = 0
        var sumMs = 0f
        var maxMs = 0f
        var droppedInWindow = 0
        var callbackPosted = false

        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!callbackPosted) return
                if (lastFrameTimeNs != 0L) {
                    val deltaMs = (frameTimeNanos - lastFrameTimeNs) / 1_000_000f
                    if (deltaMs in 3f..220f) {
                        CustomizeMotionManager.recordFrameForBenchmark(deltaMs)
                        sampleCount++
                        sumMs += deltaMs
                        if (deltaMs > maxMs) maxMs = deltaMs
                        if (deltaMs > 25.0f) {
                            droppedInWindow++
                        }
                        if (sampleCount >= 45) {
                            val avg = sumMs / sampleCount
                            val tier = CustomizeMotionManager.resolveTier(context)
                            CustomizeMotionManager.updateFrameTelemetry(
                                context = context,
                                avgMs = avg,
                                maxMs = maxMs,
                                droppedCount = droppedInWindow,
                                currentTier = tier,
                                thermalStatus = currentThermalStatus
                            )
                            sampleCount = 0
                            sumMs = 0f
                            maxMs = 0f
                            droppedInWindow = 0
                        }
                    }
                }
                lastFrameTimeNs = frameTimeNanos
                if (callbackPosted) {
                    choreographer.postFrameCallback(this)
                }
            }
        }

        fun startMonitoring() {
            if (!callbackPosted) {
                callbackPosted = true
                lastFrameTimeNs = 0L
                choreographer.postFrameCallback(callback)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                    runCatching {
                        powerManager?.addThermalStatusListener(context.mainExecutor, thermalListener)
                    }
                }
            }
        }

        fun stopMonitoring() {
            if (callbackPosted) {
                callbackPosted = false
                choreographer.removeFrameCallback(callback)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                    runCatching {
                        powerManager?.removeThermalStatusListener(thermalListener)
                    }
                }
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startMonitoring()
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startMonitoring()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> stopMonitoring()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            stopMonitoring()
        }
    }
}

/**
 * Debug-only (`BuildConfig.DEBUG`) compact frame-time HUD badge for Customize screens.
 */
@Composable
fun CustomizeDebugFrameOverlay(modifier: Modifier = Modifier) {
    if (!BuildConfig.DEBUG) return
    val telemetry by CustomizeMotionManager.telemetry.collectAsState()
    val tier = rememberResolvedCustomizeMotionTier()
    val isHealthy = telemetry.avgFrameTimeMs <= 18.5f
    Surface(
        modifier = modifier.testTag("customize_debug_frame_hud"),
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.88f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isHealthy) Color(0xFF22C55E) else Color(0xFFF59E0B))
            )
            Text(
                text = String.format(
                    Locale.US,
                    "%s · %.1fms · drop:%d",
                    tier.label,
                    telemetry.avgFrameTimeMs,
                    telemetry.droppedFramesInWindow
                ),
                color = Color.White,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * 1. Entry: Hub cards rise with a staggered spring (capped at 8 items), animating `graphicsLayer` alpha & translationY.
 */
fun Modifier.customizeStaggeredEntry(
    index: Int,
    playOncePerOpen: Boolean = true
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val alreadyPlayed by CustomizeMotionManager.hasPlayedHubEntryThisOpen.collectAsState()
    val shouldAnimate = !playOncePerOpen || !alreadyPlayed
    val cappedIndex = index.coerceIn(0, CustomizeMotionSpec.MAX_STAGGER_ITEMS - 1)
    val density = LocalDensity.current
    val initialOffsetPx = remember(density, tier) {
        with(density) {
            when (tier) {
                ResolvedMotionTier.ULTRA -> 22.dp.toPx()
                ResolvedMotionTier.FULL -> 18.dp.toPx()
                ResolvedMotionTier.LITE -> 8.dp.toPx()
                ResolvedMotionTier.OFF -> 0f
            }
        }
    }

    val progress = remember { Animatable(if (shouldAnimate) 0f else 1f) }
    LaunchedEffect(shouldAnimate, tier) {
        if (!shouldAnimate) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (cappedIndex > 0 && tier != ResolvedMotionTier.OFF) {
            delay(cappedIndex * CustomizeMotionSpec.STAGGER_STEP_MS)
        }
        when (tier) {
            ResolvedMotionTier.ULTRA -> progress.animateTo(1f, CustomizeMotionSpec.bouncySpring())
            ResolvedMotionTier.FULL -> progress.animateTo(1f, CustomizeMotionSpec.snappySpring())
            ResolvedMotionTier.LITE -> progress.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
            ResolvedMotionTier.OFF -> progress.animateTo(1f, tween(CustomizeMotionSpec.FAST_FADE_MS))
        }
    }

    this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1.2f)
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * initialOffsetPx
    }
}

/**
 * 1b. Icons pop in with a small overshoot on Full/Ultra tier (scale + alpha on Lite, fade on Off), once per open.
 */
fun Modifier.customizeIconOvershootPop(
    index: Int,
    itemKey: String? = null
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val alreadyPlayed by CustomizeMotionManager.hasPlayedHubEntryThisOpen.collectAsState()
    val tappedKey by CustomizeMotionManager.lastTappedItemKey.collectAsState()
    val isMorphingOut = itemKey != null && tappedKey == itemKey

    val scaleAnim = remember { Animatable(if (alreadyPlayed) 1f else 0.72f) }
    LaunchedEffect(alreadyPlayed, tier) {
        if (alreadyPlayed) {
            scaleAnim.snapTo(1f)
            return@LaunchedEffect
        }
        val capped = index.coerceIn(0, CustomizeMotionSpec.MAX_STAGGER_ITEMS - 1)
        if (capped > 0 && tier != ResolvedMotionTier.OFF) {
            delay(capped * CustomizeMotionSpec.STAGGER_STEP_MS + 25L)
        }
        when (tier) {
            ResolvedMotionTier.ULTRA,
            ResolvedMotionTier.FULL -> scaleAnim.animateTo(1f, CustomizeMotionSpec.bouncySpring())
            ResolvedMotionTier.LITE -> scaleAnim.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
            ResolvedMotionTier.OFF -> scaleAnim.snapTo(1f)
        }
    }

    val morphScale by animateFloatAsState(
        targetValue = if (isMorphingOut && tier != ResolvedMotionTier.OFF) 1.18f else 1f,
        animationSpec = CustomizeMotionSpec.snappySpring(),
        label = "icon_morph_scale"
    )

    this.graphicsLayer {
        val s = scaleAnim.value * morphScale
        scaleX = s
        scaleY = s
        alpha = scaleAnim.value.coerceIn(0f, 1f)
    }
}

/**
 * 3. Row tap: press-scale 0.97 + light haptic; plus AGSL shader ripple & 3D specular tilt when Ultra is active.
 */
fun Modifier.customizePressScale097(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this
    val tier = rememberResolvedCustomizeMotionTier()
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            !pressed -> 1f
            tier == ResolvedMotionTier.OFF -> 1f
            else -> 0.97f
        },
        animationSpec = CustomizeMotionSpec.snappySpring(),
        label = "customize_press_097"
    )

    this
        .customizeUltraShaderRipple()
        .customizeUltraSpecular3DTilt(enabled = enabled)
        .pointerInput(enabled) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                SparkHaptics.lightTap(view)
                waitForUpOrCancellation()
                pressed = false
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * 3b. Detail screen header icon that shared-element-morphs in from the tapped Customize row icon.
 */
@Composable
fun CustomizeMorphingHeaderIcon(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
    size: Dp = 56.dp,
    iconSize: Dp = 28.dp
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val density = LocalDensity.current
    val startOffsetPx = remember(density, tier) {
        with(density) { if (tier.isFullOrUltra) (-14).dp.toPx() else 0f }
    }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(tier) {
        when (tier) {
            ResolvedMotionTier.ULTRA,
            ResolvedMotionTier.FULL -> progress.animateTo(1f, CustomizeMotionSpec.bouncySpring())
            ResolvedMotionTier.LITE -> progress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
            ResolvedMotionTier.OFF -> progress.animateTo(1f, tween(120))
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .customizeUltraSpecular3DTilt()
            .graphicsLayer {
                val p = progress.value
                val scale = when (tier) {
                    ResolvedMotionTier.ULTRA,
                    ResolvedMotionTier.FULL -> 0.68f + (0.32f * p)
                    ResolvedMotionTier.LITE -> 0.85f + (0.15f * p)
                    ResolvedMotionTier.OFF -> 1f
                }
                scaleX = scale
                scaleY = scale
                translationY = (1f - p.coerceIn(0f, 1f)) * startOffsetPx
                alpha = p.coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(size * 0.32f))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 4. Predictive back (Android 14+) wrapper on every Customize screen,
 * plus Ultra Effect 1 (real RenderEffect backdrop blur & depth scale when a Customize sheet opens)
 * and one-time adaptive degrade notice banner.
 */
@Composable
fun CustomizePredictiveBackWrapper(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val isSheetOpen by CustomizeMotionManager.isAnyCustomizeSheetOpen.collectAsState()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val density = LocalDensity.current
    val maxSlidePx = remember(density) { with(density) { 28.dp.toPx() } }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = true) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                backProgress = backEvent.progress.coerceIn(0f, 1f)
                swipeEdge = backEvent.swipeEdge
            }
            backProgress = 0f
            onBack()
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .customizeUltraBackdropBlurAndScale(isSheetOpen = isSheetOpen)
            .graphicsLayer {
                if (backProgress > 0f && tier != ResolvedMotionTier.OFF) {
                    val eased = backProgress
                    val s = 1f - (0.06f * eased)
                    scaleX = s
                    scaleY = s
                    val dir = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = dir * maxSlidePx * eased
                    alpha = 1f - (0.12f * eased)
                }
            }
    ) {
        content()

        // One-time adaptive degrade notice pill when Ultra dials down an effect
        val notice = ultraState.oneTimeDegradeNotice
        AnimatedVisibility(
            visible = !notice.isNullOrBlank(),
            enter = fadeIn(tween(180)) + slideInVertically { -it },
            exit = fadeOut(tween(180)) + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 16.dp, end = 16.dp)
        ) {
            if (!notice.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF0F172A).copy(alpha = 0.92f),
                    modifier = Modifier
                        .clickable { CustomizeMotionManager.clearOneTimeDegradeNotice() }
                        .testTag("ultra_degrade_notice_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = notice,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2. Large "Customize" title that collapses into a small centred title on scroll (iOS large-title behaviour).
 * In Ultra mode with Live Glass Blur enabled, applies a frosted glass backdrop & gyroscope tilt depth.
 */
@Composable
fun CustomizeCollapsibleLargeTitleBar(
    title: String,
    collapseFractionProvider: () -> Float,
    onBack: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null
) {
    val view = LocalView.current
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val liveGlassActive = ultraState.isEffectivelyActive(UltraEffectId.LIVE_GLASS_BLUR, tier)
    val gyroOffset by rememberUltraGyroscopeParallaxOffset()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (liveGlassActive) {
                    Color.White.copy(alpha = 0.84f)
                } else {
                    CustomizePalette.Background
                }
            )
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = {
                    SparkHaptics.lightTap(view)
                    onBack()
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .testTag("customize_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = CustomizePalette.PrimaryText
                )
            }

            // Small centred title fades & slides in as the large title collapses
            Text(
                text = title,
                color = CustomizePalette.PrimaryText,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        val f = collapseFractionProvider().coerceIn(0f, 1f)
                        val smallProgress = ((f - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        alpha = smallProgress
                        translationY = (1f - smallProgress) * 6.dp.toPx() + (gyroOffset.y * 0.2f)
                        translationX = gyroOffset.x * 0.25f
                    }
            )

            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CustomizeDebugFrameOverlay()
                if (trailingContent != null) {
                    trailingContent()
                }
            }
        }

        // Subtle divider that fades in once collapsed
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .graphicsLayer {
                    val f = collapseFractionProvider().coerceIn(0f, 1f)
                    alpha = ((f - 0.5f) / 0.5f).coerceIn(0f, 1f)
                }
                .background(CustomizePalette.Divider)
        )
    }
}

/**
 * Large scrolling header title block that scales down and fades out as the list scrolls.
 * In Ultra mode, renders the soft animated Aurora light-colour mesh + optional gyroscope tilt parallax.
 */
@Composable
fun CustomizeLargeTitleHeaderItem(
    title: String,
    subtitle: String? = null,
    collapseFractionProvider: () -> Float
) {
    val gyroOffset by rememberUltraGyroscopeParallaxOffset()

    Box(modifier = Modifier.fillMaxWidth()) {
        // Ultra Effect 2: Soft animated Aurora header mesh (renders only when Ultra + AURORA_HEADER is active and screen is visible)
        UltraAuroraHeaderMesh(
            collapseFractionProvider = collapseFractionProvider,
            gyroOffsetProvider = { gyroOffset }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .graphicsLayer {
                    val f = collapseFractionProvider().coerceIn(0f, 1f)
                    val largeAlpha = (1f - (f * 1.35f)).coerceIn(0f, 1f)
                    alpha = largeAlpha
                    val s = 1f - (0.06f * f)
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    translationY = (-f * 10.dp.toPx()) + (gyroOffset.y * 0.45f)
                    translationX = gyroOffset.x * 0.55f
                }
        ) {
            Text(
                text = title,
                color = CustomizePalette.PrimaryText,
                fontSize = 31.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = CustomizePalette.SecondaryText,
                    fontSize = 14.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

/**
 * 5. Changing values (Connected / Set up / voice name / plugin count) use a slide-crossfade;
 * numeric counts roll up smoothly.
 */
@Composable
fun SlideCrossfadeValueText(
    text: String,
    color: Color = CustomizePalette.SecondaryText,
    fontSizeSp: Int = 14,
    fontWeight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val numericPrefix = remember(text) {
        text.trim().takeWhile { it.isDigit() }.toIntOrNull()
    }

    AnimatedContent(
        targetState = text to numericPrefix,
        transitionSpec = {
            if (tier == ResolvedMotionTier.OFF) {
                fadeIn(tween(120)) togetherWith fadeOut(tween(120))
            } else {
                val prevNum = initialState.second
                val nextNum = targetState.second
                val direction = if (prevNum != null && nextNum != null && nextNum < prevNum) -1 else 1
                ContentTransform(
                    targetContentEnter = slideInVertically(
                        animationSpec = CustomizeMotionSpec.snappySpring(),
                        initialOffsetY = { fullHeight -> direction * (fullHeight * 2 / 3) }
                    ) + fadeIn(tween(150)),
                    initialContentExit = slideOutVertically(
                        animationSpec = CustomizeMotionSpec.snappySpring(),
                        targetOffsetY = { fullHeight -> -direction * (fullHeight * 2 / 3) }
                    ) + fadeOut(tween(130))
                )
            }
        },
        label = "slide_crossfade_value",
        modifier = modifier
    ) { (currentText, _) ->
        Text(
            text = currentText,
            color = color,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 6a. Glass-capsule switch whose thumb stretches on press and follows the finger with haptic tick.
 * When Ultra + LIQUID_MORPH is active, renders a metaball liquid stretch bridge and ultra liquid spring.
 */
@Composable
fun StretchGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val isLiquidMorphActive = ultraState.isEffectivelyActive(UltraEffectId.LIQUID_MORPH, tier)
    val view = LocalView.current
    val density = LocalDensity.current

    var isPressed by remember { mutableStateOf(false) }
    var dragProgress by remember(checked) { mutableFloatStateOf(if (checked) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }

    val animatedProgress by animateFloatAsState(
        targetValue = if (isDragging) dragProgress else if (checked) 1f else 0f,
        animationSpec = when {
            tier == ResolvedMotionTier.OFF -> tween(110)
            isLiquidMorphActive -> CustomizeMotionSpec.ultraLiquidSpring()
            else -> CustomizeMotionSpec.snappySpring()
        },
        label = "switch_thumb_pos"
    )

    val stretchX by animateFloatAsState(
        targetValue = when {
            !(isPressed || isDragging) -> 1f
            isLiquidMorphActive -> 1.32f
            tier.isFullOrUltra -> 1.22f
            else -> 1f
        },
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "switch_thumb_stretch_x"
    )

    val stretchY by animateFloatAsState(
        targetValue = when {
            !(isPressed || isDragging) -> 1f
            isLiquidMorphActive -> 0.84f
            tier.isFullOrUltra -> 0.90f
            else -> 1f
        },
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "switch_thumb_stretch_y"
    )

    val activeAccent = com.example.ui.theme.LocalSparkAccent.current
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val activeTrackColor by animateColorAsState(
        targetValue = activeAccent.fillColor(isDark),
        animationSpec = tween(220),
        label = "stretch_switch_accent"
    )
    val trackWidth = 52.dp
    val trackHeight = 30.dp
    val thumbBaseSize = 24.dp
    val travelPx = with(density) { (trackWidth - thumbBaseSize - 6.dp).toPx() }

    val trackColor = if (animatedProgress >= 0.5f) {
        activeTrackColor
    } else {
        Color(0xFFE2E8F0)
    }

    val isBlackAccentInDark = isDark && activeAccent == com.example.ui.theme.SparkAccent.BLACK && animatedProgress >= 0.5f
    val thumbColor = if (isBlackAccentInDark) Color(0xFF0B0B0F) else Color.White

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .size(width = trackWidth, height = trackHeight)
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) trackColor else trackColor.copy(alpha = 0.45f))
            .customizeUltraShaderRipple()
            .drawBehind {
                if (isLiquidMorphActive) {
                    drawLiquidMetaballBridge(
                        progress = animatedProgress,
                        isInteracting = isPressed || isDragging,
                        color = thumbColor
                    )
                }
            }
            .pointerInput(enabled, checked) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        SparkHaptics.lightTap(view)
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        UltraHapticChoreography.playDetentTick(view)
                        onCheckedChange(!checked)
                    }
                )
            }
            .pointerInput(enabled, checked, travelPx) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        isPressed = true
                        dragProgress = if (checked) 1f else 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val prevHalf = dragProgress >= 0.5f
                        dragProgress = (dragProgress + (dragAmount / travelPx.coerceAtLeast(1f))).coerceIn(0f, 1f)
                        val nextHalf = dragProgress >= 0.5f
                        if (prevHalf != nextHalf) {
                            UltraHapticChoreography.playDetentTick(view)
                        }
                    },
                    onDragEnd = {
                        val targetChecked = dragProgress >= 0.5f
                        isDragging = false
                        isPressed = false
                        if (targetChecked != checked) {
                            UltraHapticChoreography.playDetentTick(view)
                            onCheckedChange(targetChecked)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        isPressed = false
                    }
                )
            }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(thumbBaseSize)
                .graphicsLayer {
                    translationX = animatedProgress * travelPx
                    scaleX = stretchX
                    scaleY = stretchY
                }
                .clip(CircleShape)
                .background(thumbColor)
                .border(1.dp, thumbColor.copy(alpha = 0.85f), CircleShape)
        )
    }
}

/**
 * 6b. 3-step snapping slider with glass-capsule thumb that stretches on press, follows the finger,
 * triggers matched haptic choreography at each detent, and shows a live value bubble above the thumb.
 */
@Composable
fun DetentStepSliderWithBubble(
    label: String,
    stepValue: Int,
    stepLabels: List<String> = listOf("Less", "Default", "More"),
    onStepChange: (Int) -> Unit,
    testTag: String
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val view = LocalView.current
    val density = LocalDensity.current
    val clampedStep = stepValue.coerceIn(0, 2)
    val currentStepLabel = stepLabels.getOrElse(clampedStep) { "Default" }

    var isInteracting by remember { mutableStateOf(false) }
    var continuousFraction by remember(clampedStep) {
        mutableFloatStateOf(clampedStep / 2f)
    }
    var lastDetentStep by remember { mutableIntStateOf(clampedStep) }

    val thumbFraction by animateFloatAsState(
        targetValue = if (isInteracting) continuousFraction else clampedStep / 2f,
        animationSpec = if (tier == ResolvedMotionTier.OFF) tween(100) else CustomizeMotionSpec.snappySpring(),
        label = "slider_thumb_fraction"
    )

    val thumbStretchX by animateFloatAsState(
        targetValue = if (isInteracting && tier.isFullOrUltra) 1.22f else 1f,
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "slider_thumb_stretch_x"
    )

    val bubbleScale by animateFloatAsState(
        targetValue = if (isInteracting && tier != ResolvedMotionTier.OFF) 1f else 0f,
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "slider_bubble_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = CustomizePalette.PrimaryText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            val activeAccent = com.example.ui.theme.LocalSparkAccent.current
            val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
            val sliderAccent = activeAccent.fillColor(isDark)
            SlideCrossfadeValueText(
                text = currentStepLabel,
                color = activeAccent.linkColor(isDark),
                fontSizeSp = 13,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val activeAccent = com.example.ui.theme.LocalSparkAccent.current
            val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
            val sliderAccent = activeAccent.fillColor(isDark)
            val thumbWidth = 34.dp
            val thumbHeight = 22.dp
            val trackUsableWidthPx = with(density) { (maxWidth - thumbWidth).toPx().coerceAtLeast(1f) }
            val fullWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }

            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFE2E8F0))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = thumbFraction.coerceIn(0.04f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(sliderAccent)
                )
            }

            // 3 Detent dots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (dotIndex in 0..2) {
                    val active = dotIndex <= clampedStep
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) Color.White.copy(alpha = 0.9f)
                                else Color(0xFF94A3B8).copy(alpha = 0.6f)
                            )
                    )
                }
            }

            // Live floating value bubble above thumb
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (thumbFraction * trackUsableWidthPx).roundToInt(),
                            y = with(density) { (-24).dp.roundToPx() }
                        )
                    }
                    .graphicsLayer {
                        scaleX = bubbleScale
                        scaleY = bubbleScale
                        alpha = bubbleScale.coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(CustomizePalette.PrimaryText)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = currentStepLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Stretching Glass-Capsule Thumb
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (thumbFraction * trackUsableWidthPx).roundToInt(),
                            y = 0
                        )
                    }
                    .size(width = thumbWidth, height = thumbHeight)
                    .graphicsLayer {
                        scaleX = thumbStretchX
                        scaleY = if (isInteracting && tier.isFullOrUltra) 0.90f else 1f
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.96f))
                    .border(
                        width = 1.5.dp,
                        color = CustomizePalette.AccentBlue.copy(alpha = if (isInteracting) 0.85f else 0.45f),
                        shape = RoundedCornerShape(999.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = 12.dp, height = 4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CustomizePalette.AccentBlue.copy(alpha = 0.65f))
                )
            }

            // Gesture surface
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(fullWidthPx) {
                        detectTapGestures(
                            onPress = { offset ->
                                isInteracting = true
                                val frac = (offset.x / fullWidthPx).coerceIn(0f, 1f)
                                continuousFraction = frac
                                val snapped = (frac * 2f).roundToInt().coerceIn(0, 2)
                                if (snapped != lastDetentStep) {
                                    lastDetentStep = snapped
                                    UltraHapticChoreography.playDetentTick(view)
                                    onStepChange(snapped)
                                } else {
                                    SparkHaptics.lightTap(view)
                                }
                                tryAwaitRelease()
                                isInteracting = false
                                continuousFraction = lastDetentStep / 2f
                            }
                        )
                    }
                    .pointerInput(fullWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isInteracting = true
                                continuousFraction = (offset.x / fullWidthPx).coerceIn(0f, 1f)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val nextFrac = (continuousFraction + (dragAmount / fullWidthPx)).coerceIn(0f, 1f)
                                continuousFraction = nextFrac
                                val snapped = (nextFrac * 2f).roundToInt().coerceIn(0, 2)
                                if (snapped != lastDetentStep) {
                                    lastDetentStep = snapped
                                    UltraHapticChoreography.playDetentTick(view)
                                    onStepChange(snapped)
                                }
                            },
                            onDragEnd = {
                                isInteracting = false
                                continuousFraction = lastDetentStep / 2f
                            },
                            onDragCancel = {
                                isInteracting = false
                                continuousFraction = lastDetentStep / 2f
                            }
                        )
                    }
            )
        }
    }
}

/**
 * 7. Bottom sheet content wrapper with spring-in, velocity-aware rubber-band drag feel,
 * and automatic notification to [CustomizeMotionManager] so Ultra Effect 1 (Live glass blur + background depth scale)
 * blurs and scales back the Customize screen while the sheet is open.
 */
@Composable
fun VelocityRubberBandSheetContent(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 110.dp.toPx() } }

    val entryAnim = remember { Animatable(0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        CustomizeMotionManager.notifySheetOpened()
        onDispose {
            CustomizeMotionManager.notifySheetClosed()
        }
    }

    LaunchedEffect(tier) {
        when (tier) {
            ResolvedMotionTier.ULTRA,
            ResolvedMotionTier.FULL -> entryAnim.animateTo(1f, CustomizeMotionSpec.snappySpring())
            ResolvedMotionTier.LITE -> entryAnim.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
            ResolvedMotionTier.OFF -> entryAnim.snapTo(1f)
        }
    }

    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = CustomizeMotionSpec.snappySpring(),
        label = "sheet_rubber_band"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        val next = dragOffsetPx + dragAmount
                        dragOffsetPx = if (next < 0f) {
                            next * 0.22f
                        } else {
                            next
                        }
                    },
                    onDragEnd = {
                        if (dragOffsetPx > dismissThresholdPx) {
                            dragOffsetPx = 0f
                            onDismissRequest()
                        } else {
                            dragOffsetPx = 0f
                        }
                    },
                    onDragCancel = {
                        dragOffsetPx = 0f
                    }
                )
            }
            .graphicsLayer {
                val p = entryAnim.value
                alpha = p.coerceIn(0f, 1f)
                translationY = ((1f - p) * 28.dp.toPx()) + animatedDragOffset
            }
    ) {
        content()
    }
}

/**
 * 8. Memory summary: paragraphs reveal one by one (fade + small rise), once.
 */
fun Modifier.customizeParagraphRevealOnce(
    paragraphIndex: Int,
    alreadyRevealed: Boolean
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val density = LocalDensity.current
    val risePx = remember(density, tier) {
        with(density) { if (tier == ResolvedMotionTier.OFF) 0f else 10.dp.toPx() }
    }
    val progress = remember { Animatable(if (alreadyRevealed) 1f else 0f) }

    LaunchedEffect(alreadyRevealed, tier) {
        if (alreadyRevealed) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val capped = paragraphIndex.coerceIn(0, CustomizeMotionSpec.MAX_STAGGER_ITEMS - 1)
        if (capped > 0 && tier != ResolvedMotionTier.OFF) {
            delay(capped * 55L)
        }
        when (tier) {
            ResolvedMotionTier.ULTRA,
            ResolvedMotionTier.FULL -> progress.animateTo(1f, CustomizeMotionSpec.softSpring())
            ResolvedMotionTier.LITE -> progress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
            ResolvedMotionTier.OFF -> progress.animateTo(1f, tween(120))
        }
    }

    this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * risePx
    }
}

/**
 * 9a. Success: draw-on checkmark plus one soft ring pulse (connect, save, mode start).
 * When Ultra is active, also renders the 60-particle single-canvas burst (`UltraParticleBurstCanvas`)
 * and plays matched success haptic choreography (`UltraHapticChoreography.playSuccessChord`).
 */
@Composable
fun DrawOnCheckmarkBadge(
    triggerKey: Long,
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFF16A34A),
    size: Dp = 24.dp
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val view = LocalView.current
    val checkProgress = remember(triggerKey) { Animatable(0f) }
    val ringProgress = remember(triggerKey) { Animatable(0f) }

    LaunchedEffect(triggerKey, tier) {
        if (triggerKey <= 0L) return@LaunchedEffect
        UltraHapticChoreography.playSuccessChord(view)
        if (tier == ResolvedMotionTier.OFF) {
            checkProgress.snapTo(1f)
            ringProgress.snapTo(1f)
        } else {
            launch {
                checkProgress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            }
            launch {
                ringProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            }
        }
    }

    if (triggerKey <= 0L) return

    Box(
        modifier = modifier.size(size * 1.9f),
        contentAlignment = Alignment.Center
    ) {
        // Ultra Effect 5: Pooled 60-particle burst drawn on a single Canvas (only active in Ultra tier)
        UltraParticleBurstCanvas(
            triggerKey = triggerKey,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .size(size)
                .testTag("draw_on_checkmark_badge")
        ) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension * 0.36f

            // Single soft ring pulse
            val rp = ringProgress.value
            if (rp in 0.01f..0.99f && tier != ResolvedMotionTier.OFF) {
                drawCircle(
                    color = tint.copy(alpha = (1f - rp) * 0.42f),
                    radius = baseRadius * (1f + 0.55f * rp),
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Badge circle
            drawCircle(
                color = tint.copy(alpha = 0.14f),
                radius = baseRadius,
                center = center
            )

            // Draw-on 2-segment checkmark
            val cp = checkProgress.value.coerceIn(0f, 1f)
            val p1 = Offset(this.size.width * 0.30f, this.size.height * 0.52f)
            val p2 = Offset(this.size.width * 0.45f, this.size.height * 0.66f)
            val p3 = Offset(this.size.width * 0.72f, this.size.height * 0.36f)

            val strokeWidth = 2.2.dp.toPx()
            if (cp > 0f) {
                val seg1Frac = (cp / 0.42f).coerceIn(0f, 1f)
                val seg1End = Offset(
                    x = p1.x + (p2.x - p1.x) * seg1Frac,
                    y = p1.y + (p2.y - p1.y) * seg1Frac
                )
                drawLine(
                    color = tint,
                    start = p1,
                    end = seg1End,
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }
            if (cp > 0.42f) {
                val seg2Frac = ((cp - 0.42f) / 0.58f).coerceIn(0f, 1f)
                val seg2End = Offset(
                    x = p2.x + (p3.x - p2.x) * seg2Frac,
                    y = p2.y + (p3.y - p2.y) * seg2Frac
                )
                drawLine(
                    color = tint,
                    start = p2,
                    end = seg2End,
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * 9b. Error: short 3-step horizontal shake with a red hairline border + matched error haptic choreography.
 */
fun Modifier.customizeErrorShakeAndBorder(
    errorMessage: String?,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp)
): Modifier = composed {
    val tier = rememberResolvedCustomizeMotionTier()
    val view = LocalView.current
    val density = LocalDensity.current
    val maxShakePx = remember(density) { with(density) { 7.dp.toPx() } }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) {
            UltraHapticChoreography.playErrorPulse(view)
            if (tier != ResolvedMotionTier.OFF) {
                shakeOffset.animateTo(-maxShakePx, tween(45))
                shakeOffset.animateTo(maxShakePx * 0.8f, tween(50))
                shakeOffset.animateTo(-maxShakePx * 0.45f, tween(45))
                shakeOffset.animateTo(0f, tween(45))
            }
        } else {
            shakeOffset.snapTo(0f)
        }
    }

    val hasError = !errorMessage.isNullOrBlank()
    this
        .graphicsLayer {
            translationX = shakeOffset.value
        }
        .then(
            if (hasError) {
                Modifier.border(1.dp, Color(0xFFDC2626).copy(alpha = 0.65f), shape)
            } else {
                Modifier
            }
        )
}

/**
 * 10. Skeleton placeholder card: shown ONLY for slow-network states (>280ms loading),
 * and rendered static on Lite/Off tiers.
 */
@Composable
fun SlowNetworkSkeletonCard(
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    lineCount: Int = 3
) {
    val tier = rememberResolvedCustomizeMotionTier()
    var showSkeleton by remember(isLoading) { mutableStateOf(false) }
    val pulseAlpha = remember { Animatable(0.55f) }

    LaunchedEffect(isLoading, tier) {
        if (!isLoading) {
            showSkeleton = false
            return@LaunchedEffect
        }
        delay(280L)
        showSkeleton = true
        if (tier.isFullOrUltra) {
            repeat(2) {
                pulseAlpha.animateTo(0.9f, tween(360))
                pulseAlpha.animateTo(0.55f, tween(360))
            }
        } else {
            pulseAlpha.snapTo(0.75f)
        }
    }

    if (!showSkeleton) return

    CustomizeGroupCard(
        modifier = modifier
            .graphicsLayer { alpha = pulseAlpha.value }
            .testTag("customize_slow_network_skeleton")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            for (i in 0 until lineCount.coerceIn(1, 5)) {
                val widthFrac = when (i) {
                    0 -> 0.48f
                    lineCount - 1 -> 0.68f
                    else -> 0.92f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(widthFrac)
                        .height(if (i == 0) 14.dp else 11.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFE2E8F0))
                )
            }
        }
    }
}

/**
 * Step 6B Motion Settings Sheet ("Motion" row in Customize):
 * - Segmented control: `Auto | Off | Lite | Full | Ultra`
 * - Short description + Performance-Impact Meter (`Low` / `Medium` / `High` / `Very high`)
 * - "Needs a powerful phone" chip on Ultra
 * - Device Gating card with plain reason & "Enable anyway" button when hardware is weaker
 * - 3-second Choreographer frame benchmark alert ("Your phone struggled with Ultra" -> "Switch to Full" / "Keep Ultra")
 * - Live preview card that animates ONLY while the sheet is visible
 * - "Ultra effects" list with 1 switch per effect (all 10 effects; all ON by default except Tilt parallax)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeMotionSettingsSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val selectedMode by CustomizeMotionManager.selectedMode.collectAsState()
    val resolvedTier = rememberResolvedCustomizeMotionTier()
    val telemetry by CustomizeMotionManager.telemetry.collectAsState()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val eligibility by CustomizeMotionManager.hardwareEligibility.collectAsState()
    val forceUltra by CustomizeMotionManager.forceEnableUltra.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var previewSwitchChecked by remember { mutableStateOf(true) }
    var previewSliderStep by remember { mutableIntStateOf(1) }
    var previewCheckTrigger by remember { mutableStateOf(System.currentTimeMillis()) }
    var inspectedMode by remember(selectedMode) { mutableStateOf(selectedMode) }
    var showRiskExplainForUltra by remember { mutableStateOf(false) }

    val isUltraSelectable = eligibility.isEligibleByDefault || forceUltra

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        VelocityRubberBandSheetContent(onDismissRequest = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Motion",
                            color = CustomizePalette.PrimaryText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Active tier: ${resolvedTier.label}" +
                                (telemetry.autoDowngradedTo?.let { " (auto-scaled for smooth FPS)" } ?: ""),
                            color = CustomizePalette.SecondaryText,
                            fontSize = 13.sp
                        )
                    }
                    DrawOnCheckmarkBadge(triggerKey = previewCheckTrigger)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Segmented Control: Auto | Off | Lite | Full | Ultra
                val segmentedOrder = remember {
                    listOf(
                        CustomizeMotionMode.AUTO,
                        CustomizeMotionMode.OFF,
                        CustomizeMotionMode.LITE,
                        CustomizeMotionMode.FULL,
                        CustomizeMotionMode.ULTRA
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFEFF2F7),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("motion_segmented_control")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        segmentedOrder.forEach { mode ->
                            val isSelected = selectedMode == mode
                            val isDisabledUltra = mode == CustomizeMotionMode.ULTRA && !isUltraSelectable
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    isSelected -> Color.White
                                    else -> Color.Transparent
                                },
                                shadowElevation = if (isSelected) 2.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        inspectedMode = mode
                                        if (isDisabledUltra) {
                                            SparkHaptics.lightTap(view)
                                            showRiskExplainForUltra = true
                                        } else {
                                            UltraHapticChoreography.playDetentTick(view)
                                            CustomizeMotionManager.setMode(context, mode)
                                            previewCheckTrigger = System.currentTimeMillis()
                                        }
                                    }
                                    .testTag("motion_segment_${mode.wireId}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.label,
                                        color = when {
                                            isSelected -> CustomizePalette.PrimaryText
                                            isDisabledUltra -> CustomizePalette.SecondaryText.copy(alpha = 0.55f)
                                            else -> CustomizePalette.SecondaryText
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Selected / Inspected Mode Summary Card with Description, Performance-Impact Meter & "Needs a powerful phone" chip
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CustomizePalette.Background,
                    border = BorderStroke(1.dp, CustomizePalette.CardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("motion_selected_mode_summary_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = when (inspectedMode) {
                                        CustomizeMotionMode.AUTO -> Icons.Default.Speed
                                        CustomizeMotionMode.OFF -> Icons.Default.Check
                                        CustomizeMotionMode.LITE -> Icons.Default.Animation
                                        CustomizeMotionMode.FULL -> Icons.Default.Bolt
                                        CustomizeMotionMode.ULTRA -> Icons.Default.AutoAwesome
                                    },
                                    contentDescription = null,
                                    tint = CustomizePalette.AccentBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${inspectedMode.label} Motion",
                                    color = CustomizePalette.PrimaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (inspectedMode == CustomizeMotionMode.ULTRA) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFFFEF3C7),
                                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                                    modifier = Modifier.testTag("ultra_powerful_phone_chip")
                                ) {
                                    Text(
                                        text = "Needs a powerful phone",
                                        color = Color(0xFFB45309),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = inspectedMode.description,
                            color = CustomizePalette.SecondaryText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )

                        // Performance-Impact Meter (Low / Medium / High / Very high)
                        PerformanceImpactMeterRow(
                            impactLabel = inspectedMode.impactLabel,
                            activeBars = inspectedMode.impactLevelBars
                        )

                        // Gating reason & "Enable anyway" button when Ultra is gated on weaker devices
                        if (inspectedMode == CustomizeMotionMode.ULTRA && !isUltraSelectable) {
                            HorizontalDivider(color = CustomizePalette.Divider)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = eligibility.plainReasonIfGated
                                        ?: "Requires Android 12+, 6 GB+ RAM, and non-low-RAM hardware.",
                                    color = Color(0xFFB45309),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (showRiskExplainForUltra) {
                                    Text(
                                        text = "Enabling Ultra on this device may cause dropped frames, higher battery use, and thermal throttling. Spark will automatically dial down effects if jank occurs.",
                                        color = CustomizePalette.SecondaryText,
                                        fontSize = 12.sp
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            if (!showRiskExplainForUltra) {
                                                showRiskExplainForUltra = true
                                            } else {
                                                CustomizeMotionManager.enableUltraAnywayOnWeakDevice(context)
                                                previewCheckTrigger = System.currentTimeMillis()
                                            }
                                        },
                                        modifier = Modifier.testTag("ultra_enable_anyway_button")
                                    ) {
                                        Text(
                                            text = if (showRiskExplainForUltra) "Confirm: Enable anyway" else "Enable anyway",
                                            color = CustomizePalette.AccentBlue,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3-Second Choreographer Frame Monitor Result Banner ("Your phone struggled with Ultra")
                if (selectedMode == CustomizeMotionMode.ULTRA && ultraState.showStruggledPrompt) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ultra_struggled_prompt_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFDC2626),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Your phone struggled with Ultra",
                                    color = Color(0xFF991B1B),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "During the 3-second frame check, several frames dropped (${ultraState.benchmarkDroppedFrames} drops, avg ${String.format(Locale.US, "%.1f", ultraState.benchmarkAvgFrameMs)} ms). Switch to Full for smoother 60fps+ animations, or keep Ultra.",
                                color = Color(0xFF7F1D1D),
                                fontSize = 12.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        CustomizeMotionManager.switchFromStruggledUltraToFull(context)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CustomizePalette.PrimaryText,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ultra_struggled_switch_to_full")
                                ) {
                                    Text("Switch to Full", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        CustomizeMotionManager.dismissStruggledPromptAndKeepUltra()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ultra_struggled_keep_ultra")
                                ) {
                                    Text("Keep Ultra", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else if (selectedMode == CustomizeMotionMode.ULTRA && ultraState.benchmarkRunning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Running 3-second Choreographer frame pacing check…",
                        color = CustomizePalette.AccentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive Live Preview card (animates ONLY while this sheet is visible)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CustomizePalette.CardSurface,
                    border = BorderStroke(1.dp, CustomizePalette.CardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .customizeUltraSpecular3DTilt()
                        .testTag("motion_live_preview_card")
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Subtle Aurora preview mesh when Ultra is active
                        UltraAuroraHeaderMesh(
                            collapseFractionProvider = { 0f },
                            modifier = Modifier.matchParentSize()
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Live Motion Preview",
                                        color = CustomizePalette.PrimaryText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    SlideCrossfadeValueText(
                                        text = when {
                                            resolvedTier == ResolvedMotionTier.ULTRA -> "Ultra shaders, aurora & particles active"
                                            previewSwitchChecked -> "Glass stretch & spring physics active"
                                            else -> "Tap or drag controls to test"
                                        },
                                        color = CustomizePalette.SecondaryText,
                                        fontSizeSp = 12
                                    )
                                }
                                StretchGlassSwitch(
                                    checked = previewSwitchChecked,
                                    onCheckedChange = {
                                        previewSwitchChecked = it
                                        previewCheckTrigger = System.currentTimeMillis()
                                    },
                                    testTag = "motion_preview_switch"
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            DetentStepSliderWithBubble(
                                label = "Detent spring & bubble",
                                stepValue = previewSliderStep,
                                stepLabels = listOf("Calm", "Balanced", "Snappy"),
                                onStepChange = {
                                    previewSliderStep = it
                                    previewCheckTrigger = System.currentTimeMillis()
                                },
                                testTag = "motion_preview_slider"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Step 7: Four Category Switches ("Chat motion", "Screens and menus", "Touch feedback and haptics", "Cinematic effects")
                val categorySwitches by CustomizeMotionManager.categorySwitches.collectAsState()
                AnimationsCategorySwitchesSection(
                    categorySwitches = categorySwitches,
                    selectedMode = selectedMode,
                    ultraState = ultraState,
                    eligibility = eligibility,
                    onToggleChanged = { previewCheckTrigger = System.currentTimeMillis() }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // "Reset to recommended" text button
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = {
                            SparkHaptics.lightTap(view)
                            CustomizeMotionManager.resetToRecommended(context)
                            inspectedMode = CustomizeMotionMode.AUTO
                            previewCheckTrigger = System.currentTimeMillis()
                        },
                        modifier = Modifier.testTag("animations_reset_to_recommended_button")
                    ) {
                        Text(
                            text = "Reset to recommended",
                            color = com.example.ui.theme.LocalSparkAccent.current.linkColor(com.example.ui.theme.LocalSparkTokens.current.isDark),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
fun AnimationsCategorySwitchesSection(
    categorySwitches: AppMotionCategorySwitches,
    selectedMode: CustomizeMotionMode,
    ultraState: UltraEffectsState,
    eligibility: UltraHardwareEligibility,
    onToggleChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val isDark = tokens.isDark
    val cardBg = if (isDark) Color(0xFF121215) else CustomizePalette.CardSurface
    val cardBorder = if (isDark) Color(0xFF242428) else CustomizePalette.CardBorder
    val dividerColor = if (isDark) Color(0xFF222226) else CustomizePalette.Divider
    val primaryTextColor = if (isDark) Color(0xFFF5F5F7) else CustomizePalette.PrimaryText
    val secondaryTextColor = if (isDark) Color(0xFF9A9AA3) else CustomizePalette.SecondaryText
    val cinematicExpanded = categorySwitches.cinematicEffects || selectedMode == CustomizeMotionMode.ULTRA

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("animations_four_switches_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Chat motion
            AnimationsCategorySwitchRow(
                title = "Chat motion",
                subtitle = "Flying send bubble, batched streaming, thinking pulse & follow-up stagger",
                checked = categorySwitches.chatMotion && selectedMode != CustomizeMotionMode.OFF,
                onCheckedChange = { enabled ->
                    CustomizeMotionManager.setChatMotionEnabled(context, enabled)
                    onToggleChanged()
                },
                testTag = "switch_animations_chat_motion"
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.75.dp,
                color = dividerColor
            )

            // 2. Screens and menus
            AnimationsCategorySwitchRow(
                title = "Screens and menus",
                subtitle = "Shared-axis transitions, sidebar parallax, popovers & bottom-sheet springs",
                checked = categorySwitches.screensAndMenus && selectedMode != CustomizeMotionMode.OFF,
                onCheckedChange = { enabled ->
                    CustomizeMotionManager.setScreensAndMenusEnabled(context, enabled)
                    onToggleChanged()
                },
                testTag = "switch_animations_screens_and_menus"
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.75.dp,
                color = dividerColor
            )

            // 3. Touch feedback and haptics
            AnimationsCategorySwitchRow(
                title = "Touch feedback and haptics",
                subtitle = "Press spring scale (0.96–0.97), icon morphs & tactile haptic ticks",
                checked = categorySwitches.touchAndHaptics,
                onCheckedChange = { enabled ->
                    CustomizeMotionManager.setTouchAndHapticsEnabled(context, enabled)
                    onToggleChanged()
                },
                testTag = "switch_animations_touch_and_haptics"
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.75.dp,
                color = dividerColor
            )

            // 4. Cinematic effects (expands to the Ultra effect list from 6B)
            AnimationsCategorySwitchRow(
                title = "Cinematic effects",
                subtitle = "Transient motion blur, specular depth, shader ripples & particle bursts",
                checked = cinematicExpanded,
                onCheckedChange = { enabled ->
                    CustomizeMotionManager.setCinematicEffectsEnabled(context, enabled)
                    onToggleChanged()
                },
                testTag = "switch_animations_cinematic_effects"
            )
        }
    }

    // Expands to the Ultra effect list from Step 6B when Cinematic effects / Ultra is active
    if (cinematicExpanded) {
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Ultra effects",
            color = primaryTextColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Keep only the effects your phone handles smoothly. Saved locally on this device.",
            color = secondaryTextColor,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ultra_effects_list_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                UltraEffectId.entries.forEachIndexed { idx, effect ->
                    val isChecked = ultraState.isUserEnabled(effect)
                    val isRuntimeDegraded = effect in ultraState.runtimeDegradedEffects
                    val agslUnsupported = effect.requiresAndroid13Agsl && !eligibility.isAgslSupportedAndroid13Plus

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("ultra_effect_row_${effect.wireKey}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = effect.title,
                                    color = primaryTextColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (isRuntimeDegraded) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isDark) Color(0xFF2B2112) else Color(0xFFFEF3C7)
                                    ) {
                                        Text(
                                            text = "Dialed down",
                                            color = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (agslUnsupported) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isDark) Color(0xFF1E1E22) else Color(0xFFF1F5F9)
                                    ) {
                                        Text(
                                            text = "Canvas fallback (< Android 13)",
                                            color = secondaryTextColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = effect.description,
                                color = secondaryTextColor,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                            if (!effect.batteryNote.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = effect.batteryNote,
                                    color = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        StretchGlassSwitch(
                            checked = isChecked && !isRuntimeDegraded,
                            onCheckedChange = { next ->
                                CustomizeMotionManager.setUltraEffectEnabled(context, effect, next)
                                onToggleChanged()
                            },
                            testTag = "ultra_effect_switch_${effect.wireKey}"
                        )
                    }

                    if (idx < UltraEffectId.entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.75.dp,
                            color = dividerColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimationsCategorySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val isDark = tokens.isDark
    val primaryTextColor = if (isDark) Color(0xFFF5F5F7) else CustomizePalette.PrimaryText
    val secondaryTextColor = if (isDark) Color(0xFF9A9AA3) else CustomizePalette.SecondaryText

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("${testTag}_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = primaryTextColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = secondaryTextColor,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        StretchGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = testTag
        )
    }
}

/**
 * Step 7 Part B: Standalone "Animations" settings screen opened from Settings -> Animations.
 * Contains ONLY:
 * 1. Level selector: Auto | Off | Lite | Full | Ultra, each with an impact meter and a live preview card.
 * 2. Four switches: "Chat motion", "Screens and menus", "Touch feedback and haptics", "Cinematic effects"
 *    (expanding to the Ultra effect list from 6B).
 * 3. A "Reset to recommended" text button.
 */
@Composable
fun AnimationsSettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val selectedMode by CustomizeMotionManager.selectedMode.collectAsState()
    val categorySwitches by CustomizeMotionManager.categorySwitches.collectAsState()
    val resolvedTier = rememberActiveCustomizeMotionTier()
    val telemetry by CustomizeMotionManager.telemetry.collectAsState()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val eligibility by CustomizeMotionManager.hardwareEligibility.collectAsState()
    val forceUltra by CustomizeMotionManager.forceEnableUltra.collectAsState()

    CustomizeFrameDropMonitorEffect()
    UltraHighRefreshRateWindowEffect()

    var previewSwitchChecked by remember { mutableStateOf(true) }
    var previewSliderStep by remember { mutableIntStateOf(1) }
    var previewCheckTrigger by remember { mutableStateOf(System.currentTimeMillis()) }
    var inspectedMode by remember(selectedMode) { mutableStateOf(selectedMode) }
    var showRiskExplainForUltra by remember { mutableStateOf(false) }

    val isUltraSelectable = eligibility.isEligibleByDefault || forceUltra

    val segmentedOrder = remember {
        listOf(
            CustomizeMotionMode.AUTO,
            CustomizeMotionMode.OFF,
            CustomizeMotionMode.LITE,
            CustomizeMotionMode.FULL,
            CustomizeMotionMode.ULTRA
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CustomizePalette.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("animations_settings_screen")
    ) {
        // Header with Back button + Title + Active tier subtitle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(1.dp, CustomizePalette.CardBorder),
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable {
                            SparkHaptics.lightTap(view)
                            onBack()
                        }
                        .testTag("animations_settings_back")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Back",
                            tint = CustomizePalette.PrimaryText,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { rotationZ = 180f }
                        )
                    }
                }
                Column {
                    Text(
                        text = "Animations",
                        color = CustomizePalette.PrimaryText,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Active tier: ${resolvedTier.label}" +
                            (telemetry.autoDowngradedTo?.let { " (auto-scaled for smooth FPS)" } ?: ""),
                        color = CustomizePalette.SecondaryText,
                        fontSize = 13.sp
                    )
                }
            }
            DrawOnCheckmarkBadge(triggerKey = previewCheckTrigger)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Level selector: Auto | Off | Lite | Full | Ultra
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFFEFF2F7),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("animations_level_selector")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                segmentedOrder.forEach { mode ->
                    val isSelected = selectedMode == mode
                    val isDisabledUltra = mode == CustomizeMotionMode.ULTRA && !isUltraSelectable
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) Color.White else Color.Transparent,
                        shadowElevation = if (isSelected) 2.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                inspectedMode = mode
                                if (isDisabledUltra) {
                                    SparkHaptics.lightTap(view)
                                    showRiskExplainForUltra = true
                                } else {
                                    UltraHapticChoreography.playDetentTick(view)
                                    CustomizeMotionManager.setMode(context, mode)
                                    previewCheckTrigger = System.currentTimeMillis()
                                }
                            }
                            .testTag("animations_level_${mode.wireId}")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                color = when {
                                    isSelected -> CustomizePalette.PrimaryText
                                    isDisabledUltra -> CustomizePalette.SecondaryText.copy(alpha = 0.55f)
                                    else -> CustomizePalette.SecondaryText
                                },
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Mode Summary + Impact Meter
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CustomizePalette.CardSurface,
            border = BorderStroke(1.dp, CustomizePalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("animations_mode_summary_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (inspectedMode) {
                                CustomizeMotionMode.AUTO -> Icons.Default.Speed
                                CustomizeMotionMode.OFF -> Icons.Default.Check
                                CustomizeMotionMode.LITE -> Icons.Default.Animation
                                CustomizeMotionMode.FULL -> Icons.Default.Bolt
                                CustomizeMotionMode.ULTRA -> Icons.Default.AutoAwesome
                            },
                            contentDescription = null,
                            tint = com.example.ui.theme.LocalSparkAccent.current.linkColor(false),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${inspectedMode.label} Motion",
                            color = CustomizePalette.PrimaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (inspectedMode == CustomizeMotionMode.ULTRA) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFFFEF3C7),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                            modifier = Modifier.testTag("ultra_powerful_phone_chip")
                        ) {
                            Text(
                                text = "Needs a powerful phone",
                                color = Color(0xFFB45309),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = inspectedMode.description,
                    color = CustomizePalette.SecondaryText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                PerformanceImpactMeterRow(
                    impactLabel = inspectedMode.impactLabel,
                    activeBars = inspectedMode.impactLevelBars
                )

                if (inspectedMode == CustomizeMotionMode.ULTRA && !isUltraSelectable) {
                    HorizontalDivider(color = CustomizePalette.Divider)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = eligibility.plainReasonIfGated
                                ?: "Requires Android 12+, 6 GB+ RAM, and non-low-RAM hardware.",
                            color = Color(0xFFB45309),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (showRiskExplainForUltra) {
                            Text(
                                text = "Enabling Ultra on this device may cause dropped frames, higher battery use, and thermal throttling. Spark will automatically dial down effects if jank occurs.",
                                color = CustomizePalette.SecondaryText,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(
                            onClick = {
                                if (!showRiskExplainForUltra) {
                                    showRiskExplainForUltra = true
                                } else {
                                    CustomizeMotionManager.enableUltraAnywayOnWeakDevice(context)
                                    previewCheckTrigger = System.currentTimeMillis()
                                }
                            },
                            modifier = Modifier.testTag("ultra_enable_anyway_button")
                        ) {
                            Text(
                                text = if (showRiskExplainForUltra) "Confirm: Enable anyway" else "Enable anyway",
                                color = com.example.ui.theme.LocalSparkAccent.current.linkColor(false),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live Preview Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CustomizePalette.CardSurface,
            border = BorderStroke(1.dp, CustomizePalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .customizeUltraSpecular3DTilt()
                .testTag("animations_live_preview_card")
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                UltraAuroraHeaderMesh(
                    collapseFractionProvider = { 0f },
                    modifier = Modifier.matchParentSize()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live Motion Preview",
                                color = CustomizePalette.PrimaryText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            SlideCrossfadeValueText(
                                text = when {
                                    resolvedTier == ResolvedMotionTier.ULTRA -> "Ultra shaders, aurora & particles active"
                                    previewSwitchChecked -> "Glass stretch & spring physics active"
                                    else -> "Tap or drag controls to test"
                                },
                                color = CustomizePalette.SecondaryText,
                                fontSizeSp = 12
                            )
                        }
                        StretchGlassSwitch(
                            checked = previewSwitchChecked,
                            onCheckedChange = {
                                previewSwitchChecked = it
                                previewCheckTrigger = System.currentTimeMillis()
                            },
                            testTag = "animations_preview_switch"
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    DetentStepSliderWithBubble(
                        label = "Detent spring & bubble",
                        stepValue = previewSliderStep,
                        stepLabels = listOf("Calm", "Balanced", "Snappy"),
                        onStepChange = {
                            previewSliderStep = it
                            previewCheckTrigger = System.currentTimeMillis()
                        },
                        testTag = "animations_preview_slider"
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Four switches (+ Ultra effects list when Cinematic effects / Ultra is active)
        AnimationsCategorySwitchesSection(
            categorySwitches = categorySwitches,
            selectedMode = selectedMode,
            ultraState = ultraState,
            eligibility = eligibility,
            onToggleChanged = { previewCheckTrigger = System.currentTimeMillis() }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. "Reset to recommended" text button
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            TextButton(
                onClick = {
                    SparkHaptics.lightTap(view)
                    CustomizeMotionManager.resetToRecommended(context)
                    inspectedMode = CustomizeMotionMode.AUTO
                    previewCheckTrigger = System.currentTimeMillis()
                },
                modifier = Modifier.testTag("animations_reset_to_recommended_button")
            ) {
                Text(
                    text = "Reset to recommended",
                    color = com.example.ui.theme.LocalSparkAccent.current.linkColor(false),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun PerformanceImpactMeterRow(
    impactLabel: String,
    activeBars: Int
) {
    val barColor = when (activeBars) {
        1 -> Color(0xFF16A34A)
        2 -> Color(0xFF2563EB)
        3 -> Color(0xFFD97706)
        else -> Color(0xFFDC2626)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("motion_performance_impact_meter"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Performance impact: $impactLabel",
            color = CustomizePalette.SecondaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (bar in 1..4) {
                val active = bar <= activeBars
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) barColor else Color(0xFFCBD5E1))
                )
            }
        }
    }
}

/**
 * Step 7 Chat Reply: Batches streaming text emissions cleanly without coroutine-cancellation starvation
 * or wall-clock skew.
 * - First token renders with 0ms latency.
 * - Subsequent tokens render immediately and pace rapid bursts using a single cooldown window
 *   followed by an immediate trailing catch-up flush so tokens can NEVER freeze waiting for interaction.
 */
@Composable
fun rememberBatchedStreamingText(
    rawText: String,
    isStreaming: Boolean,
    batchMs: Long = 32L
): String {
    if (!isStreaming) return rawText
    var displayedText by remember { mutableStateOf(rawText) }
    val latestRawTextState = androidx.compose.runtime.rememberUpdatedState(rawText)

    LaunchedEffect(isStreaming) {
        var emittedFirst = false
        androidx.compose.runtime.snapshotFlow { latestRawTextState.value }
            .collect { incoming ->
                if (incoming.isEmpty()) {
                    displayedText = ""
                    emittedFirst = false
                    return@collect
                }
                displayedText = incoming
                if (!emittedFirst) {
                    emittedFirst = true
                } else if (batchMs > 0L) {
                    delay(batchMs)
                    val trailing = latestRawTextState.value
                    if (trailing != displayedText) {
                        displayedText = trailing
                    }
                }
            }
    }
    return if (displayedText.isEmpty() && rawText.isNotEmpty()) rawText else displayedText
}

/**
 * Step 7 Lists: Entry stagger for the first [maxItems] (default 6) items only.
 * Skipped during fast scroll or on Lite/Off tiers. Uses graphicsLayer only (no layout thrash).
 */
fun Modifier.sparkListEntryStagger(
    index: Int,
    isScrollingFast: Boolean = false,
    maxItems: Int = 6
): Modifier = composed {
    val tier = rememberActiveCustomizeMotionTier()
    if (index >= maxItems || isScrollingFast || tier == ResolvedMotionTier.OFF || tier == ResolvedMotionTier.LITE) {
        return@composed this
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val delayMs = (index.coerceIn(0, maxItems - 1) * CustomizeMotionSpec.STAGGER_STEP_MS)
            .coerceAtMost(CustomizeMotionSpec.MAX_TOTAL_STAGGER_MS)
            .toLong()
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = CustomizeMotionSpec.softSpring(tier)
        )
    }
    this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1.08f)
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p.coerceIn(0f, 1f)) * 16.dp.toPx()
    }
}

