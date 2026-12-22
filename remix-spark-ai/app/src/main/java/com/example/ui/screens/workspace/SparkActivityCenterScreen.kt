package com.example.ui.screens.workspace

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.SparkAutomationsEngine
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.TaskExecutionStatus
import com.example.data.workspace.ActionApprovalManager
import com.example.data.workspace.ApprovalDecisionStatus
import com.example.ui.screens.schedule.ScheduleViewModel
import com.example.ui.theme.LocalSparkTokens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ActivityFilter(val label: String) {
    ALL("All"),
    SCHEDULES("Schedules"),
    AUTOMATIONS("Automations"),
    PLUGINS("Plugins"),
    APPROVALS("Approvals"),
    FAILED("Failed")
}

private data class ActivityFeedEntry(
    val id: String,
    val category: ActivityFilter,
    val title: String,
    val serviceOrPlugin: String,
    val statusLabel: String,
    val isSuccess: Boolean,
    val isFailure: Boolean,
    val isPending: Boolean,
    val summary: String,
    val errorDetail: String,
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val canSafeRetry: Boolean = false,
    val retryAutomationId: String? = null
)

@Composable
fun SparkActivityCenterScreen(
    scheduleViewModel: ScheduleViewModel,
    onBack: () -> Unit,
    onOpenApprovals: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalSparkTokens.current.isDark

    val bgPrimary = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val surfaceCard = if (isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
    val surfaceElevated = if (isDark) Color(0xFF1C1C21) else Color(0xFFFFFFFF)
    val inkPrimary = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111111)
    val inkSecondary = if (isDark) Color(0xFF9E9EA7) else Color(0xFF6B7280)
    val borderSubtle = if (isDark) Color(0xFF2A2A30) else Color(0xFFE5E7EB)

    LaunchedEffect(Unit) {
        SparkAutomationsEngine.ensureInitialized(context)
        ActionApprovalManager.ensureInitialized(context)
    }

    val scheduleState by scheduleViewModel.uiState.collectAsStateWithLifecycle()
    val automationRuns by SparkAutomationsEngine.runHistory.collectAsStateWithLifecycle()
    val allAutomations by SparkAutomationsEngine.automations.collectAsStateWithLifecycle()
    val approvals by ActionApprovalManager.approvals.collectAsStateWithLifecycle()

    var selectedFilter by remember { mutableStateOf(ActivityFilter.ALL) }

    BackHandler(onBack = onBack)

    val feedEntries = remember(scheduleState.allHistory, scheduleState.integrations, automationRuns, approvals) {
        buildList {
            scheduleState.allHistory.forEach { rec ->
                add(
                    ActivityFeedEntry(
                        id = "sch_${rec.executionId}",
                        category = ActivityFilter.SCHEDULES,
                        title = rec.taskTitle,
                        serviceOrPlugin = "Spark Schedule",
                        statusLabel = rec.status.label,
                        isSuccess = rec.status == TaskExecutionStatus.COMPLETED,
                        isFailure = rec.status == TaskExecutionStatus.FAILED,
                        isPending = rec.status == TaskExecutionStatus.AWAITING_USER_APPROVAL ||
                            rec.status == TaskExecutionStatus.AWAITING_PERMISSION,
                        summary = rec.resultSummary.ifBlank { rec.timeline.lastOrNull()?.label.orEmpty() },
                        errorDetail = rec.errorMessage,
                        startedAtMillis = rec.startedAt,
                        completedAtMillis = rec.completedAt.takeIf { it > 0L } ?: rec.startedAt
                    )
                )
            }

            automationRuns.forEach { run ->
                add(
                    ActivityFeedEntry(
                        id = "auto_${run.runId}",
                        category = ActivityFilter.AUTOMATIONS,
                        title = run.automationName,
                        serviceOrPlugin = run.pluginSummary,
                        statusLabel = run.status.label,
                        isSuccess = run.status == AutomationRunStatus.COMPLETED,
                        isFailure = run.status == AutomationRunStatus.FAILED ||
                            run.status == AutomationRunStatus.RECONNECT_REQUIRED,
                        isPending = run.status == AutomationRunStatus.AWAITING_APPROVAL,
                        summary = run.resultSummary,
                        errorDetail = run.errorDetails,
                        startedAtMillis = run.startedAtMillis,
                        completedAtMillis = run.completedAtMillis,
                        canSafeRetry = run.canSafeRetry && run.status == AutomationRunStatus.FAILED,
                        retryAutomationId = run.automationId
                    )
                )
            }

            approvals.forEach { apr ->
                add(
                    ActivityFeedEntry(
                        id = "apr_${apr.id}",
                        category = ActivityFilter.APPROVALS,
                        title = apr.proposedActionTitle,
                        serviceOrPlugin = "${apr.connectedService} (${apr.sourceKind})",
                        statusLabel = apr.status.label,
                        isSuccess = apr.status == ApprovalDecisionStatus.EXECUTED ||
                            apr.status == ApprovalDecisionStatus.APPROVED,
                        isFailure = apr.status == ApprovalDecisionStatus.EXECUTION_FAILED ||
                            apr.status == ApprovalDecisionStatus.REJECTED,
                        isPending = apr.status == ApprovalDecisionStatus.PENDING,
                        summary = apr.resultSummary.ifBlank { apr.targetSummary },
                        errorDetail = if (apr.status == ApprovalDecisionStatus.EXECUTION_FAILED) apr.resultSummary else "",
                        startedAtMillis = apr.createdAtMillis,
                        completedAtMillis = apr.decidedAtMillis.takeIf { it > 0L } ?: apr.createdAtMillis
                    )
                )
            }

            scheduleState.integrations
                .filter { it.isConnected || it.connectedAt > 0L || it.needsAttention }
                .forEach { integ ->
                    val ts = integ.updatedAt.takeIf { it > 0L } ?: integ.connectedAt
                    add(
                        ActivityFeedEntry(
                            id = "plug_${integ.spec.id}_$ts",
                            category = ActivityFilter.PLUGINS,
                            title = "${integ.spec.title} Integration",
                            serviceOrPlugin = integ.connectedAccountLabel.ifBlank { integ.spec.category.label },
                            statusLabel = integ.status.label,
                            isSuccess = integ.isConnected,
                            isFailure = integ.needsAttention,
                            isPending = false,
                            summary = if (integ.isConnected) {
                                "Connected and authorized for Spark AI"
                            } else if (integ.needsAttention) {
                                "Connection requires re-authorization (${integ.status.label})"
                            } else {
                                "Plugin status: ${integ.status.label}"
                            },
                            errorDetail = if (integ.needsAttention) {
                                "Open Plugins to reconnect ${integ.spec.title}."
                            } else {
                                ""
                            },
                            startedAtMillis = integ.connectedAt.takeIf { it > 0L } ?: ts,
                            completedAtMillis = ts
                        )
                    )
                }
        }.sortedByDescending { it.completedAtMillis }
    }

    val displayed = remember(feedEntries, selectedFilter) {
        when (selectedFilter) {
            ActivityFilter.ALL -> feedEntries
            ActivityFilter.FAILED -> feedEntries.filter { it.isFailure }
            else -> feedEntries.filter { it.category == selectedFilter }
        }
    }

    val timeFmt = remember { SimpleDateFormat("MMM d • h:mm a", Locale.US) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .testTag("spark_activity_center_screen"),
        containerColor = bgPrimary,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bgPrimary)
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 12.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(48.dp)
                            .testTag("activity_center_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = inkPrimary)
                    }
                    Text(
                        text = "Activity Center",
                        color = inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                HorizontalDivider(color = borderSubtle, thickness = 0.6.dp)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 680.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityFilter.entries.forEach { filter ->
                    val selected = filter == selectedFilter
                    Surface(
                        onClick = { selectedFilter = filter },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) inkPrimary else surfaceCard,
                        border = BorderStroke(0.8.dp, if (selected) inkPrimary else borderSubtle),
                        modifier = Modifier.testTag("activity_filter_${filter.name.lowercase(Locale.ROOT)}")
                    ) {
                        Text(
                            text = filter.label,
                            color = if (selected) bgPrimary else inkSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            if (displayed.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = inkSecondary, modifier = Modifier.size(34.dp))
                        Text("No recorded activity", color = inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Completed schedules, automations, plugin events, and approval decisions will appear here.",
                            color = inkSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(displayed, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = surfaceElevated,
                            border = BorderStroke(0.8.dp, borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val icon = when (entry.category) {
                                        ActivityFilter.SCHEDULES -> Icons.Default.Schedule
                                        ActivityFilter.AUTOMATIONS -> Icons.Default.Bolt
                                        ActivityFilter.PLUGINS -> Icons.Default.Extension
                                        ActivityFilter.APPROVALS -> Icons.Default.VerifiedUser
                                        else -> Icons.Default.History
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(surfaceCard),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(icon, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(17.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title,
                                            color = inkPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.serviceOrPlugin} · ${if (entry.completedAtMillis > 0L) timeFmt.format(Date(entry.completedAtMillis)) else "Recent"}",
                                            color = inkSecondary,
                                            fontSize = 11.5.sp
                                        )
                                    }

                                    val statusColor = when {
                                        entry.isSuccess -> Color(0xFF1E8E3E)
                                        entry.isFailure -> Color(0xFFDC2626)
                                        entry.isPending -> Color(0xFFD97706)
                                        else -> inkSecondary
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (entry.isFailure) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = statusColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = entry.statusLabel,
                                            color = statusColor,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (entry.summary.isNotBlank()) {
                                    Text(
                                        text = entry.summary,
                                        color = inkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (entry.isPending && entry.category == ActivityFilter.APPROVALS) {
                                    TextButton(
                                        onClick = onOpenApprovals,
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                    ) {
                                        Text("Review in Approval Center", color = Color(0xFF0A84FF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else if (entry.canSafeRetry && entry.retryAutomationId != null) {
                                    val targetAuto = allAutomations.firstOrNull { it.id == entry.retryAutomationId }
                                    if (targetAuto != null) {
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    val res = SparkAutomationsEngine.runAutomationNow(context, targetAuto)
                                                    Toast.makeText(context, "Retry: ${res.status.label}", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Safe Retry", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
