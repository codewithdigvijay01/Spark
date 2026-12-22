package com.example.ui.screens.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import coil.compose.SubcomposeAsyncImage
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ActivityHumanizer
import com.example.data.engine.CompactRunActivitySummary
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.HumanizedStepDotState
import com.example.data.engine.HumanizedStepKind
import com.example.data.engine.HumanizedTimelineStep
import com.example.data.engine.SourceDomainChip
import com.example.data.gemini.WebSourceChip
import com.example.ui.screens.plugins.AuthenticPluginBrandIcon
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.UiPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * States for the animated geometric [SparkResearchLogo].
 */
enum class SparkResearchLogoState {
    THINKING,
    RESEARCH,
    PROCESSING,
    COMPLETED,
    ERROR
}

/**
 * 3. ANIMATED SPARK RESEARCH LOGO
 * Replaces any low-quality thinking spinner with a unique geometric particle/node network symbol
 * inspired by interconnected puzzle nodes, intelligent particles, and geometric dot formations.
 *
 * - THINKING: Dots move gently and independently with subtle connecting filaments.
 * - RESEARCH: Directional orbital particle movement with active scanning arcs.
 * - PROCESSING: Dots gradually converge toward the center node.
 * - COMPLETED: Dots form a unified geometric constellation with restrained RGB accent.
 * - ERROR: Neutral warning indicator formation.
 *
 * Lightweight vector Canvas animation; pauses when off-screen or when Reduce Motion / Battery-Friendly Mode is enabled.
 */
@Composable
fun SparkResearchLogo(
    state: SparkResearchLogoState,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    var isVisibleOnScreen by remember { mutableStateOf(true) }

    val reduceMotion = uiPrefs.reduceMotion ||
        uiPrefs.batteryFriendlyMode ||
        UiPrefs.shouldReduceMotionOrBatterySaver(context)

    val isAnimatedState = state == SparkResearchLogoState.THINKING ||
        state == SparkResearchLogoState.RESEARCH ||
        state == SparkResearchLogoState.PROCESSING

    val phase = if (isAnimatedState && !reduceMotion && isVisibleOnScreen) {
        val infiniteTransition = rememberInfiniteTransition(label = "spark_research_logo_transition")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        SparkResearchLogoState.RESEARCH -> 1700
                        SparkResearchLogoState.PROCESSING -> 1350
                        else -> 2200
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "spark_research_logo_phase"
        )
        p
    } else {
        0.85f
    }

    val convergenceFactor by animateFloatAsState(
        targetValue = when (state) {
            SparkResearchLogoState.THINKING -> 0.88f
            SparkResearchLogoState.RESEARCH -> 0.94f
            SparkResearchLogoState.PROCESSING -> 0.54f
            SparkResearchLogoState.COMPLETED -> 0.72f
            SparkResearchLogoState.ERROR -> 0.78f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f),
        label = "spark_logo_convergence"
    )

    val primaryNodeColor = when (state) {
        SparkResearchLogoState.ERROR -> Color(0xFFEF4444)
        SparkResearchLogoState.COMPLETED -> Color(0xFF2563EB)
        else -> if (tokens.isDark) Color(0xFF60A5FA) else Color(0xFF111827)
    }

    val accentColors = remember(state, tokens.isDark) {
        when (state) {
            SparkResearchLogoState.ERROR -> listOf(
                Color(0xFFEF4444),
                Color(0xFFF59E0B),
                Color(0xFFDC2626),
                Color(0xFFF97316)
            )
            SparkResearchLogoState.COMPLETED -> listOf(
                Color(0xFF2563EB), // Restrained RGB Blue
                Color(0xFF7C3AED), // Restrained RGB Violet
                Color(0xFF0891B2), // Restrained RGB Cyan
                Color(0xFF10B981)  // Restrained RGB Emerald
            )
            else -> listOf(
                if (tokens.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB),
                if (tokens.isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
                if (tokens.isDark) Color(0xFF38BDF8) else Color(0xFF0891B2),
                if (tokens.isDark) Color(0xFFF4F7FF) else Color(0xFF111827)
            )
        }
    }

    Canvas(
        modifier = modifier
            .size(size)
            .onGloballyPositioned { coords ->
                isVisibleOnScreen = coords.isAttached && coords.size.width > 0
            }
            .testTag("spark_research_logo")
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val maxRadius = (this.size.minDimension / 2f) * 0.78f

        // Compute 4 outer geometric puzzle/particle node positions + 1 center core node
        val nodePositions = Array(4) { idx ->
            val baseAngle = idx * (Math.PI / 2.0).toFloat() + (Math.PI / 4.0).toFloat()
            when (state) {
                SparkResearchLogoState.THINKING -> {
                    // Independent organic drift for each particle
                    val angleOffset = sin(phase + idx * 1.35f) * 0.28f
                    val radialPulse = 0.72f + 0.22f * cos(phase * 1.5f + idx * 0.9f)
                    val r = maxRadius * convergenceFactor * radialPulse
                    Offset(
                        x = cx + r * cos(baseAngle + angleOffset),
                        y = cy + r * sin(baseAngle + angleOffset)
                    )
                }
                SparkResearchLogoState.RESEARCH -> {
                    // Directional orbital particle movement
                    val orbitAngle = baseAngle + phase
                    val r = maxRadius * convergenceFactor * (0.84f + 0.12f * sin(phase * 2f + idx))
                    Offset(
                        x = cx + r * cos(orbitAngle),
                        y = cy + r * sin(orbitAngle)
                    )
                }
                SparkResearchLogoState.PROCESSING -> {
                    // Gradual convergence & tightening pulse toward the center core
                    val orbitAngle = baseAngle + phase * 0.6f
                    val pulse = 0.62f + 0.25f * sin(phase * 2f + idx * 0.5f)
                    val r = maxRadius * convergenceFactor * pulse
                    Offset(
                        x = cx + r * cos(orbitAngle),
                        y = cy + r * sin(orbitAngle)
                    )
                }
                SparkResearchLogoState.COMPLETED -> {
                    // Unified geometric diamond/constellation formation
                    val diamondAngle = idx * (Math.PI / 2.0).toFloat()
                    val r = maxRadius * convergenceFactor
                    Offset(
                        x = cx + r * cos(diamondAngle),
                        y = cy + r * sin(diamondAngle)
                    )
                }
                SparkResearchLogoState.ERROR -> {
                    val r = maxRadius * 0.68f
                    Offset(
                        x = cx + r * cos(baseAngle),
                        y = cy + r * sin(baseAngle)
                    )
                }
            }
        }

        // 1. Subtle outer orbital ring & scanning arcs when researching or thinking
        if (state == SparkResearchLogoState.RESEARCH || state == SparkResearchLogoState.THINKING) {
            drawCircle(
                color = accentColors[0].copy(alpha = 0.16f),
                radius = maxRadius * 0.94f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.1.dp.toPx())
            )
            val sweepStartDeg = Math.toDegrees(phase.toDouble()).toFloat()
            drawArc(
                color = accentColors[0].copy(alpha = 0.42f),
                startAngle = sweepStartDeg,
                sweepAngle = 72f,
                useCenter = false,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = accentColors[1].copy(alpha = 0.36f),
                startAngle = sweepStartDeg + 180f,
                sweepAngle = 64f,
                useCenter = false,
                style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // 2. Interconnecting geometric puzzle-constellation polygon & filaments between nodes
        val linkAlpha = when (state) {
            SparkResearchLogoState.COMPLETED -> 0.46f
            SparkResearchLogoState.PROCESSING -> 0.38f
            else -> 0.26f
        }
        val strokeWidthPx = 1.25.dp.toPx()
        val constellationPath = Path().apply {
            moveTo(nodePositions[0].x, nodePositions[0].y)
            lineTo(nodePositions[1].x, nodePositions[1].y)
            lineTo(nodePositions[2].x, nodePositions[2].y)
            lineTo(nodePositions[3].x, nodePositions[3].y)
            close()
        }
        drawPath(
            path = constellationPath,
            color = accentColors[0].copy(alpha = linkAlpha * 0.32f)
        )
        for (i in 0 until 4) {
            val current = nodePositions[i]
            val next = nodePositions[(i + 1) % 4]
            drawLine(
                color = accentColors[i].copy(alpha = linkAlpha),
                start = current,
                end = next,
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round
            )
            // Link to center core
            drawLine(
                color = primaryNodeColor.copy(alpha = linkAlpha * 0.8f),
                start = Offset(cx, cy),
                end = current,
                strokeWidth = strokeWidthPx * 0.85f,
                cap = StrokeCap.Round
            )
        }

        // 3. Center core node (unified intelligence hub)
        val coreRadius = when (state) {
            SparkResearchLogoState.COMPLETED -> 2.9.dp.toPx()
            SparkResearchLogoState.PROCESSING -> 2.6.dp.toPx()
            else -> 2.2.dp.toPx()
        }
        drawCircle(
            color = primaryNodeColor,
            radius = coreRadius,
            center = Offset(cx, cy)
        )

        // 4. Outer intelligent particle dots
        val dotRadius = 2.3.dp.toPx()
        for (i in 0 until 4) {
            drawCircle(
                color = accentColors[i],
                radius = dotRadius,
                center = nodePositions[i]
            )
        }
    }
}

/**
 * PART 2: DYNAMIC CONTEXTUAL ACTIVITY ICON SYSTEM
 * Maps real backend events and active tools to an authentic, minimal contextual icon.
 */
data class ContextualActivityInfo(
    val icon: ImageVector,
    val defaultStatus: String,
    val tint: Color
)

fun resolveContextualActivityIcon(
    operationText: String?,
    toolName: String?,
    agentName: String?,
    isSearchingWeb: Boolean,
    isDark: Boolean
): ContextualActivityInfo {
    val op = (operationText ?: "").lowercase()
    val tool = (toolName ?: "").lowercase()
    val agent = (agentName ?: "").lowercase()

    val primaryTint = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val purpleTint = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val emeraldTint = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
    val amberTint = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)

    return when {
        // PDF analysis
        op.contains("pdf") || tool.contains("pdf") -> ContextualActivityInfo(
            icon = Icons.Outlined.PictureAsPdf,
            defaultStatus = "Processing your document...",
            tint = Color(0xFFEF4444)
        )
        // Opening / reading specific website
        op.contains("opening website") || op.contains("opened") || op.contains("reading source") ||
            tool.contains("inspect") || tool.contains("open_url") || op.contains("webpage content") -> ContextualActivityInfo(
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            defaultStatus = "Opening website...",
            tint = primaryTint
        )
        // Web search
        isSearchingWeb || op.contains("search") || tool.contains("search") || agent.contains("search") -> ContextualActivityInfo(
            icon = SfChatIcons.Globe,
            defaultStatus = "Searching the web...",
            tint = primaryTint
        )
        // Image analysis
        op.contains("image") || op.contains("visual") || tool.contains("image") || agent.contains("vision") -> ContextualActivityInfo(
            icon = Icons.Outlined.Image,
            defaultStatus = "Analyzing the image...",
            tint = emeraldTint
        )
        // Code execution / terminal
        op.contains("code") || tool.contains("code") || op.contains("terminal") || op.contains("execute") -> ContextualActivityInfo(
            icon = Icons.Outlined.Terminal,
            defaultStatus = "Running code...",
            tint = amberTint
        )
        // YouTube / video analysis
        op.contains("youtube") || op.contains("video") -> ContextualActivityInfo(
            icon = Icons.Outlined.VideoLibrary,
            defaultStatus = "Analyzing video metrics...",
            tint = Color(0xFFEF4444)
        )
        // Data extraction / charts
        op.contains("data") || op.contains("metric") || op.contains("chart") || tool.contains("extract_metrics") -> ContextualActivityInfo(
            icon = Icons.Outlined.Analytics,
            defaultStatus = "Analyzing data...",
            tint = purpleTint
        )
        // Voice / audio
        op.contains("voice") || op.contains("audio") || op.contains("speak") -> ContextualActivityInfo(
            icon = SfChatIcons.Waveform,
            defaultStatus = "Processing audio...",
            tint = primaryTint
        )
        // Document / file text
        op.contains("document") || op.contains("file") || tool.contains("file") -> ContextualActivityInfo(
            icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
            defaultStatus = "Processing your document...",
            tint = primaryTint
        )
        // Comparison
        op.contains("compar") || tool.contains("compar") -> ContextualActivityInfo(
            icon = Icons.Outlined.Description,
            defaultStatus = "Comparing results...",
            tint = purpleTint
        )
        // Synthesis / final answer
        op.contains("preparing") || op.contains("response") || agent.contains("synthesis") || agent.contains("final") -> ContextualActivityInfo(
            icon = LucideIcons.Sparkles,
            defaultStatus = "Preparing your answer...",
            tint = primaryTint
        )
        // Default understanding / thinking
        else -> ContextualActivityInfo(
            icon = LucideIcons.Sparkles,
            defaultStatus = "Understanding your request...",
            tint = primaryTint
        )
    }
}

/**
 * Compact contextual activity icon with smooth animated transition (fade + scale).
 */
@Composable
fun ContextualActivityIcon(
    activityInfo: ContextualActivityInfo,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = activityInfo,
        transitionSpec = {
            (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180)))
                .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.8f, animationSpec = tween(140)))
        },
        label = "contextual_activity_icon_anim",
        modifier = modifier
    ) { target ->
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(target.tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = target.icon,
                contentDescription = null,
                tint = target.tint,
                modifier = Modifier.size(size * 0.65f)
            )
        }
    }
}

/**
 * PART 3: PREMIUM FOUR-DOT THINKING ANIMATION (SPARK ORBIT)
 * Replaces basic 3-dot thinking with four small, dark circular dots
 * moving in a coordinated orbital and bouncing wave pattern inspired by the Gemini motion reference.
 *
 * SPARK ORBIT — 6-STAGE SIGNATURE THINKING ANIMATION
 * - Four perfectly circular particles around a central invisible focal point.
 * - Organic 6-stage motion sequence:
 *   1) Begin in a compact diamond formation,
 *   2) Gradually spread into an orbital arrangement,
 *   3) Move along curved paths with slightly different orbital radii & eccentricity,
 *   4) Briefly converge toward the center focal point,
 *   5) Expand again into a rotated formation,
 *   6) Loop smoothly with subtle depth (opacity + scale), staggered timing, and smooth acceleration/deceleration.
 */
@Composable
fun SparkFourDotThinkingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()

    val reduceMotion = uiPrefs.reduceMotion ||
        uiPrefs.batteryFriendlyMode ||
        UiPrefs.shouldReduceMotionOrBatterySaver(context)

    // Primary charcoal/navy in light mode, luminous white in dark mode, with subtle accent tint
    val dotColor = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val accentTint = Color(0xFF3B82F6)

    // Smooth entrance scale so new queries enter gracefully without flicker
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val entranceScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "spark_orbit_entrance_scale"
    )

    val cycleProgress = if (!reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "spark_orbit_thinking_transition")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spark_orbit_thinking_cycle"
        )
        p
    } else {
        0f
    }

    Row(
        modifier = modifier
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .graphicsLayer {
                scaleX = entranceScale
                scaleY = entranceScale
                alpha = entranceScale.coerceIn(0f, 1f)
            }
            .testTag("spark_four_dot_thinking_indicator"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(
            modifier = Modifier
                .width(size)
                .height(22.dp)
        ) {
            val cx = this.size.width * 0.42f
            val cy = this.size.height / 2f
            val baseRadius = 2.65.dp.toPx()

            // Distinct orbital radii & eccentricity per particle so motion feels organic, never rigid
            val rxMultipliers = floatArrayOf(1.00f, 1.18f, 0.94f, 1.12f)
            val ryMultipliers = floatArrayOf(0.88f, 1.04f, 0.96f, 0.84f)
            val phaseStagger = floatArrayOf(0.00f, 0.035f, 0.070f, 0.105f)

            for (i in 0 until 4) {
                val baseAngle = (i * (Math.PI / 2.0)).toFloat() // 0, 90, 180, 270 deg (diamond vertices)
                if (reduceMotion) {
                    val staticR = 5.2.dp.toPx()
                    val sx = cx + cos(baseAngle) * staticR
                    val sy = cy + sin(baseAngle) * (staticR * 0.78f)
                    drawCircle(
                        color = dotColor.copy(alpha = 0.86f),
                        radius = baseRadius,
                        center = Offset(sx, sy)
                    )
                } else {
                    val t = (cycleProgress + phaseStagger[i]) % 1f
                    val diamondR = 4.2.dp.toPx()
                    val orbitRx = 9.2.dp.toPx() * rxMultipliers[i]
                    val orbitRy = 6.2.dp.toPx() * ryMultipliers[i]
                    val convergeR = 2.5.dp.toPx()
                    val expandR = 7.6.dp.toPx()

                    // 6-stage organic choreography
                    val (radiusX, radiusY, angleOffset) = when {
                        // Stage 1 (0.00..0.16): Compact diamond formation with gentle breathing
                        t < 0.16f -> {
                            val s = smoothStep(t / 0.16f)
                            val r = diamondR * (0.92f + 0.12f * sin(s * Math.PI.toFloat()))
                            Triple(r, r * 0.86f, s * 0.18f)
                        }
                        // Stage 2 (0.16..0.34): Gradually spread into orbital arrangement
                        t < 0.34f -> {
                            val s = smoothStep((t - 0.16f) / 0.18f)
                            val rx = diamondR + (orbitRx - diamondR) * s
                            val ry = (diamondR * 0.86f) + (orbitRy - diamondR * 0.86f) * s
                            val ang = 0.18f + s * 0.85f
                            Triple(rx, ry, ang)
                        }
                        // Stage 3 (0.34..0.64): Curved orbital paths with distinct eccentricity
                        t < 0.64f -> {
                            val s = (t - 0.34f) / 0.30f
                            val eased = 0.5f - 0.5f * cos(s * Math.PI.toFloat())
                            val ang = 1.03f + (s * 0.65f + eased * 0.35f) * (Math.PI.toFloat() * 1.15f)
                            val wobble = 1f + 0.10f * sin((s * 2f * Math.PI + i).toFloat())
                            Triple(orbitRx * wobble, orbitRy / wobble, ang)
                        }
                        // Stage 4 (0.64..0.78): Briefly converge toward the central focal point
                        t < 0.78f -> {
                            val s = smoothStep((t - 0.64f) / 0.14f)
                            val endCarryAngle = 1.03f + Math.PI.toFloat() * 1.15f
                            val rx = orbitRx + (convergeR - orbitRx) * s
                            val ry = orbitRy + (convergeR - orbitRy) * s
                            val ang = endCarryAngle + s * 0.55f
                            Triple(rx, ry, ang)
                        }
                        // Stage 5 (0.78..0.90): Expand again into a new rotated formation
                        t < 0.90f -> {
                            val s = smoothStep((t - 0.78f) / 0.12f)
                            val startAng = 1.03f + Math.PI.toFloat() * 1.15f + 0.55f
                            val r = convergeR + (expandR - convergeR) * s
                            val ang = startAng + s * 0.62f
                            Triple(r * 1.08f, r * 0.85f, ang)
                        }
                        // Stage 6 (0.90..1.00): Seamlessly settle back into compact diamond (2*PI full rotation)
                        else -> {
                            val s = smoothStep((t - 0.90f) / 0.10f)
                            val startAng = 1.03f + Math.PI.toFloat() * 1.15f + 1.17f
                            val fullTurn = (2.0 * Math.PI).toFloat()
                            val rx = expandR * 1.08f + (diamondR - expandR * 1.08f) * s
                            val ry = expandR * 0.85f + (diamondR * 0.86f - expandR * 0.85f) * s
                            val ang = startAng + (fullTurn - startAng) * s
                            Triple(rx, ry, ang)
                        }
                    }

                    val totalAngle = baseAngle + angleOffset
                    val px = cx + cos(totalAngle) * radiusX
                    val py = cy + sin(totalAngle) * radiusY

                    // Subtle depth effect: foreground/background modulation from sin(totalAngle)
                    val depth = (sin(totalAngle) + 1f) * 0.5f // 0..1
                    val scale = 0.82f + 0.30f * depth
                    val alpha = (0.48f + 0.52f * depth).coerceIn(0.42f, 1f)
                    val particleColor = lerpColor(dotColor, accentTint, 0.16f * (1f - depth))

                    // Soft ambient depth halo
                    drawCircle(
                        color = particleColor.copy(alpha = alpha * 0.18f),
                        radius = baseRadius * scale * 1.65f,
                        center = Offset(px, py)
                    )
                    // Crisp circular particle
                    drawCircle(
                        color = particleColor.copy(alpha = alpha),
                        radius = baseRadius * scale,
                        center = Offset(px, py)
                    )
                }
            }
        }
    }
}

private fun smoothStep(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/**
 * 8. TYPING INDICATOR — THREE-DOT ANIMATION (Backward compatibility helper)
 */
@Composable
fun SparkThreeDotTypingIndicator(
    modifier: Modifier = Modifier
) {
    SparkFourDotThinkingIndicator(modifier = modifier)
}

/**
 * SPARK RGB FLOW — LIVE RESPONSE ANIMATION
 * - Transitions from the 4-particle thinking animation into a 3-particle RGB constellation.
 * - Three small RGB particles in a dynamic triangular formation rotating around a shared focal point.
 * - Each particle has a subtle RGB gradient, coordinated expansion & contraction, and a subtle light trail.
 * - Attached directly to the live streaming text cursor across headings, paragraphs, lists, tables, and code blocks.
 */
@Composable
fun SparkThreeDotRgbCursor(
    modifier: Modifier = Modifier,
    dotRadius: Dp = 2.4.dp,
    spacing: Dp = 4.5.dp
) {
    val context = LocalContext.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = uiPrefs.reduceMotion ||
        uiPrefs.batteryFriendlyMode ||
        UiPrefs.shouldReduceMotionOrBatterySaver(context)

    // Smooth morph-in when transitioning from 4-particle Spark Orbit to 3-particle Spark RGB Flow
    var morphIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { morphIn = true }
    val morphProgress by animateFloatAsState(
        targetValue = if (morphIn) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f),
        label = "rgb_flow_morph_in"
    )

    val phase = if (!reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "rgb_constellation_transition")
        val p by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1280, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rgb_constellation_phase"
        )
        p
    } else {
        0f
    }

    // Signature Spark RGB spectrum: Electric Blue, Cyan, Violet, Magenta, Emerald
    val rgbColors = remember {
        listOf(
            Color(0xFF00E5FF), // Cyan
            Color(0xFF3B82F6), // Electric Blue
            Color(0xFF8B5CF6), // Violet
            Color(0xFFEC4899), // Magenta
            Color(0xFF10B981)  // Emerald
        )
    }

    val widthDp = (dotRadius * 6) + (spacing * 2) + 6.dp
    val heightDp = 18.dp

    Box(
        modifier = modifier
            .padding(start = 5.dp, bottom = 1.dp)
            .size(width = widthDp, height = heightDp)
            .testTag("spark_three_dot_rgb_cursor"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rPx = dotRadius.toPx()

            // Coordinated expansion & contraction of the triangular constellation
            val breath = if (reduceMotion) 1f else (0.82f + 0.30f * ((sin(phase * 1.5f) + 1f) * 0.5f))
            val orbitRx = 5.0.dp.toPx() * breath * morphProgress.coerceIn(0.35f, 1f)
            val orbitRy = 3.9.dp.toPx() * breath * morphProgress.coerceIn(0.35f, 1f)

            for (i in 0 until 3) {
                val baseTriAngle = i * ((2.0 * Math.PI) / 3.0).toFloat()
                val currentAngle = phase + baseTriAngle

                // Color interpolated smoothly across the RGB spectrum
                val colorProgress = ((phase / (2.0 * Math.PI).toFloat()) + i * 0.333f) % 1f
                val scaledColorIdx = colorProgress * (rgbColors.size - 1)
                val colorIndex = scaledColorIdx.toInt().coerceIn(0, rgbColors.size - 2)
                val colorFraction = scaledColorIdx - colorIndex
                val primaryColor = lerpColor(rgbColors[colorIndex], rgbColors[colorIndex + 1], colorFraction)
                val secondaryColor = rgbColors[(colorIndex + 2) % rgbColors.size]

                // Subtle 2-step light trail along the rotational path
                if (!reduceMotion) {
                    for (trailStep in 2 downTo 1) {
                        val trailAngle = currentAngle - trailStep * 0.30f
                        val tx = cx + cos(trailAngle) * orbitRx
                        val ty = cy + sin(trailAngle) * orbitRy
                        val trailAlpha = if (trailStep == 1) 0.24f else 0.11f
                        val trailScale = if (trailStep == 1) 0.78f else 0.56f
                        drawCircle(
                            color = primaryColor.copy(alpha = trailAlpha * morphProgress),
                            radius = rPx * trailScale,
                            center = Offset(tx, ty)
                        )
                    }
                }

                val px = if (reduceMotion) {
                    cx + (i - 1) * (rPx * 2.2f)
                } else {
                    cx + cos(currentAngle) * orbitRx
                }
                val py = if (reduceMotion) {
                    cy
                } else {
                    cy + sin(currentAngle) * orbitRy
                }

                val depth = if (reduceMotion) 0.8f else ((sin(currentAngle) + 1f) * 0.5f)
                val particleScale = (0.86f + 0.24f * depth) * morphProgress.coerceIn(0.4f, 1f)
                val particleAlpha = (0.74f + 0.26f * depth) * morphProgress.coerceIn(0f, 1f)
                val activeRadius = (rPx * particleScale).coerceAtLeast(1f)

                // Soft outer RGB aura
                drawCircle(
                    color = primaryColor.copy(alpha = particleAlpha * 0.28f),
                    radius = activeRadius * 1.7f,
                    center = Offset(px, py)
                )

                // Core particle with subtle RGB radial gradient
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = particleAlpha),
                            lerpColor(primaryColor, secondaryColor, 0.55f).copy(alpha = particleAlpha * 0.92f)
                        ),
                        center = Offset(px - activeRadius * 0.25f, py - activeRadius * 0.25f),
                        radius = activeRadius * 1.3f
                    ),
                    radius = activeRadius,
                    center = Offset(px, py)
                )
            }
        }
    }
}

private fun lerpColor(c1: Color, c2: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = c1.red + (c2.red - c1.red) * f,
        green = c1.green + (c2.green - c1.green) * f,
        blue = c1.blue + (c2.blue - c1.blue) * f,
        alpha = c1.alpha + (c2.alpha - c1.alpha) * f
    )
}

/**
 * SPARK TRANSITION CHOREOGRAPHY — GENERATING TO COMPLETION
 * When the AI finishes generating a response:
 * 1) The three RGB particles finish their final movement and detach from the text cursor,
 * 2) Travel smoothly toward the response action toolbar,
 * 3) Converge to form a small Spark-inspired 4-point geometric star/diamond symbol,
 * 4) Emit a subtle expanding light ripple,
 * 5) Fade out smoothly as the response action buttons appear.
 */
@Composable
fun SparkResponseCompletionAnimation(
    modifier: Modifier = Modifier,
    onAnimationEnd: () -> Unit = {}
) {
    val context = LocalContext.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = uiPrefs.reduceMotion ||
        uiPrefs.batteryFriendlyMode ||
        UiPrefs.shouldReduceMotionOrBatterySaver(context)

    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            onAnimationEnd()
        } else {
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 780, easing = FastOutSlowInEasing)
            )
            onAnimationEnd()
        }
    }

    if (!reduceMotion && animProgress.value < 1f) {
        val p = animProgress.value

        // Stage A (0.00..0.42): Detach from cursor and travel in a curved arc toward the toolbar
        val travelFraction = (p / 0.42f).coerceIn(0f, 1f)
        val easedTravel = smoothStep(travelFraction)
        val travelY = easedTravel * 8f
        val travelX = sin(travelFraction * Math.PI.toFloat()) * 7f

        // Stage B (0.32..0.76): Orbit and converge into a Spark 4-point star symbol
        val orbitAngle = if (p >= 0.25f) {
            ((p - 0.25f) / 0.50f).coerceIn(0f, 1f) * (2.0 * Math.PI).toFloat()
        } else {
            0f
        }
        val convergeFactor = when {
            p < 0.35f -> 1f
            p < 0.65f -> 1f - smoothStep((p - 0.35f) / 0.30f) * 0.72f
            else -> 0.28f
        }

        // Spark geometric star visibility (peaks around p = 0.62, fades with overallAlpha)
        val sparkStarAlpha = when {
            p < 0.44f -> 0f
            p < 0.64f -> smoothStep((p - 0.44f) / 0.20f)
            else -> (1f - ((p - 0.64f) / 0.36f)).coerceIn(0f, 1f)
        }

        // Stage C (0.50..1.00): Subtle light ripple & smooth fade-out
        val rippleProgress = if (p >= 0.50f) ((p - 0.50f) / 0.50f).coerceIn(0f, 1f) else 0f
        val rippleAlpha = (1f - rippleProgress) * 0.48f

        val overallAlpha = when {
            p < 0.72f -> 1f
            else -> 1f - ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
        }

        val rgbColors = remember {
            listOf(
                Color(0xFF00E5FF),
                Color(0xFF3B82F6),
                Color(0xFF8B5CF6),
                Color(0xFFEC4899),
                Color(0xFF10B981)
            )
        }

        Box(
            modifier = modifier
                .padding(vertical = 4.dp)
                .height(28.dp)
                .fillMaxWidth()
                .testTag("spark_response_completion_animation"),
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.size(58.dp, 28.dp)) {
                val cx = 18.dp.toPx() + travelX.dp.toPx()
                val cy = 12.dp.toPx() + travelY.dp.toPx()

                // 1. Subtle expanding RGB light ripple
                if (rippleProgress > 0f && rippleAlpha > 0.01f) {
                    val ringRadius = 6.dp.toPx() + rippleProgress * 19.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF6D3BFF).copy(alpha = rippleAlpha * 0.38f),
                                Color(0xFF00E5FF).copy(alpha = rippleAlpha * 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = ringRadius
                        ),
                        radius = ringRadius,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color(0xFF3B82F6).copy(alpha = rippleAlpha * 0.58f),
                        radius = ringRadius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.15.dp.toPx())
                    )
                }

                // 2. Three RGB particles converging along an orbital arc
                val baseRadius = 2.4.dp.toPx()
                val maxOrbitR = 6.8.dp.toPx() * convergeFactor

                for (i in 0 until 3) {
                    val dotAngle = orbitAngle + i * ((2.0 * Math.PI) / 3.0).toFloat()
                    val dx = cos(dotAngle) * maxOrbitR
                    val dy = sin(dotAngle) * (maxOrbitR * 0.72f)
                    val color = rgbColors[(i * 2) % rgbColors.size]
                    val dotAlpha = (overallAlpha * (1f - sparkStarAlpha * 0.45f)).coerceIn(0f, 1f)

                    drawCircle(
                        color = color.copy(alpha = dotAlpha * 0.32f),
                        radius = baseRadius * 1.75f,
                        center = Offset(cx + dx, cy + dy)
                    )
                    drawCircle(
                        color = color.copy(alpha = dotAlpha),
                        radius = baseRadius,
                        center = Offset(cx + dx, cy + dy)
                    )
                }

                // 3. Spark-inspired 4-point geometric star symbol formed at convergence
                if (sparkStarAlpha > 0.02f) {
                    val starSize = (6.8.dp.toPx() * (0.75f + 0.35f * sparkStarAlpha))
                    val starPath = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - starSize)
                        quadraticTo(cx, cy, cx + starSize, cy)
                        quadraticTo(cx, cy, cx, cy + starSize)
                        quadraticTo(cx, cy, cx - starSize, cy)
                        quadraticTo(cx, cy, cx, cy - starSize)
                        close()
                    }
                    drawPath(
                        path = starPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF00E5FF).copy(alpha = sparkStarAlpha * overallAlpha),
                                Color(0xFF3B82F6).copy(alpha = sparkStarAlpha * overallAlpha),
                                Color(0xFF8B5CF6).copy(alpha = sparkStarAlpha * overallAlpha)
                            ),
                            start = Offset(cx - starSize, cy - starSize),
                            end = Offset(cx + starSize, cy + starSize)
                        )
                    )
                }
            }
        }
    }
}

/**
 * Resolves the current [SparkResearchLogoState] from real message & activity state.
 */
fun resolveResearchLogoState(
    isStreaming: Boolean,
    isSearchingWeb: Boolean,
    errorText: String?,
    activityEvents: List<ActivityEvent>
): SparkResearchLogoState {
    if (errorText != null || activityEvents.any { it.status == ExecutionStatus.FAILED }) {
        return SparkResearchLogoState.ERROR
    }
    if (!isStreaming) {
        return SparkResearchLogoState.COMPLETED
    }
    val latestRunning = activityEvents.lastOrNull { it.status == ExecutionStatus.RUNNING }
        ?: activityEvents.lastOrNull()
    val agent = latestRunning?.agentName.orEmpty()
    return when {
        isSearchingWeb || agent in listOf("SearchAgent", "BrowserAgent", "ResearchPlanner") ->
            SparkResearchLogoState.RESEARCH
        agent in listOf("ExtractionAgent", "ComparisonAgent", "VisionService", "DataAnalysisService", "FinalResponseAgent") ->
            SparkResearchLogoState.PROCESSING
        else -> SparkResearchLogoState.THINKING
    }
}

/**
 * Maps internal backend agent identifiers to clean, user-facing multi-agent names.
 */
private fun formatAgentDisplayName(agentName: String): String {
    return when (agentName) {
        "IntentRouter" -> "Intent Router"
        "ResearchPlanner" -> "Planner Agent"
        "SearchAgent" -> "Search Agent"
        "BrowserAgent" -> "Browser Agent"
        "ExtractionAgent" -> "Extraction Agent"
        "ComparisonAgent" -> "Comparison Agent"
        "VisionService" -> "Vision Agent"
        "DataAnalysisService" -> "Analytics Agent"
        "FinalResponseAgent" -> "Synthesis Agent"
        "ResearchSandbox" -> "Research Sandbox"
        else -> agentName.replace(Regex("([a-z])([A-Z])"), "$1 $2")
    }
}

/**
 * Aggregated status of a single participating agent in the Research Team display.
 */
data class AgentTeamMemberStatus(
    val agentId: String,
    val displayName: String,
    val latestOperation: String,
    val status: ExecutionStatus
)

/**
 * Computes the real multi-agent team summary from actual [ActivityEvent] records.
 */
fun buildResearchTeamStatuses(events: List<ActivityEvent>): List<AgentTeamMemberStatus> {
    if (events.isEmpty()) return emptyList()
    val map = LinkedHashMap<String, AgentTeamMemberStatus>()
    events.forEach { ev ->
        map[ev.agentName] = AgentTeamMemberStatus(
            agentId = ev.agentName,
            displayName = formatAgentDisplayName(ev.agentName),
            latestOperation = ev.operation,
            status = ev.status
        )
    }
    return map.values.toList()
}

/**
 * Checks if Android system Animator duration scale is zero (Reduce Motion enabled).
 */
@Composable
fun rememberReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Opens a URL in a Chrome Custom Tab (with safe fallback to ACTION_VIEW).
 */
fun openUrlInChromeCustomTab(context: Context, rawUrl: String) {
    val clean = rawUrl.trim()
    if (clean.isBlank()) return
    val uri = try {
        val parsed = Uri.parse(clean)
        if (parsed.scheme.isNullOrBlank()) Uri.parse("https://$clean") else parsed
    } catch (_: Exception) {
        return
    }
    try {
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        customTabsIntent.launchUrl(context, uri)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

/**
 * STEP 2 & STEP 4 — UNIFIED CLAUDE-STYLE ACTIVITY UI
 *
 * - 2A. Inline status while running (before first answer token arrives):
 *   Directly under "Spark AI", renders one row: 20dp Spark mark with slow breathing glow +
 *   1 line of text (15sp, #111111) with a left-to-right gradient-shimmer sweep (~1.6s loop,
 *   drawn inside drawWithContent, zero per-frame recomposition). Cross-fades + slides 8dp on
 *   step change. Static when Reduce Motion is on.
 *
 * - 2B. Collapsed row (as soon as the first answer token arrives and after completion):
 *   Single compact row above the answer:
 *     Checked latest Android Studio  ›
 *     7 steps · 5 sources
 *   No border, no pill, no box. Subtle press highlight (#F5F5F7), min 44dp touch target,
 *   title 14sp semibold #111111, secondary 13sp #737780.
 *   Hidden completely if no tools/search/plugins/code were used.
 *
 * - 2C. "Summary" bottom sheet (on tap of collapsed row):
 *   Modal bottom sheet (~85% height), 28dp top corners, grabber, X close at left, centered bold
 *   title "Summary", vertical timeline with 12dp dots + 1dp #E5E5EA vertical line, domain chips
 *   with Coil favicon + globe fallback opening Chrome Custom Tab, expandable code steps with
 *   Copy button, plugin steps with plugin icon + plain text, memory steps with pencil icon,
 *   final "Answer ready" row, and bottom "Sources" list.
 */
@Composable
fun LiveResearchActivityPanel(
    isStreaming: Boolean,
    isSearchingWeb: Boolean,
    thinkingStageText: String?,
    userQueryHint: String?,
    webSearchQueries: List<String>,
    activityEvents: List<ActivityEvent>,
    errorText: String?,
    modifier: Modifier = Modifier,
    hasAnswerText: Boolean = !isStreaming,
    userPrompt: String = userQueryHint.orEmpty(),
    groundingSources: List<WebSourceChip> = emptyList(),
    activitySummaryTitle: String? = null,
    persistedActivitySummary: CompactRunActivitySummary? = null,
    visualEvidence: List<com.example.data.engine.ResearchVisualEvidence> = emptyList(),
    visualCapabilityNotice: String? = null
) {
    var showSummarySheet by rememberSaveable { mutableStateOf(false) }

    val summary = remember(
        userPrompt,
        userQueryHint,
        activityEvents,
        groundingSources,
        isStreaming,
        hasAnswerText,
        errorText,
        activitySummaryTitle,
        persistedActivitySummary
    ) {
        val base = if (activityEvents.isNotEmpty() || groundingSources.isNotEmpty() || isStreaming) {
            ActivityHumanizer.buildSummary(
                events = activityEvents,
                sources = groundingSources.map { src ->
                    SourceDomainChip(
                        url = src.uri,
                        title = src.title,
                        domain = src.domain
                    )
                },
                isStreaming = isStreaming,
                hasAnswerStarted = hasAnswerText,
                customTitle = activitySummaryTitle ?: persistedActivitySummary?.title,
                userQueryHint = userPrompt.ifBlank { userQueryHint.orEmpty() },
                errorMessage = errorText
            )
        } else {
            persistedActivitySummary ?: CompactRunActivitySummary(
                title = activitySummaryTitle ?: "Looked into your request",
                secondaryLine = "",
                inlineRunningText = "Thinking",
                steps = emptyList(),
                sources = emptyList()
            )
        }
        if (!activitySummaryTitle.isNullOrBlank()) {
            base.copy(title = activitySummaryTitle)
        } else {
            base
        }
    }

    val context = LocalContext.current
    val hasWebResearchActivity = isSearchingWeb ||
        webSearchQueries.isNotEmpty() ||
        groundingSources.isNotEmpty() ||
        visualEvidence.isNotEmpty()
    if (hasWebResearchActivity) {
        val syntheticResearchMessage = remember(
            isStreaming,
            isSearchingWeb,
            webSearchQueries,
            groundingSources,
            activityEvents,
            errorText,
            userPrompt,
            visualEvidence,
            visualCapabilityNotice
        ) {
            ChatMessage(
                id = "research_${userPrompt.hashCode()}_${webSearchQueries.firstOrNull().orEmpty().hashCode()}",
                text = "",
                isUser = false,
                isStreaming = isStreaming,
                isSearchingWeb = isSearchingWeb,
                webSearchQueries = webSearchQueries,
                groundingSources = groundingSources,
                activityEvents = activityEvents,
                errorText = errorText,
                visualEvidence = visualEvidence,
                visualCapabilityNotice = visualCapabilityNotice
            )
        }
        com.example.ui.components.SparkUnifiedResearchActivitySurface(
            message = syntheticResearchMessage,
            isLiveGenerating = isStreaming,
            onOpenUrl = { url ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    context.startActivity(intent)
                }
            },
            modifier = modifier
        )
        return
    }

    val isInlineRunningPhase = isStreaming && !hasAnswerText && errorText == null

    if (isInlineRunningPhase) {
        val liveLine = remember(summary.inlineRunningText, summary.steps, thinkingStageText, isSearchingWeb) {
            when {
                !summary.inlineRunningText.isNullOrBlank() -> summary.inlineRunningText
                !thinkingStageText.isNullOrBlank() -> ActivityHumanizer.sanitizeUserFacingStepText(thinkingStageText).ifBlank { "Thinking" }
                isSearchingWeb -> "Searching the web"
                else -> "Thinking"
            }
        }
        ClaudeStyleInlineRunningStatus(
            statusText = liveLine,
            onClick = if (summary.hasMeaningfulWork) {
                { showSummarySheet = true }
            } else {
                null
            },
            modifier = modifier
        )
    } else if (summary.hasMeaningfulWork) {
        val subtitleText = remember(summary, isStreaming) {
            val raw = if (isStreaming) {
                summary.steps.lastOrNull()?.primaryText ?: summary.secondaryLine
            } else {
                summary.secondaryLine
            }
            if (raw.trim().startsWith("0 step", ignoreCase = true) || summary.steps.isEmpty() && raw.contains("0 step", ignoreCase = true)) {
                ""
            } else {
                raw
            }
        }
        val cleanSourceCount = remember(summary.sources) {
            com.example.data.chat.output.SparkSourceFilter.cleanAndDedupe(
                summary.sources.map {
                    com.example.data.chat.output.RawSourceInput(
                        title = it.title,
                        url = it.url,
                        snippet = ""
                    )
                }
            ).size
        }
        val cleanTitle = remember(summary.title, cleanSourceCount) {
            if (summary.title.startsWith("Researched ", ignoreCase = true) && cleanSourceCount > 0) {
                "Searched the web · $cleanSourceCount ${if (cleanSourceCount == 1) "source" else "sources"}"
            } else if (summary.title.startsWith("Researched ", ignoreCase = true)) {
                "Searched the web"
            } else {
                summary.title
            }
        }
        ClaudeStyleCollapsedActivityRow(
            title = cleanTitle,
            subtitle = subtitleText,
            stepCount = summary.steps.size,
            sourceCount = cleanSourceCount,
            onClick = { showSummarySheet = true },
            modifier = modifier
        )
    }

    if (showSummarySheet && summary.hasMeaningfulWork) {
        ClaudeStyleActivitySummarySheet(
            summary = summary,
            isStreaming = isStreaming,
            onDismiss = { showSummarySheet = false }
        )
    }
}

/**
 * 2A. Inline status while running:
 * Directly under "Spark AI", renders one row: the 20dp Spark mark with a slow breathing glow +
 * 1 line of text (15sp, #111111) with a left-to-right gradient-shimmer sweep (~1.6s loop,
 * drawn inside drawWithContent, zero per-frame recomposition). Cross-fades + slides 8dp on step change.
 * Static when Reduce Motion is on.
 */
@Composable
fun ClaudeStyleInlineRunningStatus(
    statusText: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val reduceMotion = rememberReduceMotionEnabled()
    val cleanStatus = remember(statusText) {
        ActivityHumanizer.sanitizeUserFacingStepText(statusText).ifBlank { "Thinking" }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "claude_inline_shimmer")
    val shimmerProgressState = infiniteTransition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_sweep_progress"
    )
    val glowAlphaState = infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "spark_breathing_glow"
    )

    val baseTextColor = if (tokens.isDark) Color(0xFFF8FAFC) else Color(0xFF111111)
    val shimmerHighlightColor = if (tokens.isDark) Color(0xFF94A3B8) else Color(0xFF8E939E)
    val sparkBlue = Color(0xFF007AFF)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(vertical = 4.dp)
            .semantics {
                contentDescription = "Spark AI status: $cleanStatus"
            }
            .testTag("claude_inline_running_status"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 20dp Spark mark with slow breathing glow
        Box(
            modifier = Modifier
                .size(20.dp)
                .drawWithContent {
                    val alpha = if (reduceMotion) 0.35f else glowAlphaState.value
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                sparkBlue.copy(alpha = alpha * 0.55f),
                                sparkBlue.copy(alpha = 0f)
                            ),
                            center = center,
                            radius = size.minDimension * 0.72f
                        ),
                        radius = size.minDimension * 0.72f,
                        center = center
                    )
                    drawContent()
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(15.dp)) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val outerR = w * 0.48f
                val innerR = w * 0.16f
                val starPath = Path().apply {
                    for (i in 0 until 8) {
                        val angle = (i * 45.0 - 90.0) * (Math.PI / 180.0)
                        val r = if (i % 2 == 0) outerR else innerR
                        val x = cx + (r * cos(angle)).toFloat()
                        val y = cy + (r * sin(angle)).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                drawPath(
                    path = starPath,
                    color = sparkBlue
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (reduceMotion) {
            Text(
                text = cleanStatus,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = baseTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            AnimatedContent(
                targetState = cleanStatus,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) +
                        slideInVertically(animationSpec = tween(220)) { 8 }) togetherWith
                        (fadeOut(animationSpec = tween(160)) +
                            slideOutVertically(animationSpec = tween(160)) { -8 })
                },
                label = "inline_step_crossfade"
            ) { stepLine ->
                Text(
                    text = stepLine,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = baseTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            val progress = shimmerProgressState.value
                            val bandWidth = size.width.coerceAtLeast(120f) * 0.45f
                            val startX = (size.width + bandWidth * 2f) * progress - bandWidth
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        baseTextColor,
                                        shimmerHighlightColor.copy(alpha = 0.38f),
                                        baseTextColor
                                    ),
                                    start = Offset(startX, 0f),
                                    end = Offset(startX + bandWidth, 0f)
                                ),
                                blendMode = BlendMode.SrcIn
                            )
                        }
                )
            }
        }
    }
}

/**
 * 2B. Collapsed row (while streaming once first answer token arrives, and after completion):
 * Single compact row above the answer:
 *   Checked latest Android Studio  ›
 *   7 steps · 5 sources
 * No border, no pill, no box. Subtle press highlight (#F5F5F7), min 44dp touch target,
 * title 14sp semibold #111111, secondary 13sp #737780.
 */
@Composable
fun ClaudeStyleCollapsedActivityRow(
    title: String,
    subtitle: String,
    stepCount: Int,
    sourceCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressBg = when {
        !isPressed -> Color.Transparent
        tokens.isDark -> Color(0xFF1E2433)
        else -> Color(0xFFF5F5F7)
    }
    val titleColor = if (tokens.isDark) Color(0xFFF8FAFC) else Color(0xFF111111)
    val subtitleColor = if (tokens.isDark) Color(0xFF94A3B8) else Color(0xFF737780)

    val a11yDescription = remember(title, stepCount, sourceCount) {
        buildString {
            append(title)
            if (stepCount > 0) append(", $stepCount ${if (stepCount == 1) "step" else "steps"}")
            if (sourceCount > 0) append(", $sourceCount ${if (sourceCount == 1) "source" else "sources"}")
            append(". Double tap to open activity summary.")
        }
    }

    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(pressBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .semantics {
                role = Role.Button
                contentDescription = a11yDescription
            }
            .testTag("claude_collapsed_activity_row"),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = subtitleColor,
                modifier = Modifier.size(16.dp)
            )
        }
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 2C. "Summary" bottom sheet (on tap of collapsed row):
 * Modal bottom sheet (~85% height), 28dp top corners, grabber, X close at left, centered bold title "Summary".
 * Vertical timeline: 12dp dot per step (grey for done, Spark Blue #007AFF pulsing for active, red outline for error)
 * connected by a 1dp #E5E5EA vertical line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClaudeStyleActivitySummarySheet(
    summary: CompactRunActivitySummary,
    isStreaming: Boolean,
    onDismiss: () -> Unit,
    answerText: String = "",
    initialTab: Int = 0,
    highlightedSourceIndex: Int? = null
) {
    val context = LocalContext.current
    val chatOutputV1 = com.example.util.UiPrefs.stateFlow.collectAsState().value.chatOutputV1Enabled
    if (chatOutputV1) {
        val cleanedSources = remember(summary.sources) {
            com.example.data.chat.output.SparkSourceFilter.cleanAndDedupe(
                summary.sources.map {
                    com.example.data.chat.output.RawSourceInput(
                        title = it.title,
                        url = it.url,
                        snippet = ""
                    )
                }
            )
        }
        com.example.ui.screens.main.output.SparkSourcesAndSummarySheetV2(
            title = if (summary.title.startsWith("Researched ", ignoreCase = true)) {
                "Searched the web"
            } else {
                summary.title
            },
            answerText = answerText,
            steps = summary.steps,
            sources = cleanedSources,
            initialTab = initialTab,
            highlightedSourceIndex = highlightedSourceIndex,
            onDismiss = onDismiss,
            onOpenUrl = { url -> openUrlInChromeCustomTab(context, url) }
        )
        return
    }
    val tokens = LocalSparkTokens.current
    val reduceMotion = rememberReduceMotionEnabled()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()

    val sheetBg = if (tokens.isDark) Color(0xFF11141C) else Color(0xFFFFFFFF)
    val secondarySurface = if (tokens.isDark) Color(0xFF1B202C) else Color(0xFFF5F5F7)
    val primaryText = if (tokens.isDark) Color(0xFFF8FAFC) else Color(0xFF111111)
    val secondaryText = if (tokens.isDark) Color(0xFF94A3B8) else Color(0xFF737780)
    val borderColor = if (tokens.isDark) Color(0xFF2A3142) else Color(0xFFE5E5EA)

    // Auto-scroll while live unless user has scrolled up
    LaunchedEffect(summary.steps.size, isStreaming) {
        if (isStreaming && summary.steps.isNotEmpty() && !listState.isScrollInProgress) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= (summary.steps.size - 3).coerceAtLeast(0)) {
                listState.animateScrollToItem(summary.steps.size - 1)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetBg,
        dragHandle = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (tokens.isDark) Color(0xFF3A4256) else Color(0xFFD1D1D6))
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .testTag("claude_summary_bottom_sheet")
        ) {
            // Header: X close at left, centered bold title "Summary"
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.CenterStart)
                        .clip(CircleShape)
                        .background(secondarySurface)
                        .clickable(onClick = onDismiss)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Close Summary"
                        }
                        .testTag("summary_sheet_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Summary",
                        tint = primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Summary",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = primaryText
                    )
                    if (!summary.connectedAccountEmail.isNullOrBlank()) {
                        Text(
                            text = summary.connectedAccountEmail,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            color = secondaryText
                        )
                    }
                }
            }

            HorizontalDivider(color = borderColor, thickness = 0.75.dp)

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
            ) {
                itemsIndexed(
                    items = summary.steps,
                    key = { index, step -> "${step.id}_$index" }
                ) { index, step ->
                    val isLastTimelineItem = index == summary.steps.lastIndex
                    ClaudeTimelineStepRow(
                        step = step,
                        showBottomLine = !isLastTimelineItem,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        secondarySurface = secondarySurface,
                        borderColor = borderColor,
                        reduceMotion = reduceMotion,
                        onOpenUrl = { url -> openUrlInChromeCustomTab(context, url) }
                    )
                }

                // Bottom "Sources" list (title + domain) for every cited page
                if (summary.sources.isNotEmpty()) {
                    item(key = "summary_sources_header") {
                        Spacer(modifier = Modifier.height(24.dp))
                        HorizontalDivider(color = borderColor, thickness = 0.75.dp)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Sources",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = secondaryText,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }

                    itemsIndexed(
                        items = summary.sources,
                        key = { idx, src -> "source_${idx}_${src.url}" }
                    ) { _, source ->
                        SummarySourceListRow(
                            source = source,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            secondarySurface = secondarySurface,
                            borderColor = borderColor,
                            onClick = { openUrlInChromeCustomTab(context, source.url) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ClaudeTimelineStepRow(
    step: HumanizedTimelineStep,
    showBottomLine: Boolean,
    primaryText: Color,
    secondaryText: Color,
    secondarySurface: Color,
    borderColor: Color,
    reduceMotion: Boolean,
    onOpenUrl: (String) -> Unit
) {
    val context = LocalContext.current
    var codeExpanded by rememberSaveable(step.id) { mutableStateOf(false) }
    val sparkBlue = Color(0xFF007AFF)
    val errorRed = Color(0xFFEF4444)

    val infiniteTransition = rememberInfiniteTransition(label = "timeline_dot_pulse")
    val activePulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "active_dot_alpha"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left timeline column: 12dp dot + 1dp #E5E5EA vertical line
        Column(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(5.dp))
            if (step.kind == HumanizedStepKind.ANSWER_READY) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(secondarySurface)
                        .border(1.dp, borderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Answer ready",
                        tint = primaryText,
                        modifier = Modifier.size(10.dp)
                    )
                }
            } else {
                when (step.dotState) {
                    HumanizedStepDotState.ERROR -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .border(2.dp, errorRed, CircleShape)
                        )
                    }
                    HumanizedStepDotState.ACTIVE -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .graphicsLayer {
                                    alpha = if (reduceMotion) 1f else activePulseAlpha
                                }
                                .background(sparkBlue)
                        )
                    }
                    HumanizedStepDotState.DONE -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFC7C7CC))
                        )
                    }
                }
            }

            if (showBottomLine) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .weight(1f)
                        .padding(vertical = 4.dp)
                        .background(borderColor)
                )
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Right step content column
        var memoryUndone by rememberSaveable(step.id) { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step.kind == HumanizedStepKind.PLUGIN) {
                    val iconKey = remember(step.pluginId, step.pluginName) {
                        val combined = "${step.pluginId.orEmpty()} ${step.pluginName.orEmpty()}".lowercase(Locale.US)
                        when {
                            combined.contains("gmail") || combined.contains("mail") -> "gmail"
                            combined.contains("calendar") -> "calendar"
                            combined.contains("drive") -> "drive"
                            combined.contains("github") -> "github"
                            else -> "spark_connector"
                        }
                    }
                    AuthenticPluginBrandIcon(
                        iconKey = iconKey,
                        size = 20.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else if (step.kind == HumanizedStepKind.MEMORY) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Text(
                    text = if (memoryUndone) "Removed from memory" else step.primaryText,
                    fontFamily = InterFont,
                    fontWeight = if (step.kind == HumanizedStepKind.ANSWER_READY) FontWeight.Medium else FontWeight.Normal,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = primaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (step.kind == HumanizedStepKind.MEMORY && !step.memoryId.isNullOrBlank() && !memoryUndone) {
                    Text(
                        text = "Undo",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = sparkBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                com.example.data.memory.SparkMemoryEngine.deleteMemory(
                                    context = context,
                                    memoryId = step.memoryId,
                                    allowGuestOverrideForTests = true
                                )
                                memoryUndone = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .semantics {
                                role = Role.Button
                                contentDescription = "Undo memory save"
                            }
                    )
                }
            }

            if (!step.secondaryText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = step.secondaryText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = secondaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Search / read steps: horizontal domain chips with favicon via Coil + globe fallback
            if (step.sourceChips.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    step.sourceChips.forEach { chip ->
                        DomainSourceChip(
                            chip = chip,
                            primaryText = primaryText,
                            secondarySurface = secondarySurface,
                            borderColor = borderColor,
                            onClick = { onOpenUrl(chip.url) }
                        )
                    }
                }
            }

            // Code steps: compact monospaced preview expanding on tap to full code + stdout/stderr + Copy button
            if (!step.codeSnippet.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                val fullCode = step.codeSnippet
                val previewLines = remember(fullCode) {
                    fullCode.lines().take(3).joinToString("\n")
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(secondarySurface)
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                        .clickable { codeExpanded = !codeExpanded }
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (codeExpanded) "Python · Tap to collapse" else "Python · Tap to expand",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = secondaryText
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Python code", fullCode))
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy code",
                                tint = secondaryText,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Copy",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = secondaryText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (codeExpanded) fullCode else previewLines,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = primaryText
                    )
                    if (codeExpanded && !step.codeOutput.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = borderColor, thickness = 0.75.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = step.codeOutput,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = primaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DomainSourceChip(
    chip: SourceDomainChip,
    primaryText: Color,
    secondarySurface: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    val cleanDomain = remember(chip.domain, chip.url) {
        ActivityHumanizer.extractCleanDomain(chip.domain.ifBlank { chip.url })
            .ifBlank { chip.domain.ifBlank { "web" } }
    }
    val faviconUrl = remember(cleanDomain) {
        "https://www.google.com/s2/favicons?domain=${Uri.encode(cleanDomain)}&sz=64"
    }

    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(secondarySurface)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .semantics {
                role = Role.Button
                contentDescription = "Open source $cleanDomain"
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        SubcomposeAsyncImage(
            model = faviconUrl,
            contentDescription = null,
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape),
            error = {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    tint = primaryText.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
            },
            loading = {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    tint = primaryText.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp)
                )
            }
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = cleanDomain,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp,
            color = primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp)
        )
    }
}

@Composable
private fun SummarySourceListRow(
    source: SourceDomainChip,
    primaryText: Color,
    secondaryText: Color,
    secondarySurface: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    val cleanDomain = remember(source.domain, source.url) {
        ActivityHumanizer.extractCleanDomain(source.domain.ifBlank { source.url })
            .ifBlank { source.domain.ifBlank { "web" } }
    }
    val faviconUrl = remember(cleanDomain) {
        "https://www.google.com/s2/favicons?domain=${Uri.encode(cleanDomain)}&sz=64"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(secondarySurface)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics {
                role = Role.Button
                contentDescription = "${source.title}, $cleanDomain"
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        SubcomposeAsyncImage(
            model = faviconUrl,
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape),
            error = {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.title.ifBlank { cleanDomain },
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = cleanDomain,
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = secondaryText,
            modifier = Modifier.size(15.dp)
        )
    }
}
