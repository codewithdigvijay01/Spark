package com.example.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Icon
import com.example.data.navigation.SparkPlace
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.screens.main.MainTab
import com.example.util.SparkHaptics
import kotlin.math.abs

/**
 * Shared layout & motion constants for Spark Navigation 3.0.
 * Kept compact, transparent, and spatially locked across all 4 destinations.
 */
object SparkBottomNavMetrics {
    val BarContentHeight: Dp = 64.dp
    val CapsuleWidth: Dp = 63.dp
    val CapsuleHeight: Dp = 38.dp
    val CapsuleCornerRadius: Dp = 23.dp
    val IconVisualSize: Dp = 24.dp
    val MinTouchTarget: Dp = 48.dp
    val MaxRowWidth: Dp = 520.dp

    // Motion durations (ms) tuned for silky 60/120fps interaction without bounce
    const val CAPSULE_GLIDE_MS: Int = 225
    const val ICON_MORPH_MS: Int = 210
    const val PRESS_FEEDBACK_MS: Int = 100
    const val HIDE_FOR_COMPOSER_MS: Int = 165
    const val RESTORE_FROM_COMPOSER_MS: Int = 190
    const val SCREEN_FADE_MS: Int = 175
}

private val CapsuleGlideEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/** A single dock for main screens and pinned overlay tools. No false selection when the current screen is unpinned. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SparkBottomNavigationBar(
    selectedTab: MainTab,
    isDark: Boolean,
    isVisible: Boolean,
    reduceMotion: Boolean = false,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    pins: List<SparkPlace> = SparkPlace.builtIns,
    onToolSelected: (SparkPlace) -> Unit = {},
    onEditTabs: ((SparkPlace) -> Unit)? = null,
    activePlace: SparkPlace = selectedTab.place
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val drag = LocalHubDrag.current
    val destinations = remember(pins) { pins.distinct().take(5).ifEmpty { listOf(SparkPlace.CHAT) } }
    val selectedIndex = destinations.indexOf(activePlace)

    // Interruptible GPU-driven capsule slot index (0f..3f)
    val capsuleIndexAnim = remember(destinations) { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }
    LaunchedEffect(selectedIndex, destinations, reduceMotion) {
        if (selectedIndex < 0) return@LaunchedEffect
        val target = selectedIndex.toFloat()
        if (reduceMotion) {
            capsuleIndexAnim.snapTo(target)
        } else {
            capsuleIndexAnim.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = SparkBottomNavMetrics.CAPSULE_GLIDE_MS,
                    easing = CapsuleGlideEasing
                )
            )
        }
    }

    // Smooth composer/sheet-driven hide & restore without tearing down the dock node
    val visibilityAnim = remember { Animatable(if (isVisible) 1f else 0f) }
    LaunchedEffect(isVisible, reduceMotion) {
        val target = if (isVisible) 1f else 0f
        if (reduceMotion) {
            visibilityAnim.snapTo(target)
        } else {
            visibilityAnim.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = if (isVisible) {
                        SparkBottomNavMetrics.RESTORE_FROM_COMPOSER_MS
                    } else {
                        SparkBottomNavMetrics.HIDE_FOR_COMPOSER_MS
                    },
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    val solidDockBg = com.example.ui.components.SparkDesignTokens2.canvas(isDark)
    val capsuleFillColor = com.example.ui.components.SparkDesignTokens2.subtle(isDark)
    val activeIconColor = com.example.ui.components.SparkDesignTokens2.textPrimary(isDark)
    val inactiveIconColor = com.example.ui.components.SparkDesignTokens2.textSecondary(isDark)
    val hideTranslateYPx = with(density) { 26.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = visibilityAnim.value.coerceIn(0f, 1f)
                alpha = p
                translationY = (1f - p) * hideTranslateYPx
            }
            .background(solidDockBg)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .testTag("spark_bottom_nav"),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = SparkBottomNavMetrics.MaxRowWidth)
                .fillMaxWidth()
                .height(SparkBottomNavMetrics.BarContentHeight)
                .padding(horizontal = 12.dp)
                .tabDropBounds(drag, isVisible),
            contentAlignment = Alignment.CenterStart
        ) {
            val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
            val count = destinations.size.coerceAtLeast(1)
            val slotWidthDp = maxWidth / count
            val slotWidthPx = with(density) { slotWidthDp.toPx() }
            val width = minOf(SparkBottomNavMetrics.CapsuleWidth, (slotWidthDp - 5.dp).coerceAtLeast(0.dp))
            val capsuleWidthPx = with(density) { width.toPx() }
            val centeredOffsetPx = ((slotWidthPx - capsuleWidthPx) / 2f).coerceAtLeast(0f)

            // Active neutral-grey capsule gliding smoothly on GPU graphicsLayer with subtle glide stretch
            if (selectedIndex >= 0) Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(
                        width = width,
                        height = SparkBottomNavMetrics.CapsuleHeight
                    )
                    .graphicsLayer {
                        val currentSlot = capsuleIndexAnim.value.coerceIn(0f, (count - 1).toFloat())
                        translationX = (currentSlot * slotWidthPx + centeredOffsetPx) * if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) -1f else 1f
                        val fractionalTravel = abs(currentSlot - currentSlot.toInt().toFloat())
                        val midTravelFactor = (1f - abs(fractionalTravel - 0.5f) * 2f).coerceIn(0f, 1f)
                        scaleX = if (reduceMotion) 1f else 1f + (midTravelFactor * 0.055f)
                    }
                    .clip(RoundedCornerShape(SparkBottomNavMetrics.CapsuleCornerRadius))
                    .background(capsuleFillColor)
                    .testTag("spark_nav_capsule")
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEachIndexed { index, place ->
                    val screen = place.screen
                    val isSelected = place == activePlace
                    val interactionSource = remember(place) { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val talkBack = "${screen?.label ?: place.label}, tab ${index + 1} of $count"

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .defaultMinSize(
                                minWidth = SparkBottomNavMetrics.MinTouchTarget,
                                minHeight = SparkBottomNavMetrics.MinTouchTarget
                            )
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = isSelected
                                contentDescription = talkBack
                            }
                            .combinedClickable(
                                enabled = isVisible,
                                onLongClickLabel = "Edit tab bar",
                                onLongClick = onEditTabs?.let { open -> { open(place) } },
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = {
                                    SparkHaptics.tick(context)
                                    if (screen != null) onTabSelected(screen) else onToolSelected(place)
                                }
                            )
                            .dropHighlight(drag, index, count, layoutDirection)
                            .testTag("spark_nav_item_${place.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (screen != null) SparkMorphingNavIcon(
                            tab = screen,
                            isSelected = isSelected,
                            isPressed = isPressed,
                            activeColor = activeIconColor,
                            inactiveColor = inactiveIconColor,
                            reduceMotion = reduceMotion,
                            size = SparkBottomNavMetrics.IconVisualSize,
                            modifier = Modifier.testTag("spark_nav_icon_${place.id}")
                        ) else Icon(place.icon, null,
                            modifier = Modifier.size(SparkBottomNavMetrics.IconVisualSize).testTag("spark_nav_icon_${place.id}"),
                            tint = inactiveIconColor)
                    }
                }
            }
        }
    }
}

/**
 * Lightweight anti-hang per-tab fade loading view.
 *
 * Displayed ONLY while an uncached destination warms up off-main-thread or while rapid continuous
 * tab taps settle (preventing intermediate heavy screens from mounting and causing phone lag).
 * Shows ONLY the target destination's crisp anti-aliased custom icon centered in the canvas with
 * a gentle fade breath — zero heavy spinners, zero layout jank, zero idle overhead when hidden.
 */
@Composable
fun SparkTabFadeLoadingView(
    tab: MainTab,
    visible: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bgColor = com.example.ui.components.SparkDesignTokens2.canvas(isDark)
    val iconColor = com.example.ui.components.SparkDesignTokens2.textPrimary(isDark)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = if (reduceMotion) 0 else 110)),
        exit = fadeOut(animationSpec = tween(durationMillis = if (reduceMotion) 0 else 135)),
        modifier = modifier.fillMaxSize()
    ) {
        val iconAlphaAnim = remember(tab) { Animatable(if (reduceMotion) 0.72f else 0.18f) }
        LaunchedEffect(tab, visible, reduceMotion) {
            if (!visible) return@LaunchedEffect
            if (reduceMotion) {
                iconAlphaAnim.snapTo(0.72f)
            } else {
                iconAlphaAnim.snapTo(0.18f)
                iconAlphaAnim.animateTo(
                    targetValue = 0.88f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                )
                iconAlphaAnim.animateTo(
                    targetValue = 0.56f,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .semantics {
                    contentDescription = "Loading ${SparkNavigationRegistry.specFor(tab).accessibilityLabel}"
                }
                .testTag("spark_destination_loading_indicator"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = iconAlphaAnim.value
                    }
                    .testTag("spark_tab_fade_loading_icon_${tab.name.lowercase()}")
            ) {
                drawMorphingTabIcon(
                    tab = tab,
                    morph = 1f,
                    color = iconColor
                )
            }
        }
    }
}

/**
 * Backward-compatible alias that delegates to [SparkTabFadeLoadingView] for Chat by default.
 */
@Composable
fun SparkDestinationLoadingOverlay(
    visible: Boolean,
    isDark: Boolean,
    tab: MainTab = MainTab.CHAT,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    SparkTabFadeLoadingView(
        tab = tab,
        visible = visible,
        isDark = isDark,
        reduceMotion = reduceMotion,
        modifier = modifier
    )
}
