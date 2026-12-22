package com.example.ui.screens.main

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.ui.components.drawMonochromeSparkSymbol
import com.example.ui.components.hazeSource
import com.example.ui.theme.sparkLayeredShadow
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.ui.components.GlassSheet
import com.example.ui.components.LocalIsLightOverlayTheme
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.screens.auth.performEmailSignIn
import com.example.ui.screens.auth.performGoogleSignIn
import com.example.ui.theme.PlusJakartaSans
import com.example.util.glassPress
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 1) iOS GLASS UI Modifier:
 * Combines simulated ~20dp backdrop blur refraction with 8-12% white tint,
 * translucent gradient fill fallback, 1dp gradient border (white 35% at top-left fading to transparent),
 * soft inner top specular highlight, and layered soft shadows.
 */
fun Modifier.iosGlass(
    shape: Shape = RoundedCornerShape(26.dp),
    cornerRadius: Dp = 26.dp,
    whiteTintAlpha: Float = 0.10f,
    borderTopLeftAlpha: Float = 0.35f,
    accentGlowColor: Color = Color(0xFF38BDF8),
    accentBorderAlpha: Float = 0.0f,
    shadowElevation: Dp = 18.dp
): Modifier = this
    .shadow(
        elevation = shadowElevation,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.45f),
        spotColor = accentGlowColor.copy(alpha = 0.35f)
    )
    .clip(shape)
    .drawWithCache {
        val radiusPx = cornerRadius.toPx()
        // Translucent neutral frosted backdrop fill
        val baseGlassBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = whiteTintAlpha + 0.02f),
                Color(0xCC141417),
                Color(0xD9121215),
                Color.White.copy(alpha = (whiteTintAlpha - 0.03f).coerceAtLeast(0.04f))
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )
        // Subtle specular refraction inside the glass
        val refractionBrush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.06f + accentBorderAlpha * 0.12f),
                accentGlowColor.copy(alpha = 0.05f + accentBorderAlpha * 0.10f),
                Color.Transparent
            ),
            center = Offset(size.width * 0.25f, size.height * 0.2f),
            radius = size.width.coerceAtLeast(1f) * 0.9f
        )
        // 1dp gradient border: white 35% at top-left fading to transparent at bottom-right
        val borderBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (borderTopLeftAlpha + accentBorderAlpha * 0.4f).coerceIn(0f, 0.95f)),
                accentGlowColor.copy(alpha = (0.22f + accentBorderAlpha * 0.55f).coerceIn(0f, 0.95f)),
                Color.White.copy(alpha = 0.08f),
                Color.Transparent
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )
        // Soft inner top highlight
        val innerHighlightBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = 0.24f + accentBorderAlpha * 0.2f),
                Color.White.copy(alpha = 0.12f),
                Color.Transparent
            )
        )

        onDrawBehind {
            drawRect(brush = baseGlassBrush)
            drawRect(brush = refractionBrush)
            // Soft inner top highlight line
            drawLine(
                brush = innerHighlightBrush,
                start = Offset(radiusPx * 0.6f, 1.dp.toPx()),
                end = Offset(size.width - radiusPx * 0.6f, 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            // 1dp outer gradient border
            drawRoundRect(
                brush = borderBrush,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }

/**
 * PART A & B: Theme-aware iOS Squircle Glass modifier for Home tab surfaces.
 * - Light: glass white 72% with white 90% border and rgba(20,24,60,0.05) hairline, layered lavender shadow.
 * - Dark (blue): glass white 8% with white 14% border, deep layered shadow.
 */
fun Modifier.sparkHomeGlass(
    tokens: com.example.ui.theme.SparkTokens,
    shape: Shape = com.example.ui.theme.SquircleCard,
    isSelected: Boolean = false,
    accentGlowAlpha: Float = 0f
): Modifier = this
    .sparkLayeredShadow(
        shape = shape,
        isDark = tokens.isDark
    )
    .clip(shape)
    .background(
        if (isSelected) {
            Brush.verticalGradient(listOf(tokens.tintStart, tokens.tintEnd))
        } else {
            Brush.verticalGradient(listOf(tokens.glass, tokens.glass))
        }
    )
    .border(
        width = 1.dp,
        color = if (accentGlowAlpha > 0.05f) {
            tokens.accentStart.copy(alpha = (0.35f + accentGlowAlpha * 0.45f).coerceIn(0f, 0.95f))
        } else {
            tokens.hairline
        },
        shape = shape
    )

enum class HalfCircleLayout {
    HOME,
    CHAT
}

/**
 * PART A — SHARED HALF-CIRCLE BACKGROUND (used by Home and Chat as the Haze source):
 * - Light: white (#FFFFFF) plus lavender half-circle shapes cut by the screen edges:
 *   - In CHAT layout (matching the Chat reference):
 *     1) Large outlined arc at the top right
 *     2) Soft blob at the left middle
 *     3) Half circle at the right middle
 *     4) Big crescent at the bottom right
 *   - Radial gradient #E9ECFB to #F6F7FE, very low contrast, slow drift ±6dp, scroll parallax 0.3x.
 * - Dark: the same shapes as blue glows (#1B3A7A at 35%) over #061025..#0A2A5E.
 * - Tagged with .hazeSource(hazeState) so glass surfaces blur live over it.
 */
@Composable
fun HalfCircleBackground(
    layout: HalfCircleLayout = HalfCircleLayout.CHAT,
    scrollY: Int = 0,
    isTyping: Boolean = false,
    isListening: Boolean = false,
    hazeState: com.example.ui.components.HazeState = com.example.ui.components.LocalHazeState.current,
    modifier: Modifier = Modifier
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val testTagName = if (layout == HalfCircleLayout.CHAT) "chat_half_circle_background" else "home_half_circle_background"

    val surfacePalette = remember(tokens.isDark) {
        com.example.ui.components.SparkChatSurfacePalette.forTheme(tokens.isDark)
    }

    // Soft natural neutral-white (#F8F8FA) light or calm obsidian (#0A0B0D) dark canvas with ZERO background animations.
    Box(
        modifier = modifier
            .fillMaxSize()
            .hazeSource(hazeState)
            .background(surfacePalette.canvasBackground)
            .testTag(testTagName)
    )
}

@Composable
fun SparkHalfCircleBackground(
    scrollY: Int = 0,
    isTyping: Boolean = false,
    isListening: Boolean = false,
    modifier: Modifier = Modifier
) {
    HalfCircleBackground(
        layout = HalfCircleLayout.HOME,
        scrollY = scrollY,
        isTyping = isTyping,
        isListening = isListening,
        modifier = modifier
    )
}

/**
 * Legacy background wrapper delegating to SparkHalfCircleBackground for compatibility.
 */
@Composable
fun DriftingGlowBlobsBackground(
    isTyping: Boolean,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    SparkHalfCircleBackground(
        scrollY = 0,
        isTyping = isTyping,
        isListening = isListening,
        modifier = modifier
    )
}

/**
 * Monochrome Spark Brand Hero Logo for the Home screen:
 * Crisp white badge with a black geometric Spark symbol, subtle architectural concentric ring,
 * and smooth response to scroll, typing, and voice amplitude.
 */
@Composable
fun SparkHomeHeroOrb(
    scrollY: Int,
    isListening: Boolean,
    isTyping: Boolean,
    voiceAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val prefs by com.example.util.UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || com.example.util.UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val isActive = isListening || isTyping

    val floatPhase = if (!reduceMotion && isActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "hero_orb_motion")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_float_phase"
        )
        p
    } else {
        0f
    }

    val reactiveScale by animateFloatAsState(
        targetValue = when {
            reduceMotion -> 1.0f
            isListening -> 1.05f + (voiceAmplitude * 0.08f)
            isTyping -> 1.02f
            else -> 1.0f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "hero_orb_reactive_scale"
    )

    val density = androidx.compose.ui.platform.LocalDensity.current
    val fadeDistancePx = with(density) { 120.dp.toPx() }.coerceAtLeast(1f)
    val scrollProgress = (scrollY.toFloat() / fadeDistancePx).coerceIn(0f, 1f)

    val scrollScale = if (reduceMotion) 1f else (1f - 0.18f * scrollProgress)
    val scrollAlpha = (1f - scrollProgress).coerceIn(0f, 1f)
    val scrollParallaxY = if (reduceMotion) 0f else (-scrollY * 0.35f)
    val floatOffsetYDp = if (!reduceMotion && isActive) (sin(floatPhase) * 3f) else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(172.dp)
            .height(128.dp)
            .graphicsLayer {
                translationY = floatOffsetYDp.dp.toPx() + scrollParallaxY
                scaleX = scrollScale * reactiveScale
                scaleY = scrollScale * reactiveScale
                alpha = scrollAlpha
            }
            .testTag("home_orb_view")
    ) {
        val isDark = tokens.isDark
        val discBg = if (isDark) Color(0xFF11131A) else tokens.iosBackground
        val symbolColor = if (isDark) Color.White else tokens.iosPrimaryText
        val borderColor = if (isDark) Color.White.copy(alpha = 0.16f) else tokens.iosBorders

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.47f
            val badgeRadius = 46.dp.toPx() // 92dp crisp monochrome badge

            // 1. Minimal contact shadow ellipse underneath (#00000008 in Light mode)
            val shadowWidth = 88.dp.toPx()
            val shadowHeight = 16.dp.toPx()
            val shadowCenterY = cy + badgeRadius + 10.dp.toPx()
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isDark) Color.Black.copy(alpha = 0.28f) else tokens.iosSubtleShadow,
                        if (isDark) Color.Black.copy(alpha = 0.10f) else tokens.iosSubtleShadow.copy(alpha = 0.015f),
                        Color.Transparent
                    ),
                    center = Offset(cx, shadowCenterY),
                    radius = shadowWidth / 2f
                ),
                topLeft = Offset(cx - shadowWidth / 2f, shadowCenterY - shadowHeight / 2f),
                size = Size(shadowWidth, shadowHeight)
            )

            // 2. Two very subtle outer architectural concentric rings (#E8E8ED)
            drawCircle(
                color = borderColor.copy(alpha = if (isDark) 0.14f else 0.48f),
                radius = badgeRadius * 1.34f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.85.dp.toPx())
            )
            drawCircle(
                color = borderColor.copy(alpha = if (isDark) 0.22f else 0.78f),
                radius = badgeRadius * 1.18f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // 3. Pure white (or dark) circular badge surface (#FFFFFF)
            drawCircle(
                color = discBg,
                radius = badgeRadius,
                center = Offset(cx, cy)
            )

            // Subtle inner sheen
            drawCircle(
                brush = Brush.linearGradient(
                    colors = if (isDark) {
                        listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)
                    } else {
                        listOf(Color(0xFFFFFFFF), Color(0xFFF8F8FA))
                    },
                    start = Offset(cx - badgeRadius, cy - badgeRadius),
                    end = Offset(cx + badgeRadius, cy + badgeRadius)
                ),
                radius = badgeRadius * 0.94f,
                center = Offset(cx, cy)
            )

            // Crisp border (#E8E8ED)
            drawCircle(
                color = borderColor,
                radius = badgeRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // 4. Official Spark AI Brand Emblem (#111114 in Light mode)
            drawMonochromeSparkSymbol(
                center = Offset(cx, cy),
                radius = badgeRadius * 0.50f,
                symbolColor = symbolColor,
                cutoutColor = discBg,
                rotationDegrees = if (isTyping && !reduceMotion) sin(floatPhase) * 6f else 0f,
                showSatellites = true
            )
        }
    }
}

/**
 * Compact 28dp monochrome Spark logo used in the collapsed header after 24dp of scroll.
 */
@Composable
fun SparkMiniHeaderOrb(
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val isDark = tokens.isDark
    val discBg = if (isDark) Color(0xFF11131A) else Color.White
    val symbolColor = if (isDark) Color.White else Color(0xFF0B0B0F)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.18f) else Color(0xFFE5E7EB)

    Canvas(modifier = modifier.size(size)) {
        val r = (this.size.minDimension / 2f) * 0.90f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(
            color = discBg,
            radius = r,
            center = c
        )
        drawCircle(
            color = borderColor,
            radius = r,
            center = c,
            style = Stroke(width = 1.dp.toPx())
        )
        drawMonochromeSparkSymbol(
            center = c,
            radius = r * 0.55f,
            symbolColor = symbolColor,
            cutoutColor = discBg,
            showSatellites = false
        )
    }
}


/**
 * Consistent 22dp Lucide-style rounded line icons (stroke width 1.9dp, Round cap & join).
 */
object LucideIcons {

    val Paperclip: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucidePaperclip",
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
                moveTo(21.44f, 11.05f)
                lineTo(12.25f, 20.24f)
                curveTo(10.0f, 22.49f, 6.36f, 22.49f, 4.11f, 20.24f)
                curveTo(1.86f, 17.99f, 1.86f, 14.35f, 4.11f, 12.1f)
                lineTo(13.3f, 2.91f)
                curveTo(14.8f, 1.41f, 17.23f, 1.41f, 18.73f, 2.91f)
                curveTo(20.23f, 4.41f, 20.23f, 6.84f, 18.73f, 8.34f)
                lineTo(9.53f, 17.53f)
                curveTo(8.78f, 18.28f, 7.57f, 18.28f, 6.82f, 17.53f)
                curveTo(6.07f, 16.78f, 6.07f, 15.57f, 6.82f, 14.82f)
                lineTo(15.31f, 6.34f)
            }
        }.build()
    }

    val Globe: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideGlobe",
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
                // Outer circle
                moveTo(22f, 12f)
                curveTo(22f, 17.52f, 17.52f, 22f, 12f, 22f)
                curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
                curveTo(2f, 6.48f, 6.48f, 2f, 12f, 2f)
                curveTo(17.52f, 2f, 22f, 6.48f, 22f, 12f)
                close()
                // Horizontal equator
                moveTo(2f, 12f)
                lineTo(22f, 12f)
                // Vertical meridian
                moveTo(12f, 2f)
                curveTo(14.5f, 4.7f, 16f, 8.2f, 16f, 12f)
                curveTo(16f, 15.8f, 14.5f, 19.3f, 12f, 22f)
                curveTo(9.5f, 19.3f, 8f, 15.8f, 8f, 12f)
                curveTo(8f, 8.2f, 9.5f, 4.7f, 12f, 2f)
                close()
            }
        }.build()
    }

    val Mic: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideMic",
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
                moveTo(12f, 2f)
                curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
                lineTo(9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f)
                lineTo(15f, 5f)
                curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
                close()
                moveTo(19f, 10f)
                lineTo(19f, 12f)
                curveTo(19f, 15.87f, 15.87f, 19f, 12f, 19f)
                curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f)
                lineTo(5f, 10f)
                moveTo(12f, 19f)
                lineTo(12f, 22f)
            }
        }.build()
    }

    val SendArrow: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideSend",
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
                moveTo(22f, 2f)
                lineTo(11f, 13f)
                moveTo(22f, 2f)
                lineTo(15f, 22f)
                lineTo(11f, 13f)
                lineTo(2f, 9f)
                lineTo(22f, 2f)
                close()
            }
        }.build()
    }

    val Bell: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideBell",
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
                moveTo(6f, 8f)
                curveTo(6f, 4.69f, 8.69f, 2f, 12f, 2f)
                curveTo(15.31f, 2f, 18f, 4.69f, 18f, 8f)
                curveTo(18f, 15f, 21f, 17f, 21f, 17f)
                lineTo(3f, 17f)
                curveTo(3f, 17f, 6f, 15f, 6f, 8f)
                close()
                moveTo(10.3f, 21f)
                curveTo(10.7f, 21.6f, 11.3f, 22f, 12f, 22f)
                curveTo(12.7f, 22f, 13.3f, 21.6f, 13.7f, 21f)
            }
        }.build()
    }

    val Sparkles: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideSparkles",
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
                moveTo(12f, 3f)
                lineTo(13.9f, 8.1f)
                lineTo(19f, 10f)
                lineTo(13.9f, 11.9f)
                lineTo(12f, 17f)
                lineTo(10.1f, 11.9f)
                lineTo(5f, 10f)
                lineTo(10.1f, 8.1f)
                close()
                moveTo(19f, 16f)
                lineTo(19.7f, 18.3f)
                lineTo(22f, 19f)
                lineTo(19.7f, 19.7f)
                lineTo(19f, 22f)
                lineTo(18.3f, 19.7f)
                lineTo(16f, 19f)
                lineTo(18.3f, 18.3f)
                close()
            }
        }.build()
    }

    val Wand: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideWand",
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
                moveTo(15f, 4f)
                lineTo(20f, 9f)
                lineTo(8f, 21f)
                lineTo(3f, 16f)
                close()
                moveTo(12.5f, 6.5f)
                lineTo(17.5f, 11.5f)
                moveTo(19f, 2f)
                lineTo(19f, 4f)
                moveTo(18f, 3f)
                lineTo(20f, 3f)
            }
        }.build()
    }

    val Search: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideSearch",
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
                moveTo(19f, 11f)
                curveTo(19f, 15.42f, 15.42f, 19f, 11f, 19f)
                curveTo(6.58f, 19f, 3f, 15.42f, 3f, 11f)
                curveTo(3f, 6.58f, 6.58f, 3f, 11f, 3f)
                curveTo(15.42f, 3f, 19f, 6.58f, 19f, 11f)
                close()
                moveTo(21f, 21f)
                lineTo(16.65f, 16.65f)
            }
        }.build()
    }

    val PenLine: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucidePenLine",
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
                moveTo(12f, 20f)
                lineTo(21f, 20f)
                moveTo(16.5f, 3.5f)
                curveTo(17.33f, 2.67f, 18.67f, 2.67f, 19.5f, 3.5f)
                curveTo(20.33f, 4.33f, 20.33f, 5.67f, 19.5f, 6.5f)
                lineTo(7f, 19f)
                lineTo(3f, 20f)
                lineTo(4f, 16f)
                close()
            }
        }.build()
    }

    val Languages: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideLanguages",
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
                moveTo(5f, 8f)
                lineTo(11f, 14f)
                moveTo(4f, 14f)
                lineTo(10f, 8f)
                lineTo(12f, 5f)
                moveTo(2f, 5f)
                lineTo(14f, 5f)
                moveTo(7f, 2f)
                lineTo(8f, 5f)
                moveTo(22f, 22f)
                lineTo(17f, 12f)
                lineTo(12f, 22f)
                moveTo(14f, 18f)
                lineTo(20f, 18f)
            }
        }.build()
    }

    val GraduationCap: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideGraduationCap",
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
                moveTo(22f, 10f)
                lineTo(12f, 5f)
                lineTo(2f, 10f)
                lineTo(12f, 15f)
                close()
                moveTo(6f, 12f)
                lineTo(6f, 17f)
                curveTo(6f, 18.66f, 8.69f, 20f, 12f, 20f)
                curveTo(15.31f, 20f, 18f, 18.66f, 18f, 17f)
                lineTo(18f, 12f)
            }
        }.build()
    }

    val Calculator: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideCalculator",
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
                moveTo(6f, 2f)
                lineTo(18f, 2f)
                curveTo(19.1f, 2f, 20f, 2.9f, 20f, 4f)
                lineTo(20f, 20f)
                curveTo(20f, 21.1f, 19.1f, 22f, 18f, 22f)
                lineTo(6f, 22f)
                curveTo(4.9f, 22f, 4f, 21.1f, 4f, 20f)
                lineTo(4f, 4f)
                curveTo(4f, 2.9f, 4.9f, 2f, 6f, 2f)
                close()
                moveTo(8f, 6f)
                lineTo(16f, 6f)
                moveTo(8f, 11f)
                lineTo(8.01f, 11f)
                moveTo(12f, 11f)
                lineTo(12.01f, 11f)
                moveTo(16f, 11f)
                lineTo(16.01f, 11f)
                moveTo(8f, 16f)
                lineTo(8.01f, 16f)
                moveTo(12f, 16f)
                lineTo(12.01f, 16f)
                moveTo(16f, 16f)
                lineTo(16.01f, 16f)
            }
        }.build()
    }

    val Terminal: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideTerminal",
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
                moveTo(4f, 17f)
                lineTo(10f, 11f)
                lineTo(4f, 5f)
                moveTo(12f, 19f)
                lineTo(20f, 19f)
            }
        }.build()
    }

    val Code: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideCode",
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
                moveTo(16f, 18f)
                lineTo(22f, 12f)
                lineTo(16f, 6f)
                moveTo(8f, 6f)
                lineTo(2f, 12f)
                lineTo(8f, 18f)
            }
        }.build()
    }

    val Clapperboard: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideClapperboard",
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
                moveTo(4f, 11f)
                lineTo(20f, 11f)
                lineTo(20f, 19f)
                curveTo(20f, 20.1f, 19.1f, 21f, 18f, 21f)
                lineTo(6f, 21f)
                curveTo(4.9f, 21f, 4f, 20.1f, 4f, 19f)
                close()
                moveTo(4f, 11f)
                lineTo(4f, 6f)
                curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f)
                lineTo(18f, 4f)
                curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
                lineTo(20f, 11f)
                moveTo(8f, 4f)
                lineTo(11f, 11f)
                moveTo(14f, 4f)
                lineTo(17f, 11f)
            }
        }.build()
    }

    val Image: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideImage",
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
                moveTo(5f, 3f)
                lineTo(19f, 3f)
                curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f)
                lineTo(21f, 19f)
                curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
                lineTo(5f, 21f)
                curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
                lineTo(3f, 5f)
                curveTo(3f, 3.9f, 3.9f, 3f, 5f, 3f)
                close()
                moveTo(9f, 9f)
                lineTo(9.01f, 9f)
                moveTo(21f, 15f)
                lineTo(16f, 10f)
                lineTo(5f, 21f)
            }
        }.build()
    }

    val Camera: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideCamera",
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
                moveTo(14.5f, 4f)
                lineTo(9.5f, 4f)
                lineTo(7f, 7f)
                lineTo(4f, 7f)
                curveTo(2.9f, 7f, 2f, 7.9f, 2f, 9f)
                lineTo(2f, 18f)
                curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
                lineTo(20f, 20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
                lineTo(22f, 9f)
                curveTo(22f, 7.9f, 21.1f, 7f, 20f, 7f)
                lineTo(17f, 7f)
                close()
                moveTo(15f, 13f)
                curveTo(15f, 14.66f, 13.66f, 16f, 12f, 16f)
                curveTo(10.34f, 16f, 9f, 14.66f, 9f, 13f)
                curveTo(9f, 11.34f, 10.34f, 10f, 12f, 10f)
                curveTo(13.66f, 10f, 15f, 11.34f, 15f, 13f)
                close()
            }
        }.build()
    }

    val FileText: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideFileText",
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
                moveTo(14f, 2f)
                lineTo(6f, 2f)
                curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f)
                lineTo(4f, 20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
                lineTo(18f, 22f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
                lineTo(20f, 8f)
                close()
                moveTo(14f, 2f)
                lineTo(14f, 8f)
                lineTo(20f, 8f)
                moveTo(16f, 13f)
                lineTo(8f, 13f)
                moveTo(16f, 17f)
                lineTo(8f, 17f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideClose",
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
                moveTo(18f, 6f)
                lineTo(6f, 18f)
                moveTo(6f, 6f)
                lineTo(18f, 18f)
            }
        }.build()
    }

    val ArrowRight: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideArrowRight",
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
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(13f, 6f)
                lineTo(19f, 12f)
                lineTo(13f, 18f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideChevronRight",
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
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }.build()
    }

    val Plus: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucidePlus",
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
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
            }
        }.build()
    }

    val Copy: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideCopy",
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
                moveTo(10f, 8f)
                lineTo(19f, 8f)
                curveTo(20.1f, 8f, 21f, 8.9f, 21f, 10f)
                lineTo(21f, 19f)
                curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f)
                lineTo(10f, 21f)
                curveTo(8.9f, 21f, 8f, 20.1f, 8f, 19f)
                lineTo(8f, 10f)
                curveTo(8f, 8.9f, 8.9f, 8f, 10f, 8f)
                close()
                moveTo(5f, 16f)
                lineTo(4f, 16f)
                curveTo(3.4f, 16f, 3f, 15.6f, 3f, 15f)
                lineTo(3f, 4f)
                curveTo(3f, 3.4f, 3.4f, 3f, 4f, 3f)
                lineTo(15f, 3f)
                curveTo(15.6f, 3f, 16f, 3.4f, 16f, 4f)
                lineTo(16f, 5f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideCheck",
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
                moveTo(20f, 6f)
                lineTo(9f, 17f)
                lineTo(4f, 12f)
            }
        }.build()
    }

    val RefreshCw: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideRefreshCw",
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
                moveTo(21f, 4f)
                lineTo(21f, 10f)
                lineTo(15f, 10f)
                moveTo(3f, 20f)
                lineTo(3f, 14f)
                lineTo(9f, 14f)
                moveTo(20.49f, 9f)
                curveTo(19.0f, 4.8f, 14.3f, 2.5f, 9.9f, 3.6f)
                curveTo(7.3f, 4.3f, 5.1f, 6.0f, 3.8f, 8.4f)
                lineTo(1.5f, 10f)
                moveTo(22.5f, 14f)
                lineTo(20.2f, 15.6f)
                curveTo(18.9f, 18.0f, 16.7f, 19.7f, 14.1f, 20.4f)
                curveTo(9.7f, 21.5f, 5.0f, 19.2f, 3.51f, 15f)
            }
        }.build()
    }

    val StopSquare: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideStopSquare",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 7f)
                lineTo(17f, 7f)
                lineTo(17f, 17f)
                lineTo(7f, 17f)
                close()
            }
        }.build()
    }

    val ChevronDown: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideChevronDown",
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
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }.build()
    }

    val ExternalLink: ImageVector by lazy {
        ImageVector.Builder(
            name = "LucideExternalLink",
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
                moveTo(15f, 3f)
                lineTo(21f, 3f)
                lineTo(21f, 9f)
                moveTo(10f, 14f)
                lineTo(21f, 3f)
                moveTo(18f, 13f)
                lineTo(18f, 19f)
                curveTo(18f, 20.1f, 17.1f, 21f, 16f, 21f)
                lineTo(5f, 21f)
                curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
                lineTo(3f, 8f)
                curveTo(3f, 6.9f, 3.9f, 6f, 5f, 6f)
                lineTo(11f, 6f)
            }
        }.build()
    }

    val MessageStar: ImageVector by lazy {
        ImageVector.Builder(
            name = "MessageStar",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Speech bubble outline
                moveTo(21f, 15f)
                curveTo(21f, 16.1f, 20.1f, 17f, 19f, 17f)
                lineTo(7f, 17f)
                lineTo(3f, 21f)
                lineTo(3f, 5f)
                curveTo(3f, 3.9f, 3.9f, 3f, 5f, 3f)
                lineTo(19f, 3f)
                curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f)
                close()
                // 5-point star inside the speech bubble
                moveTo(12f, 6.6f)
                lineTo(13.05f, 8.75f)
                lineTo(15.4f, 9.1f)
                lineTo(13.7f, 10.75f)
                lineTo(14.1f, 13.1f)
                lineTo(12f, 12f)
                lineTo(9.9f, 13.1f)
                lineTo(10.3f, 10.75f)
                lineTo(8.6f, 9.1f)
                lineTo(10.95f, 8.75f)
                close()
            }
        }.build()
    }
}

@Composable
fun DiscoverToolCard(
    tool: DiscoverToolItem,
    parallaxFraction: Float,
    slowZoomScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val prefs by com.example.util.UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || com.example.util.UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val cardShape = com.example.ui.theme.SquircleCard
    val chipShape = com.example.ui.theme.SquircleShape(cornerRadius = 12.dp)

    val imageRequest = remember(tool.imageResId) {
        ImageRequest.Builder(context)
            .data(tool.imageResId)
            .size(504, 600)
            .crossfade(true)
            .build()
    }

    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.96f,
        shape = cardShape,
        glowColor = tool.accentColor,
        modifier = modifier
            .width(168.dp)
            .heightIn(min = 200.dp)
            .testTag("discover_card_${tool.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
                .sparkLayeredShadow(
                    shape = cardShape,
                    isDark = tokens.isDark
                )
                .clip(cardShape)
                .border(
                    width = 1.dp,
                    color = tokens.glassBorder,
                    shape = cardShape
                )
        ) {
            // Fallback gradient background (always drawn behind image)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = tool.gradientColors,
                            start = Offset(0f, 0f),
                            end = Offset(336f, 400f)
                        )
                    )
            )

            // Full-bleed image with slow zoom + horizontal scroll parallax + shimmer loading
            SubcomposeAsyncImage(
                model = imageRequest,
                contentDescription = tool.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val zoom = if (reduceMotion) 1.0f else (slowZoomScale * 1.04f)
                        scaleX = zoom
                        scaleY = zoom
                        translationX = if (reduceMotion) 0f else (parallaxFraction * 16f)
                    },
                loading = {
                    CardLoadingShimmer(gradientColors = tool.gradientColors)
                },
                error = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = tool.gradientColors,
                                    start = Offset(0f, 0f),
                                    end = Offset(336f, 400f)
                                )
                            )
                    )
                }
            )

            // Dark gradient scrim at the bottom so white title pops clearly
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0x24040B14),
                            0.38f to Color.Transparent,
                            0.64f to Color(0x9E040C17),
                            1.0f to Color(0xF2030912)
                        )
                    )
            )

            // Top row: 40dp Glass Icon Tile (Top-Left) + Optional Golden Star Badge (#F7C948, Top-Right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(chipShape)
                        .background(Color.White.copy(alpha = 0.22f))
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.42f),
                            shape = chipShape
                        )
                        .testTag("discover_icon_tile_${tool.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = tool.title,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Golden Star Badge Top-Right (#F7C948)
                if (tool.isFeaturedGoldStar) {
                    GoldenStarBadge(
                        modifier = Modifier.testTag("discover_star_${tool.id}")
                    )
                }
            }

            // Bottom-left: Title in white on a dark gradient scrim (+ subtitle)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Text(
                    text = tool.title,
                    style = com.example.ui.theme.SparkIosTypography.headline,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tool.subtitle,
                    style = com.example.ui.theme.SparkIosTypography.caption,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CardLoadingShimmer(gradientColors: List<Color>) {
    val infiniteTransition = rememberInfiniteTransition(label = "card_shimmer")
    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.linearGradient(colors = gradientColors)
        )
        val startX = size.width * shimmerProgress
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                start = Offset(startX, 0f),
                end = Offset(startX + size.width * 0.6f, size.height * 0.6f)
            )
        )
    }
}

/**
 * Golden star badge using SparkTokens.star (#F7C948) and soft glow.
 */
@Composable
fun GoldenStarBadge(modifier: Modifier = Modifier) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    Box(
        modifier = modifier
            .size(28.dp)
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                ambientColor = tokens.star,
                spotColor = tokens.star
            )
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tokens.star,
                        Color(0xFFEEB624)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.75f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val outerR = w * 0.48f
            val innerR = w * 0.21f
            val starPath = Path().apply {
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = Math.toRadians((i * 36.0) - 90.0)
                    val x = cx + (r * cos(angle)).toFloat()
                    val y = cy + (r * sin(angle)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(path = starPath, color = Color(0xFF281800))
        }
    }
}

/**
 * 5) Top-left glass pill for guests:
 * Google "G" logo, "Sign in" text, and right arrow.
 * Uses SparkTokens, SquirclePill, and respects Reduce Motion.
 */
@Composable
fun GuestTopSignInPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val prefs by com.example.util.UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || com.example.util.UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val pillShape = com.example.ui.theme.SquirclePill

    PressScaleBox(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        pressedScale = 0.96f,
        shape = pillShape,
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("guest_top_signin_pill")
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .sparkHomeGlass(
                    tokens = tokens,
                    shape = pillShape
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                GoogleGLogo(modifier = Modifier.size(16.dp))
                Text(
                    text = "Sign in",
                    fontFamily = com.example.ui.theme.InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = tokens.text
                )
                Icon(
                    imageVector = LucideIcons.ArrowRight,
                    contentDescription = "Sign in",
                    tint = tokens.secondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun GoogleGLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = size.width * 0.21f
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(inset, inset)

        // Red top arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Yellow left arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 145f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Green bottom arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        // Blue right arc + crossbar
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -10f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, size.height * 0.5f),
            end = Offset(size.width - inset * 0.5f, size.height * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Butt
        )
    }
}

/**
 * 5) Guest Sign-In Glass Bottom Sheet:
 * Mini orb, "Sign in to Spark AI", "Save your chats and unlock all features",
 * 3 benefit rows, white "Continue with Google" button, glass "Sign in with email" button,
 * and "Maybe later" text button.
 */
@Composable
fun GuestSignInBottomSheet(
    onDismiss: () -> Unit,
    onSignInSuccess: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val isLight = LocalIsLightOverlayTheme.current

    val primaryTextColor = if (isLight) Color(0xFF0B0B0F) else Color.White
    val secondaryTextColor = if (isLight) Color(0xFF5B6475) else Color.White.copy(alpha = 0.72f)
    val dividerColor = if (isLight) Color(0xFF0F172A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.08f)

    var showEmailForm by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = isLight,
        customBackgroundColor = if (isLight) Color(0xFAFFFFFF) else null,
        sheetId = "guest_signin_bottom_sheet",
        testTag = "guest_signin_bottom_sheet"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Mini Orb
            OrbView(
                size = 56.dp,
                style = OrbStyle.HOME,
                modifier = Modifier.testTag("sheet_mini_orb")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Sign in to Spark AI",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                color = primaryTextColor,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Save your chats and unlock all features",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Normal,
                fontSize = 13.5.sp,
                color = secondaryTextColor,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 3 Benefit Rows separated by clean hairline dividers
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(dividerColor)
                )
                BenefitRow(
                    icon = LucideIcons.Sparkles,
                    title = "Sync & save chat history across devices",
                    isLight = isLight
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(dividerColor)
                )
                BenefitRow(
                    icon = LucideIcons.Image,
                    title = "Unlock unlimited AI tools & image generation",
                    isLight = isLight
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(dividerColor)
                )
                BenefitRow(
                    icon = LucideIcons.Globe,
                    title = "Live web search & personalized AI responses",
                    isLight = isLight
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(dividerColor)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            AnimatedVisibility(visible = errorMessage != null) {
                Text(
                    text = errorMessage.orEmpty(),
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = if (isLight) Color(0xFFDC2626) else Color(0xFFFCA5A5),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            if (!showEmailForm) {
                // Primary "Continue with Google" button (high-contrast dark/gradient pill in light theme)
                PressScaleBox(
                    onClick = {
                        if (!isLoading) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isLoading = true
                            errorMessage = null
                            performGoogleSignIn(
                                context = context,
                                credentialManager = credentialManager,
                                scope = coroutineScope,
                                onSuccess = {
                                    isLoading = false
                                    onStatusMessage("Signed in successfully!")
                                    onSignInSuccess()
                                },
                                onError = { err ->
                                    isLoading = false
                                    errorMessage = err
                                },
                                onCancelled = {
                                    isLoading = false
                                }
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sheet_continue_google_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .shadow(
                                elevation = if (isLight) 6.dp else 12.dp,
                                shape = RoundedCornerShape(16.dp),
                                ambientColor = Color(0xFF2563EB).copy(alpha = 0.25f),
                                spotColor = Color(0xFF2563EB).copy(alpha = 0.30f)
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isLight) {
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF1D4ED8), Color(0xFF2563EB), Color(0xFF4F46E5))
                                    )
                                } else {
                                    Brush.horizontalGradient(
                                        colors = listOf(Color.White, Color.White)
                                    )
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isLight) Color(0xFF1E40AF).copy(alpha = 0.35f) else Color.White,
                                shape = RoundedCornerShape(16.dp)
                            ),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = if (isLight) Color.White else Color(0xFF0F172A),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                GoogleGLogo(modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Continue with Google",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = if (isLight) Color.White else Color(0xFF0A1220)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Secondary "Sign in with email" button (visible soft slate surface + border in light theme)
                PressScaleBox(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        errorMessage = null
                        showEmailForm = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sheet_signin_email_button")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isLight) Color(0xFFF1F5F9) else Color.White.copy(alpha = 0.06f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isLight) Color(0xFFCBD5E1) else Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(16.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign in with email",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = if (isLight) Color(0xFF0F172A) else Color.White
                        )
                    }
                }
            } else {
                // Inline Email & Password Sign-In Form inside the Glass Sheet
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SheetGlassInputField(
                        value = email,
                        onValueChange = { email = it },
                        placeholder = "Email address",
                        keyboardType = KeyboardType.Email,
                        isLight = isLight
                    )
                    SheetGlassInputField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "Password",
                        isPassword = true,
                        keyboardType = KeyboardType.Password,
                        isLight = isLight
                    )
                    PressScaleBox(
                        onClick = {
                            if (!isLoading) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isLoading = true
                                errorMessage = null
                                performEmailSignIn(
                                    email = email,
                                    password = password,
                                    scope = coroutineScope,
                                    onSuccess = {
                                        isLoading = false
                                        onStatusMessage("Signed in successfully!")
                                        onSignInSuccess()
                                    },
                                    onError = { err ->
                                        isLoading = false
                                        errorMessage = err
                                    },
                                    context = context,
                                    credentialManager = credentialManager
                                )
                            }
                        },
                        isPrimaryGradient = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF2563EB), Color(0xFF4F46E5))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text(
                                    text = "Sign In",
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // "Maybe later" button — clearly readable in both light and dark themes
            PressScaleBox(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                },
                modifier = Modifier.testTag("sheet_maybe_later_button")
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isLight) Color(0xFFF1F5F9) else Color.Transparent
                        )
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Maybe later",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = if (isLight) Color(0xFF475569) else Color.White.copy(alpha = 0.68f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BenefitRow(
    icon: ImageVector,
    title: String,
    isLight: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (isLight) Color(0xFF2563EB).copy(alpha = 0.12f) else Color(0x2238BDF8)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isLight) Color(0xFF2563EB) else Color(0xFF7DD3FC),
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = if (isLight) Color(0xFF1E293B) else Color.White.copy(alpha = 0.90f)
        )
    }
}

@Composable
private fun SheetGlassInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    isLight: Boolean = true
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isLight) Color(0xFFF8FAFC) else Color.White.copy(alpha = 0.06f))
                .border(
                    width = 1.dp,
                    color = if (isLight) Color(0xFFCBD5E1) else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontFamily = PlusJakartaSans,
                    fontSize = 14.sp,
                    color = if (isLight) Color(0xFF64748B) else Color.White.copy(alpha = 0.50f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = PlusJakartaSans,
                    fontSize = 14.sp,
                    color = if (isLight) Color(0xFF0F172A) else Color.White
                ),
                cursorBrush = SolidColor(if (isLight) Color(0xFF2563EB) else Color(0xFF38BDF8)),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * PART A & B: ATTACH Glass Bottom Sheet
 * - ONE glass surface on the sheet, uses navigationBarsPadding() and draws above the hidden bottom bar.
 * - 3 equal tiles (Photo, Camera, File), title and subtitle inside each tile, no nested dark glass boxes.
 */
@Composable
fun AttachOptionsBottomSheet(
    onDismiss: () -> Unit,
    onPickPhotos: () -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickFile: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isLight = LocalIsLightOverlayTheme.current

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = isLight,
        sheetId = "attach_options_bottom_sheet",
        testTag = "attach_options_bottom_sheet"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Add Attachment",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = if (isLight) Color(0xFF0B0B0F) else Color.White
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Attach photos or documents (PDF, TXT) to your prompt",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = if (isLight) Color(0xFF5B6475) else Color.White.copy(alpha = 0.68f)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        if (isLight) Color(0xFF0F172A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.08f)
                    )
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 3 equal tiles (Photo, Camera, File), title and subtitle inside each tile
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AttachOptionTile(
                    icon = LucideIcons.Image,
                    label = "Photo",
                    subtitle = "Gallery",
                    accentColor = Color(0xFF2563EB),
                    isLight = isLight,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onPickPhotos()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("attach_option_photo")
                )
                AttachOptionTile(
                    icon = LucideIcons.Camera,
                    label = "Camera",
                    subtitle = "Take photo",
                    accentColor = Color(0xFF7C3AED),
                    isLight = isLight,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onTakeCameraPhoto()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("attach_option_camera")
                )
                AttachOptionTile(
                    icon = LucideIcons.FileText,
                    label = "File",
                    subtitle = "Document",
                    accentColor = Color(0xFF0D9488),
                    isLight = isLight,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onPickFile()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("attach_option_file")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun AttachOptionTile(
    icon: ImageVector,
    label: String,
    subtitle: String,
    accentColor: Color,
    isLight: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.95f,
        shape = RoundedCornerShape(18.dp),
        glowColor = accentColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(if (isLight) Color(0xFFF8FAFC) else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = if (isLight) Color(0xFFE2E8F0) else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isLight) accentColor else Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (isLight) Color(0xFF0F172A) else Color.White,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Normal,
                fontSize = 11.5.sp,
                color = if (isLight) Color(0xFF64748B) else Color.White.copy(alpha = 0.62f),
                maxLines = 1
            )
        }
    }
}

/**
 * PART A: Single-Glass Notifications Sheet
 */
@Composable
fun NotificationsBottomSheet(
    onDismiss: () -> Unit
) {
    val isLight = LocalIsLightOverlayTheme.current
    val dividerColor = if (isLight) Color(0xFF0F172A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.08f)

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = isLight,
        sheetId = "notifications_bottom_sheet",
        testTag = "notifications_bottom_sheet"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Notifications",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isLight) Color(0xFF0B0B0F) else Color.White
                )
                Text(
                    text = "Up to date",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = if (isLight) Color(0xFF2563EB) else Color(0xFF38BDF8)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )

            NotificationRowItem(
                icon = LucideIcons.Sparkles,
                title = "Gemini 2.5 Flash Active",
                subtitle = "3-key automatic failover & live SSE streaming ready.",
                time = "Now",
                isLight = isLight
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )

            NotificationRowItem(
                icon = LucideIcons.Globe,
                title = "Live Web Search Grounding",
                subtitle = "Toggle the globe icon in Home or Chat for real-time citations.",
                time = "Today",
                isLight = isLight
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )

            NotificationRowItem(
                icon = LucideIcons.Terminal,
                title = "Explore Modules Calibrating",
                subtitle = "Website Builder & AI Book Writer launching 01 Nov 2026.",
                time = "Upcoming",
                isLight = isLight
            )
        }
    }
}

@Composable
private fun NotificationRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    time: String,
    isLight: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isLight) Color(0xFF2563EB).copy(alpha = 0.12f) else Color(0x2238BDF8)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isLight) Color(0xFF2563EB) else Color(0xFF38BDF8),
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (isLight) Color(0xFF0F172A) else Color.White
                )
                Text(
                    text = time,
                    fontFamily = PlusJakartaSans,
                    fontSize = 11.sp,
                    color = if (isLight) Color(0xFF64748B) else Color.White.copy(alpha = 0.48f)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontFamily = PlusJakartaSans,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = if (isLight) Color(0xFF475569) else Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

/**
 * Pass-through container: blur and scrim are now exclusively applied on AppContent inside AppRoot
 * when a GlassSheet is open in OverlayHost.
 */
@Composable
fun BlurBackdropBox(
    isBlurred: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.fillMaxSize()) {
        content()
    }
}

/**
 * Shared glass press wrapper delegating to the single Modifier.glassPress() which reads UiPrefs live.
 */
@Composable
fun PressScaleBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(24.dp),
    glowColor: Color = Color(0xFF7DD3FC),
    isPrimaryGradient: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .then(
                if (isPrimaryGradient && enabled) {
                    Modifier.shadow(
                        elevation = 12.dp,
                        shape = shape,
                        ambientColor = glowColor.copy(alpha = 0.65f),
                        spotColor = glowColor.copy(alpha = 0.85f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .glassPress(
                enabled = enabled,
                pressedScale = pressedScale,
                onClick = onClick
            )
    ) {
        content()
    }
}

