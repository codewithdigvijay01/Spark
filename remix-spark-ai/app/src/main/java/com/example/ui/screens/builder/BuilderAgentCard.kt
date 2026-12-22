package com.example.ui.screens.builder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.builder.AutoFixTimelineItemUiState
import com.example.data.builder.BuildActivityUiState
import com.example.data.builder.BuildStepState
import com.example.data.builder.BuilderFileOp
import com.example.data.builder.CommandActivityUiState
import com.example.data.builder.FileActivityUiState
import com.example.data.builder.RunTaskUiState
import com.example.data.builder.RunUiState
import com.example.ui.components.SparkBuilderMark
import com.example.ui.components.SparkPremiumIcon
import com.example.ui.components.SparkPremiumIconType
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * PART B: AGENT CARD (one per turn, collapsible)
 * Light theme, zero blur on the thread, respects Reduce Motion, 60fps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuilderAgentTurnItem(
    runState: RunUiState,
    onOpenFileInFiles: (String) -> Unit,
    onOpenPreview: () -> Unit,
    onFixWithSpark: (String) -> Unit,
    onRetryRun: () -> Unit,
    onStopRun: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduceMotion = rememberIsReduceMotion()

    var isCardExpanded by rememberSaveable(runState.runId) { mutableStateOf(true) }
    var isThinkingExpanded by rememberSaveable(runState.runId) { mutableStateOf(false) }
    val expandedCommandIds = remember(runState.runId) { mutableStateMapOf<String, Boolean>() }
    var isBuildLogExpanded by rememberSaveable(runState.runId) { mutableStateOf(false) }

    // Live timer while runState.isRunning
    var liveElapsedMs by remember(runState.runId, runState.elapsedMs) {
        mutableLongStateOf(runState.elapsedMs)
    }
    LaunchedEffect(runState.isRunning, runState.startedAtMs) {
        if (runState.isRunning && runState.startedAtMs > 0L) {
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - runState.startedAtMs).coerceAtLeast(100L)
                delay(100L)
            }
        } else if (runState.elapsedMs > 0L) {
            liveElapsedMs = runState.elapsedMs
        }
    }

    val formattedTimer = remember(liveElapsedMs) {
        formatDurationSeconds(liveElapsedMs)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("builder_agent_turn_${runState.runId}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Turn author header: Spark Builder mark + label + optional switched model badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SparkBuilderMark(size = 22.dp)
            Text(
                text = "Spark Agent",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = BuilderTextPrimary
            )
            if (runState.switchedModelNotice != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFEF3C7))
                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .testTag("agent_switched_model_badge")
                ) {
                    Text(
                        text = runState.switchedModelNotice,
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = Color(0xFFB45309),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Streamed conversational message delta (if any)
        if (runState.messageMarkdown.isNotBlank()) {
            MarkdownTextContent(
                markdown = runState.messageMarkdown,
                isStreaming = runState.isRunning,
                isLightTheme = true
            )
        }

        // ====================================================================
        // COLLAPSIBLE AGENT CARD (Light theme, crisp 1dp border, no blur)
        // ====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(22.dp),
                    ambientColor = Color.Black.copy(alpha = 0.05f)
                )
                .clip(RoundedCornerShape(22.dp))
                .background(BuilderCardBg)
                .border(1.dp, BuilderBorder, RoundedCornerShape(22.dp))
                .animateContentSize(
                    animationSpec = if (isReduceMotion) {
                        tween(0)
                    } else {
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    }
                )
                .testTag("builder_agent_card")
        ) {
            // 1. HEADER: status icon, title ("Planning", "Building your site", "Ready", or "Reconnecting..."),
            //    live timer, model badge ("Pro - High"), progress ring, and collapse chevron.
            AgentCardHeader(
                runState = runState,
                formattedTimer = formattedTimer,
                isExpanded = isCardExpanded,
                isReduceMotion = isReduceMotion,
                onToggleExpand = {
                    SparkHaptics.tick(context)
                    isCardExpanded = !isCardExpanded
                },
                onStopRun = {
                    SparkHaptics.tick(context)
                    onStopRun()
                }
            )

            // 2. STATS ROW: elapsed, tokens/sec, files count
            AgentStatsRow(
                elapsedText = formattedTimer,
                tokensPerSec = runState.tokensPerSec,
                filesCount = runState.filesCount
            )

            // Collapsible body
            AnimatedVisibility(
                visible = isCardExpanded,
                enter = if (isReduceMotion) fadeIn(tween(0)) else expandVertically() + fadeIn(),
                exit = if (isReduceMotion) fadeOut(tween(0)) else shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 3. THINKING: collapsed one-line shimmer; tap expands the reasoning text
                    if (runState.thinkingText.isNotBlank() || runState.isThinkingActive) {
                        AgentThinkingSection(
                            thinkingText = runState.thinkingText,
                            isThinkingActive = runState.isThinkingActive,
                            isExpanded = isThinkingExpanded,
                            isReduceMotion = isReduceMotion,
                            onToggle = {
                                SparkHaptics.tick(context)
                                isThinkingExpanded = !isThinkingExpanded
                            }
                        )
                    }

                    // 4. PLAN CHECKLIST + NESTED LIVE ACTIVITY UNDER TASKS
                    if (runState.tasks.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_plan_checklist"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            runState.tasks.forEach { task ->
                                val taskFiles = remember(runState.fileActivities, task.id) {
                                    runState.fileActivities.filter { it.taskId == task.id }
                                }
                                val taskCommands = remember(runState.commandActivities, task.id) {
                                    runState.commandActivities.filter { it.taskId == task.id }
                                }
                                val taskBuild = remember(runState.buildActivity, task.id) {
                                    runState.buildActivity?.takeIf { it.taskId == task.id }
                                }
                                val taskAutoFix = remember(runState.autoFixItems, task.id) {
                                    if (task.id == "task_build_verify") runState.autoFixItems else emptyList()
                                }

                                AgentPlanTaskBlock(
                                    task = task,
                                    files = taskFiles,
                                    commands = taskCommands,
                                    buildActivity = taskBuild,
                                    autoFixItems = taskAutoFix,
                                    expandedCommandIds = expandedCommandIds,
                                    isBuildLogExpanded = isBuildLogExpanded,
                                    onToggleBuildLog = {
                                        SparkHaptics.tick(context)
                                        isBuildLogExpanded = !isBuildLogExpanded
                                    },
                                    onOpenFileInFiles = onOpenFileInFiles,
                                    isReduceMotion = isReduceMotion
                                )
                            }
                        }
                    }

                    // Unassigned file/command/build activities (if any emitted without a taskId)
                    val orphanFiles = remember(runState.fileActivities, runState.tasks) {
                        val knownIds = runState.tasks.map { it.id }.toSet()
                        runState.fileActivities.filter { it.taskId == null || !knownIds.contains(it.taskId) }
                    }
                    if (orphanFiles.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            orphanFiles.forEach { file ->
                                AgentFileActivityRow(
                                    file = file,
                                    isReduceMotion = isReduceMotion,
                                    onClick = { onOpenFileInFiles(file.path) }
                                )
                            }
                        }
                    }

                    // 5. FAILED TASK / BUILD ERROR BANNER: error text and buttons "Fix with Spark" and "Retry"
                    if (runState.errorMessage != null && !runState.isRunning) {
                        AgentFailedTaskBanner(
                            errorText = runState.errorMessage,
                            onFixWithSpark = {
                                SparkHaptics.tick(context)
                                onFixWithSpark(runState.errorMessage)
                            },
                            onRetry = {
                                SparkHaptics.tick(context)
                                onRetryRun()
                            }
                        )
                    }

                    // 6. RESULT: "Preview ready" card with a Preview button
                    if (runState.previewUrl != null && !runState.isRunning && runState.errorMessage == null) {
                        AgentPreviewReadyCard(
                            checkpointLabel = runState.checkpointLabel,
                            onOpenPreview = {
                                SparkHaptics.tick(context)
                                onOpenPreview()
                            }
                        )
                    }
                }
            }
        }

        // 7. SUMMARY: markdown "What I built" (sections, features, file count)
        if (!runState.summaryMarkdown.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(18.dp))
                    .padding(14.dp)
                    .testTag("agent_summary_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MarkdownTextContent(
                    markdown = runState.summaryMarkdown,
                    isStreaming = false,
                    isLightTheme = true
                )
            }
        }

        // 8. SUGGESTIONS CHIPS ("Add dark mode", "Add contact form", etc.)
        if (runState.suggestions.isNotEmpty() && !runState.isRunning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("agent_suggestions_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                runState.suggestions.forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BuilderCardBg)
                            .border(1.dp, BuilderBorder, RoundedCornerShape(50))
                            .clickable {
                                SparkHaptics.tick(context)
                                onSelectSuggestion(suggestion)
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("agent_suggestion_chip_${suggestion.lowercase().replace(' ', '_')}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SparkPremiumIcon(
                            type = SparkPremiumIconType.WAND,
                            size = 13.dp,
                            primaryColor = BuilderAccentBlue
                        )
                        Text(
                            text = suggestion,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = BuilderTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentCardHeader(
    runState: RunUiState,
    formattedTimer: String,
    isExpanded: Boolean,
    isReduceMotion: Boolean,
    onToggleExpand: () -> Unit,
    onStopRun: () -> Unit
) {
    val displayTitle = when {
        runState.isReconnecting -> "Reconnecting..."
        runState.isCancelled -> "Stopped"
        else -> runState.headerTitle
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("agent_card_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Status Icon + Progress Ring combined
        AgentProgressRingStatusIcon(
            runState = runState,
            isReduceMotion = isReduceMotion
        )

        // Title + Live Timer
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = displayTitle,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = when {
                        runState.isReconnecting -> Color(0xFFD97706)
                        runState.errorMessage != null && !runState.isRunning -> BuilderDanger
                        runState.isCompleted -> BuilderTextPrimary
                        else -> BuilderTextPrimary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "· $formattedTimer",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = BuilderTextSecondary,
                    maxLines = 1
                )
            }
        }

        // Model Badge ("Pro - High")
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFEFF6FF))
                .border(1.dp, BuilderAccentBlue.copy(alpha = 0.30f), RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 4.dp)
                .testTag("agent_card_model_badge")
        ) {
            Text(
                text = runState.modelBadge,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = BuilderAccentBlue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Stop button inside header while running
        if (runState.isRunning) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(BuilderDanger.copy(alpha = 0.12f))
                    .border(1.dp, BuilderDanger.copy(alpha = 0.30f), CircleShape)
                    .clickable(onClick = onStopRun)
                    .testTag("agent_card_stop_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = "Stop run",
                    tint = BuilderDanger,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Collapse chevron
        Icon(
            imageVector = if (isExpanded) {
                Icons.Default.KeyboardArrowDown
            } else {
                Icons.AutoMirrored.Filled.KeyboardArrowRight
            },
            contentDescription = if (isExpanded) "Collapse agent card" else "Expand agent card",
            tint = BuilderTextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun AgentProgressRingStatusIcon(
    runState: RunUiState,
    isReduceMotion: Boolean
) {
    val animatedProgress by animateFloatAsState(
        targetValue = runState.progressFraction,
        animationSpec = if (isReduceMotion) tween(0) else tween(350, easing = FastOutSlowInEasing),
        label = "agent_progress_ring"
    )

    val spinAngle = if (runState.isRunning && !isReduceMotion) {
        val transition = rememberInfiniteTransition(label = "ring_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing)
            ),
            label = "ring_spin_angle"
        )
        angle
    } else {
        0f
    }

    val ringColor = when {
        runState.isReconnecting -> Color(0xFFF59E0B)
        runState.errorMessage != null && !runState.isRunning -> BuilderDanger
        runState.isCompleted -> BuilderSuccess
        else -> BuilderAccentBlue
    }

    Box(
        modifier = Modifier
            .size(30.dp)
            .testTag("agent_card_progress_ring"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            val strokeWidth = 2.6.dp.toPx()
            drawArc(
                color = BuilderBorder,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f + (if (runState.isRunning) spinAngle * 0.15f else 0f),
                sweepAngle = (animatedProgress * 360f).coerceIn(18f, 360f),
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }

        when {
            runState.errorMessage != null && !runState.isRunning -> {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Error",
                    tint = BuilderDanger,
                    modifier = Modifier.size(14.dp)
                )
            }
            runState.isCompleted -> {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Ready",
                    tint = BuilderSuccess,
                    modifier = Modifier.size(14.dp)
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(ringColor)
                )
            }
        }
    }
}

@Composable
private fun AgentStatsRow(
    elapsedText: String,
    tokensPerSec: Float,
    filesCount: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BuilderSurface.copy(alpha = 0.75f))
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .testTag("agent_card_stats_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        StatPillItem(label = "Elapsed", value = elapsedText)
        StatPillItem(
            label = "Speed",
            value = if (tokensPerSec > 0f) {
                String.format(Locale.US, "%.1f tok/s", tokensPerSec)
            } else {
                "— tok/s"
            }
        )
        StatPillItem(
            label = "Files",
            value = "$filesCount ${if (filesCount == 1) "file" else "files"}"
        )
    }
}

@Composable
private fun StatPillItem(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "$label:",
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = BuilderTextSecondary,
            maxLines = 1
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = BuilderTextPrimary,
            maxLines = 1
        )
    }
}

/**
 * PART B: Thinking: collapsed one-line shimmer; tap expands the reasoning text.
 */
@Composable
private fun AgentThinkingSection(
    thinkingText: String,
    isThinkingActive: Boolean,
    isExpanded: Boolean,
    isReduceMotion: Boolean,
    onToggle: () -> Unit
) {
    val shimmerFraction = if (isThinkingActive && !isReduceMotion) {
        val transition = rememberInfiniteTransition(label = "thinking_shimmer")
        val f by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "thinking_shimmer_x"
        )
        f
    } else {
        0f
    }

    val oneLinePreview = remember(thinkingText) {
        thinkingText
            .lineSequence()
            .map { it.trim() }
            .lastOrNull { it.isNotEmpty() }
            ?: "Reasoning about architecture and TypeScript types..."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isThinkingActive && !isReduceMotion) {
                    Brush.linearGradient(
                        colors = listOf(
                            BuilderSurface,
                            Color(0xFFEFF6FF),
                            BuilderSurface
                        ),
                        start = Offset(shimmerFraction * 600f - 200f, 0f),
                        end = Offset(shimmerFraction * 600f + 200f, 80f)
                    )
                } else {
                    Brush.linearGradient(listOf(BuilderSurface, BuilderSurface))
                }
            )
            .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("agent_thinking_box")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SparkPremiumIcon(
                type = SparkPremiumIconType.WAND,
                size = 14.dp,
                primaryColor = BuilderAccentViolet
            )
            Text(
                text = if (isThinkingActive) "Thinking · $oneLinePreview" else "Thought process · $oneLinePreview",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = BuilderTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (isExpanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = "Toggle reasoning text",
                tint = BuilderTextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }

        AnimatedVisibility(visible = isExpanded && thinkingText.isNotBlank()) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                HorizontalDivider(color = BuilderBorder, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = thinkingText.trim(),
                    fontFamily = PlusJakartaSans,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = BuilderTextPrimary
                )
            }
        }
    }
}

/**
 * PART B: Plan checklist task row + nested activity under the running/completed task:
 * - File rows + streaming 6-line mini code card with blinking caret
 * - Command rows + expandable 200-line monospace log
 * - Build row + expandable build log
 * - Auto-fix timeline item
 */
@Composable
private fun AgentPlanTaskBlock(
    task: RunTaskUiState,
    files: List<FileActivityUiState>,
    commands: List<CommandActivityUiState>,
    buildActivity: BuildActivityUiState?,
    autoFixItems: List<AutoFixTimelineItemUiState>,
    expandedCommandIds: MutableMap<String, Boolean>,
    isBuildLogExpanded: Boolean,
    onToggleBuildLog: () -> Unit,
    onOpenFileInFiles: (String) -> Unit,
    isReduceMotion: Boolean
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_task_row_${task.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Task checklist row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TaskStateIndicator(
                state = task.state,
                isReduceMotion = isReduceMotion
            )

            Text(
                text = task.title,
                fontFamily = PlusJakartaSans,
                fontWeight = when (task.state) {
                    BuildStepState.IN_PROGRESS -> FontWeight.Bold
                    BuildStepState.COMPLETED -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                },
                fontSize = 13.5.sp,
                color = when (task.state) {
                    BuildStepState.PENDING -> BuilderTextSecondary
                    BuildStepState.IN_PROGRESS -> BuilderAccentBlue
                    BuildStepState.COMPLETED -> BuilderTextPrimary
                    BuildStepState.FAILED -> BuilderDanger
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (task.durationMs != null && task.state == BuildStepState.COMPLETED) {
                Text(
                    text = formatDurationSeconds(task.durationMs),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = BuilderTextSecondary,
                    maxLines = 1
                )
            }
        }

        // Nested activity under the task (indented cleanly)
        val hasNestedActivity = files.isNotEmpty() ||
            commands.isNotEmpty() ||
            buildActivity != null ||
            autoFixItems.isNotEmpty()

        if (hasNestedActivity) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Command rows: "$ npm install framer-motion" with status; tap expands monospace log (max 200 lines)
                commands.forEach { cmd ->
                    val isCmdExpanded = expandedCommandIds[cmd.commandId] == true
                    AgentCommandActivityRow(
                        command = cmd,
                        isExpanded = isCmdExpanded,
                        isReduceMotion = isReduceMotion,
                        onToggleExpand = {
                            SparkHaptics.tick(context)
                            expandedCommandIds[cmd.commandId] = !isCmdExpanded
                        }
                    )
                }

                // File rows: icon, path, chip (Created / Edited / Deleted), "+84 -3", tap opens in Files.
                // While streaming, shows mini code card (last 6 lines scrolling, blinking caret).
                files.forEach { file ->
                    AgentFileActivityRow(
                        file = file,
                        isReduceMotion = isReduceMotion,
                        onClick = {
                            SparkHaptics.tick(context)
                            onOpenFileInFiles(file.path)
                        }
                    )
                }

                // Auto-fix timeline item ("Auto-fixing (1/2)...")
                autoFixItems.forEach { autoFix ->
                    AgentAutoFixRow(
                        autoFix = autoFix,
                        isReduceMotion = isReduceMotion
                    )
                }

                // Build row: "Building... 4.2s" with the log
                if (buildActivity != null) {
                    AgentBuildActivityRow(
                        build = buildActivity,
                        isExpanded = isBuildLogExpanded,
                        isReduceMotion = isReduceMotion,
                        onToggleExpand = onToggleBuildLog
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskStateIndicator(
    state: BuildStepState,
    isReduceMotion: Boolean
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            if (isReduceMotion) {
                fadeIn(tween(0)).togetherWith(fadeOut(tween(0)))
            } else {
                (scaleIn(spring(dampingRatio = 0.65f)) + fadeIn())
                    .togetherWith(scaleOut() + fadeOut())
            }
        },
        label = "task_state_indicator"
    ) { currentState ->
        when (currentState) {
            BuildStepState.PENDING -> {
                // Pending dot
                Box(
                    modifier = Modifier.size(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(BuilderBorder)
                    )
                }
            }

            BuildStepState.IN_PROGRESS -> {
                // Running spinner
                val angle = if (!isReduceMotion) {
                    val transition = rememberInfiniteTransition(label = "task_spinner")
                    val a by transition.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 750, easing = LinearEasing)
                        ),
                        label = "task_spinner_angle"
                    )
                    a
                } else {
                    45f
                }
                Canvas(
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = angle }
                ) {
                    drawArc(
                        color = BuilderBorder,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = BuilderAccentBlue,
                        startAngle = -90f,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            BuildStepState.COMPLETED -> {
                // Done check: self-drawing animated checkmark
                SelfDrawingCheckIcon(isReduceMotion = isReduceMotion)
            }

            BuildStepState.FAILED -> {
                // Failed cross
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(BuilderDanger),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Failed",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelfDrawingCheckIcon(
    isReduceMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val checkProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = if (isReduceMotion) tween(0) else tween(320, easing = FastOutSlowInEasing),
        label = "task_check_draw"
    )

    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(BuilderSuccess),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(11.dp)) {
            val w = size.width
            val h = size.height

            // 3 vertices of checkmark: (p0 -> p1 -> p2)
            val p0 = Offset(w * 0.16f, h * 0.52f)
            val p1 = Offset(w * 0.42f, h * 0.76f)
            val p2 = Offset(w * 0.84f, h * 0.26f)

            val dx1 = p1.x - p0.x
            val dy1 = p1.y - p0.y
            val len1 = kotlin.math.hypot(dx1, dy1)

            val dx2 = p2.x - p1.x
            val dy2 = p2.y - p1.y
            val len2 = kotlin.math.hypot(dx2, dy2)

            val totalLen = len1 + len2
            val currentLen = totalLen * checkProgress

            val path = Path()
            path.moveTo(p0.x, p0.y)

            if (currentLen <= len1) {
                val fraction1 = if (len1 > 0f) (currentLen / len1).coerceIn(0f, 1f) else 1f
                path.lineTo(p0.x + dx1 * fraction1, p0.y + dy1 * fraction1)
            } else {
                path.lineTo(p1.x, p1.y)
                val lenIn2 = currentLen - len1
                val fraction2 = if (len2 > 0f) (lenIn2 / len2).coerceIn(0f, 1f) else 1f
                path.lineTo(p1.x + dx2 * fraction2, p1.y + dy2 * fraction2)
            }

            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

/**
 * PART B: File rows: icon, path, chip (Created / Edited / Deleted), "+84 -3". Tap opens it in Files.
 * While a file streams, show a mini code card (last 6 lines scrolling, blinking caret).
 */
@Composable
private fun AgentFileActivityRow(
    file: FileActivityUiState,
    isReduceMotion: Boolean,
    onClick: () -> Unit
) {
    val opColor = when (file.op) {
        BuilderFileOp.CREATED -> BuilderSuccess
        BuilderFileOp.EDITED -> BuilderAccentBlue
        BuilderFileOp.DELETED -> BuilderDanger
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BuilderSurface)
            .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("agent_file_row_${file.path}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = BuilderTextSecondary,
                modifier = Modifier.size(15.dp)
            )

            Text(
                text = file.path,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            // Operation chip (Created / Edited / Deleted)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(opColor.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = file.op.chipLabel,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = opColor,
                    maxLines = 1
                )
            }

            // Diff stats "+84 -3"
            if (!file.isStreaming && (file.addedLines > 0 || file.removedLines > 0)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "+${file.addedLines}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = BuilderSuccess,
                        maxLines = 1
                    )
                    Text(
                        text = "-${file.removedLines}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = BuilderDanger,
                        maxLines = 1
                    )
                }
            }
        }

        // Mini streaming code card (last 6 lines scrolling, blinking caret)
        if (file.isStreaming && file.lastSixLines.isNotEmpty()) {
            val caretAlpha = if (!isReduceMotion) {
                val transition = rememberInfiniteTransition(label = "caret_blink")
                val a by transition.animateFloat(
                    initialValue = 0.15f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 480),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "caret_alpha"
                )
                a
            } else {
                1f
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF0F172A))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("agent_streaming_code_card_${file.path}"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                file.lastSixLines.takeLast(6).forEachIndexed { idx, line ->
                    val isLastLine = idx == file.lastSixLines.takeLast(6).lastIndex
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = line.ifEmpty { " " },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            color = Color(0xFFE2E8F0),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isLastLine) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(6.dp)
                                    .height(12.dp)
                                    .graphicsLayer { alpha = caretAlpha }
                                    .background(BuilderAccentBlue)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * PART B: Command rows: "$ npm install framer-motion" with a status; tap expands a monospace log (max 200 lines).
 */
@Composable
private fun AgentCommandActivityRow(
    command: CommandActivityUiState,
    isExpanded: Boolean,
    isReduceMotion: Boolean,
    onToggleExpand: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BuilderSurface)
            .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("agent_command_row_${command.commandId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Terminal,
                contentDescription = null,
                tint = BuilderTextSecondary,
                modifier = Modifier.size(14.dp)
            )

            Text(
                text = "$ ${command.cmd}",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (command.isRunning) {
                Text(
                    text = "Running",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = BuilderAccentBlue
                )
            } else {
                val durText = command.durationMs?.let { formatDurationSeconds(it) } ?: "Done"
                Text(
                    text = durText,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    color = if ((command.exitCode ?: 0) == 0) BuilderSuccess else BuilderDanger
                )
            }
        }

        AnimatedVisibility(visible = isExpanded && command.logLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0F172A))
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
                    .testTag("agent_command_log_${command.commandId}"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                command.logLines.takeLast(200).forEach { line ->
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }
        }
    }
}

/**
 * PART B: Build row: "Building... 4.2s" with the log.
 */
@Composable
private fun AgentBuildActivityRow(
    build: BuildActivityUiState,
    isExpanded: Boolean,
    isReduceMotion: Boolean,
    onToggleExpand: () -> Unit
) {
    val label = when {
        build.isBuilding -> "Building..."
        build.isSucceeded -> "Built in ${formatDurationSeconds(build.durationMs.coerceAtLeast(1200L))}"
        build.isFailed -> "Build failed (${formatDurationSeconds(build.durationMs.coerceAtLeast(1000L))})"
        else -> "Building... ${formatDurationSeconds(build.durationMs)}"
    }
    val statusColor = when {
        build.isBuilding -> BuilderAccentBlue
        build.isSucceeded -> BuilderSuccess
        build.isFailed -> BuilderDanger
        else -> BuilderTextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BuilderSurface)
            .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("agent_build_row"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Build,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (isExpanded) "Hide log" else "Log (${build.logLines.size})",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                color = BuilderTextSecondary
            )
        }

        AnimatedVisibility(visible = (isExpanded || build.isFailed) && build.logLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0F172A))
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
                    .testTag("agent_build_log"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                build.logLines.takeLast(200).forEach { line ->
                    val isErr = line.contains("ERROR", ignoreCase = true) || line.contains("TS2", ignoreCase = true)
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = if (isErr) Color(0xFFF87171) else Color(0xFFCBD5E1)
                    )
                }
            }
        }
    }
}

/**
 * PART B: With autoFix on, show "Auto-fixing (1/2)..." as a timeline item.
 */
@Composable
private fun AgentAutoFixRow(
    autoFix: AutoFixTimelineItemUiState,
    isReduceMotion: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFEF3C7).copy(alpha = 0.7f))
            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("agent_autofix_row_${autoFix.attempt}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.AutoFixHigh,
            contentDescription = null,
            tint = Color(0xFFD97706),
            modifier = Modifier.size(15.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (autoFix.isResolved) {
                    "Auto-fixed (${autoFix.attempt}/${autoFix.maxAttempts})"
                } else {
                    "Auto-fixing (${autoFix.attempt}/${autoFix.maxAttempts})..."
                },
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color(0xFFB45309),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = autoFix.reason,
                fontFamily = PlusJakartaSans,
                fontSize = 11.sp,
                color = Color(0xFF92400E),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * PART B: Failed task: error text and buttons "Fix with Spark" and "Retry".
 */
@Composable
private fun AgentFailedTaskBanner(
    errorText: String,
    onFixWithSpark: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BuilderDanger.copy(alpha = 0.08f))
            .border(1.dp, BuilderDanger.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("agent_failed_task_banner"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = "Build error",
                tint = BuilderDanger,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = errorText,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = BuilderDanger,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // "Fix with Spark" button
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(BuilderAccentBlue, BuilderAccentViolet)
                        )
                    )
                    .clickable(onClick = onFixWithSpark)
                    .padding(horizontal = 12.dp)
                    .testTag("agent_fix_with_spark_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Fix with Spark",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // "Retry" button
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BuilderCardBg)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 14.dp)
                    .testTag("agent_retry_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = BuilderTextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Retry",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = BuilderTextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * PART B: Result: a "Preview ready" card with a Preview button.
 */
@Composable
private fun AgentPreviewReadyCard(
    checkpointLabel: String?,
    onOpenPreview: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF0FDF4))
            .border(1.dp, BuilderSuccess.copy(alpha = 0.32f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("agent_preview_ready_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(BuilderSuccess)
                )
                Text(
                    text = "Preview ready",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = BuilderTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!checkpointLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = checkpointLabel,
                    fontFamily = PlusJakartaSans,
                    fontSize = 11.5.sp,
                    color = BuilderTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(BuilderAccentBlue, BuilderAccentViolet)
                    )
                )
                .clickable(onClick = onOpenPreview)
                .padding(horizontal = 14.dp, vertical = 9.dp)
                .testTag("timeline_open_preview_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SparkPremiumIcon(
                type = SparkPremiumIconType.PLAY,
                size = 15.dp,
                primaryColor = Color.White
            )
            Text(
                text = "Preview",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

internal fun formatDurationSeconds(durationMs: Long): String {
    val sec = durationMs / 1000.0
    return String.format(Locale.US, "%.1fs", sec)
}
