package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Authentic 4-color Google "G" Logo vector drawn via Canvas for ultra-crisp resolution
 */
@Composable
fun GoogleLogo(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = w / 2f

        // Blue right segment
        val bluePath = Path().apply {
            moveTo(cx, cy - r * 0.18f)
            lineTo(w * 0.96f, cy - r * 0.18f)
            arcTo(
                rect = Rect(Offset(0f, 0f), Size(w, h)),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 42f,
                forceMoveTo = false
            )
            lineTo(cx, cy)
            close()
        }
        drawPath(bluePath, color = Color(0xFF4285F4), style = Fill)

        // Green bottom segment
        val greenPath = Path().apply {
            moveTo(cx, cy)
            arcTo(
                rect = Rect(Offset(0f, 0f), Size(w, h)),
                startAngleDegrees = 42f,
                sweepAngleDegrees = 96f,
                forceMoveTo = false
            )
            lineTo(cx, cy)
            close()
        }
        drawPath(greenPath, color = Color(0xFF34A853), style = Fill)

        // Yellow left-bottom segment
        val yellowPath = Path().apply {
            moveTo(cx, cy)
            arcTo(
                rect = Rect(Offset(0f, 0f), Size(w, h)),
                startAngleDegrees = 138f,
                sweepAngleDegrees = 82f,
                forceMoveTo = false
            )
            lineTo(cx, cy)
            close()
        }
        drawPath(yellowPath, color = Color(0xFFFBBC05), style = Fill)

        // Red top segment
        val redPath = Path().apply {
            moveTo(cx, cy)
            arcTo(
                rect = Rect(Offset(0f, 0f), Size(w, h)),
                startAngleDegrees = 220f,
                sweepAngleDegrees = 140f,
                forceMoveTo = false
            )
            lineTo(cx, cy)
            close()
        }
        drawPath(redPath, color = Color(0xFFEA4335), style = Fill)

        // Center cutout hole
        drawCircle(
            color = Color.White,
            radius = r * 0.58f,
            center = Offset(cx, cy)
        )

        // Blue horizontal bar
        drawRect(
            color = Color(0xFF4285F4),
            topLeft = Offset(cx, cy - r * 0.22f),
            size = Size(r * 0.94f, r * 0.44f)
        )
    }
}
