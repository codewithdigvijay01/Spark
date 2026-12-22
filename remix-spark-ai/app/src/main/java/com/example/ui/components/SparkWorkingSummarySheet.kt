package com.example.ui.components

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.OrchestratorTaskStatus
import com.example.data.engine.PersistedOrchestratorTask
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import kotlinx.coroutines.delay

/**
 * Formats genuine elapsed wall-clock work duration cleanly:
 * - "Worked for 12s"
 * - "Worked for 10 min"
 * - "Worked for 1 hr 24 min"
 */
fun formatElapsedWorkDuration(elapsedMs: Long, includePrefix: Boolean = true): String {
    val safeMs = elapsedMs.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val core = when {
        totalSeconds < 1L -> "<1s"
        totalSeconds < 60L -> "${totalSeconds}s"
        totalSeconds < 3600L -> {
            val mins = totalSeconds / 60L
            val secs = totalSeconds % 60L
            if (mins < 5L && secs > 0L) "$mins min ${secs}s" else "$mins min"
        }
        else -> {
            val hours = totalSeconds / 3600L
            val remMins = (totalSeconds % 3600L) / 60L
            if (remMins > 0L) "$hours hr $remMins min" else "$hours hr"
        }
    }
    return if (includePrefix) "Worked for $core" else core
}

/**
 * Resolves a genuine, contextual activity label for an AI turn.
 * NEVER returns "Spark AI" as an activity status label.
 */
fun resolveContextualWorkingLabel(
    message: ChatMessage,
    persistedTask: PersistedOrchestratorTask? = null
): String {
    if (!message.errorText.isNullOrBlank() || message.status == "failed") {
        return "Execution failed"
    }
    if (persistedTask != null && !persistedTask.status.isTerminal) {
        val candidate = persistedTask.activeLabel.trim()
        if (candidate.isNotBlank() && !candidate.equals("Spark AI", ignoreCase = true)) {
            return candidate
        }
    }
    val runningEvent = message.activityEvents.lastOrNull { it.status == ExecutionStatus.RUNNING }
        ?: message.activityEvents.lastOrNull()

    val tool = runningEvent?.toolName?.lowercase().orEmpty()
    val op = (runningEvent?.operation ?: message.thinkingStageText.orEmpty()).lowercase()

    return when {
        message.isSearchingWeb || tool in setOf("web_search", "browser_inspect", "product_extraction", "product_comparison") || op.contains("search") ->
            "Searching the web"
        tool in setOf("file_intelligence", "document_reader") || op.contains("pdf") || op.contains("document") ->
            "Reading documents"
        tool in setOf("analyze_image", "vision") || op.contains("image") || op.contains("file") ->
            "Analyzing files"
        tool in setOf("coding_agent", "code_sandbox", "workspace") || op.contains("build") || op.contains("code") ->
            "Building project"
        tool.contains("test") || op.contains("test") ->
            "Running tests"
        tool == "result_verifier" || op.contains("verify") ->
            "Verifying results"
        message.isStreaming && message.text.isNotEmpty() ->
            "Writing response"
        message.isStreaming ->
            "Working"
        else ->
            "Working"
    }
}

fun resolveBackendStatusForMessage(
    message: ChatMessage,
    persistedTask: PersistedOrchestratorTask? = null
): OrchestratorTaskStatus {
    if (persistedTask != null) return persistedTask.status
    val hasFailedTool = message.activityEvents.any { it.status == ExecutionStatus.FAILED }
    return when {
        !message.errorText.isNullOrBlank() || message.status == "failed" -> OrchestratorTaskStatus.FAILED
        message.status == "interrupted" -> OrchestratorTaskStatus.PAUSED
        message.isStreaming && message.isSearchingWeb -> OrchestratorTaskStatus.RESEARCHING
        message.isStreaming && message.text.isEmpty() -> OrchestratorTaskStatus.PLANNING
        message.isStreaming -> OrchestratorTaskStatus.EXECUTING
        hasFailedTool && message.text.isBlank() -> OrchestratorTaskStatus.FAILED
        else -> OrchestratorTaskStatus.COMPLETED
    }
}

/**
 * Phase 6 — Minimal, collapsed-by-default Working Summary strip.
 * Clean neutral surface, hairline separator, live genuine elapsed timer, contextual label (never "Spark AI"),
 * and direct Retry action on failure.
 */
@Composable
fun SparkWorkingSummaryBar(
    message: ChatMessage,
    persistedTask: PersistedOrchestratorTask? = null,
    isGenerating: Boolean = false,
    onOpenDetails: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark

    val isActive = (isGenerating || message.isStreaming || message.isSearchingWeb) &&
        message.errorText.isNullOrBlank() &&
        message.status != "failed"
    val backendStatus = remember(message.status, message.isStreaming, message.isSearchingWeb, message.errorText, message.activityEvents, persistedTask) {
        resolveBackendStatusForMessage(message, persistedTask)
    }
    val hasFailed = backendStatus == OrchestratorTaskStatus.FAILED ||
        message.activityEvents.any { it.status == ExecutionStatus.FAILED }
    val isPaused = backendStatus == OrchestratorTaskStatus.PAUSED

    val startedAt = message.workStartedAtMs ?: persistedTask?.startedAtMs ?: message.createdAtClient
    val completedAt = message.workCompletedAtMs ?: persistedTask?.completedAtMs

    var liveNowMs by remember(message.id, isActive) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(message.id, isActive) {
        while (isActive) {
            liveNowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val realElapsedMs = remember(startedAt, completedAt, liveNowMs, isActive) {
        val end = if (isActive) liveNowMs else (completedAt ?: liveNowMs)
        (end - startedAt).coerceAtLeast(0L)
    }

    val stepCount = remember(message.activityEvents, persistedTask) {
        val fromEvents = message.activityEvents.size
        val fromTask = persistedTask?.steps?.size ?: 0
        maxOf(fromEvents, fromTask)
    }

    val primaryLabel = remember(message, persistedTask, isActive, realElapsedMs, stepCount, hasFailed, isPaused) {
        when {
            isActive -> {
                val activeContext = resolveContextualWorkingLabel(message, persistedTask)
                val secSuffix = if (realElapsedMs >= 1000L) " · ${formatElapsedWorkDuration(realElapsedMs, includePrefix = false)}" else ""
                "$activeContext$secSuffix"
            }
            hasFailed && !message.errorText.isNullOrBlank() -> "Failed · ${formatElapsedWorkDuration(realElapsedMs, includePrefix = false)}"
            isPaused -> "Paused · ${formatElapsedWorkDuration(realElapsedMs, includePrefix = false)}"
            else -> {
                val durationStr = formatElapsedWorkDuration(realElapsedMs, includePrefix = true)
                when {
                    message.groundingSources.isNotEmpty() -> "$durationStr · ${message.groundingSources.size} sources"
                    stepCount > 0 -> "$durationStr · $stepCount steps"
                    else -> durationStr
                }
            }
        }
    }

    val surfaceBg = if (isDark) Color(0xFF141519) else Color(0xFFF7F7F8)
    val borderCol = when {
        hasFailed -> if (isDark) Color(0xFFF87171).copy(alpha = 0.34f) else Color(0xFFDC2626).copy(alpha = 0.28f)
        isDark -> Color.White.copy(alpha = 0.09f)
        else -> Color(0xFFE5E6EB)
    }
    val textPrimary = if (isDark) Color(0xFFE7E9EF) else Color(0xFF1D1E22)
    val textSecondary = if (isDark) Color(0xFF9399A6) else Color(0xFF5F6572)
    val statusDotColor = when {
        hasFailed -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
        isPaused -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        isActive -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
        else -> if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
    }

    val pulseAlpha = if (isActive) {
        val infinite = rememberInfiniteTransition(label = "working_dot_pulse")
        infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "working_dot_alpha"
        ).value
    } else {
        1f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceBg)
            .border(0.75.dp, borderCol, RoundedCornerShape(12.dp))
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onOpenDetails)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .animateContentSize()
            .testTag("spark_working_summary_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(statusDotColor)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = primaryLabel,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("spark_working_summary_label")
            )
            if (hasFailed && !message.errorText.isNullOrBlank()) {
                Text(
                    text = message.errorText.take(80),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.5.sp,
                    color = statusDotColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if ((hasFailed || isPaused) && onRetry != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(statusDotColor.copy(alpha = if (isDark) 0.16f else 0.10f))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("working_summary_retry_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Retry failed task",
                    tint = statusDotColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Retry",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = statusDotColor
                )
            }
        }

        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "Open working summary details",
            tint = textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Phase 6 — Redesigned minimal Working Summary ModalBottomSheet.
 * Clean light/dark neutral typography, thin hairline separators, genuine backend states,
 * expandable step diagnostics, verified sources, and functional Retry / Cancel controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkWorkingSummaryBottomSheet(
    message: ChatMessage,
    persistedTask: PersistedOrchestratorTask? = null,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val sheetBg = if (isDark) Color(0xFF101115) else Color(0xFFFFFFFF)
    val textPrimary = if (isDark) Color(0xFFF2F3F7) else Color(0xFF16171B)
    val textSecondary = if (isDark) Color(0xFF9399A6) else Color(0xFF5F6572)
    val hairline = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE7E8EC)
    val rowBg = if (isDark) Color(0xFF17181E) else Color(0xFFF7F8FA)

    val backendStatus = remember(message, persistedTask) {
        resolveBackendStatusForMessage(message, persistedTask)
    }
    val startedAt = message.workStartedAtMs ?: persistedTask?.startedAtMs ?: message.createdAtClient
    val completedAt = message.workCompletedAtMs ?: persistedTask?.completedAtMs ?: System.currentTimeMillis()
    val elapsedMs = (completedAt - startedAt).coerceAtLeast(0L)

    val statusColor = when (backendStatus) {
        OrchestratorTaskStatus.COMPLETED -> if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
        OrchestratorTaskStatus.FAILED -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
        OrchestratorTaskStatus.PAUSED, OrchestratorTaskStatus.CANCELLED -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        else -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("spark_working_summary_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Title + genuine backend state badge + actual elapsed duration
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Working summary",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatElapsedWorkDuration(elapsedMs, includePrefix = true),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        color = textSecondary,
                        modifier = Modifier.testTag("working_summary_sheet_elapsed")
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = if (isDark) 0.16f else 0.10f))
                        .border(0.75.dp, statusColor.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("working_summary_sheet_status")
                ) {
                    Text(
                        text = backendStatus.label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = statusColor
                    )
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = hairline)

            // Expandable Error Card (when failed or paused)
            val topLevelError = message.errorText ?: persistedTask?.errorMessage
            if (!topLevelError.isNullOrBlank() || backendStatus == OrchestratorTaskStatus.FAILED) {
                var expandError by remember { mutableStateOf(true) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = if (isDark) 0.11f else 0.06f))
                        .border(0.75.dp, statusColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("working_summary_error_box"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandError = !expandError },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Failure details",
                            tint = statusColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Execution issue details",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (expandError) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = "Toggle error details",
                            tint = textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AnimatedVisibility(visible = expandError) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = topLevelError ?: "A tool or generation step did not complete.",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = textSecondary
                            )
                            if (onRetry != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(statusColor)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable {
                                            onDismiss()
                                            onRetry()
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .testTag("working_summary_sheet_retry_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Retry task",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Retry task",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Execution Steps Timeline
            val events = message.activityEvents
            if (events.isNotEmpty()) {
                Text(
                    text = "ACTIVITY STEPS",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = textSecondary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowBg)
                        .border(0.75.dp, hairline, RoundedCornerShape(12.dp))
                ) {
                    events.forEachIndexed { index, ev ->
                        WorkingSummaryEventRow(
                            event = ev,
                            isDark = isDark,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        if (index < events.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = hairline,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            } else if (persistedTask != null && persistedTask.steps.isNotEmpty()) {
                Text(
                    text = "EXECUTION PLAN",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = textSecondary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowBg)
                        .border(0.75.dp, hairline, RoundedCornerShape(12.dp))
                ) {
                    persistedTask.steps.forEachIndexed { idx, step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val iconColor = when (step.status) {
                                ExecutionStatus.COMPLETED -> if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
                                ExecutionStatus.FAILED -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
                                ExecutionStatus.RUNNING -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
                                else -> textSecondary
                            }
                            Icon(
                                imageVector = when (step.status) {
                                    ExecutionStatus.COMPLETED -> Icons.Outlined.CheckCircle
                                    ExecutionStatus.FAILED -> Icons.Outlined.ErrorOutline
                                    ExecutionStatus.CANCELLED -> Icons.Outlined.PauseCircleOutline
                                    else -> Icons.Outlined.Schedule
                                },
                                contentDescription = step.status.name,
                                tint = iconColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = textPrimary
                                )
                                val sub = step.errorMessage ?: step.detail
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        fontFamily = InterFont,
                                        fontSize = 11.5.sp,
                                        color = if (step.status == ExecutionStatus.FAILED) iconColor else textSecondary
                                    )
                                }
                            }
                        }
                        if (idx < persistedTask.steps.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = hairline,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }

            // Verified Sources
            if (message.groundingSources.isNotEmpty()) {
                Text(
                    text = "VERIFIED SOURCES (${message.groundingSources.size})",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = textSecondary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowBg)
                        .border(0.75.dp, hairline, RoundedCornerShape(12.dp))
                ) {
                    message.groundingSources.forEachIndexed { idx, src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = onOpenUrl != null) { onOpenUrl?.invoke(src.uri) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = src.domain,
                                tint = textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = src.title.ifBlank { src.domain },
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = src.domain,
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    color = textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (idx < message.groundingSources.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = hairline,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkingSummaryEventRow(
    event: ActivityEvent,
    isDark: Boolean,
    textPrimary: Color,
    textSecondary: Color
) {
    var expanded by remember(event.eventId) { mutableStateOf(event.status == ExecutionStatus.FAILED) }
    val statusTint = when (event.status) {
        ExecutionStatus.COMPLETED -> if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
        ExecutionStatus.FAILED -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
        ExecutionStatus.RUNNING -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
        else -> textSecondary
    }
    val hasExtraDetail = event.metadata.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = hasExtraDetail) { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when (event.status) {
                    ExecutionStatus.COMPLETED -> Icons.Outlined.CheckCircle
                    ExecutionStatus.FAILED -> Icons.Outlined.ErrorOutline
                    ExecutionStatus.CANCELLED -> Icons.Outlined.PauseCircleOutline
                    else -> Icons.Outlined.Schedule
                },
                contentDescription = event.status.name,
                tint = statusTint,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.operation,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = textPrimary,
                    maxLines = if (expanded) 4 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${event.toolName} · ${event.status.name.lowercase().replaceFirstChar { it.uppercase() }}",
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = if (event.status == ExecutionStatus.FAILED) statusTint else textSecondary
                )
            }
            if (hasExtraDetail) {
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Toggle step details",
                    tint = textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        AnimatedVisibility(visible = expanded && hasExtraDetail) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 26.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                event.metadata.entries.take(6).forEach { (k, v) ->
                    if (v.isNotBlank()) {
                        Text(
                            text = "$k: ${v.take(180)}",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = textSecondary
                        )
                    }
                }
            }
        }
    }
}
