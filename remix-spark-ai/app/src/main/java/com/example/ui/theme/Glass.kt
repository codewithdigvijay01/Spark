package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Applies a futuristic frosted-glass style with translucent black-navy fill
 * and glowing cyan/purple border stroke.
 */
fun Modifier.glassPanel(
    shape: Shape = ShapeGlassCard,
    backgroundColor: Color = GlassNavyBackground,
    borderColor: Color = GlassCyanBorder,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .background(backgroundColor)
    .border(width = borderWidth, color = borderColor, shape = shape)

/**
 * Applies a glowing neon border with an electric blue-purple gradient.
 */
fun Modifier.glowBorder(
    shape: Shape = ShapeGlassCard,
    brush: Brush = BluePurpleGlowGradient,
    borderWidth: Dp = 1.5.dp
): Modifier = this
    .clip(shape)
    .border(width = borderWidth, brush = brush, shape = shape)

/**
 * Aliases for backwards compatibility
 */
val GlassCardShape = ShapeGlassCard
val GlassPillShape = ShapePill
val GlassInputShape = ShapeGlassInput
val GlassSmallShape = ShapeGlassBadge
