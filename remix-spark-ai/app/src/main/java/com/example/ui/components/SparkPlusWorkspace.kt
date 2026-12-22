package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SparkStyle
import com.example.ui.navigation.LocalSparkAccess
import com.example.data.navigation.SparkPlace
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Honest runtime availability status for Deep Research inside the Plus Workspace panel.
 */
enum class DeepResearchAvailability {
    AVAILABLE,
    DISABLED_IN_SETTINGS,
    RESTRICTED
}

object SparkPlusMetrics {
    const val PLUS_ROTATE_MS: Int = 205
    const val SHEET_OPEN_MS: Int = 230
    const val SHEET_CLOSE_MS: Int = 185
    const val TILE_PRESS_MS: Int = 95
    const val RAPID_TOGGLE_GUARD_MS: Long = 140L
}

private val PlusEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * Plus Interaction 2.0 — Refined Neutral Circular Composer Plus Button.
 *
 * - Clean subtle neutral tonal circle (zero colorful fill, zero glow, zero heavy shadow).
 * - Optically centered anti-aliased `+` vector strokes drawn on Canvas.
 * - Smooth 0° -> 45° rotation morph into `×` (Close) when the Plus Workspace sheet opens,
 *   and reverses cleanly to `+` on close.
 * - Includes rapid double-tap guard so frantic taps never spawn duplicate sheets or desync state.
 */
@Composable
fun SparkPlusButton(
    isOpen: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onBoundsChanged: (IntRect) -> Unit = {},
    onClick: () -> Unit,
    buttonSize: androidx.compose.ui.unit.Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    var lastTapMs by remember { mutableLongStateOf(0L) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val rotationDeg by animateFloatAsState(
        targetValue = if (isOpen) 45f else 0f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else SparkPlusMetrics.PLUS_ROTATE_MS,
            easing = PlusEasing
        ),
        label = "spark_plus_rotation"
    )

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) 0.92f else 1f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else SparkPlusMetrics.TILE_PRESS_MS,
            easing = FastOutSlowInEasing
        ),
        label = "spark_plus_press_scale"
    )

    val containerBg by animateColorAsState(
        targetValue = when {
            isDark && isOpen -> SparkStyle.NightLine
            isDark -> SparkStyle.NightTint
            isOpen -> SparkStyle.TintPressed
            else -> SparkStyle.Ivory
        },
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 160),
        label = "spark_plus_bg"
    )

    val glyphColor = if (isDark) SparkStyle.Snow else SparkStyle.Ink
    val label = if (isOpen) "Close attachment menu" else "Add to chat"

    Box(
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(containerBg)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val b = coords.boundsInWindow()
                    onBoundsChanged(
                        IntRect(
                            left = b.left.roundToInt(),
                            top = b.top.roundToInt(),
                            right = b.right.roundToInt(),
                            bottom = b.bottom.roundToInt()
                        )
                    )
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastTapMs >= SparkPlusMetrics.RAPID_TOGGLE_GUARD_MS) {
                        lastTapMs = now
                        onClick()
                    }
                }
            )
            .testTag("chat_attach_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    rotationZ = rotationDeg
                }
                .testTag("chat_attach_plus_glyph")
        ) {
            val strokePx = 1.9.dp.toPx()
            val half = size.minDimension / 2f
            val arm = half * 0.82f
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Horizontal bar
            drawLine(
                color = glyphColor,
                start = Offset(cx - arm, cy),
                end = Offset(cx + arm, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            // Vertical bar
            drawLine(
                color = glyphColor,
                start = Offset(cx, cy - arm),
                end = Offset(cx, cy + arm),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}

/** Compact attachment panel anchored to the composer. The title stays reachable during scroll. */
@Composable
fun SparkPlusWorkspaceSheet(
    visible: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    isDeepResearchSelected: Boolean,
    deepResearchAvailability: DeepResearchAvailability,
    isThinkHarderSelected: Boolean,
    onDismiss: () -> Unit,
    onPhotosClick: () -> Unit,
    onCameraClick: () -> Unit,
    onFilesClick: () -> Unit,
    onCreateImageClick: () -> Unit,
    onDeepResearchClick: () -> Unit,
    onThinkHarderClick: () -> Unit,
    onPluginsClick: () -> Unit,
    onMoreToolsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 72.dp.toPx() }

    LaunchedEffect(visible) {
        if (visible) {
            dragOffsetY.snapTo(0f)
        }
    }

    SparkPredictiveBackProgressHandler(
        enabled = visible,
        onProgressChanged = { backProgress ->
            scope.launch {
                if (backProgress <= 0.001f) {
                    dragOffsetY.animateTo(0f, SparkChatMotion.moveSpec(SparkChatMotion.POPUP_EXIT_MS, reduceMotion))
                } else {
                    dragOffsetY.snapTo(backProgress * dismissThresholdPx * 2.2f)
                }
            }
        },
        onBackCommitted = onDismiss
    )

    val access = LocalSparkAccess.current
    val paper = if (isDark) SparkStyle.Charcoal else SparkStyle.Paper
    val ink = if (isDark) SparkStyle.Snow else SparkStyle.Ink
    val hint = if (isDark) SparkStyle.Mist else SparkStyle.Muted
    val line = if (isDark) SparkStyle.NightLine else SparkStyle.Line
    val tint = if (isDark) SparkStyle.NightTint else SparkStyle.Ivory
    val shape = RoundedCornerShape(26.dp)

    BoxWithConstraints(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible, enter = fadeIn(SparkChatMotion.microSpec(SparkChatMotion.POPUP_ENTER_MS, reduceMotion)),
            exit = fadeOut(SparkChatMotion.microSpec(SparkChatMotion.POPUP_EXIT_MS, reduceMotion))
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isDark) .34f else .12f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
                .testTag("plus_workspace_scrim"))
        }
        val compact = maxHeight < 620.dp
        val margin = if (compact) 8.dp else 16.dp
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomStart)
                .navigationBarsPadding().imePadding()
                .padding(start = margin, end = margin, top = 48.dp, bottom = if (compact) 8.dp else 68.dp),
            enter = slideInVertically(SparkChatMotion.entranceSpec(210, reduceMotion)) { it / 10 } +
                fadeIn(SparkChatMotion.microSpec(145, reduceMotion)),
            exit = slideOutVertically(SparkChatMotion.moveSpec(150, reduceMotion)) { it / 12 } +
                fadeOut(SparkChatMotion.microSpec(125, reduceMotion))
        ) {
            val drag = rememberDraggableState { delta ->
                scope.launch { dragOffsetY.snapTo((dragOffsetY.value + delta).coerceAtLeast(0f)) }
            }
            Column(
                Modifier.widthIn(max = 325.dp).fillMaxWidth()
                    .graphicsLayer { translationY = dragOffsetY.value }
                    .shadow(12.dp, shape, ambientColor = ink.copy(alpha = .12f), spotColor = Color.Black.copy(alpha = .15f))
                    .clip(shape).background(paper).border(.7.dp, line, shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .testTag("chat_attach_popup_menu")
            ) {
                Box(Modifier.fillMaxWidth().draggable(
                    state = drag, orientation = Orientation.Vertical,
                    onDragStopped = { velocity ->
                        if (dragOffsetY.value > dismissThresholdPx || velocity > 650f) onDismiss()
                        else dragOffsetY.animateTo(0f, SparkChatMotion.entranceSpec(155, reduceMotion))
                    }
                )) {
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 7.dp)
                        .size(32.dp, 3.dp).clip(CircleShape).background(line)
                        .testTag("plus_workspace_drag_handle"))
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Add to chat", style = SparkStyle.hint, color = hint, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("plus_workspace_close_button")) {
                            Icon(Icons.Outlined.Close, "Close attachment menu", tint = ink, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 10.dp)) {
                    @Composable
                    fun option(icon: ImageVector, title: String, tag: String, action: () -> Unit,
                               badge: String? = null, enabled: Boolean = true, caption: String? = null) {
                        Row(Modifier.clip(RoundedCornerShape(15.dp))
                            .clickable(enabled = enabled, role = Role.Button, onClick = action)
                            .testTag(tag).fillMaxWidth().heightIn(min = 50.dp)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(35.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(icon, null, tint = if (enabled) ink else hint, modifier = Modifier.size(19.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(title, color = if (enabled) ink else hint, style = SparkStyle.row)
                                if (caption != null) Text(caption, style = SparkStyle.hint, color = hint)
                                if (badge != null) Text(badge, style = SparkStyle.hint,
                                    color = if (!enabled) hint else if (isDark) SparkStyle.Apricot else SparkStyle.CoralText,
                                    fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    option(Icons.Outlined.PhotoCamera, "Camera", "plus_action_camera", onCameraClick)
                    option(Icons.Outlined.PhotoLibrary, "Photos", "plus_action_photos", onPhotosClick)
                    option(Icons.Outlined.Description, "Files", "plus_action_files", onFilesClick)
                    if (access.allows(SparkPlace.PLUGINS)) {
                        option(Icons.Outlined.Extension, "Plugins", "plus_action_plugins", onPluginsClick)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), .65.dp, line)
                    if (access.allows(SparkPlace.RESEARCH)) {
                        val badge = when (deepResearchAvailability) {
                            DeepResearchAvailability.DISABLED_IN_SETTINGS -> "Off in Settings"
                            DeepResearchAvailability.RESTRICTED -> "Restricted"
                            else -> if (isDeepResearchSelected) "Active" else null
                        }
                        option(Icons.Outlined.Language, "Deep Research", "plus_action_deep_research",
                            onDeepResearchClick, badge, deepResearchAvailability == DeepResearchAvailability.AVAILABLE,
                            "Multi-source research with verified citations")
                    }
                    if (access.allows(SparkPlace.IMAGES)) {
                        option(Icons.Outlined.AutoAwesome, "Create image", "plus_action_create_image", onCreateImageClick)
                    }
                    option(Icons.Outlined.Psychology, "Think Harder", "plus_action_think_harder",
                        onThinkHarderClick, if (isThinkHarderSelected) "On" else null)
                    option(Icons.Outlined.Tune, "More tools", "plus_action_more_tools", onMoreToolsClick)
                }
            }
        }
    }
}
