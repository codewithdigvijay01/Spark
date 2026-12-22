package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalSparkTokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * Standard sizes for the Official Spark AI Brand Logo across the application.
 */
enum class SparkLogoSize(val dp: Dp) {
    TINY(20.dp),      // Inline chips or tiny indicators
    HEADER(28.dp),    // Chat header, assistant response avatars, collapsed home header
    AVATAR(36.dp),    // Standard assistant avatars, drawer headers
    MEDIUM(64.dp),    // Cards, modal dialogs
    HERO(96.dp),      // Home screen hero section
    SPLASH(140.dp)    // Splash entrance animation
}

/**
 * Reusable, centralized official Spark AI Brand Logo component.
 *
 * Supports:
 * - Standard logo (automatic light/dark theme adaptation)
 * - Explicit tint override
 * - Animated response state (gentle breathing scale & subtle light aura sweep)
 * - Scalable vector representation without distortion
 */
@Composable
fun SparkBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = SparkLogoSize.HEADER.dp,
    tint: Color? = null,
    isAnimated: Boolean = false,
    contentDescription: String = "Spark AI Logo"
) {
    val tokens = LocalSparkTokens.current
    val effectiveColor = tint ?: if (tokens.isDark) Color.White else Color(0xFF0B0B0F)

    if (isAnimated) {
        val infiniteTransition = rememberInfiniteTransition(label = "spark_brand_anim")
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )
        val sweepAngle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sweep_angle"
        )

        Box(
            modifier = modifier
                .size(size)
                .scale(pulseScale),
            contentAlignment = Alignment.Center
        ) {
            // Subtle ambient halo behind animated logo during AI generation
            Canvas(modifier = Modifier.size(size * 1.35f)) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val haloRadius = this.size.minDimension * 0.45f
                val haloColor = if (tokens.isDark) Color(0x3360A5FA) else Color(0x222563EB)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(haloColor, Color.Transparent),
                        center = center,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = center
                )
            }

            // Official vector emblem
            Canvas(modifier = Modifier.size(size).testTag("spark_brand_logo_animated")) {
                drawOfficialSparkBrandEmblem(
                    center = Offset(this.size.width / 2f, this.size.height / 2f),
                    radius = this.size.minDimension * 0.48f,
                    symbolColor = effectiveColor,
                    rotationDegrees = sin(Math.toRadians(sweepAngle.toDouble())).toFloat() * 4f
                )
            }
        }
    } else {
        Canvas(
            modifier = modifier
                .size(size)
                .testTag("spark_brand_logo")
        ) {
            drawOfficialSparkBrandEmblem(
                center = Offset(this.size.width / 2f, this.size.height / 2f),
                radius = this.size.minDimension * 0.48f,
                symbolColor = effectiveColor,
                rotationDegrees = 0f
            )
        }
    }
}

/**
 * Precision drawing function for the Official Spark AI Brand Emblem:
 * - Central 4-pointed star
 * - 5 interlocking curved blades arranged with 72-degree rotational symmetry
 * - Exact mathematical silhouette matching the official brand master asset
 */
fun DrawScope.drawOfficialSparkBrandEmblem(
    center: Offset,
    radius: Float,
    symbolColor: Color,
    rotationDegrees: Float = 0f,
    revealBladeCount: Int = 5,
    starScale: Float = 1f,
    bladeScale: Float = 1f
) {
    withTransform({
        if (rotationDegrees != 0f) {
            rotate(degrees = rotationDegrees, pivot = center)
        }
    }) {
        val s = (radius / 50.0f) * bladeScale

        // 1. Central 4-point star
        if (starScale > 0.01f) {
            withTransform({
                if (starScale != 1f) {
                    scale(scaleX = starScale, scaleY = starScale, pivot = center)
                }
            }) {
                val starPath = Path().apply {
                    val rN = 13.5f * s
                    val rE = 13.5f * s
                    val w = 1.8f * s
                    moveTo(center.x, center.y - rN)
                    quadraticTo(center.x + w, center.y - w, center.x + rE, center.y)
                    quadraticTo(center.x + w, center.y + w, center.x, center.y + rN)
                    quadraticTo(center.x - w, center.y + w, center.x - rE, center.y)
                    quadraticTo(center.x - w, center.y - w, center.x, center.y - rN)
                    close()
                }
                drawPath(path = starPath, color = symbolColor)
            }
        }

        // 2. 5 Interlocking curved blades (k = 0..4, step 72°)
        val baseCoords = listOf(
            Offset(50.0f, 11.0f),
            Offset(66.0f, 12.5f), Offset(88.0f, 26.0f), Offset(86.0f, 47.0f),
            Offset(85.0f, 61.0f), Offset(77.0f, 68.0f), Offset(68.0f, 64.0f),
            Offset(74.0f, 58.0f), Offset(74.0f, 41.0f), Offset(64.0f, 30.0f),
            Offset(58.0f, 24.0f), Offset(52.5f, 18.0f), Offset(50.0f, 11.0f)
        )

        val bladesToDraw = revealBladeCount.coerceIn(0, 5)
        for (k in 0 until bladesToDraw) {
            val rad = Math.toRadians((k * 72.0))
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()

            fun transformPt(pt: Offset): Offset {
                val dx = (pt.x - 50f) * s
                val dy = (pt.y - 50f) * s
                val rx = dx * cosA - dy * sinA
                val ry = dx * sinA + dy * cosA
                return Offset(center.x + rx, center.y + ry)
            }

            val bladePath = Path().apply {
                val p0 = transformPt(baseCoords[0])
                moveTo(p0.x, p0.y)

                // C1
                val p1 = transformPt(baseCoords[1])
                val p2 = transformPt(baseCoords[2])
                val p3 = transformPt(baseCoords[3])
                cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)

                // C2
                val p4 = transformPt(baseCoords[4])
                val p5 = transformPt(baseCoords[5])
                val p6 = transformPt(baseCoords[6])
                cubicTo(p4.x, p4.y, p5.x, p5.y, p6.x, p6.y)

                // C3
                val p7 = transformPt(baseCoords[7])
                val p8 = transformPt(baseCoords[8])
                val p9 = transformPt(baseCoords[9])
                cubicTo(p7.x, p7.y, p8.x, p8.y, p9.x, p9.y)

                // C4
                val p10 = transformPt(baseCoords[10])
                val p11 = transformPt(baseCoords[11])
                val p12 = transformPt(baseCoords[12])
                cubicTo(p10.x, p10.y, p11.x, p11.y, p12.x, p12.y)
                close()
            }

            drawPath(path = bladePath, color = symbolColor)
        }
    }
}
