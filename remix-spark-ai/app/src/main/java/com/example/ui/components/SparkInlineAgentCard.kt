package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlineFileChangeSummary
import com.example.data.agent.InlinePermissionPrompt
import com.example.data.agent.InlineTaskStep
import com.example.data.agent.InlineTaskStepStatus
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.coding.DiffChangeKind
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens

/**
 * Build Mode 2.0 inline Task Summary, Permission Card, Expandable Diff Viewer & Sandboxed Live Preview.
 * Rendered directly inside Spark Chat — collapsed by default, non-translucent, clean vertical timeline,
 * strictly two high-level status areas, and zero separate workspaces or fake terminal output.
 */
@Composable
fun SparkInlineAgentCard(
    task: InlineAgentTaskState,
    onStop: () -> Unit = {},
    onRetry: () -> Unit = {},
    onApprovePermission: () -> Unit = {},
    onDenyPermission: () -> Unit = {},
    onContinueCheckpoint: () -> Unit = {},
    onExportZip: () -> Unit = {},
    onRollbackSnapshot: () -> Unit = {},
    onBrowserTakeover: () -> Unit = {},
    onBrowserResume: () -> Unit = {},
    onReplaySafeSteps: () -> Unit = {},
    onCopyBugReport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    var expanded by remember(task.taskId) { mutableStateOf(false) }
    var showTerminal by remember(task.taskId) { mutableStateOf(false) }
    var expandedDiffPath by remember(task.taskId) { mutableStateOf<String?>(null) }
    var isDesktopViewport by remember(task.taskId) { mutableStateOf(false) }
    var isPreviewExpanded by remember(task.taskId) { mutableStateOf(false) }
    var previewReloadKey by remember(task.taskId) { mutableIntStateOf(0) }
    var previewLoading by remember(task.taskId) { mutableStateOf(true) }
    var previewError by remember(task.taskId) { mutableStateOf<String?>(null) }

    // Solid, crisp non-translucent Design System 2.0 surfaces (warm-white light / deep graphite dark)
    val surfaceBg = if (isDark) SparkDesignTokens2.DarkSurfaceElevated else SparkDesignTokens2.LightSurfaceElevated
    val subtleSurfaceBg = if (isDark) SparkDesignTokens2.DarkSurfaceSubtle else SparkDesignTokens2.LightSurfaceSubtle
    val cardBorder = when (task.status) {
        InlineAgentStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        InlineAgentStatus.PAUSED_CHECKPOINT,
        InlineAgentStatus.AWAITING_PERMISSION -> Color(0xFFD97706).copy(alpha = 0.5f)
        else -> if (isDark) SparkDesignTokens2.DarkBorder else SparkDesignTokens2.LightBorder
    }
    val textPrimary = if (isDark) SparkDesignTokens2.DarkTextPrimary else SparkDesignTokens2.LightTextPrimary
    val textSecondary = if (isDark) SparkDesignTokens2.DarkTextSecondary else SparkDesignTokens2.LightTextSecondary
    val connectorColor = if (isDark) SparkDesignTokens2.DarkBorder else SparkDesignTokens2.LightBorder
    val sixPhaseTimeline = remember(task) {
        com.example.data.agent.SparkCloudCodingWorkspaceClient.buildSixPhaseTimeline(task)
    }
    val accentColor = MaterialTheme.colorScheme.primary
    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFD97706)

    val overallStatus = InlineAgentOrchestrator.resolveOverallTaskStatusLabel(task)
    val operationLabel = InlineAgentOrchestrator.resolveActiveInlineOperationLabel(task)
    val completedSteps = task.steps.count { it.status == InlineTaskStepStatus.COMPLETED }
    val totalSteps = task.steps.size.coerceAtLeast(1)
    val isRunning = task.status == InlineAgentStatus.RUNNING || task.status == InlineAgentStatus.PLANNING
    val planHeaderTitle = if (task.taskKind == InlineAgentTaskKind.ADAPTIVE_RESEARCH) "RESEARCH PLAN" else "TASK PLAN"
    val elapsedLine = remember(task.timing.totalElapsedMs) {
        formatElapsedWorkDuration(task.timing.totalElapsedMs, includePrefix = true)
    }

    val primaryStatusLine = remember(task.status, overallStatus, operationLabel) {
        when (task.status) {
            InlineAgentStatus.PAUSED_CHECKPOINT -> "Paused · Checkpoint saved — Ready to continue."
            InlineAgentStatus.AWAITING_PERMISSION -> "Paused · Approval required"
            else -> "$overallStatus · $operationLabel"
        }
    }
    val secondaryProgressLine = remember(elapsedLine, completedSteps, totalSteps, task.projectName, task.detectedStack) {
        buildString {
            append("$elapsedLine · $completedSteps of $totalSteps steps completed")
            if (!task.projectName.isNullOrBlank()) {
                append(" · ${task.projectName}")
            }
        }
    }

    val dotColor = when (task.status) {
        InlineAgentStatus.FAILED -> MaterialTheme.colorScheme.error
        InlineAgentStatus.PAUSED_CHECKPOINT, InlineAgentStatus.AWAITING_PERMISSION, InlineAgentStatus.STOPPED -> amber
        InlineAgentStatus.COMPLETED -> emerald
        else -> accentColor
    }

    val pulseAlpha = if (isRunning) {
        val infinite = rememberInfiniteTransition(label = "inline_agent_header_pulse")
        infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "inline_agent_dot_alpha"
        ).value
    } else {
        1f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceBg)
            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
            .animateContentSize()
            .testTag("inline_agent_card_${task.taskId}")
    ) {
        // Part I — Compact Collapsed Header (Strictly 2 Status Areas: Overall+Operation, Elapsed+Step Progress)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("inline_agent_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = primaryStatusLine,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("inline_agent_primary_status")
                )
                Text(
                    text = secondaryProgressLine,
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("inline_agent_secondary_status")
                )
            }
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onStop)
                        .testTag("inline_agent_stop_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Stop,
                        contentDescription = "Stop task",
                        tint = textSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else if (task.status == InlineAgentStatus.FAILED || task.status == InlineAgentStatus.STOPPED) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onRetry)
                        .testTag("inline_agent_retry_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Retry task",
                        tint = accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse summary" else "Expand summary",
                tint = textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        // Part F — Structured DEPENDENCY / RUNTIME REQUIRED Inline Permission Card
        val perm = task.permissionPrompt
        if (perm != null && !perm.isResolved) {
            HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
            InlinePermissionRequestSection(
                perm = perm,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentColor = accentColor,
                amber = amber,
                subtleSurfaceBg = subtleSurfaceBg,
                onApprove = onApprovePermission,
                onDeny = onDenyPermission
            )
        }

        // Part L — 60-Minute Checkpoint Resume Banner
        if (task.canContinueFromCheckpoint && task.status == InlineAgentStatus.PAUSED_CHECKPOINT) {
            HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .testTag("inline_agent_checkpoint_banner"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Checkpoint saved — Ready to continue.",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = textPrimary
                )
                val segBreakdown = InlineAgentOrchestrator.formatCompactSegmentBreakdown(task.timing)
                if (segBreakdown.isNotBlank()) {
                    Text(
                        text = segBreakdown,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = textSecondary
                    )
                }
                Button(
                    onClick = onContinueCheckpoint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("inline_agent_continue_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Continue from checkpoint", fontSize = 13.sp)
                }
            }
        }

        // Part I — Expanded Timeline, Agents, Verification, Docs & Terminal Drawer
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("inline_agent_plan_body"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(thickness = 0.75.dp, color = cardBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = planHeaderTitle,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        color = textSecondary
                    )
                    Text(
                        text = "${task.detectedStack.displayName} · ${task.taskScope.label}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = textSecondary
                    )
                }

                // Authoritative 6-Phase Vibe Coding Timeline (Understand -> Plan -> Prepare -> Execute -> Verify -> Deliver)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("vibe_coding_six_phase_timeline"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sixPhaseTimeline.forEach { phaseRecord ->
                        val pillTint = when (phaseRecord.status) {
                            com.example.data.agent.VibeCodingPhaseStatus.COMPLETED -> emerald
                            com.example.data.agent.VibeCodingPhaseStatus.RUNNING -> accentColor
                            com.example.data.agent.VibeCodingPhaseStatus.FAILED -> MaterialTheme.colorScheme.error
                            com.example.data.agent.VibeCodingPhaseStatus.WAITING_FOR_APPROVAL -> amber
                            com.example.data.agent.VibeCodingPhaseStatus.CANCELLED -> amber
                            com.example.data.agent.VibeCodingPhaseStatus.PENDING -> textSecondary
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(subtleSurfaceBg)
                                .border(0.75.dp, pillTint.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag("vibe_phase_${phaseRecord.phase.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(pillTint)
                            )
                            Text(
                                text = phaseRecord.phase.label,
                                fontFamily = InterFont,
                                fontWeight = if (phaseRecord.status == com.example.data.agent.VibeCodingPhaseStatus.RUNNING) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 11.sp,
                                color = if (phaseRecord.status == com.example.data.agent.VibeCodingPhaseStatus.PENDING) textSecondary else textPrimary
                            )
                        }
                    }
                }

                // Clean Vertical Timeline with fine connector line
                Column(modifier = Modifier.fillMaxWidth()) {
                    task.steps.forEachIndexed { idx, step ->
                        InlineTimelineStepRow(
                            step = step,
                            isLast = idx == task.steps.lastIndex,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            connectorColor = connectorColor,
                            accent = accentColor,
                            emerald = emerald,
                            amber = amber
                        )
                    }
                }

                // Latest real conversational progress updates
                if (task.conversationalUpdates.isNotEmpty()) {
                    val lastUpdate = task.conversationalUpdates.last()
                    Text(
                        text = lastUpdate.message,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = textSecondary
                    )
                }

                // Executed Multi-Agent role chips (only those that genuinely ran)
                if (task.agentRecords.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        task.agentRecords.forEach { rec ->
                            Text(
                                text = rec.role.displayName,
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(subtleSurfaceBg)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Verification, Visual QA & Cloud Execution Status lines
                task.executionResult?.let { exec ->
                    val verifiedHostedUrl = exec.previewUrl?.takeIf {
                        SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(it)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val badgeLabel = when {
                            verifiedHostedUrl != null -> "Cloud Hosted Preview"
                            !exec.executedLocally && exec.exitCode != null -> "Cloud Sandbox · exit ${exec.exitCode}"
                            exec.executedLocally -> "Local Sandbox Preview"
                            else -> "Static Verification · Cloud Offline"
                        }
                        val badgeTint = when {
                            verifiedHostedUrl != null || (exec.passedVerification && exec.exitCode == 0) -> emerald
                            else -> amber
                        }
                        Text(
                            text = badgeLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = badgeTint,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(subtleSurfaceBg)
                                .border(0.75.dp, badgeTint.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag("vibe_coding_execution_mode_badge")
                        )
                        if (exec.repairedErrors.isNotEmpty()) {
                            Text(
                                text = "Auto-repaired ${exec.repairedErrors.size}",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = emerald,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(subtleSurfaceBg)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!exec.honestLimitationNotice.isNullOrBlank()) {
                        Text(
                            text = exec.honestLimitationNotice,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = amber,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(subtleSurfaceBg)
                                .padding(8.dp)
                                .testTag("vibe_coding_cloud_limitation_notice")
                        )
                    }
                    if (exec.testResults.isNotEmpty()) {
                        val passed = exec.testResults.count { it.passed }
                        Text(
                            text = "Static checks: $passed/${exec.testResults.size} passed · ${exec.runtimeLabel}",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = if (passed == exec.testResults.size && (exec.executedLocally || exec.passedVerification)) emerald else amber
                        )
                    }
                    exec.visualQaReport?.let { qa ->
                        Text(
                            text = qa.summary,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = textSecondary
                        )
                    }
                    exec.dependencyGraph?.conflictsDetected?.forEach { conflict ->
                        Text(
                            text = "Resolved ${conflict.ecosystem} conflict: ${conflict.dependencyName} → ${conflict.chosenVersion}",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = emerald
                        )
                    }
                    exec.securityAudit?.let { audit ->
                        Text(
                            text = audit.summary,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = if (audit.passed) textSecondary else MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Official Documentation References (Part K)
                if (task.docReferences.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "DOCUMENTATION SOURCES",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.7.sp,
                            color = textSecondary
                        )
                        task.docReferences.take(3).forEach { doc ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Link,
                                    contentDescription = null,
                                    tint = textSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${doc.title} (${doc.sourceKind})",
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Toggleable Redacted Terminal Log Output (Part M #7)
                val logs = task.executionResult?.terminalLogs.orEmpty()
                if (logs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTerminal = !showTerminal }
                            .padding(vertical = 4.dp)
                            .testTag("inline_agent_terminal_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = "Toggle execution output",
                            tint = textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (showTerminal) "Hide execution logs (${logs.size})" else "View execution logs (${logs.size})",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = textSecondary
                        )
                    }
                    AnimatedVisibility(visible = showTerminal) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFF0C0E12) else Color(0xFFF1F3F8))
                                .padding(10.dp)
                                .testTag("inline_agent_terminal_output"),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            logs.takeLast(12).forEach { entry ->
                                val lineTint = when (entry.stream) {
                                    "STDERR" -> MaterialTheme.colorScheme.error
                                    "CMD" -> accentColor
                                    else -> textPrimary
                                }
                                Text(
                                    text = "[${entry.stream}] ${entry.text}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = lineTint
                                )
                            }
                        }
                    }
                }

                val segText = InlineAgentOrchestrator.formatCompactSegmentBreakdown(task.timing)
                if (segText.isNotBlank()) {
                    Text(
                        text = segText,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = textSecondary
                    )
                }
            }
        }

        // Ultra Pro — Compact Progressive-Disclosure Inline Sections (Spec, Browser, Guardian, Data, Eval, Time Machine)
        SparkUltraProInlineSections(
            task = task,
            cardBorder = cardBorder,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentColor = accentColor,
            emerald = emerald,
            amber = amber,
            onBrowserTakeover = onBrowserTakeover,
            onBrowserResume = onBrowserResume,
            onReplaySafeSteps = onReplaySafeSteps,
            onCopyBugReport = onCopyBugReport
        )

        // Part E — Compact Expandable Diff Viewer inside Chat
        if (task.fileChanges.isNotEmpty()) {
            HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
            InlineExpandableDiffSection(
                changes = task.fileChanges,
                expandedPath = expandedDiffPath,
                onTogglePath = { path ->
                    expandedDiffPath = if (expandedDiffPath == path) null else path
                },
                isDark = isDark,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                subtleSurfaceBg = subtleSurfaceBg,
                accentColor = accentColor,
                emerald = emerald
            )
        }

        // Part G & H — Sandboxed Live Website Preview (local offline HTML or verified public HTTPS hosted preview)
        val previewHtml = task.executionResult?.previewHtml
        val hostedPreviewUrl = task.executionResult?.previewUrl?.takeIf {
            SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(it)
        }
        if (!previewHtml.isNullOrBlank() || hostedPreviewUrl != null) {
            val uriHandler = LocalUriHandler.current
            HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
                    .testTag("inline_agent_preview_box"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(if (hostedPreviewUrl != null) "Hosted Preview" else "Local Sandbox Preview")
                                append(if (isDesktopViewport) " · Desktop" else " · Mobile")
                            },
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = textPrimary
                        )
                        hostedPreviewUrl?.let { url ->
                            Text(
                                text = url,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    runCatching { uriHandler.openUri(url) }
                                }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (hostedPreviewUrl != null) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { runCatching { uriHandler.openUri(hostedPreviewUrl) } }
                                    .testTag("inline_agent_open_hosted_preview"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Link,
                                    contentDescription = "Open hosted preview in browser",
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { isDesktopViewport = !isDesktopViewport }
                                .testTag("inline_agent_viewport_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDesktopViewport) Icons.Outlined.Computer else Icons.Outlined.PhoneAndroid,
                                contentDescription = "Toggle viewport",
                                tint = textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    previewLoading = true
                                    previewError = null
                                    previewReloadKey++
                                }
                                .testTag("inline_agent_preview_refresh"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh preview",
                                tint = textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { isPreviewExpanded = !isPreviewExpanded }
                                .testTag("inline_agent_preview_expand"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPreviewExpanded) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                                contentDescription = if (isPreviewExpanded) "Collapse preview" else "Expand preview",
                                tint = textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isPreviewExpanded) 400.dp else 230.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.75.dp, cardBorder, RoundedCornerShape(12.dp))
                ) {
                    SandboxedInlineWebPreview(
                        html = previewHtml,
                        hostedUrl = hostedPreviewUrl,
                        reloadKey = previewReloadKey,
                        isDesktopViewport = isDesktopViewport,
                        onLoadingChanged = { previewLoading = it },
                        onError = { previewError = it },
                        modifier = Modifier.fillMaxWidth().fillMaxHeight()
                    )
                    if (previewLoading) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (!previewError.isNullOrBlank()) {
                        Text(
                            text = "Preview notice: $previewError",
                            fontFamily = InterFont,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(surfaceBg)
                                .padding(8.dp)
                        )
                    }
                }
            }
        }

        // Part G & M — Artifact Actions (Export ZIP + Snapshot Rollback)
        if (task.projectId != null && task.status == InlineAgentStatus.COMPLETED) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (task.canRollbackSnapshot) {
                    OutlinedButton(
                        onClick = onRollbackSnapshot,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("inline_agent_rollback_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Restore snapshot", fontSize = 12.5.sp)
                    }
                }
                OutlinedButton(
                    onClick = onExportZip,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("inline_agent_export_zip_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Archive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Export ZIP", fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun InlinePermissionRequestSection(
    perm: InlinePermissionPrompt,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    amber: Color,
    subtleSurfaceBg: Color,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .testTag("inline_agent_permission_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Security,
                contentDescription = null,
                tint = amber,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (perm.ecosystem.equals("browser_domain", ignoreCase = true)) {
                    perm.title.ifBlank { "BROWSER DOMAIN APPROVAL REQUIRED" }
                } else {
                    "DEPENDENCY / RUNTIME REQUIRED"
                },
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                letterSpacing = 0.6.sp,
                color = amber
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(subtleSurfaceBg)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${perm.name} (${perm.requiredVersion})",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = textPrimary
            )
            Text(
                text = "Why needed: ${perm.reason}",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = textSecondary
            )
            Text(
                text = "Source: ${perm.installSource}",
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = textSecondary
            )
            Text(
                text = "Environment: ${perm.targetEnvironment} · Disk: ${perm.diskRequirement}",
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = textSecondary
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onApprove,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("inline_agent_allow_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = accentColor)
            ) {
                Text(
                    text = if (perm.ecosystem.equals("browser_domain", ignoreCase = true)) "Allow domain" else "Allow installation",
                    fontSize = 13.sp
                )
            }
            OutlinedButton(
                onClick = onDeny,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("inline_agent_deny_btn")
            ) {
                Text("Not now", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun InlineExpandableDiffSection(
    changes: List<InlineFileChangeSummary>,
    expandedPath: String?,
    onTogglePath: (String) -> Unit,
    isDark: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    subtleSurfaceBg: Color,
    accentColor: Color,
    emerald: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("inline_agent_diff_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        changes.take(8).forEachIndexed { idx, change ->
            val verb = when (change.kind) {
                DiffChangeKind.ADDED -> "Added"
                DiffChangeKind.DELETED -> "Deleted"
                DiffChangeKind.MODIFIED -> if (change.relativePath.contains("gradle", true) || change.relativePath.endsWith(".json", true)) "Updated" else "Modified"
                DiffChangeKind.CONFLICT -> "Resolved"
            }
            val badgeColor = when (change.kind) {
                DiffChangeKind.ADDED -> emerald
                DiffChangeKind.DELETED -> MaterialTheme.colorScheme.error
                else -> accentColor
            }
            val isFileExpanded = expandedPath == change.relativePath
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onTogglePath(change.relativePath) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("inline_agent_diff_file_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Code,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "$verb: ${change.relativePath}",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "+${change.addedLines}/-${change.removedLines}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = textSecondary
                    )
                    Icon(
                        imageVector = if (isFileExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (isFileExpanded) "Hide diff" else "Inspect diff",
                        tint = textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = isFileExpanded && change.unifiedDiffLines.isNotEmpty()) {
                    var showAllDiffLines by remember(change.relativePath) { mutableStateOf(false) }
                    val visibleLines = if (showAllDiffLines) change.unifiedDiffLines.take(120) else change.unifiedDiffLines.take(24)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(subtleSurfaceBg)
                            .padding(8.dp)
                            .testTag("inline_agent_diff_body_$idx"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        visibleLines.forEach { line ->
                            val lineColor = when {
                                line.startsWith("+") -> emerald
                                line.startsWith("-") -> MaterialTheme.colorScheme.error
                                else -> textSecondary
                            }
                            Text(
                                text = line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = lineColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (change.unifiedDiffLines.size > 24) {
                            Text(
                                text = if (showAllDiffLines) {
                                    "Show fewer diff lines"
                                } else {
                                    "Show more (${change.unifiedDiffLines.size - 24} more lines)"
                                },
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = accentColor,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 32.dp)
                                    .clickable { showAllDiffLines = !showAllDiffLines }
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineTimelineStepRow(
    step: InlineTaskStep,
    isLast: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    connectorColor: Color,
    accent: Color,
    emerald: Color,
    amber: Color
) {
    val isSingleActiveRunning = step.status == InlineTaskStepStatus.RUNNING
    val activeAlpha = if (isSingleActiveRunning) {
        val infinite = rememberInfiniteTransition(label = "step_pulse_${step.id}")
        infinite.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "step_alpha_${step.id}"
        ).value
    } else {
        1f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .testTag("inline_agent_step_${step.id}"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(18.dp)
        ) {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                when (step.status) {
                    InlineTaskStepStatus.COMPLETED -> Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Completed",
                        tint = emerald,
                        modifier = Modifier.size(15.dp)
                    )
                    InlineTaskStepStatus.FAILED -> Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Failed",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                    InlineTaskStepStatus.PAUSED -> Icon(
                        imageVector = Icons.Outlined.PauseCircleOutline,
                        contentDescription = "Paused",
                        tint = amber,
                        modifier = Modifier.size(15.dp)
                    )
                    InlineTaskStepStatus.RUNNING -> Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(activeAlpha)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    InlineTaskStepStatus.PENDING, InlineTaskStepStatus.SKIPPED -> Box(
                        modifier = Modifier
                            .size(8.dp)
                            .border(1.5.dp, textSecondary.copy(alpha = 0.45f), CircleShape)
                    )
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.25.dp)
                        .weight(1f, fill = true)
                        .padding(vertical = 2.dp)
                        .background(connectorColor)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 2.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = step.title,
                fontFamily = InterFont,
                fontWeight = if (isSingleActiveRunning) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.5.sp,
                color = if (step.status == InlineTaskStepStatus.PENDING) textSecondary else textPrimary
            )
            if (step.detail.isNotBlank()) {
                Text(
                    text = step.detail,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = textSecondary
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedInlineWebPreview(
    html: String?,
    hostedUrl: String?,
    reloadKey: Int,
    isDesktopViewport: Boolean,
    onLoadingChanged: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val isHosted = !hostedUrl.isNullOrBlank() && SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(hostedUrl)
    val allowedHostedHost = remember(hostedUrl) {
        if (isHosted) com.example.data.ultrapro.SparkTrustPolicyEngine.extractNormalizedHost(hostedUrl.orEmpty()) else null
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = isHosted
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = !isHosted
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    useWideViewPort = isDesktopViewport
                    loadWithOverviewMode = isDesktopViewport
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        if (!isHosted) return true
                        val reqHost = com.example.data.ultrapro.SparkTrustPolicyEngine.extractNormalizedHost(
                            request?.url?.toString().orEmpty()
                        ) ?: return true
                        return allowedHostedHost == null || !reqHost.equals(allowedHostedHost, ignoreCase = true)
                    }
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        onLoadingChanged(true)
                        onError(null)
                    }
                    override fun onPageFinished(view: WebView?, url: String?) {
                        onLoadingChanged(false)
                    }
                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        onLoadingChanged(false)
                        onError(error?.description?.toString() ?: "Preview render error")
                    }
                }
            }
        },
        update = { webView ->
            webView.settings.useWideViewPort = isDesktopViewport
            webView.settings.loadWithOverviewMode = isDesktopViewport
            webView.settings.blockNetworkLoads = !isHosted
            webView.settings.domStorageEnabled = isHosted
            if (isHosted && hostedUrl != null) {
                val tagKey = "hosted_${hostedUrl}_$reloadKey"
                if (webView.tag != tagKey) {
                    webView.tag = tagKey
                    webView.loadUrl(hostedUrl)
                }
            } else if (!html.isNullOrBlank()) {
                val tagKey = "local_${html.hashCode()}_$reloadKey"
                if (webView.tag != tagKey) {
                    webView.tag = tagKey
                    webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                }
            }
        }
    )
}
