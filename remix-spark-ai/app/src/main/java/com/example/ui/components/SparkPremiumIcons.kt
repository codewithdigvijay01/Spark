package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.util.LiquidGlassSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sign

/**
 * PART D: Custom Premium Icon Set (24dp grid, 1.75dp rounded strokes, duotone with gradient accent).
 */
enum class SparkPremiumIconType {
    BUILDER,      // Spark in a rounded cube
    IMAGE,        // Framed landscape + sun + sparkle
    BOOK,         // Open book with curved pages & spine
    SHIELD_CHECK, // Shield with verification checkmark
    LANGUAGE,     // Duotone language glyph cards ('A' & 'अ')
    LEVEL_SLIDER, // Multi-tier adjustment sliders
    WAND,         // Magic wand with 4-point sparkles
    SUMMARIZE,    // Structured summary lines + spark node
    FOLDER,       // Smooth rounded project folder
    CODE,         // Code brackets < / >
    PLAY,         // Rounded play triangle
    SEARCH,       // Magnifying glass
    BELL          // Notification bell with clapper
}

/**
 * Builds a true mathematical superellipse (squircle) Path:
 * |x / a|^n + |y / b|^n = 1 with n = 4.2 for an authentic iOS squircle silhouette.
 */
fun createSquirclePath(width: Float, height: Float, inset: Float = 0f, exponent: Float = 4.2f): Path {
    val path = Path()
    val a = (width / 2f) - inset
    val b = (height / 2f) - inset
    val cx = width / 2f
    val cy = height / 2f
    val steps = 96
    val power = 2f / exponent

    for (i in 0..steps) {
        val theta = (2.0 * PI * i) / steps
        val cosT = cos(theta).toFloat()
        val sinT = sin(theta).toFloat()
        val x = cx + a * sign(cosT) * abs(cosT).pow(power)
        val y = cy + b * sign(sinT) * abs(sinT).pow(power)
        if (i == 0) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    path.close()
    return path
}

/**
 * Builds a smooth rounded hexagon Path for the Spark Builder mark.
 */
fun createRoundedHexagonPath(width: Float, height: Float, inset: Float = 0f): Path {
    val path = Path()
    val cx = width / 2f
    val cy = height / 2f
    val r = (minOf(width, height) / 2f) - inset
    val cornerRadius = r * 0.22f

    val vertices = Array(6) { i ->
        val angle = (-PI / 2.0) + (i * PI / 3.0)
        Offset(
            x = cx + (r * cos(angle)).toFloat(),
            y = cy + (r * sin(angle)).toFloat()
        )
    }

    for (i in 0 until 6) {
        val prev = vertices[(i + 5) % 6]
        val curr = vertices[i]
        val next = vertices[(i + 1) % 6]

        val v1 = Offset(prev.x - curr.x, prev.y - curr.y)
        val v2 = Offset(next.x - curr.x, next.y - curr.y)
        val len1 = kotlin.math.hypot(v1.x, v1.y).coerceAtLeast(0.001f)
        val len2 = kotlin.math.hypot(v2.x, v2.y).coerceAtLeast(0.001f)

        val pStart = Offset(curr.x + (v1.x / len1) * cornerRadius, curr.y + (v1.y / len1) * cornerRadius)
        val pEnd = Offset(curr.x + (v2.x / len2) * cornerRadius, curr.y + (v2.y / len2) * cornerRadius)

        if (i == 0) {
            path.moveTo(pStart.x, pStart.y)
        } else {
            path.lineTo(pStart.x, pStart.y)
        }
        path.quadraticTo(curr.x, curr.y, pEnd.x, pEnd.y)
    }
    path.close()
    return path
}

/**
 * PART D: Tool tile:
 * - 52dp squircle (superellipse path, not a plain rounded rect)
 * - Vertical gradient (each tool has its own pair)
 * - 20% white top highlight
 * - 1dp inner stroke white 30%
 * - Soft colored shadow
 * - White duotone icon
 * - PART E: Floats +-2dp on a 4s loop with per-tile phase offset (respects Reduce motion)
 */
@Composable
fun PremiumToolSquircleTile(
    iconType: SparkPremiumIconType,
    gradientTop: Color,
    gradientBottom: Color,
    modifier: Modifier = Modifier,
    tileSize: Dp = 52.dp,
    iconSize: Dp = 24.dp,
    floatPhaseOffsetDegrees: Float = 0f,
    enableFloating: Boolean = false
) {
    val isReduceMotion = com.example.util.rememberIsReduceMotion()
    val shouldAnimate = enableFloating && !isReduceMotion

    val floatOffsetDp = if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "tile_float_$iconType")
        val phase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "tile_float_phase"
        )
        val radOffset = (floatPhaseOffsetDegrees * PI / 180.0).toFloat()
        (sin(phase + radOffset) * 2f).dp
    } else {
        0.dp
    }

    Box(
        modifier = modifier
            .size(tileSize)
            .offset(y = floatOffsetDp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(tileSize)) {
            val w = size.width
            val h = size.height

            // Soft colored drop shadow beneath the squircle
            val shadowPath = createSquirclePath(w, h, inset = 2.dp.toPx())
            drawContext.canvas.save()
            drawContext.canvas.translate(0f, 5.dp.toPx())
            drawPath(
                path = shadowPath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        gradientBottom.copy(alpha = 0.36f),
                        gradientTop.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(w / 2f, h / 2f),
                    radius = w * 0.62f
                )
            )
            drawContext.canvas.restore()

            val squirclePath = createSquirclePath(w, h, inset = 0.5.dp.toPx())

            // 1. Vertical gradient fill
            drawPath(
                path = squirclePath,
                brush = Brush.verticalGradient(
                    colors = listOf(gradientTop, gradientBottom)
                )
            )

            // 2. 20% white top glossy highlight clipped to squircle
            clipPath(squirclePath) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = h * 0.54f
                    ),
                    size = Size(w, h * 0.54f)
                )
            }

            // 3. 1dp inner stroke white 30%
            val innerStrokePath = createSquirclePath(w, h, inset = 1.dp.toPx())
            drawPath(
                path = innerStrokePath,
                color = Color.White.copy(alpha = 0.30f),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        SparkPremiumIcon(
            type = iconType,
            primaryColor = Color.White,
            accentTop = Color.White.copy(alpha = 0.45f),
            accentBottom = Color.White.copy(alpha = 0.18f),
            size = iconSize
        )
    }
}

/**
 * PART D: Builder mark:
 * - Four-point spark inside a rounded hexagon
 * - Blue (#3B82F6) to Violet (#8B5CF6) gradient
 * - Static glossy highlight (no diagonal line or internal animation)
 */
@Composable
fun SparkBuilderMark(
    modifier: Modifier = Modifier,
    size: Dp = 52.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Soft blue-violet ambient shadow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF6366F1).copy(alpha = 0.32f),
                    Color.Transparent
                ),
                center = Offset(w / 2f, h * 0.56f),
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = Offset(w / 2f, h * 0.56f)
        )

        val hexPath = createRoundedHexagonPath(w, h, inset = 1.5.dp.toPx())

        // Blue to violet gradient fill
        drawPath(
            path = hexPath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF3B82F6), Color(0xFF6366F1), Color(0xFF8B5CF6)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )

        // Glossy top highlight (static, no diagonal line)
        clipPath(hexPath) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = h * 0.5f
                ),
                size = Size(w, h * 0.5f)
            )
        }

        // 1dp inner white 32% border
        val innerHex = createRoundedHexagonPath(w, h, inset = 2.dp.toPx())
        drawPath(
            path = innerHex,
            color = Color.White.copy(alpha = 0.32f),
            style = Stroke(width = 1.dp.toPx())
        )

        // Four-point spark inside the rounded hexagon
        val cx = w / 2f
        val cy = h / 2f
        val sparkRadius = w * 0.27f
        val innerWaist = sparkRadius * 0.26f
        val sparkPath = Path().apply {
            moveTo(cx, cy - sparkRadius)
            quadraticTo(cx + innerWaist, cy - innerWaist, cx + sparkRadius, cy)
            quadraticTo(cx + innerWaist, cy + innerWaist, cx, cy + sparkRadius)
            quadraticTo(cx - innerWaist, cy + innerWaist, cx - sparkRadius, cy)
            quadraticTo(cx - innerWaist, cy - innerWaist, cx, cy - sparkRadius)
            close()
        }
        drawPath(
            path = sparkPath,
            color = Color.White.copy(alpha = 0.24f)
        )
        drawPath(
            path = sparkPath,
            color = Color.White,
            style = Stroke(
                width = 1.75.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * PART D: Custom 24dp grid duotone icon renderer with 1.75dp rounded strokes and gradient accent.
 */
@Composable
fun SparkPremiumIcon(
    type: SparkPremiumIconType,
    modifier: Modifier = Modifier,
    primaryColor: Color = Color(0xFF0B0B0F),
    accentTop: Color = Color(0xFF3B82F6),
    accentBottom: Color = Color(0xFF8B5CF6),
    size: Dp = 24.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val unit = s / 24f
        val strokeWidth = 1.75.dp.toPx()
        val stroke = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val duotoneBrush = Brush.linearGradient(
            colors = listOf(
                accentTop.copy(alpha = 0.28f),
                accentBottom.copy(alpha = 0.16f)
            ),
            start = Offset(0f, 0f),
            end = Offset(s, s)
        )

        when (type) {
            SparkPremiumIconType.BUILDER -> drawBuilderIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.IMAGE -> drawImageIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.BOOK -> drawBookIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.SHIELD_CHECK -> drawShieldCheckIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.LANGUAGE -> drawLanguageIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.LEVEL_SLIDER -> drawLevelSliderIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.WAND -> drawWandIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.SUMMARIZE -> drawSummarizeIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.FOLDER -> drawFolderIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.CODE -> drawCodeIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.PLAY -> drawPlayIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.SEARCH -> drawSearchIcon(unit, primaryColor, duotoneBrush, stroke)
            SparkPremiumIconType.BELL -> drawBellIcon(unit, primaryColor, duotoneBrush, stroke)
        }
    }
}

private fun DrawScope.drawFourPointSpark(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    duotoneBrush: Brush? = null,
    stroke: Stroke
) {
    val waist = radius * 0.28f
    val path = Path().apply {
        moveTo(cx, cy - radius)
        quadraticTo(cx + waist, cy - waist, cx + radius, cy)
        quadraticTo(cx + waist, cy + waist, cx, cy + radius)
        quadraticTo(cx - waist, cy + waist, cx - radius, cy)
        quadraticTo(cx - waist, cy - waist, cx, cy - radius)
        close()
    }
    if (duotoneBrush != null) {
        drawPath(path = path, brush = duotoneBrush)
    }
    drawPath(path = path, color = color, style = stroke)
}

private fun DrawScope.drawBuilderIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Rounded isometric cube + 4-point spark inside
    val cubePath = Path().apply {
        moveTo(12f * u, 2.8f * u)
        lineTo(19.8f * u, 7.2f * u)
        lineTo(19.8f * u, 16.8f * u)
        lineTo(12f * u, 21.2f * u)
        lineTo(4.2f * u, 16.8f * u)
        lineTo(4.2f * u, 7.2f * u)
        close()
    }
    drawPath(path = cubePath, brush = duotoneBrush)
    drawPath(path = cubePath, color = color, style = stroke)

    // Subtle top cube facets
    drawLine(
        color = color.copy(alpha = 0.45f),
        start = Offset(4.5f * u, 7.4f * u),
        end = Offset(12f * u, 11.5f * u),
        strokeWidth = stroke.width * 0.8f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color.copy(alpha = 0.45f),
        start = Offset(19.5f * u, 7.4f * u),
        end = Offset(12f * u, 11.5f * u),
        strokeWidth = stroke.width * 0.8f,
        cap = StrokeCap.Round
    )

    // Spark inside cube
    drawFourPointSpark(
        cx = 12f * u,
        cy = 12.2f * u,
        radius = 4.2f * u,
        color = color,
        duotoneBrush = duotoneBrush,
        stroke = stroke
    )
}

private fun DrawScope.drawImageIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Duotone rounded frame
    drawRoundRect(
        brush = duotoneBrush,
        topLeft = Offset(3.2f * u, 3.5f * u),
        size = Size(17.6f * u, 17f * u),
        cornerRadius = CornerRadius(4.5f * u, 4.5f * u)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(3.2f * u, 3.5f * u),
        size = Size(17.6f * u, 17f * u),
        cornerRadius = CornerRadius(4.5f * u, 4.5f * u),
        style = stroke
    )
    // Sun circle
    drawCircle(
        color = color,
        radius = 1.8f * u,
        center = Offset(8.5f * u, 8.8f * u),
        style = stroke
    )
    // Mountain landscape curve
    val mountain = Path().apply {
        moveTo(4.2f * u, 18.2f * u)
        lineTo(9.5f * u, 13.0f * u)
        lineTo(13.2f * u, 16.4f * u)
        lineTo(16.2f * u, 13.8f * u)
        lineTo(19.8f * u, 17.5f * u)
    }
    drawPath(path = mountain, color = color, style = stroke)
}

private fun DrawScope.drawBookIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    val leftPage = Path().apply {
        moveTo(12f * u, 6.2f * u)
        quadraticTo(7.5f * u, 4.6f * u, 3.2f * u, 5.8f * u)
        lineTo(3.2f * u, 18.4f * u)
        quadraticTo(7.5f * u, 17.2f * u, 12f * u, 18.8f * u)
        close()
    }
    val rightPage = Path().apply {
        moveTo(12f * u, 6.2f * u)
        quadraticTo(16.5f * u, 4.6f * u, 20.8f * u, 5.8f * u)
        lineTo(20.8f * u, 18.4f * u)
        quadraticTo(16.5f * u, 17.2f * u, 12f * u, 18.8f * u)
        close()
    }
    drawPath(path = leftPage, brush = duotoneBrush)
    drawPath(path = rightPage, brush = duotoneBrush)
    drawPath(path = leftPage, color = color, style = stroke)
    drawPath(path = rightPage, color = color, style = stroke)
}

private fun DrawScope.drawShieldCheckIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    val shield = Path().apply {
        moveTo(12f * u, 2.8f * u)
        lineTo(19.2f * u, 5.6f * u)
        lineTo(19.2f * u, 11.4f * u)
        quadraticTo(19.2f * u, 17.6f * u, 12f * u, 21.2f * u)
        quadraticTo(4.8f * u, 17.6f * u, 4.8f * u, 11.4f * u)
        lineTo(4.8f * u, 5.6f * u)
        close()
    }
    drawPath(path = shield, brush = duotoneBrush)
    drawPath(path = shield, color = color, style = stroke)

    val check = Path().apply {
        moveTo(8.8f * u, 12.2f * u)
        lineTo(11.1f * u, 14.5f * u)
        lineTo(15.5f * u, 9.8f * u)
    }
    drawPath(path = check, color = color, style = stroke)
}

private fun DrawScope.drawLanguageIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Back card + Front card duotone translation tiles
    drawRoundRect(
        brush = duotoneBrush,
        topLeft = Offset(3.0f * u, 3.2f * u),
        size = Size(11.5f * u, 11.0f * u),
        cornerRadius = CornerRadius(3.0f * u, 3.0f * u)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(3.0f * u, 3.2f * u),
        size = Size(11.5f * u, 11.0f * u),
        cornerRadius = CornerRadius(3.0f * u, 3.0f * u),
        style = stroke
    )

    // 'A' glyph in top-left card
    val aPath = Path().apply {
        moveTo(6.5f * u, 11.4f * u)
        lineTo(8.75f * u, 6.0f * u)
        lineTo(11.0f * u, 11.4f * u)
        moveTo(7.2f * u, 9.8f * u)
        lineTo(10.3f * u, 9.8f * u)
    }
    drawPath(path = aPath, color = color, style = stroke)

    // Bottom-right card
    drawRoundRect(
        brush = duotoneBrush,
        topLeft = Offset(9.8f * u, 10.2f * u),
        size = Size(11.2f * u, 10.6f * u),
        cornerRadius = CornerRadius(3.0f * u, 3.0f * u)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(9.8f * u, 10.2f * u),
        size = Size(11.2f * u, 10.6f * u),
        cornerRadius = CornerRadius(3.0f * u, 3.0f * u),
        style = stroke
    )

    // Script bar & curve inside bottom-right card
    drawLine(
        color = color,
        start = Offset(12.4f * u, 13.4f * u),
        end = Offset(18.4f * u, 13.4f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(16.6f * u, 13.4f * u),
        end = Offset(16.6f * u, 18.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
    val curve = Path().apply {
        moveTo(13.2f * u, 15.0f * u)
        quadraticTo(15.2f * u, 16.5f * u, 16.6f * u, 16.0f * u)
    }
    drawPath(path = curve, color = color, style = stroke)
}

private fun DrawScope.drawLevelSliderIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Three horizontal slider tracks with duotone filled knobs
    val rows = listOf(
        Triple(6.5f * u, 9.0f * u, 2.3f * u),
        Triple(12.0f * u, 15.5f * u, 2.3f * u),
        Triple(17.5f * u, 10.5f * u, 2.3f * u)
    )
    for ((y, knobX, r) in rows) {
        drawLine(
            color = color,
            start = Offset(3.5f * u, y),
            end = Offset(knobX - r, y),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color.copy(alpha = 0.55f),
            start = Offset(knobX + r, y),
            end = Offset(20.5f * u, y),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
        drawCircle(
            brush = duotoneBrush,
            radius = r,
            center = Offset(knobX, y)
        )
        drawCircle(
            color = color,
            radius = r,
            center = Offset(knobX, y),
            style = stroke
        )
    }
}

private fun DrawScope.drawWandIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Diagonal wand stem
    drawLine(
        color = color,
        start = Offset(4.2f * u, 19.8f * u),
        end = Offset(14.6f * u, 9.4f * u),
        strokeWidth = stroke.width * 1.1f,
        cap = StrokeCap.Round
    )
    // Main 4-point sparkle at wand tip
    drawFourPointSpark(
        cx = 16.8f * u,
        cy = 7.2f * u,
        radius = 4.0f * u,
        color = color,
        duotoneBrush = duotoneBrush,
        stroke = stroke
    )
    // Two mini sparkles
    drawCircle(color = color, radius = 1.0f * u, center = Offset(8.5f * u, 6.2f * u))
    drawCircle(color = color, radius = 1.0f * u, center = Offset(18.2f * u, 15.6f * u))
}

private fun DrawScope.drawSummarizeIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Rounded document card with summary lines + spark
    drawRoundRect(
        brush = duotoneBrush,
        topLeft = Offset(3.6f * u, 3.4f * u),
        size = Size(16.8f * u, 17.2f * u),
        cornerRadius = CornerRadius(4.2f * u, 4.2f * u)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(3.6f * u, 3.4f * u),
        size = Size(16.8f * u, 17.2f * u),
        cornerRadius = CornerRadius(4.2f * u, 4.2f * u),
        style = stroke
    )
    drawLine(
        color = color,
        start = Offset(7.4f * u, 8.2f * u),
        end = Offset(16.6f * u, 8.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(7.4f * u, 12.2f * u),
        end = Offset(14.8f * u, 12.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(7.4f * u, 16.2f * u),
        end = Offset(11.8f * u, 16.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawFolderIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    val folder = Path().apply {
        moveTo(3.2f * u, 7.2f * u)
        quadraticTo(3.2f * u, 5.0f * u, 5.4f * u, 5.0f * u)
        lineTo(9.4f * u, 5.0f * u)
        lineTo(11.6f * u, 7.4f * u)
        lineTo(18.6f * u, 7.4f * u)
        quadraticTo(20.8f * u, 7.4f * u, 20.8f * u, 9.6f * u)
        lineTo(20.8f * u, 17.2f * u)
        quadraticTo(20.8f * u, 19.4f * u, 18.6f * u, 19.4f * u)
        lineTo(5.4f * u, 19.4f * u)
        quadraticTo(3.2f * u, 19.4f * u, 3.2f * u, 17.2f * u)
        close()
    }
    drawPath(path = folder, brush = duotoneBrush)
    drawPath(path = folder, color = color, style = stroke)
}

private fun DrawScope.drawCodeIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    // Left chevron <
    val left = Path().apply {
        moveTo(8.4f * u, 7.4f * u)
        lineTo(3.6f * u, 12.0f * u)
        lineTo(8.4f * u, 16.6f * u)
    }
    // Right chevron >
    val right = Path().apply {
        moveTo(15.6f * u, 7.4f * u)
        lineTo(20.4f * u, 12.0f * u)
        lineTo(15.6f * u, 16.6f * u)
    }
    drawCircle(brush = duotoneBrush, radius = 6.5f * u, center = Offset(12f * u, 12f * u))
    drawPath(path = left, color = color, style = stroke)
    drawPath(path = right, color = color, style = stroke)
    // Slash /
    drawLine(
        color = color,
        start = Offset(13.6f * u, 6.4f * u),
        end = Offset(10.4f * u, 17.6f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawPlayIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    val playPath = Path().apply {
        moveTo(7.2f * u, 5.2f * u)
        lineTo(19.0f * u, 12.0f * u)
        lineTo(7.2f * u, 18.8f * u)
        close()
    }
    drawPath(path = playPath, brush = duotoneBrush)
    drawPath(path = playPath, color = color, style = stroke)
}

private fun DrawScope.drawSearchIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    drawCircle(
        brush = duotoneBrush,
        radius = 6.4f * u,
        center = Offset(10.8f * u, 10.8f * u)
    )
    drawCircle(
        color = color,
        radius = 6.4f * u,
        center = Offset(10.8f * u, 10.8f * u),
        style = stroke
    )
    drawLine(
        color = color,
        start = Offset(15.5f * u, 15.5f * u),
        end = Offset(20.2f * u, 20.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawBellIcon(
    u: Float,
    color: Color,
    duotoneBrush: Brush,
    stroke: Stroke
) {
    val bellPath = Path().apply {
        moveTo(6.2f * u, 16.4f * u)
        lineTo(17.8f * u, 16.4f * u)
        lineTo(16.6f * u, 11.2f * u)
        quadraticTo(16.6f * u, 6.0f * u, 12.0f * u, 6.0f * u)
        quadraticTo(7.4f * u, 6.0f * u, 7.4f * u, 11.2f * u)
        close()
    }
    drawPath(path = bellPath, brush = duotoneBrush)
    drawPath(path = bellPath, color = color, style = stroke)
    // Top stem
    drawLine(
        color = color,
        start = Offset(12f * u, 3.6f * u),
        end = Offset(12f * u, 5.8f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round
    )
    // Clapper arc
    drawArc(
        color = color,
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(9.8f * u, 16.2f * u),
        size = Size(4.4f * u, 3.8f * u),
        style = stroke
    )
}
