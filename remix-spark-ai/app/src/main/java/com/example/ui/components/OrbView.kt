package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalSparkTokens
import com.example.util.UiPrefs
import kotlin.math.cos
import kotlin.math.sin

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    HAPPY,
    ERROR
}

enum class OrbStyle {
    STANDARD,
    HOME,
    HOME_HERO,
    CHAT
}

/**
 * Draws the signature monochrome geometric Spark brand symbol:
 * A precision-sculpted 4-point geometric star with an inner negative-space diamond aperture
 * and two subtle diagonal satellite accents. Crisp at both 20dp and 160dp+.
 */
fun DrawScope.drawMonochromeSparkSymbol(
    center: Offset,
    radius: Float,
    symbolColor: Color,
    cutoutColor: Color,
    rotationDegrees: Float = 0f,
    showSatellites: Boolean = true
) {
    drawOfficialSparkBrandEmblem(
        center = center,
        radius = radius,
        symbolColor = symbolColor,
        rotationDegrees = rotationDegrees
    )
}

@Composable
fun OrbView(
    modifier: Modifier = Modifier,
    size: Dp = 150.dp,
    state: OrbState = OrbState.IDLE,
    micLevel: Float = 0f,
    style: OrbStyle = OrbStyle.STANDARD,
    scaleMultiplier: Float = 1f
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = uiPrefs.reduceMotion || UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val isActiveState = state == OrbState.LISTENING || state == OrbState.THINKING || state == OrbState.HAPPY

    val targetScale = (when (state) {
        OrbState.IDLE -> 1.0f
        OrbState.LISTENING -> 1.04f + (micLevel.coerceIn(0f, 1f) * 0.10f)
        OrbState.THINKING -> 0.96f
        OrbState.HAPPY -> 1.04f
        OrbState.ERROR -> 1.0f
    }) * scaleMultiplier

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "orb_scale"
    )

    val phase = if (!reduceMotion && (isActiveState || uiPrefs.animatedBackground)) {
        val infiniteTransition = rememberInfiniteTransition(label = "orb_mono_transition")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        OrbState.THINKING -> 2200
                        OrbState.LISTENING -> 1800
                        else -> 5000
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_phase"
        )
        p
    } else {
        0f
    }

    val isDark = tokens.isDark
    val discBg = if (isDark) Color(0xFF11131A) else Color.White
    val symbolColor = when (state) {
        OrbState.ERROR -> Color(0xFFEF4444)
        else -> if (isDark) Color.White else Color(0xFF0B0B0F)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color(0xFFE5E7EB)

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val minDim = minOf(w, h)
            val center = Offset(w / 2f, h / 2f)
            val isCompact = size <= 56.dp
            val discRadius = if (isCompact) minDim * 0.46f else minDim * 0.38f

            // Subtle ambient shadow / pulse ring for hero sizes
            if (!isCompact) {
                val pulseFactor = if (isActiveState) (1f + 0.04f * sin(phase)) else 1f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (isDark) 0.32f else 0.07f),
                            Color.Transparent
                        ),
                        center = Offset(center.x, center.y + discRadius * 0.14f),
                        radius = discRadius * 1.32f * pulseFactor
                    ),
                    radius = discRadius * 1.32f * pulseFactor,
                    center = Offset(center.x, center.y + discRadius * 0.14f)
                )

                // Outer architectural ring
                drawCircle(
                    color = borderColor.copy(alpha = if (isDark) 0.22f else 0.75f),
                    radius = discRadius * 1.16f * pulseFactor,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )

                if (state == OrbState.THINKING || state == OrbState.LISTENING) {
                    val sweepDeg = (phase * 180f / Math.PI.toFloat()) % 360f
                    withTransform({
                        rotate(degrees = sweepDeg, pivot = center)
                    }) {
                        drawArc(
                            color = symbolColor.copy(alpha = 0.45f),
                            startAngle = -40f,
                            sweepAngle = 80f,
                            useCenter = false,
                            topLeft = Offset(center.x - discRadius * 1.16f, center.y - discRadius * 1.16f),
                            size = androidx.compose.ui.geometry.Size(discRadius * 2.32f, discRadius * 2.32f),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // Crisp white (or dark) circular surface
            drawCircle(
                color = discBg,
                radius = discRadius,
                center = center
            )

            // Subtle inner surface sheen
            drawCircle(
                brush = Brush.linearGradient(
                    colors = if (isDark) {
                        listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)
                    } else {
                        listOf(Color(0xFFFAFAFC), Color(0xFFF3F4F6).copy(alpha = 0.45f))
                    },
                    start = Offset(center.x - discRadius, center.y - discRadius),
                    end = Offset(center.x + discRadius, center.y + discRadius)
                ),
                radius = discRadius * 0.92f,
                center = center
            )

            // Crisp border around the badge
            drawCircle(
                color = borderColor,
                radius = discRadius,
                center = center,
                style = Stroke(width = if (isCompact) 1.dp.toPx() else 1.25.dp.toPx())
            )

            // Geometric Monochrome Spark Symbol
            val rotDeg = if (state == OrbState.THINKING && !reduceMotion) {
                sin(phase) * 8f
            } else {
                0f
            }
            drawMonochromeSparkSymbol(
                center = center,
                radius = discRadius * (if (isCompact) 0.56f else 0.50f),
                symbolColor = symbolColor,
                cutoutColor = discBg,
                rotationDegrees = rotDeg,
                showSatellites = size >= 26.dp
            )
        }
    }
}
