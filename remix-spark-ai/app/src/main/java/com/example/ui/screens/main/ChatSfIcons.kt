package com.example.ui.screens.main

import com.example.ui.components.drawMonochromeSparkSymbol
import com.example.ui.components.drawOfficialSparkBrandEmblem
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.OrbState
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.theme.LocalSparkTokens
import com.example.util.UiPrefs
import com.example.util.rememberTiltOffset
import kotlin.math.cos
import kotlin.math.sin

/**
 * PART F — ICONS AND TYPE:
 * Minimal SF-like line icons as ImageVectors, 1.6dp round strokes, 22–24dp:
 * plus, globe, mic, arrow.up, stop, waveform, chevron.left, line.3.horizontal,
 * chevron.down, xmark, photo, camera, doc.
 * Outline and filled variants provided.
 */
object SfChatIcons {

    // 1. plus (outline & filled)
    val Plus: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPlus",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
            }
        }.build()
    }

    val PlusFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPlusFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
            }
        }.build()
    }

    // 2. globe (outline & filled)
    val Globe: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfGlobe",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Outer circle
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 3f, 12f)
                arcTo(9f, 9f, 0f, true, true, 21f, 12f)
                close()
                // Equator
                moveTo(3.4f, 12f)
                lineTo(20.6f, 12f)
                // Meridians
                moveTo(12f, 3f)
                curveTo(14.8f, 5.7f, 16.2f, 8.8f, 16.2f, 12f)
                curveTo(16.2f, 15.2f, 14.8f, 18.3f, 12f, 21f)
                curveTo(9.2f, 18.3f, 7.8f, 15.2f, 7.8f, 12f)
                curveTo(7.8f, 8.8f, 9.2f, 5.7f, 12f, 3f)
                close()
            }
        }.build()
    }

    val GlobeFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfGlobeFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.16f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 3f, 12f)
                arcTo(9f, 9f, 0f, true, true, 21f, 12f)
                close()
                moveTo(3.4f, 12f)
                lineTo(20.6f, 12f)
                moveTo(12f, 3f)
                curveTo(14.8f, 5.7f, 16.2f, 8.8f, 16.2f, 12f)
                curveTo(16.2f, 15.2f, 14.8f, 18.3f, 12f, 21f)
                curveTo(9.2f, 18.3f, 7.8f, 15.2f, 7.8f, 12f)
                curveTo(7.8f, 8.8f, 9.2f, 5.7f, 12f, 3f)
                close()
            }
        }.build()
    }

    // 3. mic (outline & filled)
    val Mic: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfMic",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                curveTo(10.34f, 3.5f, 9f, 4.84f, 9f, 6.5f)
                lineTo(9f, 11.5f)
                curveTo(9f, 13.16f, 10.34f, 14.5f, 12f, 14.5f)
                curveTo(13.66f, 14.5f, 15f, 13.16f, 15f, 11.5f)
                lineTo(15f, 6.5f)
                curveTo(15f, 4.84f, 13.66f, 3.5f, 12f, 3.5f)
                close()
                moveTo(18f, 11f)
                curveTo(18f, 14.31f, 15.31f, 17f, 12f, 17f)
                curveTo(8.69f, 17f, 6f, 14.31f, 6f, 11f)
                moveTo(12f, 17f)
                lineTo(12f, 20.5f)
                moveTo(9f, 20.5f)
                lineTo(15f, 20.5f)
            }
        }.build()
    }

    val MicFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfMicFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White)
            ) {
                moveTo(12f, 3.5f)
                curveTo(10.34f, 3.5f, 9f, 4.84f, 9f, 6.5f)
                lineTo(9f, 11.5f)
                curveTo(9f, 13.16f, 10.34f, 14.5f, 12f, 14.5f)
                curveTo(13.66f, 14.5f, 15f, 13.16f, 15f, 11.5f)
                lineTo(15f, 6.5f)
                curveTo(15f, 4.84f, 13.66f, 3.5f, 12f, 3.5f)
                close()
            }
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18f, 11f)
                curveTo(18f, 14.31f, 15.31f, 17f, 12f, 17f)
                curveTo(8.69f, 17f, 6f, 14.31f, 6f, 11f)
                moveTo(12f, 17f)
                lineTo(12f, 20.5f)
                moveTo(9f, 20.5f)
                lineTo(15f, 20.5f)
            }
        }.build()
    }

    // 4. arrow.up (outline & filled) + paper plane send icon matching the reference
    val ArrowUp: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfArrowUp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                lineTo(12f, 5f)
                moveTo(6.5f, 10.5f)
                lineTo(12f, 5f)
                lineTo(17.5f, 10.5f)
            }
        }.build()
    }

    val ArrowDown: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfArrowDown",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(6.5f, 13.5f)
                lineTo(12f, 19f)
                lineTo(17.5f, 13.5f)
            }
        }.build()
    }

    val ArrowUpFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfArrowUpFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                lineTo(12f, 5f)
                moveTo(6.5f, 10.5f)
                lineTo(12f, 5f)
                lineTo(17.5f, 10.5f)
            }
        }.build()
    }

    val SendPlane: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfSendPlane",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20.5f, 4.5f)
                lineTo(3.5f, 11.2f)
                lineTo(10.4f, 13.6f)
                lineTo(13.8f, 20.5f)
                lineTo(20.5f, 4.5f)
                close()
                moveTo(20.5f, 4.5f)
                lineTo(10.4f, 13.6f)
            }
        }.build()
    }

    // 5. stop (outline & filled)
    val Stop: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfStop",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 6.5f)
                lineTo(15.5f, 6.5f)
                curveTo(16.6f, 6.5f, 17.5f, 7.4f, 17.5f, 8.5f)
                lineTo(17.5f, 15.5f)
                curveTo(17.5f, 16.6f, 16.6f, 17.5f, 15.5f, 17.5f)
                lineTo(8.5f, 17.5f)
                curveTo(7.4f, 17.5f, 6.5f, 16.6f, 6.5f, 15.5f)
                lineTo(6.5f, 8.5f)
                curveTo(6.5f, 7.4f, 7.4f, 6.5f, 8.5f, 6.5f)
                close()
            }
        }.build()
    }

    val StopFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfStopFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White)
            ) {
                moveTo(8.5f, 6.5f)
                lineTo(15.5f, 6.5f)
                curveTo(16.6f, 6.5f, 17.5f, 7.4f, 17.5f, 8.5f)
                lineTo(17.5f, 15.5f)
                curveTo(17.5f, 16.6f, 16.6f, 17.5f, 15.5f, 17.5f)
                lineTo(8.5f, 17.5f)
                curveTo(7.4f, 17.5f, 6.5f, 16.6f, 6.5f, 15.5f)
                lineTo(6.5f, 8.5f)
                curveTo(6.5f, 7.4f, 7.4f, 6.5f, 8.5f, 6.5f)
                close()
            }
        }.build()
    }

    // 6. waveform (outline & filled)
    val Waveform: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfWaveform",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 10f)
                lineTo(4f, 14f)
                moveTo(8f, 7f)
                lineTo(8f, 17f)
                moveTo(12f, 4f)
                lineTo(12f, 20f)
                moveTo(16f, 7.5f)
                lineTo(16f, 16.5f)
                moveTo(20f, 10f)
                lineTo(20f, 14f)
            }
        }.build()
    }

    val WaveformFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfWaveformFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 10f)
                lineTo(4f, 14f)
                moveTo(8f, 7f)
                lineTo(8f, 17f)
                moveTo(12f, 4f)
                lineTo(12f, 20f)
                moveTo(16f, 7.5f)
                lineTo(16f, 16.5f)
                moveTo(20f, 10f)
                lineTo(20f, 14f)
            }
        }.build()
    }

    // 7. chevron.left / back arrow (outline & filled)
    val ChevronLeft: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfChevronLeft",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                lineTo(5.5f, 12f)
                moveTo(11.5f, 6.5f)
                lineTo(5.5f, 12f)
                lineTo(11.5f, 17.5f)
            }
        }.build()
    }

    val ChevronLeftFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfChevronLeftFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                lineTo(5.5f, 12f)
                moveTo(11.5f, 6.5f)
                lineTo(5.5f, 12f)
                lineTo(11.5f, 17.5f)
            }
        }.build()
    }

    // 8. line.3.horizontal (outline & filled)
    val Line3Horizontal: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfLine3Horizontal",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 7.5f)
                lineTo(19f, 7.5f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(5f, 16.5f)
                lineTo(19f, 16.5f)
            }
        }.build()
    }

    val Line3HorizontalFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfLine3HorizontalFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 7.5f)
                lineTo(19f, 7.5f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(5f, 16.5f)
                lineTo(19f, 16.5f)
            }
        }.build()
    }

    // Minimal two-line sidebar menu icon (=) matching sleek iOS header aesthetic
    val Line2Horizontal: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfLine2Horizontal",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 9.5f)
                lineTo(17.5f, 9.5f)
                moveTo(6.5f, 14.5f)
                lineTo(17.5f, 14.5f)
            }
        }.build()
    }

    // Minimal compose / new-chat icon (rounded square with diagonal stylus)
    val ComposeNewChat: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfComposeNewChat",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Rounded open box (top-right corner open for stylus)
                moveTo(11.2f, 5.2f)
                horizontalLineTo(7.4f)
                curveTo(5.8f, 5.2f, 4.6f, 6.4f, 4.6f, 8.0f)
                verticalLineTo(16.6f)
                curveTo(4.6f, 18.2f, 5.8f, 19.4f, 7.4f, 19.4f)
                horizontalLineTo(16.0f)
                curveTo(17.6f, 19.4f, 18.8f, 18.2f, 18.8f, 16.6f)
                verticalLineTo(12.8f)
                // Diagonal stylus pen
                moveTo(16.8f, 4.6f)
                curveTo(17.4f, 4.0f, 18.4f, 4.0f, 19.0f, 4.6f)
                curveTo(19.6f, 5.2f, 19.6f, 6.2f, 19.0f, 6.8f)
                lineTo(11.4f, 14.4f)
                lineTo(8.8f, 15.1f)
                lineTo(9.5f, 12.5f)
                close()
            }
        }.build()
    }

    // 9. chevron.down (outline & filled)
    val ChevronDown: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfChevronDown",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 9.5f)
                lineTo(12f, 15f)
                lineTo(17.5f, 9.5f)
            }
        }.build()
    }

    val ChevronDownFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfChevronDownFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 9.5f)
                lineTo(12f, 15f)
                lineTo(17.5f, 9.5f)
            }
        }.build()
    }

    // 10. xmark (outline & filled)
    val Xmark: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfXmark",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }.build()
    }

    val XmarkFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfXmarkFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }.build()
    }

    // 11. photo (outline & filled)
    val Photo: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPhoto",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 4f)
                lineTo(18f, 4f)
                curveTo(19.66f, 4f, 21f, 5.34f, 21f, 7f)
                lineTo(21f, 17f)
                curveTo(21f, 18.66f, 19.66f, 20f, 18f, 20f)
                lineTo(6f, 20f)
                curveTo(4.34f, 20f, 3f, 18.66f, 3f, 17f)
                lineTo(3f, 7f)
                curveTo(3f, 5.34f, 4.34f, 4f, 6f, 4f)
                close()
                // Sun circle
                moveTo(10f, 9f)
                arcTo(1.5f, 1.5f, 0f, true, true, 7f, 9f)
                arcTo(1.5f, 1.5f, 0f, true, true, 10f, 9f)
                close()
                // Mountains
                moveTo(21f, 15.5f)
                lineTo(16f, 10.8f)
                lineTo(6f, 20f)
            }
        }.build()
    }

    val PhotoFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPhotoFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.16f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 4f)
                lineTo(18f, 4f)
                curveTo(19.66f, 4f, 21f, 5.34f, 21f, 7f)
                lineTo(21f, 17f)
                curveTo(21f, 18.66f, 19.66f, 20f, 18f, 20f)
                lineTo(6f, 20f)
                curveTo(4.34f, 20f, 3f, 18.66f, 3f, 17f)
                lineTo(3f, 7f)
                curveTo(3f, 5.34f, 4.34f, 4f, 6f, 4f)
                close()
                moveTo(10f, 9f)
                arcTo(1.5f, 1.5f, 0f, true, true, 7f, 9f)
                arcTo(1.5f, 1.5f, 0f, true, true, 10f, 9f)
                close()
                moveTo(21f, 15.5f)
                lineTo(16f, 10.8f)
                lineTo(6f, 20f)
            }
        }.build()
    }

    // 12. camera (outline & filled)
    val Camera: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfCamera",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 18f)
                curveTo(21f, 19.1f, 20.1f, 20f, 19f, 20f)
                lineTo(5f, 20f)
                curveTo(3.9f, 20f, 3f, 19.1f, 3f, 18f)
                lineTo(3f, 8.5f)
                curveTo(3f, 7.4f, 3.9f, 6.5f, 5f, 6.5f)
                lineTo(7.5f, 6.5f)
                lineTo(9.2f, 4.2f)
                lineTo(14.8f, 4.2f)
                lineTo(16.5f, 6.5f)
                lineTo(19f, 6.5f)
                curveTo(20.1f, 6.5f, 21f, 7.4f, 21f, 8.5f)
                lineTo(21f, 18f)
                close()
                moveTo(15.5f, 13f)
                arcTo(3.5f, 3.5f, 0f, true, true, 8.5f, 13f)
                arcTo(3.5f, 3.5f, 0f, true, true, 15.5f, 13f)
                close()
            }
        }.build()
    }

    val CameraFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfCameraFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.16f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 18f)
                curveTo(21f, 19.1f, 20.1f, 20f, 19f, 20f)
                lineTo(5f, 20f)
                curveTo(3.9f, 20f, 3f, 19.1f, 3f, 18f)
                lineTo(3f, 8.5f)
                curveTo(3f, 7.4f, 3.9f, 6.5f, 5f, 6.5f)
                lineTo(7.5f, 6.5f)
                lineTo(9.2f, 4.2f)
                lineTo(14.8f, 4.2f)
                lineTo(16.5f, 6.5f)
                lineTo(19f, 6.5f)
                curveTo(20.1f, 6.5f, 21f, 7.4f, 21f, 8.5f)
                lineTo(21f, 18f)
                close()
                moveTo(15.5f, 13f)
                arcTo(3.5f, 3.5f, 0f, true, true, 8.5f, 13f)
                arcTo(3.5f, 3.5f, 0f, true, true, 15.5f, 13f)
                close()
            }
        }.build()
    }

    // 13. doc (outline & filled)
    val Doc: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfDoc",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 3f)
                lineTo(7f, 3f)
                curveTo(5.9f, 3f, 5f, 3.9f, 5f, 5f)
                lineTo(5f, 19f)
                curveTo(5f, 20.1f, 5.9f, 21f, 7f, 21f)
                lineTo(17f, 21f)
                curveTo(18.1f, 21f, 19f, 20.1f, 19f, 19f)
                lineTo(19f, 8f)
                lineTo(14f, 3f)
                close()
                moveTo(14f, 3f)
                lineTo(14f, 8f)
                lineTo(19f, 8f)
                moveTo(8.5f, 12.5f)
                lineTo(15.5f, 12.5f)
                moveTo(8.5f, 16f)
                lineTo(13.5f, 16f)
            }
        }.build()
    }

    val DocFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfDocFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.16f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 3f)
                lineTo(7f, 3f)
                curveTo(5.9f, 3f, 5f, 3.9f, 5f, 5f)
                lineTo(5f, 19f)
                curveTo(5f, 20.1f, 5.9f, 21f, 7f, 21f)
                lineTo(17f, 21f)
                curveTo(18.1f, 21f, 19f, 20.1f, 19f, 19f)
                lineTo(19f, 8f)
                lineTo(14f, 3f)
                close()
                moveTo(14f, 3f)
                lineTo(14f, 8f)
                lineTo(19f, 8f)
                moveTo(8.5f, 12.5f)
                lineTo(15.5f, 12.5f)
                moveTo(8.5f, 16f)
                lineTo(13.5f, 16f)
            }
        }.build()
    }

    // Popover action icons (Rename, Pin, Export, Delete, Screenshot)
    val Pencil: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPencil",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16.5f, 4f)
                curveTo(17.3f, 3.2f, 18.7f, 3.2f, 19.5f, 4f)
                curveTo(20.3f, 4.8f, 20.3f, 6.2f, 19.5f, 7f)
                lineTo(8f, 18.5f)
                lineTo(4f, 19.5f)
                lineTo(5f, 15.5f)
                lineTo(16.5f, 4f)
                close()
            }
        }.build()
    }

    val Pin: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPin",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 4f)
                lineTo(15f, 4f)
                lineTo(14f, 10.5f)
                lineTo(17f, 13.5f)
                lineTo(7f, 13.5f)
                lineTo(10f, 10.5f)
                lineTo(9f, 4f)
                close()
                moveTo(12f, 13.5f)
                lineTo(12f, 20f)
            }
        }.build()
    }

    val Share: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfShare",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                lineTo(12f, 15f)
                moveTo(8f, 7.5f)
                lineTo(12f, 3.5f)
                lineTo(16f, 7.5f)
                moveTo(5.5f, 12.5f)
                lineTo(5.5f, 18.5f)
                curveTo(5.5f, 19.6f, 6.4f, 20.5f, 7.5f, 20.5f)
                lineTo(16.5f, 20.5f)
                curveTo(17.6f, 20.5f, 18.5f, 19.6f, 18.5f, 18.5f)
                lineTo(18.5f, 12.5f)
            }
        }.build()
    }

    val Trash: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfTrash",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6.5f)
                lineTo(19.5f, 6.5f)
                moveTo(9.5f, 6.5f)
                lineTo(9.5f, 4.5f)
                curveTo(9.5f, 3.95f, 9.95f, 3.5f, 10.5f, 3.5f)
                lineTo(13.5f, 3.5f)
                curveTo(14.05f, 3.5f, 14.5f, 3.95f, 14.5f, 4.5f)
                lineTo(14.5f, 6.5f)
                moveTo(6.5f, 6.5f)
                lineTo(7.3f, 19f)
                curveTo(7.35f, 19.8f, 8.0f, 20.5f, 8.8f, 20.5f)
                lineTo(15.2f, 20.5f)
                curveTo(16.0f, 20.5f, 16.65f, 19.8f, 16.7f, 19f)
                lineTo(17.5f, 6.5f)
            }
        }.build()
    }

    val Screenshot: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfScreenshot",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 8.5f)
                lineTo(4f, 6f)
                curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f)
                lineTo(8.5f, 4f)
                moveTo(15.5f, 4f)
                lineTo(18f, 4f)
                curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
                lineTo(20f, 8.5f)
                moveTo(20f, 15.5f)
                lineTo(20f, 18f)
                curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
                lineTo(15.5f, 20f)
                moveTo(8.5f, 20f)
                lineTo(6f, 20f)
                curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f)
                lineTo(4f, 15.5f)
            }
        }.build()
    }

    // Response Action Toolbar Icons — Consistent Bold-Outline Style (1.9dp stroke)
    val CopyBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfCopyBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Front rounded rect
                moveTo(11f, 9f)
                lineTo(18f, 9f)
                curveTo(19.1f, 9f, 20f, 9.9f, 20f, 11f)
                lineTo(20f, 18f)
                curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
                lineTo(11f, 20f)
                curveTo(9.9f, 20f, 9f, 19.1f, 9f, 18f)
                lineTo(9f, 11f)
                curveTo(9f, 9.9f, 9.9f, 9f, 11f, 9f)
                close()
                // Back corner outline
                moveTo(5f, 15f)
                curveTo(4.45f, 15f, 4f, 14.55f, 4f, 14f)
                lineTo(4f, 6f)
                curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f)
                lineTo(14f, 4f)
                curveTo(14.55f, 4f, 15f, 4.45f, 15f, 5f)
            }
        }.build()
    }

    val SpeakerBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfSpeakerBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11f, 5f)
                lineTo(6.5f, 9f)
                lineTo(3.5f, 9f)
                lineTo(3.5f, 15f)
                lineTo(6.5f, 15f)
                lineTo(11f, 19f)
                lineTo(11f, 5f)
                close()
                moveTo(15.5f, 8.8f)
                curveTo(16.8f, 10.1f, 16.8f, 13.9f, 15.5f, 15.2f)
                moveTo(18.5f, 6.2f)
                curveTo(21.2f, 8.9f, 21.2f, 15.1f, 18.5f, 17.8f)
            }
        }.build()
    }

    val ThumbUpBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfThumbUpBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 10f)
                lineTo(12f, 3.5f)
                curveTo(13.2f, 3.5f, 14f, 4.5f, 14f, 6f)
                lineTo(13.5f, 9.5f)
                lineTo(18.8f, 9.5f)
                curveTo(20.1f, 9.5f, 21f, 10.6f, 20.7f, 11.9f)
                lineTo(19.3f, 18.4f)
                curveTo(19.0f, 19.4f, 18.1f, 20f, 17.1f, 20f)
                lineTo(7f, 20f)
                lineTo(7f, 10f)
                close()
                moveTo(7f, 10f)
                lineTo(4f, 10f)
                lineTo(4f, 20f)
                lineTo(7f, 20f)
            }
        }.build()
    }

    val ThumbDownBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfThumbDownBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 14f)
                lineTo(12f, 20.5f)
                curveTo(10.8f, 20.5f, 10f, 19.5f, 10f, 18f)
                lineTo(10.5f, 14.5f)
                lineTo(5.2f, 14.5f)
                curveTo(3.9f, 14.5f, 3f, 13.4f, 3.3f, 12.1f)
                lineTo(4.7f, 5.6f)
                curveTo(5.0f, 4.6f, 5.9f, 4f, 6.9f, 4f)
                lineTo(17f, 4f)
                lineTo(17f, 14f)
                close()
                moveTo(17f, 14f)
                lineTo(20f, 14f)
                lineTo(20f, 4f)
                lineTo(17f, 4f)
            }
        }.build()
    }

    val HeaderActionControlIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfHeaderActionControl",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top control bar + node
                moveTo(4.5f, 8.5f)
                lineTo(13.0f, 8.5f)
                moveTo(17.5f, 8.5f)
                lineTo(19.5f, 8.5f)
                moveTo(17.2f, 8.5f)
                arcTo(2.1f, 2.1f, 0f, true, true, 13.0f, 8.5f)
                arcTo(2.1f, 2.1f, 0f, true, true, 17.2f, 8.5f)
                // Bottom control bar + node
                moveTo(4.5f, 15.5f)
                lineTo(6.5f, 15.5f)
                moveTo(11.0f, 15.5f)
                lineTo(19.5f, 15.5f)
                moveTo(11.0f, 15.5f)
                arcTo(2.1f, 2.1f, 0f, true, true, 6.8f, 15.5f)
                arcTo(2.1f, 2.1f, 0f, true, true, 11.0f, 15.5f)
            }
        }.build()
    }

    val ContextualMoreEllipsisIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfContextualMoreEllipsis",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.2f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 3.5f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 6.2f, 12f)
                close()
                moveTo(13.35f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 10.65f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 13.35f, 12f)
                close()
                moveTo(20.5f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 17.8f, 12f)
                arcTo(1.35f, 1.35f, 0f, true, true, 20.5f, 12f)
                close()
            }
        }.build()
    }

    val MoreHorizBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfMoreHorizBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 3.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 6.5f, 12f)
                close()
                moveTo(13.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 10.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 13.5f, 12f)
                close()
                moveTo(20.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 17.5f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 20.5f, 12f)
                close()
            }
        }.build()
    }

    val RegenerateBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfRegenerateBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 11f)
                curveTo(19.5f, 6.8f, 16.0f, 3.8f, 11.8f, 3.8f)
                curveTo(7.3f, 3.8f, 3.8f, 7.4f, 3.8f, 12f)
                curveTo(3.8f, 16.6f, 7.4f, 20.2f, 12f, 20.2f)
                curveTo(15.6f, 20.2f, 18.6f, 18.0f, 19.7f, 14.8f)
                moveTo(20f, 5.5f)
                lineTo(20f, 11f)
                lineTo(14.5f, 11f)
            }
        }.build()
    }

    val BookmarkBoldOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfBookmarkBoldOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 4f)
                lineTo(17.5f, 4f)
                curveTo(18.33f, 4f, 19f, 4.67f, 19f, 5.5f)
                lineTo(19f, 20.2f)
                lineTo(12f, 15.8f)
                lineTo(5f, 20.2f)
                lineTo(5f, 5.5f)
                curveTo(5f, 4.67f, 5.67f, 4f, 6.5f, 4f)
                close()
            }
        }.build()
    }

    val BookmarkFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfBookmarkFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 4f)
                lineTo(17.5f, 4f)
                curveTo(18.33f, 4f, 19f, 4.67f, 19f, 5.5f)
                lineTo(19f, 20.2f)
                lineTo(12f, 15.8f)
                lineTo(5f, 20.2f)
                lineTo(5f, 5.5f)
                curveTo(5f, 4.67f, 5.67f, 4f, 6.5f, 4f)
                close()
            }
        }.build()
    }

    // Step 2 Query Box Bold Cute Icons (2.4f rounded strokes, friendly generous geometry)
    val PlusBoldCute: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPlusBoldCute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5.2f)
                lineTo(12f, 18.8f)
                moveTo(5.2f, 12f)
                lineTo(18.8f, 12f)
            }
        }.build()
    }

    val MicBoldCute: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfMicBoldCute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Bold cute capsule body
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.14f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.25f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                curveTo(10.07f, 3.5f, 8.5f, 5.07f, 8.5f, 7.0f)
                lineTo(8.5f, 11.2f)
                curveTo(8.5f, 13.13f, 10.07f, 14.7f, 12f, 14.7f)
                curveTo(13.93f, 14.7f, 15.5f, 13.13f, 15.5f, 11.2f)
                lineTo(15.5f, 7.0f)
                curveTo(15.5f, 5.07f, 13.93f, 3.5f, 12f, 3.5f)
                close()
            }
            // Bold rounded cradle & stand
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.25f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.2f, 11.2f)
                curveTo(18.2f, 14.62f, 15.42f, 17.4f, 12f, 17.4f)
                curveTo(8.58f, 17.4f, 5.8f, 14.62f, 5.8f, 11.2f)
                moveTo(12f, 17.4f)
                lineTo(12f, 20.4f)
                moveTo(8.8f, 20.4f)
                lineTo(15.2f, 20.4f)
            }
        }.build()
    }

    val SendUpBoldCute: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfSendUpBoldCute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 18.8f)
                lineTo(12f, 5.5f)
                moveTo(6.2f, 11.0f)
                lineTo(12f, 5.2f)
                lineTo(17.8f, 11.0f)
            }
        }.build()
    }

    val StopBoldCute: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfStopBoldCute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White)
            ) {
                moveTo(8.2f, 6.2f)
                lineTo(15.8f, 6.2f)
                curveTo(17.0f, 6.2f, 17.8f, 7.0f, 17.8f, 8.2f)
                lineTo(17.8f, 15.8f)
                curveTo(17.8f, 17.0f, 17.0f, 17.8f, 15.8f, 17.8f)
                lineTo(8.2f, 17.8f)
                curveTo(7.0f, 17.8f, 6.2f, 17.0f, 6.2f, 15.8f)
                lineTo(6.2f, 8.2f)
                curveTo(6.2f, 7.0f, 7.0f, 6.2f, 8.2f, 6.2f)
                close()
            }
        }.build()
    }

    // Thin iOS 18 diagonal expand icon (⤢) for opening long prompts in full-screen editor
    val ExpandFullScreen: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfExpandFullScreen",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top-right arrow
                moveTo(15f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 9f)
                moveTo(14f, 10f)
                lineTo(20f, 4f)
                // Bottom-left arrow
                moveTo(9f, 20f)
                lineTo(4f, 20f)
                lineTo(4f, 15f)
                moveTo(10f, 14f)
                lineTo(4f, 20f)
            }
        }.build()
    }

    // Thin iOS 18 collapse icon for exiting full-screen editor
    val CollapseFullScreen: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfCollapseFullScreen",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top-right inward arrow
                moveTo(4f, 14f)
                lineTo(10f, 14f)
                lineTo(10f, 20f)
                moveTo(3f, 21f)
                lineTo(10f, 14f)
                // Bottom-left inward arrow
                moveTo(20f, 10f)
                lineTo(14f, 10f)
                lineTo(14f, 4f)
                moveTo(21f, 3f)
                lineTo(14f, 10f)
            }
        }.build()
    }

    val MicOffBoldCute: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfMicOffBoldCute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                curveTo(10.34f, 3.5f, 9f, 4.84f, 9f, 6.5f)
                lineTo(9f, 11.2f)
                moveTo(15f, 9.8f)
                lineTo(15f, 6.5f)
                curveTo(15f, 4.84f, 13.66f, 3.5f, 12f, 3.5f)
                moveTo(18f, 11f)
                curveTo(18f, 14.31f, 15.31f, 17f, 12f, 17f)
                curveTo(10.5f, 17f, 9.1f, 16.45f, 8.05f, 15.55f)
                moveTo(6f, 11f)
                curveTo(6f, 12.1f, 6.3f, 13.1f, 6.8f, 14.0f)
                moveTo(12f, 17f)
                lineTo(12f, 20.5f)
                moveTo(9f, 20.5f)
                lineTo(15f, 20.5f)
                // Clean diagonal slash
                moveTo(4f, 4f)
                lineTo(20f, 20f)
            }
        }.build()
    }

    val CheckBold: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfCheckBold",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.2f, 12.8f)
                lineTo(9.8f, 17.4f)
                lineTo(18.8f, 7.2f)
            }
        }.build()
    }

    val ChevronRightThin: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfChevronRightThin",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.5f, 6.5f)
                lineTo(15f, 12f)
                lineTo(9.5f, 17.5f)
            }
        }.build()
    }

    val ScreenShareOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfScreenShareOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 4.5f)
                lineTo(18.5f, 4.5f)
                curveTo(19.88f, 4.5f, 21f, 5.62f, 21f, 7f)
                lineTo(21f, 15.5f)
                curveTo(21f, 16.88f, 19.88f, 18f, 18.5f, 18f)
                lineTo(5.5f, 18f)
                curveTo(4.12f, 18f, 3f, 16.88f, 3f, 15.5f)
                lineTo(3f, 7f)
                curveTo(3f, 5.62f, 4.12f, 4.5f, 5.5f, 4.5f)
                close()
                moveTo(9f, 20.5f)
                lineTo(15f, 20.5f)
                moveTo(12f, 14f)
                lineTo(12f, 8.5f)
                moveTo(9.2f, 11.2f)
                lineTo(12f, 8.4f)
                lineTo(14.8f, 11.2f)
            }
        }.build()
    }

    val PlayTriangleFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SfPlayTriangleFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White)
            ) {
                moveTo(8f, 5.5f)
                lineTo(18.5f, 12f)
                lineTo(8f, 18.5f)
                close()
            }
        }.build()
    }
}

/**
 * PART C — CENTRAL SPARK AI IDENTITY:
 * Clean monochrome geometric Spark brand mark on a pure white circular badge (#FFFFFF)
 * with two very subtle architectural concentric rings (#E8E8ED), minimal shadow (#00000008),
 * lightweight idle motion, and elegant active assistant animation.
 */
@Composable
fun SparkChatHeroOrb(
    orbSize: Dp = 140.dp,
    orbState: OrbState = OrbState.IDLE,
    isAnswering: Boolean = false,
    audioLevel: Float = 0f,
    isKeyboardOpen: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val prefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val isActive = orbState == OrbState.THINKING || orbState == OrbState.LISTENING || isAnswering

    val keyboardScale by animateFloatAsState(
        targetValue = if (isKeyboardOpen) 0.72f else 1.0f,
        animationSpec = if (reduceMotion) tween(0) else spring(
            dampingRatio = 0.82f,
            stiffness = 300f
        ),
        label = "chat_orb_keyboard_scale"
    )

    val phase = if (!reduceMotion && isActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "chat_hero_orb_motion")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when {
                        orbState == OrbState.THINKING -> 1800
                        isAnswering || orbState == OrbState.HAPPY -> 2200
                        orbState == OrbState.LISTENING -> 1800
                        else -> 4200
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "chat_orb_phase"
        )
        p
    } else {
        0f
    }

    val listeningScale = if (orbState == OrbState.LISTENING) {
        1f + (audioLevel.coerceIn(0f, 1f) * 0.08f)
    } else {
        1f
    }

    val isDark = tokens.isDark
    val discBg = if (isDark) Color(0xFF141519) else Color(0xFFFFFFFF)
    val symbolColor = if (orbState == OrbState.ERROR) {
        Color(0xFFEF4444)
    } else if (isDark) {
        Color.White
    } else {
        Color(0xFF111216)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.11f) else Color(0xFFE3E5EC)
    val ambientViolet = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val ambientPeach = if (isDark) Color(0xFFFDBA8C) else Color(0xFFF97316)

    Box(
        modifier = modifier
            .size(width = orbSize * 1.32f, height = orbSize * 1.16f)
            .graphicsLayer {
                scaleX = keyboardScale * listeningScale
                scaleY = keyboardScale * listeningScale
            }
            .testTag("spark_chat_hero_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.48f
            val r = (orbSize.toPx() * 0.35f)

            // 1. Soft atmospheric radial depth halo behind the orb
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to ambientViolet.copy(alpha = if (isActive) 0.18f else if (isDark) 0.06f else 0.05f),
                    0.55f to ambientPeach.copy(alpha = if (isActive) 0.09f else if (isDark) 0.025f else 0.025f),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = r * 1.68f
                ),
                radius = r * 1.68f,
                center = Offset(cx, cy)
            )

            // 2. Minimal natural contact shadow underneath
            val shadowCy = cy + r + 11.dp.toPx()
            val shadowRx = r * 0.88f
            val shadowRy = r * 0.15f
            withTransform({
                scale(
                    scaleX = 1f,
                    scaleY = (shadowRy / shadowRx.coerceAtLeast(1f)),
                    pivot = Offset(cx, shadowCy)
                )
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = if (isDark) 0.34f else 0.06f),
                        0.60f to Color.Black.copy(alpha = if (isDark) 0.12f else 0.02f),
                        1.0f to Color.Transparent,
                        center = Offset(cx, shadowCy),
                        radius = shadowRx.coerceAtLeast(1f)
                    ),
                    radius = shadowRx,
                    center = Offset(cx, shadowCy)
                )
            }

            // 3. Subtle architectural concentric rings
            drawCircle(
                color = borderColor.copy(alpha = if (isDark) 0.24f else 0.45f),
                radius = r * 1.38f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.75.dp.toPx())
            )
            drawCircle(
                color = borderColor.copy(alpha = if (isDark) 0.48f else 0.75f),
                radius = r * 1.18f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.9.dp.toPx())
            )

            if (orbState == OrbState.THINKING || orbState == OrbState.LISTENING || isAnswering) {
                val sweepDeg = (phase * 180f / Math.PI.toFloat()) % 360f
                withTransform({
                    rotate(degrees = sweepDeg, pivot = Offset(cx, cy))
                }) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to ambientViolet.copy(alpha = 0.75f),
                            0.45f to ambientPeach.copy(alpha = 0.65f),
                            1.0f to Color.Transparent,
                            center = Offset(cx, cy)
                        ),
                        startAngle = -45f,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = Offset(cx - r * 1.18f, cy - r * 1.18f),
                        size = Size(r * 2.36f, r * 2.36f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // 4. Crisp circular badge surface with subtle top rim sheen
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(Color(0xFF1A1C22), discBg)
                    } else {
                        listOf(Color(0xFFFFFFFF), Color(0xFFF8F9FC))
                    },
                    startY = cy - r,
                    endY = cy + r
                ),
                radius = r,
                center = Offset(cx, cy)
            )

            drawCircle(
                color = borderColor,
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // 5. Official Spark AI Brand Symbol
            val rotDeg = if ((orbState == OrbState.THINKING || isAnswering) && !reduceMotion) {
                sin(phase) * 7f
            } else {
                0f
            }
            drawMonochromeSparkSymbol(
                center = Offset(cx, cy),
                radius = r * 0.48f,
                symbolColor = symbolColor,
                cutoutColor = discBg,
                rotationDegrees = rotDeg,
                showSatellites = true
            )
        }
    }
}

/**
 * 28dp Monochrome Spark Brand Avatar used for Assistant answers in the Chat thread
 * and header identity. Black geometric Spark symbol on a crisp white circular badge.
 */
@Composable
fun SparkChatAvatarOrb(
    size: Dp = 28.dp,
    orbState: OrbState = OrbState.IDLE,
    showSparkle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    val isResponding = orbState == OrbState.THINKING || orbState == OrbState.HAPPY

    val responseScale = if (isResponding) {
        val pulseTransition = rememberInfiniteTransition(label = "avatar_response_pulse")
        val s by pulseTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "avatar_pulse_scale"
        )
        s
    } else {
        1f
    }

    val auraAlpha = if (isResponding) {
        val auraTransition = rememberInfiniteTransition(label = "avatar_aura_anim")
        val a by auraTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "avatar_aura_alpha"
        )
        a
    } else {
        0f
    }

    val discBg = if (isDark) Color(0xFF121215) else Color.White
    val symbolColor = if (isDark) Color.White else Color(0xFF0A0A0D)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E4E9)

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = responseScale
                scaleY = responseScale
            }
            .testTag("spark_chat_avatar_orb")
    ) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val r = this.size.minDimension * 0.46f

        // Smooth subtle light aura around the emblem while responding
        if (isResponding && auraAlpha > 0f) {
            val auraColor = if (isDark) Color(0x3560A5FA) else Color(0x282563EB)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(auraColor.copy(alpha = auraAlpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r * 1.55f
                ),
                radius = r * 1.55f,
                center = Offset(cx, cy)
            )
        }

        // Crisp circular badge
        drawCircle(
            color = discBg,
            radius = r,
            center = Offset(cx, cy)
        )

        // Subtle hairline border
        drawCircle(
            color = borderColor,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )

        // Official Spark AI Logo Emblem
        drawOfficialSparkBrandEmblem(
            center = Offset(cx, cy),
            radius = r * 0.56f,
            symbolColor = symbolColor,
            rotationDegrees = 0f
        )
    }
}

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}
