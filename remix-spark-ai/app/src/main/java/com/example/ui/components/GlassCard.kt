package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassBackground
import com.example.ui.theme.GlassBorder
import com.example.util.glassPress
import com.example.util.rememberIsLiteGlass
import com.example.util.rememberTiltOffset

/**
 * 3 Glass Levels defining opacity, haze intensity, and specular elevation:
 * - THIN: For chips, tags, pills
 * - REGULAR: For cards, floating bars, popovers
 * - THICK: For bottom sheets, fullscreen drawers, modals
 */
enum class GlassLevel {
    THIN,
    REGULAR,
    THICK
}

/**
 * PART A: GlassSurface
 * - If liteGlass: translucent gradient + gradient border + soft shadow.
 * - Else: hazeEffect on the hazeState + specular border + soft shadow.
 * - Its content (text, icons, fields) is plain and NEVER blurred.
 * - Uses Modifier.glassPress() when clickable.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.REGULAR,
    shape: Shape = RoundedCornerShape(20.dp),
    customBackgroundColor: Color? = null,
    customBorderColor: Color? = null,
    customBorderBrush: Brush? = null,
    borderWidth: Dp = when (level) {
        GlassLevel.THIN -> 0.75.dp
        GlassLevel.REGULAR -> 1.dp
        GlassLevel.THICK -> 1.2.dp
    },
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isLiteGlass = rememberIsLiteGlass()
    val isTranslucentBg = com.example.util.rememberIsTranslucentBackground()
    val hazeState = LocalHazeState.current
    val tiltOffset by rememberTiltOffset()

    val shadowElevation = when (level) {
        GlassLevel.THIN -> 2.dp
        GlassLevel.REGULAR -> 10.dp
        GlassLevel.THICK -> 20.dp
    }

    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val isDark = tokens.isDark

    val rawTint = customBackgroundColor ?: if (!isDark) {
        when (level) {
            GlassLevel.THIN -> if (!isTranslucentBg) Color(0xFFF5F5F7) else Color(0xEBFFFFFF)
            GlassLevel.REGULAR -> if (!isTranslucentBg) Color(0xFFFFFFFF) else Color(0xE8FFFFFF)
            GlassLevel.THICK -> if (!isTranslucentBg) Color(0xFFFFFFFF) else Color(0xF5FFFFFF)
        }
    } else {
        when (level) {
            GlassLevel.THIN -> if (!isTranslucentBg) Color(0xFF121215) else Color(0xBF141417)
            GlassLevel.REGULAR -> if (!isTranslucentBg) Color(0xFF141417) else Color(0xE6141417)
            GlassLevel.THICK -> if (!isTranslucentBg) Color(0xFF121215) else Color(0xF2121215)
        }
    }

    val isLightSurface = rawTint.red > 0.82f && rawTint.green > 0.82f && rawTint.blue > 0.82f
    val baseTint = if (isLightSurface && !isTranslucentBg) {
        Color.White
    } else {
        rawTint
    }

    val liteGradientBrush = Brush.verticalGradient(
        colors = if (isLightSurface && !isTranslucentBg) {
            listOf(Color.White, Color.White)
        } else {
            listOf(
                baseTint.copy(alpha = (baseTint.alpha + 0.03f).coerceAtMost(0.98f)),
                baseTint,
                baseTint.copy(alpha = (baseTint.alpha + 0.01f).coerceAtMost(0.98f))
            )
        }
    )

    val specularBorderBrush = customBorderBrush ?: if (customBorderColor != null) {
        Brush.linearGradient(listOf(customBorderColor, customBorderColor))
    } else if (isLightSurface) {
        Brush.linearGradient(listOf(Color(0xFFE6E6EB), Color(0xFFE6E6EB)))
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (level == GlassLevel.THICK) 0.22f else 0.16f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.04f)
            ),
            start = Offset(0f + tiltOffset.x * 12f, 0f + tiltOffset.y * 12f),
            end = Offset(400f, 600f)
        )
    }

    val innerHighlightAlpha = when (level) {
        GlassLevel.THIN -> if (isLightSurface) 0.55f else 0.14f
        GlassLevel.REGULAR -> if (isLightSurface) 0.70f else 0.20f
        GlassLevel.THICK -> if (isLightSurface) 0.85f else 0.26f
    }

    val tagModifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    val pressModifier = if (onClick != null) {
        Modifier.glassPress(onClick = onClick)
    } else {
        Modifier
    }

    val shadowAmbient = if (isLightSurface) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.36f)
    val shadowSpot = if (isLightSurface) Color.Black.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.44f)

    Box(
        modifier = modifier
            .then(tagModifier)
            .then(pressModifier)
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .clip(shape)
            .then(
                if (!isTranslucentBg || isLiteGlass) {
                    if (isLightSurface && !isTranslucentBg) {
                        Modifier.background(color = Color.White, shape = shape)
                    } else {
                        Modifier.background(brush = liteGradientBrush)
                    }
                } else {
                    Modifier.hazeEffect(
                        state = hazeState,
                        tintColor = baseTint,
                        level = level
                    )
                }
            )
            .border(
                width = borderWidth,
                brush = specularBorderBrush,
                shape = shape
            )
            .drawWithContent {
                // Content (text, icons, fields) is plain and NEVER blurred
                drawContent()

                // 1dp specular inner top highlight line
                val highlightBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = innerHighlightAlpha),
                        Color.Transparent
                    )
                )
                drawLine(
                    brush = highlightBrush,
                    start = Offset(x = 12.dp.toPx(), y = 1.dp.toPx()),
                    end = Offset(x = size.width - 12.dp.toPx(), y = 1.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
            }
            .padding(contentPadding),
        content = content
    )
}

/**
 * Reusable GlassCard composable adhering to the Liquid Glass system.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.REGULAR,
    shape: Shape = RoundedCornerShape(20.dp),
    backgroundColor: Color = GlassBackground,
    borderColor: Color = GlassBorder,
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    blurRadius: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        level = level,
        shape = shape,
        customBackgroundColor = backgroundColor,
        customBorderColor = borderColor,
        borderWidth = borderWidth,
        contentPadding = contentPadding,
        onClick = onClick,
        testTag = testTag,
        content = content
    )
}

/**
 * Reusable GlowingGlassCard that features an animated or static gradient glow stroke
 * for premium or emphasized UI components.
 */
@Composable
fun GlowingGlassCard(
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.REGULAR,
    shape: Shape = RoundedCornerShape(20.dp),
    backgroundColor: Color = GlassBackground,
    glowBrush: Brush = Brush.linearGradient(
        colors = listOf(Color(0xFF38BDF8), Color(0xFFA855F7))
    ),
    borderWidth: Dp = 1.5.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        level = level,
        shape = shape,
        customBackgroundColor = backgroundColor,
        customBorderBrush = glowBrush,
        borderWidth = borderWidth,
        contentPadding = contentPadding,
        onClick = onClick,
        testTag = testTag,
        content = content
    )
}
