package com.example.ui.screens.automations

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.automations.AutomationRunRecord
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.LiveAutomationExecution
import com.example.data.automations.SparkAutomation
import com.example.data.automations.SparkAutomationsEngine
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduledTaskItem
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

enum class MissionControlFilter(val label: String) {
    ALL("All"),
    RUNNING("Running"),
    UPCOMING("Upcoming"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    HISTORY("History")
}

/**
 * Pure filtering helper for Mission Control — easily verifiable in JVM unit tests.
 */
object MissionControlFilterLogic {
    fun filterAutomations(
        automations: List<SparkAutomation>,
        runningIds: Set<String>,
        filter: MissionControlFilter,
        query: String
    ): List<SparkAutomation> {
        val q = query.trim().lowercase(Locale.US)
        return automations.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase(Locale.US).contains(q) ||
                item.description.lowercase(Locale.US).contains(q) ||
                item.triggerSummary.lowercase(Locale.US).contains(q)
            val matchesFilter = when (filter) {
                MissionControlFilter.ALL -> true
                MissionControlFilter.RUNNING -> item.id in runningIds
                MissionControlFilter.PAUSED -> !item.isActive
                MissionControlFilter.COMPLETED -> item.lastRunStatus == AutomationRunStatus.COMPLETED
                MissionControlFilter.FAILED -> item.lastRunStatus == AutomationRunStatus.FAILED ||
                    item.lastRunStatus == AutomationRunStatus.RECONNECT_REQUIRED
                MissionControlFilter.UPCOMING, MissionControlFilter.HISTORY -> false
            }
            matchesQuery && matchesFilter
        }
    }

    fun filterHistory(
        history: List<AutomationRunRecord>,
        filter: MissionControlFilter,
        query: String
    ): List<AutomationRunRecord> {
        val q = query.trim().lowercase(Locale.US)
        return history.filter { rec ->
            val matchesQuery = q.isEmpty() ||
                rec.automationName.lowercase(Locale.US).contains(q) ||
                rec.resultSummary.lowercase(Locale.US).contains(q) ||
                rec.errorDetails.lowercase(Locale.US).contains(q)
            val matchesFilter = when (filter) {
                MissionControlFilter.ALL, MissionControlFilter.HISTORY -> true
                MissionControlFilter.COMPLETED -> rec.status == AutomationRunStatus.COMPLETED
                MissionControlFilter.FAILED -> rec.status == AutomationRunStatus.FAILED ||
                    rec.status == AutomationRunStatus.RECONNECT_REQUIRED
                else -> false
            }
            matchesQuery && matchesFilter
        }
    }
}

/**
 * Part 9 — Automation Mission Control:
 * Real-time automation monitoring workspace displaying Running automations, Upcoming scheduled tasks,
 * Paused tasks, Completed & Failed runs, Execution History, actual step-by-step progress, real logs,
 * filters/search, and Pause / Resume / Cancel / Retry controls.
 * Never fabricates percentages, completion estimates, or fake running tasks.
 */
@Composable
fun AutomationMissionControlScreen(
    onBack: () -> Unit,
    onOpenAutomationsBuilder: () -> Unit,
    onOpenSchedule: () -> Unit = {},
    tokens: SparkTokens = LocalSparkTokens.current,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val typo = LocalSparkTypography.current

    val scheduleRepo = remember(context) { ScheduleRepository(context.applicationContext) }
    val ownerId = remember(scheduleRepo) { scheduleRepo.resolveCurrentOwnerId() }

    LaunchedEffect(context) {
        SparkAutomationsEngine.ensureInitialized(context)
    }

    val automations by SparkAutomationsEngine.automations.collectAsState()
    val runHistory by SparkAutomationsEngine.runHistory.collectAsState()
    val runningIds by SparkAutomationsEngine.runningAutomationIds.collectAsState()
    val liveExecutions by SparkAutomationsEngine.liveExecutions.collectAsState()
    val scheduledTasks by remember(scheduleRepo, ownerId) {
        scheduleRepo.observeTasks(ownerId)
    }.collectAsState(initial = emptyList())

    var selectedFilter by remember { mutableStateOf(MissionControlFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var statusToast by remember { mutableStateOf<String?>(null) }

    val upcomingTasks = remember(scheduledTasks, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        scheduledTasks.filter { task ->
            task.isActiveTabTask && (
                q.isEmpty() ||
                    task.title.lowercase(Locale.US).contains(q) ||
                    task.description.lowercase(Locale.US).contains(q)
                )
        }.sortedBy { it.nextExecutionAt }
    }

    val filteredLiveExecutions = remember(liveExecutions, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        liveExecutions.values.filter { exec ->
            q.isEmpty() ||
                exec.automationName.lowercase(Locale.US).contains(q) ||
                exec.stageLabel.lowercase(Locale.US).contains(q)
        }
    }

    val filteredAutomations = remember(automations, runningIds, selectedFilter, searchQuery) {
        MissionControlFilterLogic.filterAutomations(automations, runningIds, selectedFilter, searchQuery)
    }

    val filteredHistory = remember(runHistory, selectedFilter, searchQuery) {
        MissionControlFilterLogic.filterHistory(runHistory, selectedFilter, searchQuery)
    }

    val bgColor = if (tokens.isDark) Color(0xFF000000) else Color(0xFFF6F7F9)
    val cardColor = if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
    val surfaceMuted = if (tokens.isDark) Color(0xFF1C1C22) else Color(0xFFF1F2F6)
    val borderColor = if (tokens.isDark) Color(0xFF26262E) else Color(0xFFE5E7EE)
    val accentColor = accent.fillColor(tokens.isDark)
    val onAccentColor = accent.onFillColor(tokens.isDark)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .testTag("automation_mission_control_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = {
                        SparkHaptics.tick(context)
                        onBack()
                    },
                    modifier = Modifier.testTag("mission_control_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = tokens.text
                    )
                }
                Column {
                    Text(
                        text = "Mission Control",
                        style = typo.sectionHeading,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${liveExecutions.size} running · ${automations.count { it.isActive }} active · ${upcomingTasks.size} upcoming",
                        style = typo.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(surfaceMuted)
                    .border(1.dp, borderColor, RoundedCornerShape(100.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenAutomationsBuilder()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("mission_control_manage_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Manage automations",
                    tint = tokens.text,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Manage",
                    style = typo.uiLabel,
                    color = tokens.text
                )
            }
        }

        // Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(cardColor)
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search automations",
                tint = tokens.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search automations, schedules, or logs",
                        style = typo.uiBody,
                        color = tokens.tertiary
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = typo.uiBody.copy(color = tokens.text),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mission_control_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear search",
                    tint = tokens.secondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { searchQuery = "" }
                )
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MissionControlFilter.entries.forEach { filter ->
                val selected = selectedFilter == filter
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (selected) accentColor else cardColor)
                        .border(
                            1.dp,
                            if (selected) accentColor else borderColor,
                            RoundedCornerShape(100.dp)
                        )
                        .clickable {
                            SparkHaptics.tick(context)
                            selectedFilter = filter
                        }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                        .testTag("mission_control_filter_${filter.name.lowercase(Locale.US)}")
                ) {
                    Text(
                        text = filter.label,
                        style = typo.uiLabel,
                        color = if (selected) onAccentColor else tokens.text
                    )
                }
            }
        }

        // Part 8: Genuinely Calculated Automation Health Score Card
        val healthReport = remember(runHistory, automations) {
            SparkAutomationsEngine.calculateHealthReport(runHistory, automations)
        }
        val healthColor = when {
            healthReport.scorePercent == null -> tokens.secondary
            healthReport.scorePercent >= 90 -> Color(0xFF22C55E)
            healthReport.scorePercent >= 70 -> Color(0xFFF59E0B)
            else -> Color(0xFFEF4444)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(cardColor)
                .border(0.85.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("mission_control_health_card"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AUTOMATION HEALTH",
                        style = typo.sectionLabel,
                        color = tokens.secondary
                    )
                    Text(
                        text = if (healthReport.scorePercent != null) {
                            "${healthReport.scorePercent}% · ${healthReport.statusLabel}"
                        } else {
                            healthReport.statusLabel
                        },
                        style = typo.subHeading,
                        color = healthColor
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(healthColor.copy(alpha = if (tokens.isDark) 0.16f else 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "${healthReport.evaluatedExecutions} evaluated",
                        style = typo.uiSecondary.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = healthColor
                    )
                }
            }
            if (healthReport.evaluatedExecutions > 0) {
                Text(
                    text = "${healthReport.successfulRuns} succeeded · ${healthReport.failedRuns + healthReport.reconnectRequiredRuns} failed · Recent reliability: ${healthReport.recentReliabilityPercent}%",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
                if (!healthReport.latestErrorSummary.isNullOrBlank()) {
                    Text(
                        text = "Latest error: ${healthReport.latestErrorSummary}",
                        style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                        color = Color(0xFFEF4444),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = "Health score calculates automatically after your first real automation execution.",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            }
        }

        if (statusToast != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (tokens.isDark) 0.16f else 0.10f))
                    .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusToast.orEmpty(),
                    style = typo.uiSecondary,
                    color = tokens.text,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "OK",
                    style = typo.uiLabel,
                    color = accentColor,
                    modifier = Modifier
                        .clickable { statusToast = null }
                        .padding(start = 10.dp)
                )
            }
        }

        // Main Scrollable Workspace
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Running Executions
            if ((selectedFilter == MissionControlFilter.ALL || selectedFilter == MissionControlFilter.RUNNING) &&
                filteredLiveExecutions.isNotEmpty()
            ) {
                item(key = "hdr_running") {
                    Text(
                        text = "RUNNING NOW (${filteredLiveExecutions.size})",
                        style = typo.sectionLabel,
                        color = accentColor
                    )
                }
                items(filteredLiveExecutions, key = { "live_${it.automationId}" }) { live ->
                    LiveExecutionCard(
                        execution = live,
                        cardColor = cardColor,
                        borderColor = borderColor,
                        accentColor = accentColor,
                        tokens = tokens,
                        onCancel = {
                            SparkHaptics.tick(context)
                            scope.launch {
                                val ok = SparkAutomationsEngine.cancelRunningAutomation(context, live.automationId)
                                statusToast = if (ok) "Cancelled ${live.automationName}." else "Already finished."
                            }
                        }
                    )
                }
            }

            // Upcoming Scheduled Tasks
            if ((selectedFilter == MissionControlFilter.ALL || selectedFilter == MissionControlFilter.UPCOMING) &&
                upcomingTasks.isNotEmpty()
            ) {
                item(key = "hdr_upcoming") {
                    Text(
                        text = "UPCOMING EXECUTIONS (${upcomingTasks.size})",
                        style = typo.sectionLabel,
                        color = tokens.secondary
                    )
                }
                items(upcomingTasks.take(12), key = { "up_${it.taskId}" }) { task ->
                    UpcomingScheduleRowCard(
                        task = task,
                        cardColor = cardColor,
                        borderColor = borderColor,
                        tokens = tokens,
                        onOpenSchedule = onOpenSchedule
                    )
                }
            }

            // Configured Automations (Active / Paused / Failed)
            if (selectedFilter != MissionControlFilter.UPCOMING &&
                selectedFilter != MissionControlFilter.HISTORY &&
                filteredAutomations.isNotEmpty()
            ) {
                item(key = "hdr_automations") {
                    Text(
                        text = "AUTOMATIONS (${filteredAutomations.size})",
                        style = typo.sectionLabel,
                        color = tokens.secondary
                    )
                }
                items(filteredAutomations, key = { "auto_${it.id}" }) { auto ->
                    val isRunning = auto.id in runningIds
                    AutomationMonitorCard(
                        automation = auto,
                        isRunning = isRunning,
                        cardColor = cardColor,
                        surfaceMuted = surfaceMuted,
                        borderColor = borderColor,
                        accentColor = accentColor,
                        tokens = tokens,
                        onRunOrRetry = {
                            SparkHaptics.tick(context)
                            SparkAutomationsEngine.launchAutomationAsync(context, auto)
                            statusToast = "Started ${auto.name}."
                        },
                        onPauseOrResume = {
                            SparkHaptics.tick(context)
                            scope.launch {
                                if (auto.isActive) {
                                    SparkAutomationsEngine.pauseAutomation(context, auto.id)
                                    statusToast = "Paused ${auto.name}."
                                } else {
                                    SparkAutomationsEngine.resumeAutomation(context, auto.id)
                                    statusToast = "Resumed ${auto.name}."
                                }
                            }
                        },
                        onCancel = {
                            SparkHaptics.tick(context)
                            scope.launch {
                                SparkAutomationsEngine.cancelRunningAutomation(context, auto.id)
                                statusToast = "Cancelled ${auto.name}."
                            }
                        }
                    )
                }
            }

            // Execution History & Real Logs
            if (filteredHistory.isNotEmpty()) {
                item(key = "hdr_history") {
                    Text(
                        text = "EXECUTION HISTORY & LOGS (${filteredHistory.size})",
                        style = typo.sectionLabel,
                        color = tokens.secondary
                    )
                }
                items(filteredHistory.take(25), key = { "hist_${it.runId}" }) { record ->
                    ExecutionHistoryLogCard(
                        record = record,
                        cardColor = cardColor,
                        surfaceMuted = surfaceMuted,
                        borderColor = borderColor,
                        accentColor = accentColor,
                        tokens = tokens,
                        onRetry = if (record.status == AutomationRunStatus.FAILED && record.canSafeRetry) {
                            {
                                SparkHaptics.tick(context)
                                scope.launch {
                                    val automation = automations.firstOrNull { it.id == record.automationId }
                                    if (automation != null) {
                                        SparkAutomationsEngine.launchAutomationAsync(context, automation)
                                        statusToast = "Retrying ${record.automationName}."
                                    }
                                }
                            }
                        } else null
                    )
                }
            }

            // Honest Empty State
            val nothingVisible = filteredLiveExecutions.isEmpty() &&
                (selectedFilter != MissionControlFilter.ALL && selectedFilter != MissionControlFilter.UPCOMING || upcomingTasks.isEmpty()) &&
                filteredAutomations.isEmpty() &&
                filteredHistory.isEmpty()
            if (nothingVisible) {
                item(key = "empty_mission_control") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(cardColor)
                            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                            .padding(24.dp)
                            .testTag("mission_control_empty_state"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = tokens.tertiary,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "No matching automations or logs"
                            } else {
                                "Nothing in ${selectedFilter.label.lowercase(Locale.US)} yet"
                            },
                            style = typo.subHeading,
                            color = tokens.text
                        )
                        Text(
                            text = "Real running tasks, scheduled triggers, and execution logs appear here automatically as automations run.",
                            style = typo.uiSecondary,
                            color = tokens.secondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(accentColor)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onOpenAutomationsBuilder()
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Open Automations",
                                style = typo.uiLabel,
                                color = onAccentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveExecutionCard(
    execution: LiveAutomationExecution,
    cardColor: Color,
    borderColor: Color,
    accentColor: Color,
    tokens: SparkTokens,
    onCancel: () -> Unit
) {
    val typo = LocalSparkTypography.current
    var showLogs by remember(execution.automationId) { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardColor)
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("mission_control_live_${execution.automationId}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accentColor
                )
                Column {
                    Text(
                        text = execution.automationName,
                        style = typo.uiBody,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${execution.stepText} · ${execution.stageLabel}",
                        style = typo.uiSecondary,
                        color = accentColor
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(tokens.danger.copy(alpha = 0.12f))
                    .clickable(enabled = !execution.isCanceling, onClick = onCancel)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("mission_control_cancel_${execution.automationId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Cancel,
                    contentDescription = "Cancel running automation",
                    tint = tokens.danger,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (execution.isCanceling) "Canceling" else "Cancel",
                    style = typo.uiLabel,
                    color = tokens.danger
                )
            }
        }

        // Honest Step Dots (no fabricated percentages)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (step in 1..execution.totalSteps.coerceAtLeast(1)) {
                val active = step <= execution.currentStepIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (active) accentColor else borderColor)
                )
            }
        }

        if (execution.logs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showLogs = !showLogs },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = tokens.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Execution logs (${execution.logs.size})",
                        style = typo.uiLabel,
                        color = tokens.secondary
                    )
                }
                Icon(
                    imageVector = if (showLogs) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Toggle logs",
                    tint = tokens.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = showLogs) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (tokens.isDark) Color(0xFF0C0D10) else Color(0xFFF5F6F9))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    execution.logs.forEach { line ->
                        Text(
                            text = line,
                            style = typo.codeBlock,
                            fontSize = (typo.codeSizeSp - 1.5f).coerceAtLeast(11f).sp,
                            color = tokens.secondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingScheduleRowCard(
    task: ScheduledTaskItem,
    cardColor: Color,
    borderColor: Color,
    tokens: SparkTokens,
    onOpenSchedule: () -> Unit
) {
    val typo = LocalSparkTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenSchedule)
            .padding(14.dp)
            .testTag("mission_control_upcoming_${task.taskId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = tokens.secondary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = typo.uiBody,
                fontWeight = FontWeight.Medium,
                color = tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Scheduled · ${formatMissionTime(task.nextExecutionAt)}",
                style = typo.uiSecondary,
                color = tokens.secondary
            )
        }
    }
}

@Composable
private fun AutomationMonitorCard(
    automation: SparkAutomation,
    isRunning: Boolean,
    cardColor: Color,
    surfaceMuted: Color,
    borderColor: Color,
    accentColor: Color,
    tokens: SparkTokens,
    onRunOrRetry: () -> Unit,
    onPauseOrResume: () -> Unit,
    onCancel: () -> Unit
) {
    val typo = LocalSparkTypography.current
    val statusText = when {
        isRunning -> "Running"
        !automation.isActive -> "Paused"
        automation.lastRunStatus == AutomationRunStatus.FAILED -> "Last run failed"
        automation.lastRunStatus == AutomationRunStatus.RECONNECT_REQUIRED -> "Needs connection"
        automation.lastRunStatus == AutomationRunStatus.AWAITING_APPROVAL -> "Awaiting approval"
        automation.lastRunStatus == AutomationRunStatus.COMPLETED -> "Active · Last run succeeded"
        else -> "Active"
    }
    val statusColor = when {
        isRunning -> accentColor
        !automation.isActive -> tokens.secondary
        automation.lastRunStatus == AutomationRunStatus.FAILED -> tokens.danger
        automation.lastRunStatus == AutomationRunStatus.RECONNECT_REQUIRED -> Color(0xFFF59E0B)
        else -> Color(0xFF22C55E)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("mission_control_automation_${automation.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = automation.name,
                    style = typo.uiBody,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${automation.triggerSummary} · ${automation.actionType.label}",
                    style = typo.uiSecondary,
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(statusColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = statusText,
                    style = typo.uiLabel,
                    color = statusColor
                )
            }
        }

        if (automation.lastResultSummary.isNotBlank()) {
            Text(
                text = automation.lastResultSummary,
                style = typo.uiSecondary,
                color = tokens.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRunning) {
                MissionActionChip(
                    label = "Cancel",
                    icon = Icons.Outlined.Cancel,
                    tint = tokens.danger,
                    bg = tokens.danger.copy(alpha = 0.12f),
                    testTag = "mc_card_cancel_${automation.id}",
                    onClick = onCancel
                )
            } else {
                val isFailed = automation.lastRunStatus == AutomationRunStatus.FAILED
                MissionActionChip(
                    label = if (isFailed) "Retry" else "Run Now",
                    icon = if (isFailed) Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                    tint = accentColor,
                    bg = accentColor.copy(alpha = 0.12f),
                    testTag = "mc_card_run_${automation.id}",
                    onClick = onRunOrRetry
                )
                MissionActionChip(
                    label = if (automation.isActive) "Pause" else "Resume",
                    icon = if (automation.isActive) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    tint = tokens.text,
                    bg = surfaceMuted,
                    testTag = "mc_card_toggle_${automation.id}",
                    onClick = onPauseOrResume
                )
            }
        }
    }
}

@Composable
private fun ExecutionHistoryLogCard(
    record: AutomationRunRecord,
    cardColor: Color,
    surfaceMuted: Color,
    borderColor: Color,
    accentColor: Color,
    tokens: SparkTokens,
    onRetry: (() -> Unit)?
) {
    val typo = LocalSparkTypography.current
    var expanded by remember(record.runId) { mutableStateOf(false) }
    val statusIcon = when (record.status) {
        AutomationRunStatus.COMPLETED -> Icons.Outlined.CheckCircle
        AutomationRunStatus.FAILED -> Icons.Outlined.ErrorOutline
        else -> Icons.Outlined.Schedule
    }
    val statusColor = when (record.status) {
        AutomationRunStatus.COMPLETED -> Color(0xFF22C55E)
        AutomationRunStatus.FAILED -> tokens.danger
        AutomationRunStatus.RECONNECT_REQUIRED -> Color(0xFFF59E0B)
        AutomationRunStatus.AWAITING_APPROVAL -> accentColor
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded }
            .padding(14.dp)
            .testTag("mission_control_history_${record.runId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = record.status.label,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = record.automationName,
                        style = typo.uiBody,
                        fontWeight = FontWeight.Medium,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${record.status.label} · ${formatMissionTime(record.completedAtMillis)}",
                        style = typo.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }
            if (onRetry != null) {
                MissionActionChip(
                    label = "Retry",
                    icon = Icons.Outlined.Refresh,
                    tint = accentColor,
                    bg = accentColor.copy(alpha = 0.12f),
                    testTag = "mc_history_retry_${record.runId}",
                    onClick = onRetry
                )
            }
        }

        if (record.resultSummary.isNotBlank()) {
            Text(
                text = record.resultSummary,
                style = typo.uiSecondary,
                color = tokens.secondary,
                maxLines = if (expanded) 12 else 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        AnimatedVisibility(visible = expanded && record.executionLogs.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaceMuted)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Execution Logs",
                    style = typo.uiLabel,
                    color = tokens.text
                )
                HorizontalDivider(thickness = 0.5.dp, color = borderColor)
                record.executionLogs.forEach { logLine ->
                    Text(
                        text = logLine,
                        style = typo.codeBlock,
                        fontSize = (typo.codeSizeSp - 1.5f).coerceAtLeast(11f).sp,
                        color = tokens.secondary
                    )
                }
            }
        }
    }
}

@Composable
private fun MissionActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    bg: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val typo = LocalSparkTypography.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = typo.uiLabel,
            color = tint
        )
    }
}

private fun formatMissionTime(millis: Long): String {
    if (millis <= 0L) return "Not yet run"
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(millis))
}
