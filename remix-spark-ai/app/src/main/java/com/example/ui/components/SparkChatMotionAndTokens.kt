package com.example.ui.components

import com.example.ui.theme.SparkStyle

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Authoritative unified Chat Tab colour system (Phase 1.1).
 *
 * - One single [bgApp] token used everywhere on the Chat tab: status-bar area, header scrim,
 *   chat canvas, composer dock area, below-composer dock, and bottom-nav container.
 * - [surface] (composer, cards, popovers) is lighter than [bgApp].
 * - [surfaceTint] (user bubble, chips, activity rows/cards) is visibly tinted one step darker
 *   than [bgApp] in light mode (and one step brighter in dark/AMOLED mode) so bubbles & chips
 *   separate cleanly without harsh borders or white bands.
 */
@Immutable
data class SparkChatColorTokens(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val bgApp: Color,
    val surface: Color,
    val surfaceTint: Color,
    val surfaceTintActive: Color,
    val userBubbleBg: Color,
    val composerBorder: Color,
    val composerFocusBorder: Color,
    val composerShadow: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val iconPrimary: Color,
    val iconMuted: Color,
    val accent: Color,
    val scrimColor: Color
) {
    companion object {
        // Warm ivory canvas (#F6F4EF), crisp pure white surface (#FFFFFF), neutral tint (#EDEAE3), warm neutral user bubble (#F2F1EF)
        val Light = SparkChatColorTokens(
            isDark = false,
            isAmoled = false,
            bgApp = SparkStyle.Ivory,
            surface = SparkStyle.Paper,
            surfaceTint = SparkStyle.Tint,
            surfaceTintActive = SparkStyle.TintPressed,
            userBubbleBg = SparkStyle.Tint,
            composerBorder = SparkStyle.Line, // ~13.3% crisp neutral border separating active white composer from #F6F4EF canvas
            composerFocusBorder = Color(0x38141416), // ~22% neutral ink on focus
            composerShadow = Color(0x18000000),
            hairline = Color(0x14141416),
            textPrimary = SparkStyle.Ink,
            textSecondary = SparkStyle.Muted,
            textMuted = Color(0xFF7D808A),
            iconPrimary = SparkStyle.Ink,
            iconMuted = Color(0xFF5A5D66),
            accent = SparkStyle.Coral,
            scrimColor = Color(0xFF000000)
        )

        // Unified dark canvas (#141416), elevated surface (#1F2127), distinct tinted chips (#272A32), neutral dark user bubble (#28282B)
        val Dark = SparkChatColorTokens(
            isDark = true,
            isAmoled = false,
            bgApp = SparkStyle.Night,
            surface = SparkStyle.Charcoal,
            surfaceTint = SparkStyle.NightTint,
            surfaceTintActive = Color(0xFF313540),
            userBubbleBg = Color(0xFF28282B),
            composerBorder = Color(0x24FFFFFF),
            composerFocusBorder = Color(0x3DFFFFFF),
            composerShadow = Color(0x40000000),
            hairline = Color(0x1CFFFFFF),
            textPrimary = SparkStyle.Snow,
            textSecondary = SparkStyle.Mist,
            textMuted = Color(0xFF7D8291),
            iconPrimary = SparkStyle.Snow,
            iconMuted = Color(0xFFA2A6B3),
            accent = Color(0xFFE08362),
            scrimColor = Color(0xFF000000)
        )

        // True AMOLED dark canvas (#000000), elevated surface (#15171C), distinct tinted chips (#1F2229), neutral user bubble (#1E1E22)
        val Amoled = SparkChatColorTokens(
            isDark = true,
            isAmoled = true,
            bgApp = Color(0xFF000000),
            surface = Color(0xFF15171C),
            surfaceTint = Color(0xFF1F2229),
            surfaceTintActive = Color(0xFF2A2E38),
            userBubbleBg = Color(0xFF1E1E22),
            composerBorder = Color(0x26FFFFFF),
            composerFocusBorder = Color(0x42FFFFFF),
            composerShadow = Color(0x66000000),
            hairline = Color(0x1EFFFFFF),
            textPrimary = Color(0xFFF5F5F7),
            textSecondary = Color(0xFFA2A6B3),
            textMuted = Color(0xFF767B88),
            iconPrimary = Color(0xFFF5F5F7),
            iconMuted = SparkStyle.Mist,
            accent = Color(0xFFE08362),
            scrimColor = Color(0xFF000000)
        )

        fun resolve(isDark: Boolean, isAmoled: Boolean = false): SparkChatColorTokens = when {
            !isDark -> Light
            isAmoled -> Amoled
            else -> Dark
        }
    }
}

/**
 * Shared Motion Tokens for the Chat Tab (120 Hz / 8.3 ms frame budget).
 *
 * Uses emphasized-decelerate for entrances and standard easing for layout moves.
 * Avoids arbitrary spring bounce and strictly caps durations under reduced motion.
 */
object SparkChatMotion {
    /** M3 Emphasized Decelerate — entrances, morphs, flying bubble, chip indicator glide */
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** M3 Standard — moves, dock transitions, drawer settle */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    /** Smooth lift-off curve for Send-Flight Stage A detachment */
    val DetachLiftEasing: Easing = CubicBezierEasing(0.15f, 0.85f, 0.35f, 1.0f)

    // Micro-interactions (100–180 ms)
    const val PRESS_MS: Int = 110
    const val ICON_MORPH_MS: Int = 150
    const val TITLE_CROSSFADE_MS: Int = 150
    const val STREAM_CHUNK_FADE_MS: Int = 120
    const val BLOCK_HEADING_REVEAL_MS: Int = 170
    const val BLOCK_PARAGRAPH_REVEAL_MS: Int = 180
    const val BLOCK_SURFACE_REVEAL_MS: Int = 180
    const val LIST_ITEM_STAGGER_MS: Int = 30
    const val STREAM_BATCH_WINDOW_MS: Long = 28L
    const val ACTION_ROW_FADE_MS: Int = 160
    const val SCROLL_FAB_FADE_MS: Int = 150
    const val POPUP_ENTER_MS: Int = 165
    const val POPUP_EXIT_MS: Int = 120
    const val WELCOME_EXIT_MS: Int = 185

    // Layout & surface moves (220–420 ms)
    const val COMPOSER_MORPH_MS: Int = 250
    const val CHIP_INDICATOR_MS: Int = 280
    const val MODE_TAG_SLIDE_MS: Int = 280
    const val DRAWER_SETTLE_MS: Int = 310
    const val SEND_FLY_MS: Int = 340

    // Prompt 2 Signature 3-Stage Send-Flight Choreography (420 ms total)
    const val SEND_DETACH_END_MS: Int = 80
    const val SEND_FLIGHT_END_MS: Int = 320
    const val SEND_FLIGHT_TOTAL_MS: Int = 420

    // Reduced-motion cap (<= 100 ms crossfade only)
    const val REDUCED_MOTION_CAP_MS: Int = 100

    fun duration(normalMs: Int, reduceMotion: Boolean): Int =
        if (reduceMotion) normalMs.coerceAtMost(REDUCED_MOTION_CAP_MS) else normalMs

    fun <T> entranceSpec(
        durationMs: Int = COMPOSER_MORPH_MS,
        reduceMotion: Boolean = false
    ): TweenSpec<T> = tween(
        durationMillis = duration(durationMs, reduceMotion),
        easing = EmphasizedDecelerate
    )

    fun <T> moveSpec(
        durationMs: Int = DRAWER_SETTLE_MS,
        reduceMotion: Boolean = false
    ): TweenSpec<T> = tween(
        durationMillis = duration(durationMs, reduceMotion),
        easing = StandardEasing
    )

    fun <T> microSpec(
        durationMs: Int = PRESS_MS,
        reduceMotion: Boolean = false
    ): TweenSpec<T> = tween(
        durationMillis = if (reduceMotion) durationMs.coerceAtMost(REDUCED_MOTION_CAP_MS) else durationMs,
        easing = StandardEasing
    )
}

/**
 * True alpha-mask edge fade for horizontally scrolling chip rows (source chips, mode chips).
 *
 * Uses [CompositingStrategy.Offscreen] + [BlendMode.DstIn] so edges fade cleanly into ANY
 * underlying surface without ever drawing an opaque white/colored rectangle overlay.
 */
fun Modifier.horizontalAlphaEdgeFade(
    leftEdge: Dp = 0.dp,
    rightEdge: Dp = 24.dp
): Modifier = composed {
    if (leftEdge <= 0.dp && rightEdge <= 0.dp) {
        this
    } else {
        this
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@drawWithContent

                val leftPx = leftEdge.toPx().coerceIn(0f, w * 0.4f)
                val rightPx = rightEdge.toPx().coerceIn(0f, w * 0.4f)

                if (leftPx > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startX = 0f,
                            endX = leftPx
                        ),
                        topLeft = Offset.Zero,
                        size = Size(leftPx, h),
                        blendMode = BlendMode.DstIn
                    )
                }
                if (rightPx > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = w - rightPx,
                            endX = w
                        ),
                        topLeft = Offset(w - rightPx, 0f),
                        size = Size(rightPx, h),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    }
}

/**
 * Seamless top gradient scrim covering the status bar + header + ~16 dp below the header.
 * Replaces any hard hairline divider so scrolled message text fades cleanly before reaching
 * the status bar clock/icons. Always fades [bgApp] alpha 1 -> 0 (never white).
 */
@Composable
fun SparkHeaderTopScrim(
    bgApp: Color,
    statusBarTopDp: Dp,
    headerHeightDp: Dp = 54.dp,
    fadeExtensionDp: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val totalHeight = statusBarTopDp + headerHeightDp + fadeExtensionDp
    val solidStop = ((statusBarTopDp + headerHeightDp).value / totalHeight.value.coerceAtLeast(1f))
        .coerceIn(0.65f, 0.88f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(
                Brush.verticalGradient(
                    0.0f to bgApp,
                    solidStop to bgApp.copy(alpha = 0.97f),
                    1.0f to bgApp.copy(alpha = 0f)
                )
            )
    )
}

/**
 * Seamless bottom dock fade behind the composer.
 * ALWAYS fades [bgApp] alpha 0 -> 1 — never white — eliminating the white dock band
 * in idle, thinking, and streaming states.
 */
@Composable
fun SparkComposerBottomScrim(
    bgApp: Color,
    fadeHeightDp: Dp = 28.dp,
    solidHeightDp: Dp,
    modifier: Modifier = Modifier
) {
    val totalHeight = fadeHeightDp + solidHeightDp
    val fadeEndFraction = (fadeHeightDp.value / totalHeight.value.coerceAtLeast(1f))
        .coerceIn(0.08f, 0.45f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(
                Brush.verticalGradient(
                    0.0f to bgApp.copy(alpha = 0f),
                    fadeEndFraction to bgApp,
                    1.0f to bgApp
                )
            )
    )
}
