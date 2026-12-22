package com.example.ui.theme

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min

// Modern Rounded Shapes for Material 3
val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

// Reusable Custom Rounded Shapes for Glass UI
val ShapePill = RoundedCornerShape(50.dp)
val ShapeGlassCard = RoundedCornerShape(22.dp)
val ShapeGlassButton = RoundedCornerShape(16.dp)
val ShapeGlassInput = RoundedCornerShape(14.dp)
val ShapeGlassBadge = RoundedCornerShape(8.dp)
val ShapeIconContainer = RoundedCornerShape(16.dp)

/**
 * SquircleShape: Verified iOS continuous corner (superellipse with cubic Bézier curves, smoothing 0.6).
 * Features:
 * - All control points strictly stay within bounding rectangle [0, w] x [0, h] (zero bulging).
 * - Every radius clamped to min(w, h) / 2.
 * - Supports individual corner radii: topStart, topEnd, bottomEnd, bottomStart.
 * - Handles edge crossover when adjacent corner reaches sum > edge length.
 * - Radius 0 produces an exact rectangle.
 * - Radius min(w, h) / 2 with equal radii produces a smooth pill/capsule.
 */
@Immutable
class SquircleShape private constructor(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomEnd: Dp,
    val bottomStart: Dp,
    val percent: Int?,
    val smoothing: Float
) : Shape {

    // Single corner radius (uniform 4 corners)
    constructor(
        cornerRadius: Dp = 24.dp,
        smoothing: Float = 0.6f
    ) : this(
        topStart = cornerRadius,
        topEnd = cornerRadius,
        bottomEnd = cornerRadius,
        bottomStart = cornerRadius,
        percent = null,
        smoothing = smoothing
    )

    // Per-corner radii constructor
    constructor(
        topStart: Dp,
        topEnd: Dp,
        bottomEnd: Dp,
        bottomStart: Dp,
        smoothing: Float = 0.6f
    ) : this(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        percent = null,
        smoothing = smoothing
    )

    // Percentage constructor (e.g. 50% for pill)
    constructor(
        percent: Int,
        smoothing: Float = 0.6f
    ) : this(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomEnd = 0.dp,
        bottomStart = 0.dp,
        percent = percent,
        smoothing = smoothing
    )

    // Compatibility constructor
    constructor(
        cornerRadius: Dp,
        percent: Int?,
        smoothing: Float
    ) : this(
        topStart = cornerRadius,
        topEnd = cornerRadius,
        bottomEnd = cornerRadius,
        bottomStart = cornerRadius,
        percent = percent,
        smoothing = smoothing
    )

    val cornerRadius: Dp get() = topStart

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }

        val minDim = min(size.width, size.height)
        val maxRadiusPx = minDim / 2f

        val (rawTs, rawTe, rawBe, rawBs) = if (percent != null) {
            val pRadius = minDim * (percent.coerceIn(0, 50) / 100f)
            listOf(pRadius, pRadius, pRadius, pRadius)
        } else {
            with(density) {
                val tsPx = topStart.toPx()
                val tePx = topEnd.toPx()
                val bePx = bottomEnd.toPx()
                val bsPx = bottomStart.toPx()
                if (layoutDirection == LayoutDirection.Rtl) {
                    listOf(tePx, tsPx, bsPx, bePx)
                } else {
                    listOf(tsPx, tePx, bePx, bsPx)
                }
            }
        }

        val tsPx = rawTs.coerceIn(0f, maxRadiusPx)
        val tePx = rawTe.coerceIn(0f, maxRadiusPx)
        val bePx = rawBe.coerceIn(0f, maxRadiusPx)
        val bsPx = rawBs.coerceIn(0f, maxRadiusPx)

        // Radius 0 produces exact rectangle
        if (tsPx <= 0.001f && tePx <= 0.001f && bePx <= 0.001f && bsPx <= 0.001f) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }

        // Radius half the height with symmetric corners produces pill
        val isFullPill = (tsPx >= maxRadiusPx - 0.5f &&
                          tePx >= maxRadiusPx - 0.5f &&
                          bePx >= maxRadiusPx - 0.5f &&
                          bsPx >= maxRadiusPx - 0.5f)
        if (isFullPill) {
            return Outline.Rounded(
                RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = CornerRadius(maxRadiusPx, maxRadiusPx)
                )
            )
        }

        val path = createSquirclePath(
            size = size,
            topStartPx = tsPx,
            topEndPx = tePx,
            bottomEndPx = bePx,
            bottomStartPx = bsPx,
            smoothing = smoothing
        )
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SquircleShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            percent == other.percent &&
            smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + (percent ?: 0)
        result = 31 * result + smoothing.hashCode()
        return result
    }
}

val SquircleInputCard = SquircleShape(cornerRadius = 28.dp, smoothing = 0.6f)
val SquircleCard = SquircleShape(cornerRadius = 24.dp, smoothing = 0.6f)
val SquircleSmallCard = SquircleShape(cornerRadius = 22.dp, smoothing = 0.6f)
val SquirclePill = SquircleShape(percent = 50, smoothing = 0.6f)

/**
 * Builds a verified iOS continuous-corner superellipse path using symmetric cubic Bézier curves.
 * Guarantees:
 * - Tangent continuity across midpoints.
 * - Zero control points or path vertices outside [0, w] x [0, h].
 * - Cross-edge scaling prevents overlaps when r1 + r2 > edge dimension.
 */
fun createSquirclePath(
    size: Size,
    topStartPx: Float,
    topEndPx: Float,
    bottomEndPx: Float,
    bottomStartPx: Float,
    smoothing: Float = 0.6f
): Path {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return Path()

    val minSide = min(w, h)
    val maxR = minSide / 2f

    var rTl = topStartPx.coerceIn(0f, maxR)
    var rTr = topEndPx.coerceIn(0f, maxR)
    var rBr = bottomEndPx.coerceIn(0f, maxR)
    var rBl = bottomStartPx.coerceIn(0f, maxR)

    if (rTl <= 0.001f && rTr <= 0.001f && rBr <= 0.001f && rBl <= 0.001f) {
        return Path().apply { addRect(Rect(0f, 0f, w, h)) }
    }

    val s = smoothing.coerceIn(0f, 1f)
    val reachFactor = 1f + 0.52f * s

    var pTl = rTl * reachFactor
    var pTr = rTr * reachFactor
    var pBr = rBr * reachFactor
    var pBl = rBl * reachFactor

    // Edge crossover prevention
    var scale = 1.0f
    if (pTl + pTr > w && (pTl + pTr) > 0f) {
        scale = min(scale, w / (pTl + pTr))
    }
    if (pBl + pBr > w && (pBl + pBr) > 0f) {
        scale = min(scale, w / (pBl + pBr))
    }
    if (pTl + pBl > h && (pTl + pBl) > 0f) {
        scale = min(scale, h / (pTl + pBl))
    }
    if (pTr + pBr > h && (pTr + pBr) > 0f) {
        scale = min(scale, h / (pTr + pBr))
    }

    if (scale < 1.0f) {
        pTl *= scale
        pTr *= scale
        pBr *= scale
        pBl *= scale
        rTl *= scale
        rTr *= scale
        rBr *= scale
        rBl *= scale
    }

    fun cornerParams(r: Float, p: Float): FloatArray {
        if (r <= 0.001f || p <= 0.001f) return floatArrayOf(0f, 0f, 0f, 0f)
        val c1 = (r * (0.2652f + 0.28f * s)).coerceIn(0f, p * 0.48f)
        val delta = (r * (0.2929f - 0.04f * s)).coerceIn(0f, p * 0.45f)
        val tm = (r * (0.1875f + 0.05f * s)).coerceIn(0f, delta * 0.85f)
        return floatArrayOf(p, c1, delta, tm)
    }

    val paramsTl = cornerParams(rTl, pTl)
    val p1Tl = paramsTl[0]; val c1Tl = paramsTl[1]; val deltaTl = paramsTl[2]; val tmTl = paramsTl[3]

    val paramsTr = cornerParams(rTr, pTr)
    val p1Tr = paramsTr[0]; val c1Tr = paramsTr[1]; val deltaTr = paramsTr[2]; val tmTr = paramsTr[3]

    val paramsBr = cornerParams(rBr, pBr)
    val p1Br = paramsBr[0]; val c1Br = paramsBr[1]; val deltaBr = paramsBr[2]; val tmBr = paramsBr[3]

    val paramsBl = cornerParams(rBl, pBl)
    val p1Bl = paramsBl[0]; val c1Bl = paramsBl[1]; val deltaBl = paramsBl[2]; val tmBl = paramsBl[3]

    return Path().apply {
        moveTo(p1Tl, 0f)

        // Top edge to top-right corner
        lineTo(w - p1Tr, 0f)
        if (rTr > 0.001f) {
            cubicTo(
                w - p1Tr + c1Tr, 0f,
                w - deltaTr - tmTr, deltaTr - tmTr,
                w - deltaTr, deltaTr
            )
            cubicTo(
                w - deltaTr + tmTr, deltaTr + tmTr,
                w, p1Tr - c1Tr,
                w, p1Tr
            )
        } else {
            lineTo(w, 0f)
        }

        // Right edge to bottom-right corner
        lineTo(w, h - p1Br)
        if (rBr > 0.001f) {
            cubicTo(
                w, h - p1Br + c1Br,
                w - deltaBr + tmBr, h - deltaBr - tmBr,
                w - deltaBr, h - deltaBr
            )
            cubicTo(
                w - deltaBr - tmBr, h - deltaBr + tmBr,
                w - p1Br + c1Br, h,
                w - p1Br, h
            )
        } else {
            lineTo(w, h)
        }

        // Bottom edge to bottom-left corner
        lineTo(p1Bl, h)
        if (rBl > 0.001f) {
            cubicTo(
                p1Bl - c1Bl, h,
                deltaBl + tmBl, h - deltaBl + tmBl,
                deltaBl, h - deltaBl
            )
            cubicTo(
                deltaBl - tmBl, h - deltaBl - tmBl,
                0f, h - p1Bl + c1Bl,
                0f, h - p1Bl
            )
        } else {
            lineTo(0f, h)
        }

        // Left edge to top-left corner
        lineTo(0f, p1Tl)
        if (rTl > 0.001f) {
            cubicTo(
                0f, p1Tl - c1Tl,
                deltaTl - tmTl, deltaTl + tmTl,
                deltaTl, deltaTl
            )
            cubicTo(
                deltaTl + tmTl, deltaTl - tmTl,
                p1Tl - c1Tl, 0f,
                p1Tl, 0f
            )
        } else {
            lineTo(0f, 0f)
        }

        close()
    }
}

fun createSquirclePath(
    size: Size,
    cornerRadiusPx: Float,
    smoothing: Float = 0.6f
): Path {
    return createSquirclePath(
        size = size,
        topStartPx = cornerRadiusPx,
        topEndPx = cornerRadiusPx,
        bottomEndPx = cornerRadiusPx,
        bottomStartPx = cornerRadiusPx,
        smoothing = smoothing
    )
}

/**
 * Calculates all anchor and control points (vertices, cubic Bézier control handles) for a squircle.
 * Pure mathematical calculation, testable on any JVM without Android graphics mocks.
 */
fun calculateSquircleControlPoints(
    size: Size,
    topStartPx: Float,
    topEndPx: Float,
    bottomEndPx: Float,
    bottomStartPx: Float,
    smoothing: Float = 0.6f
): List<Offset> {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return emptyList()

    val minSide = min(w, h)
    val maxR = minSide / 2f

    var rTl = topStartPx.coerceIn(0f, maxR)
    var rTr = topEndPx.coerceIn(0f, maxR)
    var rBr = bottomEndPx.coerceIn(0f, maxR)
    var rBl = bottomStartPx.coerceIn(0f, maxR)

    if (rTl <= 0.001f && rTr <= 0.001f && rBr <= 0.001f && rBl <= 0.001f) {
        return listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h))
    }

    val s = smoothing.coerceIn(0f, 1f)
    val reachFactor = 1f + 0.52f * s

    var pTl = rTl * reachFactor
    var pTr = rTr * reachFactor
    var pBr = rBr * reachFactor
    var pBl = rBl * reachFactor

    var scale = 1.0f
    if (pTl + pTr > w && (pTl + pTr) > 0f) scale = min(scale, w / (pTl + pTr))
    if (pBl + pBr > w && (pBl + pBr) > 0f) scale = min(scale, w / (pBl + pBr))
    if (pTl + pBl > h && (pTl + pBl) > 0f) scale = min(scale, h / (pTl + pBl))
    if (pTr + pBr > h && (pTr + pBr) > 0f) scale = min(scale, h / (pTr + pBr))

    if (scale < 1.0f) {
        pTl *= scale; pTr *= scale; pBr *= scale; pBl *= scale
        rTl *= scale; rTr *= scale; rBr *= scale; rBl *= scale
    }

    fun cornerParams(r: Float, p: Float): FloatArray {
        if (r <= 0.001f || p <= 0.001f) return floatArrayOf(0f, 0f, 0f, 0f)
        val c1 = (r * (0.2652f + 0.28f * s)).coerceIn(0f, p * 0.48f)
        val delta = (r * (0.2929f - 0.04f * s)).coerceIn(0f, p * 0.45f)
        val tm = (r * (0.1875f + 0.05f * s)).coerceIn(0f, delta * 0.85f)
        return floatArrayOf(p, c1, delta, tm)
    }

    val paramsTl = cornerParams(rTl, pTl); val p1Tl = paramsTl[0]; val c1Tl = paramsTl[1]; val deltaTl = paramsTl[2]; val tmTl = paramsTl[3]
    val paramsTr = cornerParams(rTr, pTr); val p1Tr = paramsTr[0]; val c1Tr = paramsTr[1]; val deltaTr = paramsTr[2]; val tmTr = paramsTr[3]
    val paramsBr = cornerParams(rBr, pBr); val p1Br = paramsBr[0]; val c1Br = paramsBr[1]; val deltaBr = paramsBr[2]; val tmBr = paramsBr[3]
    val paramsBl = cornerParams(rBl, pBl); val p1Bl = paramsBl[0]; val c1Bl = paramsBl[1]; val deltaBl = paramsBl[2]; val tmBl = paramsBl[3]

    val points = mutableListOf<Offset>()
    points.add(Offset(p1Tl, 0f))
    points.add(Offset(w - p1Tr, 0f))
    if (rTr > 0.001f) {
        points.add(Offset(w - p1Tr + c1Tr, 0f))
        points.add(Offset(w - deltaTr - tmTr, deltaTr - tmTr))
        points.add(Offset(w - deltaTr, deltaTr))
        points.add(Offset(w - deltaTr + tmTr, deltaTr + tmTr))
        points.add(Offset(w, p1Tr - c1Tr))
        points.add(Offset(w, p1Tr))
    }
    points.add(Offset(w, h - p1Br))
    if (rBr > 0.001f) {
        points.add(Offset(w, h - p1Br + c1Br))
        points.add(Offset(w - deltaBr + tmBr, h - deltaBr - tmBr))
        points.add(Offset(w - deltaBr, h - deltaBr))
        points.add(Offset(w - deltaBr - tmBr, h - deltaBr + tmBr))
        points.add(Offset(w - p1Br + c1Br, h))
        points.add(Offset(w - p1Br, h))
    }
    points.add(Offset(p1Bl, h))
    if (rBl > 0.001f) {
        points.add(Offset(p1Bl - c1Bl, h))
        points.add(Offset(deltaBl + tmBl, h - deltaBl + tmBl))
        points.add(Offset(deltaBl, h - deltaBl))
        points.add(Offset(deltaBl - tmBl, h - deltaBl - tmBl))
        points.add(Offset(0f, h - p1Bl + c1Bl))
        points.add(Offset(0f, h - p1Bl))
    }
    points.add(Offset(0f, p1Tl))
    if (rTl > 0.001f) {
        points.add(Offset(0f, p1Tl - c1Tl))
        points.add(Offset(deltaTl - tmTl, deltaTl + tmTl))
        points.add(Offset(deltaTl, deltaTl))
        points.add(Offset(deltaTl + tmTl, deltaTl - tmTl))
        points.add(Offset(p1Tl - c1Tl, 0f))
    }
    return points
}

/**
 * Unified Surface Helper:
 * Strictly chains:
 * 1. shadow with the SAME shape (clip = false)
 * 2. clip(shape)
 * 3. background(fill, shape)
 * 4. border(border, shape)
 */
fun Modifier.surface(
    shape: Shape = SquircleCard,
    fill: Color = Color.White,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    shadowColor: Color = Color(0xFF1B1F4B),
    shadowAlpha: Float = 1.0f
): Modifier {
    var mod: Modifier = this
    if (shadowElevation > 0.dp && shadowAlpha > 0.01f) {
        mod = mod.shadow(
            elevation = shadowElevation,
            shape = shape,
            clip = false,
            ambientColor = shadowColor.copy(alpha = (0.06f * shadowAlpha).coerceIn(0f, 1f)),
            spotColor = shadowColor.copy(alpha = (0.10f * shadowAlpha).coerceIn(0f, 1f))
        )
    }
    mod = mod.clip(shape)
    mod = mod.background(color = fill, shape = shape)
    if (border != null) {
        mod = mod.border(border = border, shape = shape)
    }
    return mod
}

fun Modifier.surface(
    shape: Shape = SquircleCard,
    fillBrush: Brush,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    shadowColor: Color = Color(0xFF1B1F4B),
    shadowAlpha: Float = 1.0f
): Modifier {
    var mod: Modifier = this
    if (shadowElevation > 0.dp && shadowAlpha > 0.01f) {
        mod = mod.shadow(
            elevation = shadowElevation,
            shape = shape,
            clip = false,
            ambientColor = shadowColor.copy(alpha = (0.06f * shadowAlpha).coerceIn(0f, 1f)),
            spotColor = shadowColor.copy(alpha = (0.10f * shadowAlpha).coerceIn(0f, 1f))
        )
    }
    mod = mod.clip(shape)
    mod = mod.background(brush = fillBrush, shape = shape)
    if (border != null) {
        mod = mod.border(border = border, shape = shape)
    }
    return mod
}

fun Modifier.surface(
    shape: Shape = SquircleCard,
    backgroundColor: Color,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 0.dp,
    shadowColor: Color = Color(0xFF1B1F4B),
    shadowAlpha: Float = 1.0f
): Modifier = surface(
    shape = shape,
    fill = backgroundColor,
    border = if (borderColor.alpha > 0.001f && borderWidth > 0.dp) BorderStroke(borderWidth, borderColor) else null,
    shadowElevation = shadowElevation,
    shadowColor = shadowColor,
    shadowAlpha = shadowAlpha
)

/**
 * Concentric inner radius helper:
 * R_inner = max(0, R_outer - padding).
 * Minimum 12dp inner padding for 24-28dp outer corners ensures harmonious visual borders.
 */
fun concentricInnerRadius(outerRadius: Dp, padding: Dp): Dp {
    return (outerRadius - padding).coerceAtLeast(0.dp)
}

fun concentricInnerShape(outerShape: Shape, padding: Dp): Shape {
    return when (outerShape) {
        is SquircleShape -> {
            if (outerShape.percent != null && outerShape.percent >= 50) {
                SquirclePill
            } else {
                SquircleShape(
                    topStart = concentricInnerRadius(outerShape.topStart, padding),
                    topEnd = concentricInnerRadius(outerShape.topEnd, padding),
                    bottomEnd = concentricInnerRadius(outerShape.bottomEnd, padding),
                    bottomStart = concentricInnerRadius(outerShape.bottomStart, padding),
                    smoothing = outerShape.smoothing
                )
            }
        }
        is RoundedCornerShape -> {
            RoundedCornerShape(
                topStart = concentricInnerRadius(24.dp, padding),
                topEnd = concentricInnerRadius(24.dp, padding),
                bottomEnd = concentricInnerRadius(24.dp, padding),
                bottomStart = concentricInnerRadius(24.dp, padding)
            )
        }
        else -> outerShape
    }
}

/**
 * Layered and tinted lavender shadows for iOS Squircle Glass:
 * Ambient: blur 32.dp, rgba(27, 31, 75, 0.06), y = 0.dp
 * Key:     blur 20.dp, rgba(27, 31, 75, 0.08), y = 10.dp
 * Contact: blur 2.dp,  rgba(27, 31, 75, 0.10), y = 1.dp
 */
data class SparkShadowSpec(
    val baseColor: Color = Color(0xFF1B1F4B),
    val ambientBlurDp: Dp = 32.dp,
    val ambientAlpha: Float = 0.06f,
    val keyOffsetYDp: Dp = 10.dp,
    val keyBlurDp: Dp = 20.dp,
    val keyAlpha: Float = 0.08f,
    val contactOffsetYDp: Dp = 1.dp,
    val contactBlurDp: Dp = 2.dp,
    val contactAlpha: Float = 0.10f
)

val DefaultLavenderShadowSpec = SparkShadowSpec()

fun Modifier.sparkLayeredShadow(
    cornerRadius: Dp = 24.dp,
    isPill: Boolean = false,
    smoothing: Float = 0.6f,
    shadowColor: Color = Color(0xFF1B1F4B),
    alphaScale: Float = 1.0f
): Modifier = this.drawBehind {
    if (size.width <= 0f || size.height <= 0f || alphaScale <= 0.01f) return@drawBehind
    val minDim = min(size.width, size.height)
    val radiusPx = if (isPill) minDim / 2f else cornerRadius.toPx().coerceIn(0f, minDim / 2f)
    val squirclePath = createSquirclePath(
        size = size,
        cornerRadiusPx = radiusPx,
        smoothing = smoothing
    )
    val androidPath = squirclePath.asAndroidPath()

    val ambientBlurPx = 32.dp.toPx()
    val keyBlurPx = 20.dp.toPx()
    val keyOffsetYPx = 10.dp.toPx()
    val contactBlurPx = 2.dp.toPx()
    val contactOffsetYPx = 1.dp.toPx()

    val ambientArgb = shadowColor.copy(alpha = (0.06f * alphaScale).coerceIn(0f, 1f)).toArgb()
    val keyArgb = shadowColor.copy(alpha = (0.08f * alphaScale).coerceIn(0f, 1f)).toArgb()
    val contactArgb = shadowColor.copy(alpha = (0.10f * alphaScale).coerceIn(0f, 1f)).toArgb()

    drawIntoCanvas { canvas ->
        val nativeCanvas = canvas.nativeCanvas
        val paint = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            style = android.graphics.Paint.Style.FILL
        }

        // 1) Ambient layer (blur 32dp, y 0dp, alpha 0.06)
        paint.color = ambientArgb
        if (ambientBlurPx > 0.5f) {
            paint.maskFilter = BlurMaskFilter(ambientBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
        nativeCanvas.drawPath(androidPath, paint)

        // 2) Key layer (y 10dp, blur 20dp, alpha 0.08)
        paint.color = keyArgb
        if (keyBlurPx > 0.5f) {
            paint.maskFilter = BlurMaskFilter(keyBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
        nativeCanvas.save()
        nativeCanvas.translate(0f, keyOffsetYPx)
        nativeCanvas.drawPath(androidPath, paint)
        nativeCanvas.restore()

        // 3) Contact layer (y 1dp, blur 2dp, alpha 0.10)
        paint.color = contactArgb
        if (contactBlurPx > 0.5f) {
            paint.maskFilter = BlurMaskFilter(contactBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
        nativeCanvas.save()
        nativeCanvas.translate(0f, contactOffsetYPx)
        nativeCanvas.drawPath(androidPath, paint)
        nativeCanvas.restore()
    }
}

fun Modifier.sparkLayeredShadow(
    shape: Shape,
    isDark: Boolean = false,
    shadowColor: Color = if (isDark) Color(0xFF020817) else Color(0xFF1B1F4B),
    alphaScale: Float = if (isDark) 1.6f else 1.0f
): Modifier = when (shape) {
    is SquircleShape -> this.drawBehind {
        if (size.width <= 0f || size.height <= 0f || alphaScale <= 0.01f) return@drawBehind
        val outline = shape.createOutline(size, layoutDirection, this)
        val squirclePath = when (outline) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        }
        val androidPath = squirclePath.asAndroidPath()

        val ambientBlurPx = 32.dp.toPx()
        val keyBlurPx = 20.dp.toPx()
        val keyOffsetYPx = 10.dp.toPx()
        val contactBlurPx = 2.dp.toPx()
        val contactOffsetYPx = 1.dp.toPx()

        val ambientArgb = shadowColor.copy(alpha = (0.06f * alphaScale).coerceIn(0f, 1f)).toArgb()
        val keyArgb = shadowColor.copy(alpha = (0.08f * alphaScale).coerceIn(0f, 1f)).toArgb()
        val contactArgb = shadowColor.copy(alpha = (0.10f * alphaScale).coerceIn(0f, 1f)).toArgb()

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            val paint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                style = android.graphics.Paint.Style.FILL
            }

            paint.color = ambientArgb
            if (ambientBlurPx > 0.5f) {
                paint.maskFilter = BlurMaskFilter(ambientBlurPx, BlurMaskFilter.Blur.NORMAL)
            }
            nativeCanvas.drawPath(androidPath, paint)

            paint.color = keyArgb
            if (keyBlurPx > 0.5f) {
                paint.maskFilter = BlurMaskFilter(keyBlurPx, BlurMaskFilter.Blur.NORMAL)
            }
            nativeCanvas.save()
            nativeCanvas.translate(0f, keyOffsetYPx)
            nativeCanvas.drawPath(androidPath, paint)
            nativeCanvas.restore()

            paint.color = contactArgb
            if (contactBlurPx > 0.5f) {
                paint.maskFilter = BlurMaskFilter(contactBlurPx, BlurMaskFilter.Blur.NORMAL)
            }
            nativeCanvas.save()
            nativeCanvas.translate(0f, contactOffsetYPx)
            nativeCanvas.drawPath(androidPath, paint)
            nativeCanvas.restore()
        }
    }
    else -> this.shadow(
        elevation = 8.dp,
        shape = shape,
        clip = false,
        ambientColor = shadowColor.copy(alpha = (0.06f * alphaScale).coerceIn(0f, 1f)),
        spotColor = shadowColor.copy(alpha = (0.10f * alphaScale).coerceIn(0f, 1f))
    )
}

/**
 * Universal DrawScope extension to draw any Outline (Rectangle, Rounded, Generic Path).
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShapeOutline(
    outline: Outline,
    color: Color,
    style: androidx.compose.ui.graphics.drawscope.DrawStyle = androidx.compose.ui.graphics.drawscope.Fill
) {
    when (outline) {
        is Outline.Rectangle -> drawRect(
            color = color,
            topLeft = outline.rect.topLeft,
            size = outline.rect.size,
            style = style
        )
        is Outline.Rounded -> drawRoundRect(
            color = color,
            topLeft = Offset(outline.roundRect.left, outline.roundRect.top),
            size = Size(outline.roundRect.width, outline.roundRect.height),
            cornerRadius = outline.roundRect.topLeftCornerRadius,
            style = style
        )
        is Outline.Generic -> drawPath(
            path = outline.path,
            color = color,
            style = style
        )
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShapeOutline(
    outline: Outline,
    brush: Brush,
    style: androidx.compose.ui.graphics.drawscope.DrawStyle = androidx.compose.ui.graphics.drawscope.Fill
) {
    when (outline) {
        is Outline.Rectangle -> drawRect(
            brush = brush,
            topLeft = outline.rect.topLeft,
            size = outline.rect.size,
            style = style
        )
        is Outline.Rounded -> drawRoundRect(
            brush = brush,
            topLeft = Offset(outline.roundRect.left, outline.roundRect.top),
            size = Size(outline.roundRect.width, outline.roundRect.height),
            cornerRadius = outline.roundRect.topLeftCornerRadius,
            style = style
        )
        is Outline.Generic -> drawPath(
            path = outline.path,
            brush = brush,
            style = style
        )
    }
}
