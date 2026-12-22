package com.example.ui.screens.coding

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.vibe.VibeBuildSummary
import com.example.data.vibe.VibeBuildTurnUi
import com.example.data.vibe.VibeClarifyingQuestion
import com.example.data.vibe.VibePlanStep
import com.example.data.vibe.VibePlanStepStatus
import com.example.data.vibe.VibeTimelineEvent
import com.example.data.vibe.VibeTimelineEventKind
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkDesignTokens2
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import kotlinx.coroutines.delay

@Composable
fun VibeClarifyingQuestionCard(
    question: VibeClarifyingQuestion,
    tokens: SparkTokens,
    onSelectOption: (String?) -> Unit
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val surface = SparkDesignTokens2.elevated(isDark)
    val subtle = SparkDesignTokens2.subtle(isDark)
    val border = SparkDesignTokens2.border(isDark)
    val accent = LocalSparkAccent.current.fillColor(isDark)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surface)
            .border(0.75.dp, border, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("vibe_clarifying_question_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = question.question,
            style = typo.subHeading.copy(fontSize = 15.sp),
            color = tokens.text
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            question.options.forEach { option ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(subtle)
                        .border(0.75.dp, border, RoundedCornerShape(999.dp))
                        .clickable { onSelectOption(option) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(option, style = typo.uiLabel, color = tokens.text)
                }
            }
        }
        Text(
            text = "Skip & Build with defaults",
            style = typo.uiLabel,
            color = accent,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable { onSelectOption(null) }
                .padding(vertical = 6.dp)
        )
    }
}

@Composable
fun VibePlanChecklistCard(
    steps: List<VibePlanStep>,
    isRunning: Boolean,
    tokens: SparkTokens
) {
    if (steps.isEmpty()) return
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val surface = SparkDesignTokens2.elevated(isDark)
    val border = SparkDesignTokens2.border(isDark)
    val accent = LocalSparkAccent.current.fillColor(isDark)
    val doneCount = remember(steps) { steps.count { it.status == VibePlanStepStatus.DONE } }
    val allDone = !isRunning && doneCount == steps.size
    var expanded by remember(steps.size, allDone) { mutableStateOf(!allDone) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surface)
            .border(0.75.dp, border, RoundedCornerShape(16.dp))
            .testTag("vibe_plan_checklist")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (allDone) "$doneCount of ${steps.size} steps done" else "Plan · $doneCount/${steps.size}",
                style = typo.uiLabel.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.text
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse plan" else "Expand plan",
                tint = tokens.secondary,
                modifier = Modifier.size(18.dp)
            )
        }

        if (expanded) {
            HorizontalDivider(thickness = 0.6.dp, color = border)
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                steps.forEach { step ->
                    VibePlanStepRow(step = step, tokens = tokens, accentColor = accent)
                }
            }
        }
    }
}

@Composable
private fun VibePlanStepRow(
    step: VibePlanStep,
    tokens: SparkTokens,
    accentColor: Color
) {
    val typo = LocalSparkTypography.current
    val isDone = step.status == VibePlanStepStatus.DONE
    val drawProgress by animateFloatAsState(
        targetValue = if (isDone) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = SparkChatMotion.EmphasizedDecelerate),
        label = "plan_check_draw"
    )
    val popScale by animateFloatAsState(
        targetValue = if (isDone) 1f else 0.85f,
        animationSpec = tween(durationMillis = 180, easing = SparkChatMotion.EmphasizedDecelerate),
        label = "plan_check_pop"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center
        ) {
            when (step.status) {
                VibePlanStepStatus.PENDING -> {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .border(1.5.dp, tokens.secondary.copy(alpha = 0.5f), CircleShape)
                    )
                }
                VibePlanStepStatus.ACTIVE -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = accentColor
                    )
                }
                VibePlanStepStatus.DONE -> {
                    val green = Color(0xFF16A34A)
                    Canvas(
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                scaleX = popScale
                                scaleY = popScale
                            }
                    ) {
                        drawCircle(color = green.copy(alpha = 0.16f))
                        val p = drawProgress
                        val path = Path().apply {
                            moveTo(size.width * 0.25f, size.height * 0.52f)
                            val midX = size.width * 0.44f
                            val midY = size.height * 0.70f
                            val endX = size.width * 0.77f
                            val endY = size.height * 0.32f
                            if (p <= 0.45f) {
                                val f = (p / 0.45f).coerceIn(0f, 1f)
                                lineTo(
                                    size.width * 0.25f + (midX - size.width * 0.25f) * f,
                                    size.height * 0.52f + (midY - size.height * 0.52f) * f
                                )
                            } else {
                                lineTo(midX, midY)
                                val f = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                lineTo(
                                    midX + (endX - midX) * f,
                                    midY + (endY - midY) * f
                                )
                            }
                        }
                        drawPath(
                            path = path,
                            color = green,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                VibePlanStepStatus.FAILED -> {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = "Step warning",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.title,
                style = typo.uiLabel.copy(
                    fontWeight = if (step.status == VibePlanStepStatus.ACTIVE) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (step.status == VibePlanStepStatus.PENDING) tokens.secondary else tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (step.detail.isNotBlank() && (step.status == VibePlanStepStatus.ACTIVE || step.status == VibePlanStepStatus.FAILED)) {
                Text(
                    text = step.detail,
                    style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                    color = if (step.status == VibePlanStepStatus.FAILED) Color(0xFFF59E0B) else tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun VibeThinkingRow(
    turn: VibeBuildTurnUi,
    tokens: SparkTokens,
    onOpenSheet: () -> Unit
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val border = SparkDesignTokens2.border(isDark)
    val surface = SparkDesignTokens2.elevated(isDark)

    var nowMs by remember(turn.turnId, turn.isRunning) {
        mutableLongStateOf(turn.finishedAtMs ?: System.currentTimeMillis())
    }
    LaunchedEffect(turn.turnId, turn.isRunning) {
        while (turn.isRunning) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
        nowMs = turn.finishedAtMs ?: System.currentTimeMillis()
    }
    val elapsedSec = ((nowMs - turn.startedAtMs) / 1000L).coerceAtLeast(1L)
    val label = if (turn.isRunning) "Thinking · ${elapsedSec}s" else "Thought for ${elapsedSec}s"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(surface)
            .border(0.75.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenSheet)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("vibe_thinking_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = typo.uiLabel.copy(fontWeight = FontWeight.Medium),
            color = tokens.text
        )
        Text(
            text = "${turn.timelineEvents.size} events",
            style = typo.uiSecondary.copy(fontSize = 12.sp),
            color = tokens.secondary
        )
    }
}

/**
 * Full-screen / 100% height modal sheet showing ONE continuous hairline-separated plain timeline.
 * Zero nested cards, zero icons beside rows; tapping file rows reveals inline diff; sticky Stop header.
 */
@Composable
fun VibeThinkingFullScreenSheet(
    turn: VibeBuildTurnUi,
    tokens: SparkTokens,
    onStop: () -> Unit,
    onRestoreCheckpoint: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val bg = SparkDesignTokens2.canvas(isDark)
    val hairline = SparkDesignTokens2.border(isDark)
    val listState = rememberLazyListState()
    var expandedDiffIds by remember { mutableStateOf(emptySet<String>()) }

    var nowMs by remember(turn.turnId, turn.isRunning) {
        mutableLongStateOf(turn.finishedAtMs ?: System.currentTimeMillis())
    }
    LaunchedEffect(turn.turnId, turn.isRunning) {
        while (turn.isRunning) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
        nowMs = turn.finishedAtMs ?: System.currentTimeMillis()
    }
    val elapsedSec = ((nowMs - turn.startedAtMs) / 1000L).coerceAtLeast(1L)

    // Smart auto-follow only when user is at bottom
    val isAtBottom by remember {
        derivedStateOf { !listState.canScrollForward }
    }
    LaunchedEffect(turn.timelineEvents.size) {
        if (turn.timelineEvents.isNotEmpty() && isAtBottom) {
            listState.animateScrollToItem(turn.timelineEvents.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("vibe_thinking_fullscreen_sheet")
        ) {
            // Sticky Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (turn.isRunning) "Thinking · ${elapsedSec}s" else "Thought for ${elapsedSec}s",
                        style = typo.subHeading.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.text
                    )
                    if (!turn.statusLine.isNullOrBlank()) {
                        Text(
                            text = turn.statusLine,
                            style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                            color = tokens.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (turn.isRunning) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                .clickable(onClick = onStop)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("vibe_thinking_stop_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Outlined.Stop, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(15.dp))
                            Text("Stop", style = typo.uiLabel, color = Color(0xFFEF4444))
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("vibe_thinking_close_button")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close timeline", tint = tokens.text)
                    }
                }
            }
            HorizontalDivider(thickness = 0.6.dp, color = hairline)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(turn.timelineEvents, key = { it.id }) { ev ->
                    val isDiffExpanded = expandedDiffIds.contains(ev.id)
                    val hasDiff = ev.diffLines.isNotEmpty()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (hasDiff) {
                                    Modifier.clickable {
                                        expandedDiffIds = if (isDiffExpanded) {
                                            expandedDiffIds - ev.id
                                        } else {
                                            expandedDiffIds + ev.id
                                        }
                                    }
                                } else Modifier
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ev.title,
                                style = typo.uiBody.copy(
                                    fontSize = 14.sp,
                                    fontWeight = if (ev.kind == VibeTimelineEventKind.AUTO_FIX) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = when (ev.kind) {
                                    VibeTimelineEventKind.ERROR -> Color(0xFFEF4444)
                                    VibeTimelineEventKind.AUTO_FIX -> Color(0xFF16A34A)
                                    else -> tokens.text
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (ev.kind == VibeTimelineEventKind.CHECKPOINT_SAVED && ev.checkpointId != null) {
                                Text(
                                    text = "Restore",
                                    style = typo.uiLabel,
                                    color = LocalSparkAccent.current.fillColor(isDark),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onRestoreCheckpoint(ev.checkpointId) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            } else if (hasDiff) {
                                Text(
                                    text = if (isDiffExpanded) "Hide diff" else "Diff",
                                    style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                                    color = tokens.secondary
                                )
                            }
                        }

                        if (ev.detail.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = ev.detail,
                                style = typo.uiSecondary.copy(fontSize = 12.5.sp),
                                color = tokens.secondary
                            )
                        }

                        if (isDiffExpanded && ev.diffLines.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SparkDesignTokens2.subtle(isDark))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                ev.diffLines.take(36).forEach { line ->
                                    val lineColor = when {
                                        line.startsWith("+") -> Color(0xFF16A34A)
                                        line.startsWith("-") -> Color(0xFFDC2626)
                                        else -> tokens.secondary
                                    }
                                    Text(
                                        text = line,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = lineColor
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = hairline)
                }
            }
        }
    }
}

@Composable
fun VibeBuildCompletionSection(
    summary: VibeBuildSummary,
    tokens: SparkTokens,
    onOpenPreview: () -> Unit,
    onOpenCheckpoints: () -> Unit,
    onExportZip: () -> Unit,
    onOpenFile: (String) -> Unit
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val surface = SparkDesignTokens2.elevated(isDark)
    val subtle = SparkDesignTokens2.subtle(isDark)
    val border = SparkDesignTokens2.border(isDark)
    val accent = LocalSparkAccent.current
    val accentFill = accent.fillColor(isDark)
    val onAccent = accent.onFillColor(isDark)
    var filesExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("vibe_build_completion_summary"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Built ${summary.projectName}",
            style = typo.subHeading.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            color = tokens.text
        )

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            summary.bullets.forEach { bullet ->
                Text(
                    text = "• $bullet",
                    style = typo.uiBody.copy(fontSize = 14.sp),
                    color = tokens.text
                )
            }
        }

        // Primary actions: Preview/Run, Checkpoints, Export ZIP
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentFill)
                    .clickable(onClick = onOpenPreview)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("vibe_completion_preview_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = onAccent, modifier = Modifier.size(17.dp))
                Text(
                    text = if (summary.isPythonProject) "Run" else "Preview",
                    style = typo.uiLabel.copy(fontWeight = FontWeight.SemiBold),
                    color = onAccent
                )
            }

            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(surface)
                    .border(0.75.dp, border, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenCheckpoints)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("vibe_completion_checkpoints_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = tokens.text, modifier = Modifier.size(16.dp))
                Text("Checkpoints", style = typo.uiLabel, color = tokens.text)
            }

            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(surface)
                    .border(0.75.dp, border, RoundedCornerShape(12.dp))
                    .clickable(onClick = onExportZip)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("vibe_completion_export_zip_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.Archive, contentDescription = null, tint = tokens.text, modifier = Modifier.size(16.dp))
                Text("Export ZIP", style = typo.uiLabel, color = tokens.text)
            }
        }

        // Collapsed "Files changed" accordion
        if (summary.changedFiles.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(surface)
                    .border(0.75.dp, border, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { filesExpanded = !filesExpanded }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("vibe_files_changed_accordion"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Files changed (${summary.changedFiles.size})",
                        style = typo.uiLabel,
                        color = tokens.text
                    )
                    Icon(
                        imageVector = if (filesExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (filesExpanded) "Collapse files" else "Expand files",
                        tint = tokens.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (filesExpanded) {
                    HorizontalDivider(thickness = 0.6.dp, color = border)
                    summary.changedFiles.forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenFile(file.path) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${file.action} ${file.path}",
                                style = typo.uiSecondary.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                color = tokens.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "+${file.addedLines}" + if (file.removedLines > 0) " −${file.removedLines}" else "",
                                style = typo.uiLabel.copy(fontSize = 11.5.sp),
                                color = Color(0xFF16A34A)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VibeBuildComposerBar(
    input: String,
    onInputChange: (String) -> Unit,
    selectedModelTier: String,
    onCycleModelTier: () -> Unit,
    attachedImageUri: Uri?,
    onPickScreenshot: () -> Unit,
    onClearAttachment: () -> Unit,
    isRunning: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    tokens: SparkTokens,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val chatTokens = SparkChatColorTokens.resolve(tokens.isDark)
    val accent = LocalSparkAccent.current
    val accentFill = accent.fillColor(tokens.isDark)
    val onAccent = accent.onFillColor(tokens.isDark)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(chatTokens.surface)
            .border(1.dp, chatTokens.composerBorder, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("vibe_build_composer"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (attachedImageUri != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(chatTokens.surfaceTint)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Screenshot attached",
                    style = typo.uiSecondary.copy(fontSize = 12.sp),
                    color = chatTokens.textPrimary
                )
                Text(
                    text = "✕",
                    style = typo.uiLabel,
                    color = chatTokens.textSecondary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onClearAttachment)
                        .padding(horizontal = 4.dp)
                )
            }
        }

        BasicTextField(
            value = input,
            onValueChange = onInputChange,
            textStyle = typo.uiBody.copy(color = chatTokens.textPrimary, fontSize = 15.sp),
            cursorBrush = SolidColor(accentFill),
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp)
                .testTag("vibe_build_composer_input"),
            decorationBox = { inner ->
                if (input.isEmpty()) {
                    Text(
                        text = "Describe what to build or change",
                        style = typo.uiBody.copy(fontSize = 15.sp),
                        color = chatTokens.textMuted
                    )
                }
                inner()
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onPickScreenshot,
                    modifier = Modifier.testTag("vibe_composer_attach_screenshot")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = "Attach screenshot",
                        tint = chatTokens.iconMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(chatTokens.surfaceTint)
                        .clickable(onClick = onCycleModelTier)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("vibe_composer_tier_pill"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = selectedModelTier,
                        style = typo.uiLabel.copy(fontSize = 12.sp),
                        color = chatTokens.textPrimary
                    )
                }
            }

            if (isRunning) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                        .clickable(onClick = onStop)
                        .padding(10.dp)
                        .testTag("vibe_composer_stop_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Stop,
                        contentDescription = "Stop build",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                val canSend = input.isNotBlank()
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (canSend) accentFill else chatTokens.surfaceTint)
                        .clickable(enabled = canSend, onClick = onSend)
                        .padding(10.dp)
                        .testTag("vibe_composer_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Send build prompt",
                        tint = if (canSend) onAccent else chatTokens.iconMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
