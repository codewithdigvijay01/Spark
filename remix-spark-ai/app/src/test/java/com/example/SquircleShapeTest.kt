package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SquircleCard
import com.example.ui.theme.SquircleInputCard
import com.example.ui.theme.SquirclePill
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.calculateSquircleControlPoints
import com.example.ui.theme.concentricInnerRadius
import com.example.ui.theme.concentricInnerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Unit tests for SquircleShape, continuous corner math, bounds clamping,
 * pill conversion, symmetry, and concentric inner padding rules.
 */
class SquircleShapeTest {

    private val testDensity = Density(density = 2.0f, fontScale = 1.0f)

    @Test
    fun testRadiusZeroGivesRectangle() {
        val shape = SquircleShape(cornerRadius = 0.dp)
        val outline = shape.createOutline(
            size = Size(200f, 100f),
            layoutDirection = LayoutDirection.Ltr,
            density = testDensity
        )
        assertTrue(
            "Radius 0 must produce an Outline.Rectangle, got $outline",
            outline is Outline.Rectangle
        )
        val rectOutline = outline as Outline.Rectangle
        assertEquals(0f, rectOutline.rect.left, 0.001f)
        assertEquals(0f, rectOutline.rect.top, 0.001f)
        assertEquals(200f, rectOutline.rect.right, 0.001f)
        assertEquals(100f, rectOutline.rect.bottom, 0.001f)
    }

    @Test
    fun testRadiusHalfHeightGivesPill() {
        // Height = 100f, half-height = 50f
        // Density is 2.0f, so 25.dp = 50px
        val shape = SquircleShape(cornerRadius = 25.dp)
        val outline = shape.createOutline(
            size = Size(200f, 100f),
            layoutDirection = LayoutDirection.Ltr,
            density = testDensity
        )
        assertTrue(
            "Radius equal to half height must produce an Outline.Rounded pill/capsule, got $outline",
            outline is Outline.Rounded
        )
        val roundedOutline = outline as Outline.Rounded
        assertEquals(50f, roundedOutline.roundRect.topLeftCornerRadius.x, 0.001f)
        assertEquals(50f, roundedOutline.roundRect.bottomRightCornerRadius.y, 0.001f)
    }

    @Test
    fun testSquirclePillPercentGivesPill() {
        val pillShape = SquirclePill
        val outline = pillShape.createOutline(
            size = Size(160f, 48f),
            layoutDirection = LayoutDirection.Ltr,
            density = testDensity
        )
        assertTrue("SquirclePill must produce Outline.Rounded capsule", outline is Outline.Rounded)
        val roundedOutline = outline as Outline.Rounded
        assertEquals(24f, roundedOutline.roundRect.topLeftCornerRadius.x, 0.001f)
    }

    @Test
    fun testAllPathControlPointsStayInsideRectBoundsAcrossMultipleSizes() {
        val testSizes = listOf(
            Size(140f, 48f),   // Small
            Size(280f, 80f),   // Medium
            Size(340f, 160f),  // Large
            Size(100f, 100f),  // Square
            Size(60f, 200f)    // Tall
        )

        val testRadiiPx = listOf(8f, 16f, 24f, 28f, 40f, 80f, 150f)

        for (size in testSizes) {
            for (r in testRadiiPx) {
                val points = calculateSquircleControlPoints(
                    size = size,
                    topStartPx = r,
                    topEndPx = r,
                    bottomEndPx = r,
                    bottomStartPx = r,
                    smoothing = 0.6f
                )

                assertTrue("Control points must not be empty for size $size", points.isNotEmpty())

                for (pt in points) {
                    assertTrue(
                        "Point X (${pt.x}) must be >= 0 for size $size and radius $r",
                        pt.x >= -0.001f
                    )
                    assertTrue(
                        "Point X (${pt.x}) must be <= width (${size.width}) for size $size and radius $r",
                        pt.x <= size.width + 0.001f
                    )
                    assertTrue(
                        "Point Y (${pt.y}) must be >= 0 for size $size and radius $r",
                        pt.y >= -0.001f
                    )
                    assertTrue(
                        "Point Y (${pt.y}) must be <= height (${size.height}) for size $size and radius $r",
                        pt.y <= size.height + 0.001f
                    )
                }
            }
        }
    }

    @Test
    fun testCornerSymmetry() {
        val w = 300f
        val h = 150f
        val radiusPx = 30f
        val points = calculateSquircleControlPoints(
            size = Size(w, h),
            topStartPx = radiusPx,
            topEndPx = radiusPx,
            bottomEndPx = radiusPx,
            bottomStartPx = radiusPx,
            smoothing = 0.6f
        )
        assertNotNull(points)
        assertTrue(points.isNotEmpty())

        var minX = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var minY = Float.MAX_VALUE
        var maxY = Float.MIN_VALUE

        for (pt in points) {
            minX = minOf(minX, pt.x)
            maxX = maxOf(maxX, pt.x)
            minY = minOf(minY, pt.y)
            maxY = maxOf(maxY, pt.y)
        }

        assertTrue("Bounds left must be >= 0", minX >= -0.01f)
        assertTrue("Bounds top must be >= 0", minY >= -0.01f)
        assertTrue("Bounds right must be <= $w", maxX <= w + 0.01f)
        assertTrue("Bounds bottom must be <= $h", maxY <= h + 0.01f)

        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f
        assertEquals(w / 2f, centerX, 0.5f)
        assertEquals(h / 2f, centerY, 0.5f)
    }

    @Test
    fun testAsymmetricCornersStayInsideRect() {
        val size = Size(280f, 80f)
        val points = calculateSquircleControlPoints(
            size = size,
            topStartPx = 64f,  // 32dp * 2
            topEndPx = 16f,    // 8dp * 2
            bottomEndPx = 48f, // 24dp * 2
            bottomStartPx = 0f,
            smoothing = 0.6f
        )

        for (pt in points) {
            assertTrue("Asymmetric pt.x >= 0 (${pt.x})", pt.x >= -0.001f)
            assertTrue("Asymmetric pt.x <= 280 (${pt.x})", pt.x <= 280.001f)
            assertTrue("Asymmetric pt.y >= 0 (${pt.y})", pt.y >= -0.001f)
            assertTrue("Asymmetric pt.y <= 80 (${pt.y})", pt.y <= 80.001f)
        }
    }

    @Test
    fun testConcentricInnerRadiusRule() {
        val outerRadius = 24.dp
        val padding = 12.dp
        val innerRadius = concentricInnerRadius(outerRadius, padding)
        assertEquals(12.dp, innerRadius)

        val largeOuter = 28.dp
        assertEquals(16.dp, concentricInnerRadius(largeOuter, padding))

        val smallOuter = 10.dp
        assertEquals(0.dp, concentricInnerRadius(smallOuter, padding))

        val outerShape = SquircleShape(cornerRadius = 24.dp)
        val innerShape = concentricInnerShape(outerShape, 12.dp)
        assertTrue(innerShape is SquircleShape)
        val innerSquircle = innerShape as SquircleShape
        assertEquals(12.dp, innerSquircle.topStart)
        assertEquals(12.dp, innerSquircle.bottomEnd)
    }
}
