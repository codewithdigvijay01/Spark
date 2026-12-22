package com.example.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Authoritative drag-driven gesture & transform math for Chat sidebar and slide surfaces (Phase 1.6).
 *
 * - 1:1 finger tracking with zero jump.
 * - Release decision: velocity > 500 dp/s in opening direction OR distance > 12% of drawer width
 *   completes open; otherwise closes smoothly from current position & velocity.
 * - Main Chat surface scales 1.0 -> 0.96 + subtle X shift + scrim 0 -> 0.18 driven by drawer progress.
 */
object SparkDrawerGesturePolicy {
    const val OPEN_VELOCITY_DP_PER_SEC: Float = 500f
    const val CLOSE_VELOCITY_DP_PER_SEC: Float = -500f
    const val OPEN_DISTANCE_FRACTION: Float = 0.12f
    const val CLOSE_DISTANCE_FRACTION: Float = 0.20f

    const val MAIN_SURFACE_MIN_SCALE: Float = 0.96f
    const val MAIN_SURFACE_MAX_SHIFT_FRACTION: Float = 0.055f
    const val SCRIM_MAX_ALPHA: Float = 0.18f

    @Immutable
    data class MainSurfaceTransform(
        val scale: Float,
        val translationXFraction: Float,
        val scrimAlpha: Float
    )

    /**
     * Decides whether a released drag gesture from closed/edge should complete open.
     */
    fun shouldCompleteOpen(
        currentProgress: Float,
        velocityDpPerSec: Float
    ): Boolean {
        val p = currentProgress.coerceIn(0f, 1f)
        return when {
            velocityDpPerSec > OPEN_VELOCITY_DP_PER_SEC -> true
            velocityDpPerSec < CLOSE_VELOCITY_DP_PER_SEC -> false
            else -> p >= OPEN_DISTANCE_FRACTION
        }
    }

    /**
     * Decides whether a released drag gesture on an open drawer should dismiss closed.
     */
    fun shouldCompleteClose(
        currentProgress: Float,
        velocityDpPerSec: Float
    ): Boolean {
        val draggedClosed = 1f - currentProgress.coerceIn(0f, 1f)
        return when {
            velocityDpPerSec < CLOSE_VELOCITY_DP_PER_SEC -> true
            velocityDpPerSec > OPEN_VELOCITY_DP_PER_SEC -> false
            else -> draggedClosed >= CLOSE_DISTANCE_FRACTION
        }
    }

    /**
     * Computes GPU-only main Chat surface transform (scale 1.0 -> 0.96, subtle shift, scrim 0 -> 0.18)
     * directly from live [drawerProgress] (0f..1f). Under [reduceMotion], disables parallax/scale.
     */
    fun computeMainSurfaceTransform(
        drawerProgress: Float,
        reduceMotion: Boolean
    ): MainSurfaceTransform {
        val p = drawerProgress.coerceIn(0f, 1f)
        if (reduceMotion) {
            return MainSurfaceTransform(
                scale = 1f,
                translationXFraction = 0f,
                scrimAlpha = SCRIM_MAX_ALPHA * p
            )
        }
        return MainSurfaceTransform(
            scale = 1f - ((1f - MAIN_SURFACE_MIN_SCALE) * p),
            translationXFraction = MAIN_SURFACE_MAX_SHIFT_FRACTION * p,
            scrimAlpha = SCRIM_MAX_ALPHA * p
        )
    }
}

/**
 * Android Predictive Back handler that reports live `0f..1f` gesture progress so drawer,
 * bottom sheets, and popups scale/shift smoothly linked to the system back gesture.
 */
@Composable
fun SparkPredictiveBackProgressHandler(
    enabled: Boolean,
    onProgressChanged: (Float) -> Unit,
    onBackCommitted: () -> Unit
) {
    PredictiveBackHandler(enabled = enabled) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                onProgressChanged(backEvent.progress.coerceIn(0f, 1f))
            }
            onProgressChanged(0f)
            onBackCommitted()
        } catch (_: CancellationException) {
            onProgressChanged(0f)
        }
    }
}

/**
 * Reusable 1:1 drag-follow + velocity-settle vertical dismiss wrapper for Chat bottom sheets
 * and overlay cards (model picker, More options sheet, etc.).
 * Animates strictly via `graphicsLayer` (`translationY`, `scale`, `alpha`).
 */
@Composable
fun SparkDragSlideSheetContainer(
    onDismiss: () -> Unit,
    reduceMotion: Boolean = false,
    dismissDistanceDp: Float = 96f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissThresholdPx = with(density) { dismissDistanceDp.dp.toPx() }
    val velocityThresholdPx = with(density) { SparkDrawerGesturePolicy.OPEN_VELOCITY_DP_PER_SEC.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    SparkPredictiveBackProgressHandler(
        enabled = true,
        onProgressChanged = { predictiveBackProgress = it },
        onBackCommitted = onDismiss
    )

    val draggableState = rememberDraggableState { delta ->
        val next = (dragOffsetY.value + delta).coerceAtLeast(0f)
        scope.launch {
            dragOffsetY.snapTo(next)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val backShift = if (reduceMotion) 0f else predictiveBackProgress * 44.dp.toPx()
                val backScale = if (reduceMotion) 1f else 1f - (0.04f * predictiveBackProgress)
                translationY = dragOffsetY.value + backShift
                scaleX = backScale
                scaleY = backScale
                alpha = (1f - predictiveBackProgress * 0.25f).coerceIn(0.6f, 1f)
            }
            .draggable(
                state = draggableState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocityPx ->
                    val shouldDismiss = dragOffsetY.value >= dismissThresholdPx || velocityPx > velocityThresholdPx
                    scope.launch {
                        if (shouldDismiss) {
                            if (!reduceMotion) {
                                dragOffsetY.animateTo(
                                    targetValue = dismissThresholdPx * 2.4f,
                                    animationSpec = tween(
                                        durationMillis = SparkChatMotion.POPUP_EXIT_MS,
                                        easing = SparkChatMotion.StandardEasing
                                    )
                                )
                            }
                            onDismiss()
                        } else {
                            if (reduceMotion) {
                                dragOffsetY.snapTo(0f)
                            } else {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(
                                        durationMillis = SparkChatMotion.DRAWER_SETTLE_MS,
                                        easing = SparkChatMotion.EmphasizedDecelerate
                                    )
                                )
                            }
                        }
                    }
                }
            ),
        content = content
    )
}
