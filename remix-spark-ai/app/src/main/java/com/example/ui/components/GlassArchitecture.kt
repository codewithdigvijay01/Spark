package com.example.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import com.example.assistant.SparkBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.CustomizeMotionSpec
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.util.LiquidGlassSettings
import com.example.util.UiPrefs
import com.example.ui.theme.drawShapeOutline
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Represents the shared Haze backdrop state for the single AppContent / screen content source.
 * Only screen content is tagged with Modifier.hazeSource(hazeState).
 * Overlays and floating bars are NEVER tagged as hazeSource.
 */
@Stable
class HazeState {
    var sourceCoordinates: LayoutCoordinates? by mutableStateOf(null)
        internal set
    var isSourceAttached: Boolean by mutableStateOf(false)
        internal set
}

val LocalHazeState = compositionLocalOf { HazeState() }

/**
 * Tags screen content as the sole haze backdrop source.
 * Never applied to floating bars or overlays.
 */
fun Modifier.hazeSource(state: HazeState): Modifier = this.onGloballyPositioned { coords ->
    state.sourceCoordinates = coords
    state.isSourceAttached = coords.isAttached
}

/**
 * Applies a brief, transient RenderEffect motion blur (~140ms peak and decay) ONLY during
 * fast UI transitions in ULTRA motion mode on Android 12+ non-low-RAM devices.
 * Immediately clears `renderEffect = null` once settled so screens stay 100% razor-sharp at rest.
 */
fun Modifier.transientMotionBlur(
    triggerKey: Any?,
    enabled: Boolean = true,
    maxBlurPx: Float = 7.5f
): Modifier = composed {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@composed this
    val context = LocalContext.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val screensTier = CustomizeMotionManager.resolveScreensAndMenusTier(context)
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val canRun = screensTier == ResolvedMotionTier.ULTRA &&
        ultraState.isEffectivelyActive(com.example.ui.screens.customize.UltraEffectId.LIVE_GLASS_BLUR, screensTier) &&
        prefs.glassBlur &&
        !prefs.liteGlass &&
        !prefs.reduceMotion &&
        !LiquidGlassSettings.isLowRamDevice(context) &&
        !LiquidGlassSettings.isSystemBatterySaver(context)

    val blurPx = remember { Animatable(0f) }

    LaunchedEffect(triggerKey, canRun) {
        if (!canRun) {
            blurPx.snapTo(0f)
            return@LaunchedEffect
        }
        blurPx.snapTo(maxBlurPx)
        blurPx.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 145, easing = FastOutSlowInEasing)
        )
    }

    this.graphicsLayer {
        val current = blurPx.value
        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && current > 0.35f) {
            AndroidRenderEffect.createBlurEffect(
                current,
                current * 0.65f,
                Shader.TileMode.CLAMP
            ).asComposeRenderEffect()
        } else {
            null
        }
    }
}

/**
 * Applies a neutral frosted glass surface treatment without cyan/navy tint pollution.
 * Content inside the node remains 100% crisp and unblurred.
 */
fun Modifier.hazeEffect(
    state: HazeState,
    tintColor: Color,
    level: GlassLevel = GlassLevel.REGULAR,
    blurRadius: Dp = 24.dp,
    shape: androidx.compose.ui.graphics.Shape? = null
): Modifier {
    val clippedModifier = if (shape != null) this.clip(shape) else this
    return clippedModifier.drawBehind {
        // Base surface fill (strictly clipped to shape if provided)
        if (shape != null) {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawShapeOutline(outline, color = tintColor)
        } else {
            drawRect(color = tintColor)
        }

        val isLightSurface = tintColor.red > 0.8f && tintColor.green > 0.8f && tintColor.blue > 0.8f
        if (!isLightSurface && state.isSourceAttached) {
            val radiusFactor = (blurRadius.value / 24f).coerceIn(0.6f, 1.4f)
            val sheenAlpha = when (level) {
                GlassLevel.THIN -> 0.04f * radiusFactor
                GlassLevel.REGULAR -> 0.065f * radiusFactor
                GlassLevel.THICK -> 0.09f * radiusFactor
            }
            val sheenBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = sheenAlpha),
                    Color.White.copy(alpha = sheenAlpha * 0.25f),
                    Color.Black.copy(alpha = sheenAlpha * 0.45f)
                )
            )
            if (shape != null) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawShapeOutline(outline, brush = sheenBrush)
            } else {
                drawRect(brush = sheenBrush)
            }
        }
    }
}

/**
 * Represents an entry in the window-level OverlayController stack.
 */
@Stable
class OverlayEntry(
    val id: String,
    val isSheet: Boolean,
    val onDismiss: () -> Unit,
    val content: @Composable () -> Unit
)

/**
 * Window-level OverlayController with show/hide, an ordered overlay stack,
 * and active sheet tracking so AppContent knows when to animate background blur (0..16.dp).
 */
@Stable
class OverlayController {
    private val _entries = mutableStateListOf<OverlayEntry>()
    val entries: List<OverlayEntry> get() = _entries

    private val _activeSheetIds = mutableStateListOf<String>()

    val hasActiveSheet: Boolean by derivedStateOf {
        _entries.any { it.isSheet } || _activeSheetIds.isNotEmpty()
    }

    val hasAnyOverlay: Boolean by derivedStateOf {
        _entries.isNotEmpty() || _activeSheetIds.isNotEmpty()
    }

    fun show(
        id: String,
        isSheet: Boolean = false,
        onDismiss: () -> Unit = { hide(id) },
        content: @Composable () -> Unit
    ) {
        val index = _entries.indexOfFirst { it.id == id }
        val entry = OverlayEntry(
            id = id,
            isSheet = isSheet,
            onDismiss = onDismiss,
            content = content
        )
        if (index >= 0) {
            _entries[index] = entry
        } else {
            _entries.add(entry)
        }
    }

    fun hide(id: String) {
        _entries.removeAll { it.id == id }
        _activeSheetIds.remove(id)
    }

    fun setSheetActive(id: String, active: Boolean) {
        if (active) {
            if (!_activeSheetIds.contains(id)) {
                _activeSheetIds.add(id)
            }
        } else {
            _activeSheetIds.remove(id)
        }
    }

    fun dismissTop(): Boolean {
        val top = _entries.lastOrNull() ?: return false
        top.onDismiss()
        return true
    }
}

val LocalOverlayController = compositionLocalOf { OverlayController() }
val LocalIsLightOverlayTheme = compositionLocalOf { false }
internal val LocalInOverlayHost = compositionLocalOf { false }

/**
 * PART A: LAYER ARCHITECTURE
 * AppRoot = Box with two siblings:
 * 1) AppContent (NavHost, tabs, bars). It is the ONLY hazeSource and the ONLY node
 *    that may receive Modifier.blur (0.dp to 16.dp when a GlassSheet is open).
 * 2) OverlayHost, drawn after it in the same window: sheets, popovers, context menus,
 *    toasts, the screenshot popup, the sidebar.
 */
@Composable
fun AppRoot(
    modifier: Modifier = Modifier,
    overlayController: OverlayController = remember { OverlayController() },
    hazeState: HazeState = remember { HazeState() },
    hasExternalSheetOrSidebar: Boolean = false,
    sidebarOpenProgress: Float = 0f,
    isLightOverlayTheme: Boolean = false,
    appContent: @Composable BoxScope.() -> Unit,
    overlayHostContent: @Composable BoxScope.() -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val isLiteGlass = prefs.liteGlass ||
        !prefs.translucentBackground ||
        prefs.batteryFriendlyMode ||
        LiquidGlassSettings.isSystemBatterySaver(context) ||
        LiquidGlassSettings.isLowRamDevice(context)
    val screensTier = CustomizeMotionManager.resolveScreensAndMenusTier(context)
    val isReduceMotion = screensTier == ResolvedMotionTier.OFF ||
        prefs.reduceMotion ||
        prefs.animationIntensity == "off" ||
        LiquidGlassSettings.isSystemReduceMotion(context)
    val canUseBackdropBlur = (prefs.glassBlur || screensTier == ResolvedMotionTier.ULTRA) &&
        !isLiteGlass &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val clampedSidebarProgress = sidebarOpenProgress.coerceIn(0f, 1f)
    val hasSheetDepth = !isReduceMotion &&
        (overlayController.hasActiveSheet || (hasExternalSheetOrSidebar && clampedSidebarProgress <= 0f)) &&
        (screensTier == ResolvedMotionTier.FULL || screensTier == ResolvedMotionTier.ULTRA)

    val sheetDepthScale by animateFloatAsState(
        targetValue = if (hasSheetDepth) 0.985f else 1f,
        animationSpec = CustomizeMotionSpec.softSpring(screensTier),
        label = "app_content_sheet_depth_scale"
    )

    CompositionLocalProvider(
        LocalOverlayController provides overlayController,
        LocalHazeState provides hazeState,
        LocalIsLightOverlayTheme provides isLightOverlayTheme
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            // SIBLING 1: AppContent — crisp unblurred main canvas with smooth parallax & subtle depth scale
            CompositionLocalProvider(LocalInOverlayHost provides false) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState)
                        .graphicsLayer {
                            val drawerTransform = SparkDrawerGesturePolicy.computeMainSurfaceTransform(
                                drawerProgress = clampedSidebarProgress,
                                reduceMotion = isReduceMotion
                            )
                            translationX = size.width * drawerTransform.translationXFraction
                            val combinedScale = drawerTransform.scale * sheetDepthScale
                            scaleX = combinedScale
                            scaleY = combinedScale
                        },
                    content = appContent
                )
            }

            // SIBLING 2: OverlayHost — drawn after AppContent in the same window; NEVER blurred, NEVER hazeSource
            OverlayHost(
                overlayController = overlayController,
                content = overlayHostContent
            )
        }
    }
}

/**
 * Sibling 2 of AppRoot: hosts all sheets, popovers, context menus, toasts,
 * the screenshot popup, and the sidebar in the same window.
 */
@Composable
fun OverlayHost(
    overlayController: OverlayController = LocalOverlayController.current,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    CompositionLocalProvider(LocalInOverlayHost provides true) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .zIndex(50f)
        ) {
            // Direct overlays declared inside OverlayHost
            content()

            // Stacked overlays registered via LocalOverlayController.show() or portaled from screens
            overlayController.entries.forEachIndexed { index, entry ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex((index + 1).toFloat())
                ) {
                    entry.content()
                }
            }

            // SparkBackHandler closing the top overlay on the stack
            SparkBackHandler(enabled = overlayController.entries.isNotEmpty()) {
                overlayController.dismissTop()
            }
        }
    }
}

/**
 * PART A & B: GlassSheet (in-window bottom sheet).
 * - Replaces every ModalBottomSheet and Dialog.
 * - Scrim 30% and animates blur on AppContent only (0 to 16dp on Android 12+; lite mode: scrim 55%, no blur).
 * - Never blurs its own foreground content.
 * - Automatically portals into OverlayHost if invoked from inside AppContent.
 */
@Composable
fun GlassSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetId: String = remember { "glass_sheet_${System.nanoTime()}" },
    shape: Shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    showDragHandle: Boolean = true,
    isLightTheme: Boolean = LocalIsLightOverlayTheme.current,
    customBackgroundColor: Color? = null,
    testTag: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val inOverlayHost = LocalInOverlayHost.current
    val overlayController = LocalOverlayController.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentContent by rememberUpdatedState(content)

    if (!inOverlayHost) {
        // Portal into OverlayHost so the sheet is NEVER a child of AppContent
        DisposableEffect(visible, sheetId) {
            if (visible) {
                overlayController.show(
                    id = sheetId,
                    isSheet = true,
                    onDismiss = { currentOnDismiss() }
                ) {
                    GlassSheetInHost(
                        visible = true,
                        onDismiss = { currentOnDismiss() },
                        modifier = modifier,
                        sheetId = sheetId,
                        shape = shape,
                        showDragHandle = showDragHandle,
                        isLightTheme = isLightTheme,
                        customBackgroundColor = customBackgroundColor,
                        testTag = testTag,
                        contentPadding = contentPadding,
                        isManagedByController = true,
                        content = currentContent
                    )
                }
            } else {
                overlayController.hide(sheetId)
            }
            onDispose {
                overlayController.hide(sheetId)
            }
        }
        return
    }

    GlassSheetInHost(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        sheetId = sheetId,
        shape = shape,
        showDragHandle = showDragHandle,
        isLightTheme = isLightTheme,
        customBackgroundColor = customBackgroundColor,
        testTag = testTag,
        contentPadding = contentPadding,
        isManagedByController = false,
        content = content
    )
}

@Composable
private fun GlassSheetInHost(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier,
    sheetId: String,
    shape: Shape,
    showDragHandle: Boolean,
    isLightTheme: Boolean,
    customBackgroundColor: Color?,
    testTag: String?,
    contentPadding: PaddingValues,
    isManagedByController: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val overlayController = LocalOverlayController.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val isLiteGlass = prefs.liteGlass ||
        LiquidGlassSettings.isSystemBatterySaver(context) ||
        LiquidGlassSettings.isLowRamDevice(context) ||
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    val screensTier = CustomizeMotionManager.resolveScreensAndMenusTier(context)
    val isReduceMotion = screensTier == ResolvedMotionTier.OFF ||
        prefs.reduceMotion ||
        LiquidGlassSettings.isSystemReduceMotion(context)
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val fallbackSheetHeightPx = with(density) { 360.dp.toPx() }
    var measuredSheetHeightPx by remember { mutableStateOf(fallbackSheetHeightPx) }
    var crossedSheetThresholdHaptic by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(visible) {
        if (visible) {
            dragOffsetY.snapTo(0f)
            crossedSheetThresholdHaptic = false
        }
    }

    DisposableEffect(visible, sheetId) {
        overlayController.setSheetActive(sheetId, visible)
        onDispose {
            overlayController.setSheetActive(sheetId, false)
        }
    }

    SparkBackHandler(enabled = visible && !isManagedByController) {
        onDismiss()
    }

    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val effectiveLightTheme = isLightTheme || (!tokens.isDark)
    // Dynamic scrim responds smoothly to interactive vertical drag distance
    val maxScrimAlpha = if (effectiveLightTheme) {
        com.example.ui.theme.SparkMotionTokens.SCRIM_ALPHA_LIGHT
    } else {
        com.example.ui.theme.SparkMotionTokens.SCRIM_ALPHA_DARK
    }
    val currentDragFraction = (dragOffsetY.value / measuredSheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val dynamicScrimAlpha = com.example.ui.theme.SparkDismissalPolicy.resolveSheetScrimAlpha(
        draggedDownFraction = currentDragFraction,
        maxAlpha = maxScrimAlpha
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(if (isReduceMotion) 80 else CustomizeMotionSpec.quickDurationMs(screensTier))),
        exit = fadeOut(animationSpec = tween(if (isReduceMotion) 80 else 160))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = dynamicScrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .then(if (testTag != null) Modifier.testTag("${testTag}_scrim") else Modifier),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = if (isReduceMotion) {
                    fadeIn(tween(110))
                } else {
                    slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = spring(
                            dampingRatio = when (screensTier) {
                                ResolvedMotionTier.ULTRA -> 0.78f
                                ResolvedMotionTier.FULL -> 0.84f
                                else -> Spring.DampingRatioNoBouncy
                            },
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(tween(CustomizeMotionSpec.quickDurationMs(screensTier)))
                },
                exit = if (isReduceMotion) {
                    fadeOut(tween(90))
                } else {
                    slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(CustomizeMotionSpec.quickDurationMs(screensTier))
                    ) + fadeOut(tween(150))
                }
            ) {
                val useTranslucent = prefs.translucentBackground && !isLiteGlass
                val resolvedBg = customBackgroundColor ?: if (effectiveLightTheme) {
                    if (useTranslucent) Color(0xF5FFFFFF) else Color.White
                } else {
                    if (useTranslucent) Color(0xF2121215) else Color(0xFF121215)
                }
                val resolvedBorder = if (effectiveLightTheme) Color(0xFFE6E6EB) else Color(0xFF26262B)

                GlassSurface(
                    level = GlassLevel.THICK,
                    shape = shape,
                    customBackgroundColor = resolvedBg,
                    customBorderColor = resolvedBorder,
                    testTag = testTag,
                    modifier = modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            val h = coords.size.height.toFloat()
                            if (h > 40f) measuredSheetHeightPx = h
                        }
                        .transientMotionBlur(triggerKey = visible)
                        .graphicsLayer {
                            translationY = dragOffsetY.value.coerceAtLeast(0f)
                        }
                        .pointerInput(onDismiss, isReduceMotion, measuredSheetHeightPx) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    crossedSheetThresholdHaptic = false
                                    val draggedFraction = (dragOffsetY.value / measuredSheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    // Part 3.4: Commit dismissal ONLY beyond 70% of sheet height; half-drag always springs back!
                                    if (com.example.ui.theme.SparkDismissalPolicy.shouldDismissBottomSheet(draggedFraction)) {
                                        onDismiss()
                                    } else {
                                        coroutineScope.launch {
                                            if (isReduceMotion) {
                                                dragOffsetY.snapTo(0f)
                                            } else {
                                                dragOffsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = com.example.ui.theme.SparkMotionTokens.smoothSpring()
                                                )
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    crossedSheetThresholdHaptic = false
                                    coroutineScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = com.example.ui.theme.SparkMotionTokens.smoothSpring()
                                        )
                                    }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                    val frac = (next / measuredSheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    if (frac > com.example.ui.theme.SparkDismissalPolicy.SHEET_COMMIT_THRESHOLD && !crossedSheetThresholdHaptic) {
                                        crossedSheetThresholdHaptic = true
                                        com.example.util.SparkHaptics.tick(context)
                                    } else if (frac <= com.example.ui.theme.SparkDismissalPolicy.SHEET_COMMIT_THRESHOLD && crossedSheetThresholdHaptic) {
                                        crossedSheetThresholdHaptic = false
                                    }
                                    coroutineScope.launch {
                                        dragOffsetY.snapTo(next)
                                    }
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {} // Consume taps inside sheet
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(contentPadding)
                    ) {
                        if (showDragHandle) {
                            Box(
                                modifier = Modifier
                                    .padding(bottom = 16.dp)
                                    .size(width = 40.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (effectiveLightTheme) {
                                            Color(0xFF111114).copy(alpha = 0.16f)
                                        } else {
                                            Color.White.copy(alpha = 0.24f)
                                        }
                                    )
                                    .align(Alignment.CenterHorizontally)
                            )
                        }
                        content()
                    }
                }
            }
        }
    }
}

/**
 * PART A & B: GlassPopover (anchored in-window popover).
 * - Flips above or below the anchor based on available space.
 * - Clamped within system window insets so it is never clipped.
 * - NO scrim, NO content blur. Only its own GlassSurface.
 * - Automatically portals into OverlayHost if invoked from inside AppContent.
 */
@Composable
fun GlassPopover(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    popoverId: String = remember { "glass_popover_${System.nanoTime()}" },
    anchorBounds: IntRect? = null,
    preferAbove: Boolean = true,
    width: Dp = 220.dp,
    minWidth: Dp? = null,
    maxWidth: Dp? = null,
    bottomAvoidanceDp: Dp = 84.dp,
    shape: Shape = RoundedCornerShape(22.dp),
    isLightTheme: Boolean = LocalIsLightOverlayTheme.current,
    customBackgroundColor: Color? = null,
    testTag: String? = null,
    contentPadding: PaddingValues = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val inOverlayHost = LocalInOverlayHost.current
    val overlayController = LocalOverlayController.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentContent by rememberUpdatedState(content)

    if (!inOverlayHost) {
        DisposableEffect(visible, popoverId, anchorBounds) {
            if (visible) {
                overlayController.show(
                    id = popoverId,
                    isSheet = false, // NEVER blurs AppContent!
                    onDismiss = { currentOnDismiss() }
                ) {
                    GlassPopoverInHost(
                        visible = true,
                        onDismiss = { currentOnDismiss() },
                        modifier = modifier,
                        anchorBounds = anchorBounds,
                        preferAbove = preferAbove,
                        width = width,
                        minWidth = minWidth,
                        maxWidth = maxWidth,
                        bottomAvoidanceDp = bottomAvoidanceDp,
                        shape = shape,
                        isLightTheme = isLightTheme,
                        customBackgroundColor = customBackgroundColor,
                        testTag = testTag,
                        contentPadding = contentPadding,
                        isManagedByController = true,
                        content = currentContent
                    )
                }
            } else {
                overlayController.hide(popoverId)
            }
            onDispose {
                overlayController.hide(popoverId)
            }
        }
        return
    }

    GlassPopoverInHost(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        anchorBounds = anchorBounds,
        preferAbove = preferAbove,
        width = width,
        minWidth = minWidth,
        maxWidth = maxWidth,
        bottomAvoidanceDp = bottomAvoidanceDp,
        shape = shape,
        isLightTheme = isLightTheme,
        customBackgroundColor = customBackgroundColor,
        testTag = testTag,
        contentPadding = contentPadding,
        isManagedByController = false,
        content = content
    )
}

@Composable
private fun GlassPopoverInHost(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier,
    anchorBounds: IntRect?,
    preferAbove: Boolean,
    width: Dp,
    minWidth: Dp?,
    maxWidth: Dp?,
    bottomAvoidanceDp: Dp,
    shape: Shape,
    isLightTheme: Boolean,
    customBackgroundColor: Color?,
    testTag: String?,
    contentPadding: PaddingValues,
    isManagedByController: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!visible) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val isLiteGlass = prefs.liteGlass ||
        LiquidGlassSettings.isSystemBatterySaver(context) ||
        LiquidGlassSettings.isLowRamDevice(context)
    val isReduceMotion = prefs.reduceMotion || LiquidGlassSettings.isSystemReduceMotion(context)

    val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
    val topInsetPx = with(density) { (systemBarsPadding.calculateTopPadding() + 12.dp).roundToPx() }
    val bottomInsetPx = with(density) { (systemBarsPadding.calculateBottomPadding() + bottomAvoidanceDp).roundToPx() }
    val horizontalMarginPx = with(density) { 12.dp.roundToPx() }
    val gapPx = with(density) { 10.dp.roundToPx() }

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    val defaultWidthPx = with(density) { (minWidth ?: width).roundToPx() }

    var popoverSize by remember { mutableStateOf(IntSize(defaultWidthPx, 0)) }

    val resolvedPosition = remember(anchorBounds, popoverSize, screenWidthPx, screenHeightPx, topInsetPx, bottomInsetPx, preferAbove) {
        val popW = if (popoverSize.width > 0) popoverSize.width else defaultWidthPx
        val popH = if (popoverSize.height > 0) popoverSize.height else with(density) { 160.dp.roundToPx() }

        if (anchorBounds == null || (anchorBounds.width == 0 && anchorBounds.height == 0)) {
            val x = (horizontalMarginPx).coerceAtLeast(16)
            val y = (screenHeightPx - popH - bottomInsetPx)
                .coerceIn(topInsetPx, (screenHeightPx - popH - bottomInsetPx).coerceAtLeast(topInsetPx))
            Pair(IntOffset(x, y), true)
        } else {
            val desiredX = anchorBounds.left
            val maxX = (screenWidthPx - popW - horizontalMarginPx).coerceAtLeast(horizontalMarginPx)
            val clampedX = desiredX.coerceIn(horizontalMarginPx, maxX)

            val spaceAbove = anchorBounds.top - topInsetPx - gapPx
            val spaceBelow = (screenHeightPx - bottomInsetPx) - anchorBounds.bottom - gapPx

            val showAbove = if (preferAbove) {
                spaceAbove >= popH || spaceAbove >= spaceBelow
            } else {
                spaceBelow < popH && spaceAbove > spaceBelow
            }

            val rawY = if (showAbove) {
                anchorBounds.top - popH - gapPx
            } else {
                anchorBounds.bottom + gapPx
            }
            val maxY = (screenHeightPx - popH - bottomInsetPx).coerceAtLeast(topInsetPx)
            val clampedY = rawY.coerceIn(topInsetPx, maxY)
            Pair(IntOffset(clampedX, clampedY), showAbove)
        }
    }

    val offset = resolvedPosition.first
    val isPlacedAbove = resolvedPosition.second

    var appearState by remember { mutableStateOf(false) }
    SideEffect {
        appearState = true
    }

    val screensTier = CustomizeMotionManager.resolveScreensAndMenusTier(context)
    val scale by animateFloatAsState(
        targetValue = if (appearState) 1f else if (screensTier == ResolvedMotionTier.OFF) 1f else 0.86f,
        animationSpec = CustomizeMotionSpec.snappySpring(screensTier),
        label = "popover_spring_scale"
    )

    val alpha by animateFloatAsState(
        targetValue = if (appearState) 1f else 0f,
        animationSpec = tween(CustomizeMotionSpec.quickDurationMs(screensTier)),
        label = "popover_alpha"
    )

    val pivotFractionX = remember(anchorBounds, offset, popoverSize) {
        val b = anchorBounds
        if (b == null || popoverSize.width <= 0 || b.width <= 0) {
            0.5f
        } else {
            val anchorCenterX = (b.left + b.right) / 2f
            ((anchorCenterX - offset.x) / popoverSize.width.toFloat()).coerceIn(0.1f, 0.9f)
        }
    }
    val pivotFractionY = if (isPlacedAbove) 1f else 0f

    SparkBackHandler(enabled = visible && !isManagedByController) {
        onDismiss()
    }

    // Transparent tap catcher (NO scrim, NO content blur!)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        val tokens = com.example.ui.theme.LocalSparkTokens.current
        val effectiveLightTheme = isLightTheme || !tokens.isDark
        val useTranslucent = prefs.translucentBackground && !isLiteGlass
        val resolvedBg = customBackgroundColor ?: if (effectiveLightTheme) {
            if (useTranslucent) Color(0xF2FFFFFF) else Color.White
        } else {
            if (useTranslucent) Color(0xEB161619) else Color(0xFF141417)
        }
        val resolvedBorder = if (effectiveLightTheme) Color(0xFFE6E6EB) else Color(0xFF26262B)

        val widthModifier = if (minWidth != null && maxWidth != null) {
            Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = minWidth, max = maxWidth)
        } else {
            Modifier.width(width)
        }

        GlassSurface(
            level = GlassLevel.REGULAR,
            shape = shape,
            customBackgroundColor = resolvedBg,
            customBorderColor = resolvedBorder,
            contentPadding = contentPadding,
            testTag = testTag,
            modifier = modifier
                .offset { offset }
                .then(widthModifier)
                .onSizeChanged { popoverSize = it }
                .transientMotionBlur(triggerKey = appearState)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = TransformOrigin(pivotFractionX, pivotFractionY)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // Consume taps inside popover
                )
        ) {
            Column(
                modifier = if (minWidth != null && maxWidth != null) {
                    Modifier.width(IntrinsicSize.Max)
                } else {
                    Modifier.fillMaxWidth()
                },
                content = content
            )
        }
    }
}

/**
 * Helper modifier to capture an element's window bounds for anchoring a GlassPopover.
 */
fun Modifier.captureAnchorBounds(onBoundsChanged: (IntRect) -> Unit): Modifier =
    this.onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) {
            val rect = coordinates.boundsInWindow()
            onBoundsChanged(
                IntRect(
                    left = rect.left.roundToInt(),
                    top = rect.top.roundToInt(),
                    right = rect.right.roundToInt(),
                    bottom = rect.bottom.roundToInt()
                )
            )
        }
    }

/**
 * PART E & Step 7 Overlays: Theme-aware GlassToast pill that slides in and auto-dismisses.
 */
@Composable
fun GlassToast(
    message: String?,
    modifier: Modifier = Modifier,
    isLightTheme: Boolean = LocalIsLightOverlayTheme.current,
    testTag: String = "glass_toast_banner"
) {
    val context = LocalContext.current
    val screensTier = CustomizeMotionManager.resolveScreensAndMenusTier(context)
    val effectiveLightTheme = isLightTheme || LocalIsLightOverlayTheme.current
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = if (screensTier == ResolvedMotionTier.OFF) {
            fadeIn(tween(90))
        } else {
            slideInVertically(
                initialOffsetY = { -it / 2 },
                animationSpec = CustomizeMotionSpec.snappySpringIntOffset(screensTier)
            ) + fadeIn(tween(CustomizeMotionSpec.quickDurationMs(screensTier)))
        },
        exit = if (screensTier == ResolvedMotionTier.OFF) {
            fadeOut(tween(80))
        } else {
            slideOutVertically(
                targetOffsetY = { -it / 2 },
                animationSpec = tween(160)
            ) + fadeOut(tween(150))
        },
        modifier = modifier
    ) {
        val tokens = com.example.ui.theme.LocalSparkTokens.current
        val toastLight = isLightTheme || !tokens.isDark
        val bgColor = if (toastLight) {
            Color(0xF5FFFFFF)
        } else {
            Color(0xF0161619)
        }
        val borderColor = if (toastLight) {
            Color(0xFFE6E6EB)
        } else {
            Color.White.copy(alpha = 0.14f)
        }
        val textColor = if (toastLight) {
            Color(0xFF0A0A0D)
        } else {
            Color(0xFFF5F5F7)
        }

        GlassSurface(
            level = GlassLevel.REGULAR,
            shape = RoundedCornerShape(50),
            customBackgroundColor = bgColor,
            customBorderColor = borderColor,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            testTag = testTag
        ) {
            androidx.compose.material3.Text(
                text = message.orEmpty(),
                fontFamily = com.example.ui.theme.PlusJakartaSans,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                fontSize = androidx.compose.ui.unit.TextUnit(12.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                color = textColor
            )
        }
    }
}

