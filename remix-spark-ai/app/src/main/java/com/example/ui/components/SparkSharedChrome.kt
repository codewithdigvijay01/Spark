package com.example.ui.components

import com.example.ui.theme.SparkStyle

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spark Design System 2.0 — Authoritative solid surface & ink tokens.
 * Unified warm light neutral (#F6F4EF) and deep neutral graphite dark (#141416) palette.
 * Strictly solid surfaces (zero glassmorphism, blur, or decorative gradients).
 */
object SparkDesignTokens2 {
    // Light mode: unified bg-app (#F6F4EF) + crisp lighter surface (#FFFFFF) + tinted chips/bubbles (#EDEAE3)
    val LightCanvas = SparkChatColorTokens.Light.bgApp
    val LightSurfaceElevated = SparkChatColorTokens.Light.surface
    val LightSurfaceSubtle = SparkChatColorTokens.Light.surfaceTint
    val LightBorder = SparkStyle.Line
    val LightTextPrimary = SparkChatColorTokens.Light.textPrimary
    val LightTextSecondary = SparkChatColorTokens.Light.textSecondary
    val LightAccent = SparkChatColorTokens.Light.accent

    // Dark mode: deep neutral graphite (#141416) + elevated charcoal surfaces (#1D1E22) + distinct tinted chips/bubbles (#24262C)
    val DarkCanvas = SparkChatColorTokens.Dark.bgApp
    val DarkSurfaceElevated = SparkChatColorTokens.Dark.surface
    val DarkSurfaceSubtle = SparkChatColorTokens.Dark.surfaceTint
    val DarkBorder = SparkStyle.NightLine
    val DarkTextPrimary = SparkChatColorTokens.Dark.textPrimary
    val DarkTextSecondary = SparkChatColorTokens.Dark.textSecondary
    val DarkAccent = SparkChatColorTokens.Dark.accent

    // Compatibility aliases used by SparkPlusWorkspace and SidebarV2Components
    val LightElevatedSurface: Color get() = LightSurfaceElevated
    val DarkElevatedSurface: Color get() = DarkSurfaceElevated
    val DarkSecondarySurface: Color get() = DarkSurfaceSubtle
    val DarkControlFill: Color get() = DarkSurfaceSubtle
    val LightBorderSubtle: Color get() = LightBorder
    val DarkBorderSubtle: Color get() = DarkBorder
    val LightDivider: Color get() = LightBorder
    val DarkDivider: Color get() = DarkBorder
    val RadiusSheet: Dp = 24.dp

    fun canvas(isDark: Boolean): Color = if (isDark) DarkCanvas else LightCanvas
    fun elevated(isDark: Boolean): Color = if (isDark) DarkSurfaceElevated else LightSurfaceElevated
    fun subtle(isDark: Boolean): Color = if (isDark) DarkSurfaceSubtle else LightSurfaceSubtle
    fun border(isDark: Boolean): Color = if (isDark) DarkBorder else LightBorder
    fun textPrimary(isDark: Boolean): Color = if (isDark) DarkTextPrimary else LightTextPrimary
    fun textSecondary(isDark: Boolean): Color = if (isDark) DarkTextSecondary else LightTextSecondary
    fun accent(isDark: Boolean): Color = if (isDark) DarkAccent else LightAccent
}

/**
 * Shared top-left Sidebar Menu button used identically across all 4 destinations
 * (Chat, Projects, Spark Code, Artifacts).
 *
 * - Full 48 dp accessible touch target around a crisp 38 dp circular button.
 * - Tactile press micro-interaction: scale 0.92 + surface tint shift (110 ms) + bounded circular ripple.
 * - Asymmetric two-line vector icon smoothly responds to [drawerProgress] (0f..1f) during drag.
 */
@Composable
fun SparkSidebarMenuButton(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    drawerProgress: () -> Float = { 0f },
    reduceMotion: Boolean = false,
    testTag: String = "spark_sidebar_menu_button",
    contentDescription: String = "Open sidebar menu",
    circleSize: Dp = 46.dp
) {
    val palette = remember(isDark) { SparkChatColorTokens.resolve(isDark) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reduceMotion) 0.92f else 1f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.PRESS_MS, reduceMotion),
        label = "sidebar_menu_press_scale"
    )
    val fill by animateColorAsState(
        targetValue = if (isPressed && enabled) palette.surfaceTint else palette.surface,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.PRESS_MS, reduceMotion),
        label = "sidebar_menu_fill"
    )
    val border = SparkDesignTokens2.border(isDark)
    val iconTint = palette.iconPrimary

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, radius = 24.dp),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                this.contentDescription = contentDescription
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(CircleShape)
                .background(fill)
                .border(0.85.dp, border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val progress = drawerProgress().coerceIn(0f, 1f)
                val stroke = 2.1.dp.toPx()
                val topY = size.height * (0.34f + 0.04f * progress)
                val bottomY = size.height * (0.68f - 0.04f * progress)
                // As drawer slides open (0 -> 1), bars subtly shift right and equalize like a sleek chevron/close cue
                val startX = size.width * (0.12f + 0.08f * progress)
                val topEndX = size.width * (0.88f - 0.10f * progress)
                val bottomEndX = size.width * (0.62f + 0.16f * progress)
                drawLine(
                    color = iconTint,
                    start = Offset(startX, topY),
                    end = Offset(topEndX, topY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = iconTint,
                    start = Offset(startX, bottomY),
                    end = Offset(bottomEndX, bottomY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
