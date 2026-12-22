package com.example.ui.screens.aera

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.aera.AeraCharacterShape
import com.example.data.aera.AeraCharacterSpec
import com.example.data.aera.AeraExtraStyle
import com.example.data.aera.AeraEyeStyle
import com.example.data.aera.AeraGlassesStyle
import com.example.data.aera.AeraTextureStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Studio-grade pure Jetpack Compose original character renderer for Aera.
 * Features:
 * - Soft 3D layered shading with cool periwinkle rim light for Cloud ("baby")
 * - Tactile fuzzy felt speckle texture option (Heart, Peak, Bunny, Pebble, Bloom)
 * - Natural periodic eye blinking + breathing float + spring tap squish
 * - Automatically pauses all infinite animations when animate=false or reduceMotion=true
 */
@Composable
fun AeraCharacterAvatar(
    spec: AeraCharacterSpec,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    animate: Boolean = true,
    reduceMotion: Boolean = false,
    showLightbulbBadge: Boolean = false,
    onTap: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    var isBlinking by remember { mutableStateOf(false) }

    val shouldAnimate = animate && !reduceMotion

    val tapScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "aera_tap_scale"
    )

    val breath = if (shouldAnimate) {
        val inf = rememberInfiniteTransition(label = "aera_breath")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "aera_breath_val"
        ).value
    } else {
        0.5f
    }

    // Subtle periodic natural blink
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            isBlinking = false
            return@LaunchedEffect
        }
        while (true) {
            delay(3600L)
            isBlinking = true
            delay(130L)
            isBlinking = false
        }
    }

    val clickMod = if (onTap != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            if (!reduceMotion) {
                scope.launch {
                    pressed = true
                    delay(120L)
                    pressed = false
                }
            }
            onTap()
        }
    } else {
        Modifier
    }

    val isDefaultCloud = spec.shape == AeraCharacterShape.CLOUD && spec.bodyColorHex == 0xFFE8EDFA
    val baseColor = if (isDefaultCloud) Color(0xFFF2F5FF) else Color(spec.bodyColorHex)
    val rimColor = if (isDefaultCloud) Color(0xFFC5D2F2) else lerpColor(baseColor, Color(0xFF334155), 0.28f)
    val specularColor = if (isDefaultCloud) Color.White else lerpColor(baseColor, Color.White, 0.65f)

    Canvas(
        modifier = modifier
            .size(size)
            .then(clickMod)
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val scale = tapScale * (1f + (breath - 0.5f) * 0.042f)
        val bobY = if (shouldAnimate) (breath - 0.5f) * h * 0.04f else 0f

        withTransform({
            translate(0f, bobY)
            scale(scale, scale, pivot = Offset(cx, cy))
        }) {
            val bodyBrush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to specularColor,
                    0.52f to baseColor,
                    0.88f to lerpColor(baseColor, rimColor, 0.55f),
                    1.0f to rimColor
                ),
                center = Offset(cx - w * 0.16f, cy - h * 0.20f),
                radius = w * 0.68f
            )

            // Soft ground shadow
            drawOval(
                color = Color(0x16000000),
                topLeft = Offset(cx - w * 0.27f, h * 0.84f),
                size = Size(w * 0.54f, h * 0.075f)
            )

            val r = w * 0.36f
            drawBodyShape(spec.shape, cx, cy, r, bodyBrush)

            // Tactile fuzzy/felt surface texture speckles
            if (spec.texture == AeraTextureStyle.FUZZY && !isDefaultCloud) {
                drawFuzzyTexture(cx, cy, r, specularColor, rimColor)
            }

            // Soft inner specular sheen (top-left) for 3D depth
            drawOval(
                color = Color.White.copy(alpha = if (spec.texture == AeraTextureStyle.FUZZY) 0.16f else 0.32f),
                topLeft = Offset(cx - r * 0.52f, cy - r * 0.62f),
                size = Size(r * 0.44f, r * 0.28f)
            )

            val effectiveEyes = if (isBlinking && spec.eyes != AeraEyeStyle.CLOSED) AeraEyeStyle.CLOSED else spec.eyes
            drawEyes(effectiveEyes, cx, cy - h * 0.02f, w)
            drawGlasses(spec.glasses, cx, cy - h * 0.02f, w)
            drawExtras(spec.extras, cx, cy, w, h)
        }

        if (showLightbulbBadge) {
            val bx = w * 0.84f
            val by = h * 0.22f
            drawCircle(Color(0xFFFFD54F).copy(alpha = 0.34f), w * 0.13f, Offset(bx, by))
            drawCircle(Color(0xFFFFEE58), w * 0.07f, Offset(bx, by))
            drawRect(
                color = Color(0xFF9E9E9E),
                topLeft = Offset(bx - w * 0.026f, by + w * 0.056f),
                size = Size(w * 0.052f, w * 0.036f)
            )
        }
    }
}

private fun DrawScope.drawFuzzyTexture(
    cx: Float,
    cy: Float,
    r: Float,
    light: Color,
    dark: Color
) {
    val dotOffsets = listOf(
        Pair(-0.45f, -0.18f), Pair(-0.22f, 0.42f), Pair(0.32f, -0.34f),
        Pair(0.46f, 0.14f), Pair(0.08f, 0.52f), Pair(-0.34f, 0.18f),
        Pair(0.18f, 0.26f), Pair(-0.08f, -0.44f), Pair(0.36f, 0.42f),
        Pair(-0.50f, 0.05f), Pair(0.52f, -0.12f), Pair(0.04f, 0.38f)
    )
    dotOffsets.forEachIndexed { idx, (ox, oy) ->
        val c = if (idx % 2 == 0) light.copy(alpha = 0.24f) else dark.copy(alpha = 0.20f)
        drawCircle(c, radius = r * 0.042f, center = Offset(cx + r * ox, cy + r * oy))
    }
}

private fun DrawScope.drawBodyShape(
    shape: AeraCharacterShape,
    cx: Float,
    cy: Float,
    r: Float,
    brush: Brush
) {
    when (shape) {
        AeraCharacterShape.CLOUD -> {
            val puffs = listOf(
                Triple(-0.44f, 0.04f, 0.54f),
                Triple(0.44f, 0.04f, 0.54f),
                Triple(-0.26f, -0.34f, 0.56f),
                Triple(0.26f, -0.32f, 0.54f),
                Triple(-0.22f, 0.34f, 0.54f),
                Triple(0.24f, 0.32f, 0.54f),
                Triple(0f, -0.02f, 0.78f)
            )
            puffs.forEach { (ox, oy, rad) ->
                drawCircle(brush = brush, radius = r * rad, center = Offset(cx + r * ox, cy + r * oy))
            }
        }
        AeraCharacterShape.CIRCLE -> {
            drawCircle(brush = brush, radius = r * 0.96f, center = Offset(cx, cy))
        }
        AeraCharacterShape.MOON -> {
            drawCircle(brush = brush, radius = r * 0.92f, center = Offset(cx, cy))
            drawCircle(
                color = Color.White.copy(alpha = 0.24f),
                radius = r * 0.2f,
                center = Offset(cx - r * 0.32f, cy - r * 0.26f)
            )
        }
        AeraCharacterShape.DROP -> {
            val p = Path().apply {
                moveTo(cx, cy - r * 1.05f)
                cubicTo(cx + r * 1.05f, cy + r * 0.05f, cx + r * 0.98f, cy + r * 0.96f, cx, cy + r * 0.96f)
                cubicTo(cx - r * 0.98f, cy + r * 0.96f, cx - r * 1.05f, cy + r * 0.05f, cx, cy - r * 1.05f)
                close()
            }
            drawPath(p, brush)
        }
        AeraCharacterShape.HEART -> {
            val p = Path().apply {
                moveTo(cx, cy + r * 0.92f)
                cubicTo(cx - r * 1.25f, cy + r * 0.12f, cx - r * 1.08f, cy - r * 0.96f, cx, cy - r * 0.34f)
                cubicTo(cx + r * 1.08f, cy - r * 0.96f, cx + r * 1.25f, cy + r * 0.12f, cx, cy + r * 0.92f)
                close()
            }
            drawPath(p, brush)
        }
        AeraCharacterShape.TRIANGLE -> {
            val p = Path().apply {
                moveTo(cx, cy - r * 0.98f)
                quadraticTo(cx + r * 0.18f, cy - r * 0.96f, cx + r * 0.94f, cy + r * 0.72f)
                quadraticTo(cx + r * 1.02f, cy + r * 0.92f, cx + r * 0.74f, cy + r * 0.92f)
                lineTo(cx - r * 0.74f, cy + r * 0.92f)
                quadraticTo(cx - r * 1.02f, cy + r * 0.92f, cx - r * 0.94f, cy + r * 0.72f)
                quadraticTo(cx - r * 0.18f, cy - r * 0.96f, cx, cy - r * 0.98f)
                close()
            }
            drawPath(p, brush)
        }
        AeraCharacterShape.PEBBLE -> {
            drawOval(brush, Offset(cx - r * 0.96f, cy - r * 0.70f), Size(r * 1.92f, r * 1.44f))
            drawCircle(brush, r * 0.30f, Offset(cx - r * 0.48f, cy - r * 0.62f))
            drawCircle(brush, r * 0.30f, Offset(cx + r * 0.48f, cy - r * 0.62f))
        }
        AeraCharacterShape.PET -> {
            drawOval(brush, Offset(cx - r * 0.46f, cy - r * 1.08f), Size(r * 0.36f, r * 0.72f))
            drawOval(brush, Offset(cx + r * 0.10f, cy - r * 1.08f), Size(r * 0.36f, r * 0.72f))
            drawCircle(brush, r * 0.80f, Offset(cx, cy + r * 0.10f))
        }
        AeraCharacterShape.SCALLOP -> {
            val count = 10
            for (i in 0 until count) {
                val angle = (2 * PI * i) / count
                val px = cx + cos(angle).toFloat() * r * 0.58f
                val py = cy + sin(angle).toFloat() * r * 0.58f
                drawCircle(brush, r * 0.42f, Offset(px, py))
            }
            drawCircle(brush, r * 0.68f, Offset(cx, cy))
        }
        AeraCharacterShape.DIAMOND -> {
            val p = Path().apply {
                moveTo(cx, cy - r * 0.95f)
                lineTo(cx + r * 0.88f, cy)
                lineTo(cx, cy + r * 0.95f)
                lineTo(cx - r * 0.88f, cy)
                close()
            }
            drawPath(p, brush)
            drawCircle(brush, r * 0.24f, Offset(cx, cy - r * 0.96f))
        }
        AeraCharacterShape.HEXAGON -> {
            val p = Path().apply {
                for (i in 0 until 6) {
                    val angle = (PI / 3.0) * i - PI / 6.0
                    val px = cx + cos(angle).toFloat() * r * 0.92f
                    val py = cy + sin(angle).toFloat() * r * 0.92f
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(p, brush)
        }
        AeraCharacterShape.BOT -> {
            drawRoundRect(
                brush = brush,
                topLeft = Offset(cx - r * 0.82f, cy - r * 0.72f),
                size = Size(r * 1.64f, r * 1.44f),
                cornerRadius = CornerRadius(r * 0.42f, r * 0.42f)
            )
            drawLine(
                color = Color(0xFF334155),
                start = Offset(cx, cy - r * 0.72f),
                end = Offset(cx, cy - r * 1.02f),
                strokeWidth = r * 0.12f,
                cap = StrokeCap.Round
            )
            drawCircle(Color(0xFF38BDF8), r * 0.14f, Offset(cx, cy - r * 1.06f))
        }
    }
}

private fun DrawScope.drawEyes(eyes: AeraEyeStyle, cx: Float, cy: Float, w: Float) {
    val gap = w * 0.088f
    val eyeColor = Color(0xFF111318)
    when (eyes) {
        AeraEyeStyle.OVAL -> {
            val ew = w * 0.072f
            val eh = w * 0.115f
            drawOval(eyeColor, Offset(cx - gap - ew / 2f, cy - eh / 2f), Size(ew, eh))
            drawOval(eyeColor, Offset(cx + gap - ew / 2f, cy - eh / 2f), Size(ew, eh))
        }
        AeraEyeStyle.DOT -> {
            val er = w * 0.044f
            drawCircle(eyeColor, er, Offset(cx - gap, cy))
            drawCircle(eyeColor, er, Offset(cx + gap, cy))
        }
        AeraEyeStyle.CLOSED -> {
            val stroke = Stroke(width = w * 0.026f, cap = StrokeCap.Round)
            val sw = w * 0.08f
            val pL = Path().apply {
                moveTo(cx - gap - sw / 2f, cy)
                quadraticTo(cx - gap, cy + w * 0.046f, cx - gap + sw / 2f, cy)
            }
            val pR = Path().apply {
                moveTo(cx + gap - sw / 2f, cy)
                quadraticTo(cx + gap, cy + w * 0.046f, cx + gap + sw / 2f, cy)
            }
            drawPath(pL, eyeColor, style = stroke)
            drawPath(pR, eyeColor, style = stroke)
        }
        AeraEyeStyle.HAPPY -> {
            val stroke = Stroke(width = w * 0.028f, cap = StrokeCap.Round)
            val sw = w * 0.085f
            val pL = Path().apply {
                moveTo(cx - gap - sw / 2f, cy + w * 0.02f)
                quadraticTo(cx - gap, cy - w * 0.06f, cx - gap + sw / 2f, cy + w * 0.02f)
            }
            val pR = Path().apply {
                moveTo(cx + gap - sw / 2f, cy + w * 0.02f)
                quadraticTo(cx + gap, cy - w * 0.06f, cx + gap + sw / 2f, cy + w * 0.02f)
            }
            drawPath(pL, eyeColor, style = stroke)
            drawPath(pR, eyeColor, style = stroke)
        }
        AeraEyeStyle.WINK -> {
            val ew = w * 0.068f
            val eh = w * 0.102f
            drawOval(eyeColor, Offset(cx - gap - ew / 2f, cy - eh / 2f), Size(ew, eh))
            val stroke = Stroke(width = w * 0.026f, cap = StrokeCap.Round)
            val sw = w * 0.08f
            val pR = Path().apply {
                moveTo(cx + gap - sw / 2f, cy)
                quadraticTo(cx + gap, cy - w * 0.045f, cx + gap + sw / 2f, cy)
            }
            drawPath(pR, eyeColor, style = stroke)
        }
    }
}

private fun DrawScope.drawGlasses(glasses: AeraGlassesStyle, cx: Float, cy: Float, w: Float) {
    val gap = w * 0.095f
    val gr = w * 0.086f
    when (glasses) {
        AeraGlassesStyle.NONE -> Unit
        AeraGlassesStyle.ROUND -> {
            val s = Stroke(width = w * 0.022f)
            drawCircle(Color(0xFF17171A), gr, Offset(cx - gap, cy), style = s)
            drawCircle(Color(0xFF17171A), gr, Offset(cx + gap, cy), style = s)
            drawLine(Color(0xFF17171A), Offset(cx - gap + gr, cy), Offset(cx + gap - gr, cy), w * 0.02f)
        }
        AeraGlassesStyle.SUNGLASSES -> {
            drawRoundRect(
                color = Color(0xFF111318),
                topLeft = Offset(cx - gap - gr, cy - gr * 0.72f),
                size = Size(gr * 2f, gr * 1.44f),
                cornerRadius = CornerRadius(gr * 0.6f, gr * 0.6f)
            )
            drawRoundRect(
                color = Color(0xFF111318),
                topLeft = Offset(cx + gap - gr, cy - gr * 0.72f),
                size = Size(gr * 2f, gr * 1.44f),
                cornerRadius = CornerRadius(gr * 0.6f, gr * 0.6f)
            )
            drawLine(Color(0xFF111318), Offset(cx - gap + gr * 0.8f, cy - gr * 0.25f), Offset(cx + gap - gr * 0.8f, cy - gr * 0.25f), w * 0.028f)
        }
        AeraGlassesStyle.MONOCLE -> {
            drawCircle(Color(0xFF17171A), gr, Offset(cx + gap, cy), style = Stroke(width = w * 0.022f))
            drawLine(Color(0xFF17171A), Offset(cx + gap + gr * 0.85f, cy + gr * 0.4f), Offset(cx + gap + gr * 1.35f, cy + gr * 1.5f), w * 0.015f)
        }
    }
}

private fun DrawScope.drawExtras(extras: AeraExtraStyle, cx: Float, cy: Float, w: Float, h: Float) {
    when (extras) {
        AeraExtraStyle.NONE, AeraExtraStyle.LIGHTBULB -> Unit
        AeraExtraStyle.BOWTIE -> {
            val by = cy + h * 0.28f
            val bw = w * 0.12f
            val bh = h * 0.055f
            val left = Path().apply {
                moveTo(cx, by)
                lineTo(cx - bw, by - bh)
                lineTo(cx - bw, by + bh)
                close()
            }
            val right = Path().apply {
                moveTo(cx, by)
                lineTo(cx + bw, by - bh)
                lineTo(cx + bw, by + bh)
                close()
            }
            drawPath(left, Color(0xFF17171A))
            drawPath(right, Color(0xFF17171A))
            drawCircle(Color(0xFF27272A), w * 0.028f, Offset(cx, by))
        }
        AeraExtraStyle.HEADPHONES -> {
            drawArc(
                color = Color(0xFF111318),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.34f, cy - h * 0.30f),
                size = Size(w * 0.68f, h * 0.56f),
                style = Stroke(width = w * 0.042f, cap = StrokeCap.Round)
            )
            drawRoundRect(
                color = Color(0xFF111318),
                topLeft = Offset(cx - w * 0.38f, cy - h * 0.06f),
                size = Size(w * 0.09f, h * 0.20f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )
            drawRoundRect(
                color = Color(0xFF111318),
                topLeft = Offset(cx + w * 0.29f, cy - h * 0.06f),
                size = Size(w * 0.09f, h * 0.20f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )
        }
        AeraExtraStyle.BERET -> {
            drawOval(
                color = Color(0xFF17171A),
                topLeft = Offset(cx - w * 0.29f, cy - h * 0.38f),
                size = Size(w * 0.58f, h * 0.17f)
            )
        }
    }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * t,
        green = start.green + (end.green - start.green) * t,
        blue = start.blue + (end.blue - start.blue) * t,
        alpha = start.alpha + (end.alpha - start.alpha) * t
    )
}
