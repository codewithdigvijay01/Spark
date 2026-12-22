package com.example.ui.screens.automations

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.automations.AutomationRunRecord
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.SparkAutomationsEngine
import com.example.data.gemini.GeminiRestClient
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.workspace.ActionApprovalManager
import com.example.data.workspace.ApprovalDecisionStatus
import com.example.data.workspace.PendingActionApproval
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

enum class ActionInboxCategory(val label: String) {
    ALL("All"),
    PENDING_APPROVAL("Approvals"),
    NEEDS_ATTENTION("Attention"),
    UPCOMING_SCHEDULE("Upcoming"),
    COMPLETED_REVIEW("Completed")
}

data class UnifiedInboxItem(
    val id: String,
    val sourceId: String,
    val category: ActionInboxCategory,
    val title: String,
    val subtitle: String,
    val detail: String,
    val timestampMillis: Long,
    val statusBadge: String,
    val canApprove: Boolean = false,
    val canRetry: Boolean = false,
    val canOpenPlugins: Boolean = false,
    val canOpenSchedule: Boolean = false,
    val canDismiss: Boolean = false,
    val rawApproval: PendingActionApproval? = null,
    val rawRunRecord: AutomationRunRecord? = null
)

/**
 * Pure aggregator for Unified Action Inbox:
 * Centralizes real items from ActionApprovalManager, SparkAutomationsEngine, and ScheduleRepository
 * while preserving original source IDs and preventing duplicate entries or synthetic alerts.
 */
object UnifiedActionInboxAggregator {
    fun aggregate(
        approvals: List<PendingActionApproval>,
        runHistory: List<AutomationRunRecord>,
        scheduledTasks: List<ScheduledTaskItem>
    ): List<UnifiedInboxItem> {
        val items = mutableListOf<UnifiedInboxItem>()
        val seenKeys = mutableSetOf<String>()

        // 1. Pending Approvals
        approvals
            .filter { it.status == ApprovalDecisionStatus.PENDING }
            .forEach { apr ->
                val dedupKey = "approval:${apr.id}"
                if (seenKeys.add(dedupKey)) {
                    items += UnifiedInboxItem(
                        id = dedupKey,
                        sourceId = apr.id,
                        category = ActionInboxCategory.PENDING_APPROVAL,
                        title = apr.proposedActionTitle,
                        subtitle = "${apr.connectedService} · ${apr.sourceKind}",
                        detail = apr.dataUsedPreview.ifBlank { apr.expectedOutcome },
                        timestampMillis = apr.createdAtMillis,
                        statusBadge = "Approval required",
                        canApprove = true,
                        rawApproval = apr
                    )
                }
            }

        // 2. Failed & Reconnect-Required Automations (latest per automation, non-dismissed)
        val latestAttentionByAutomation = linkedMapOf<String, AutomationRunRecord>()
        runHistory
            .filter { !it.dismissedFromInbox && (it.status == AutomationRunStatus.FAILED || it.status == AutomationRunStatus.RECONNECT_REQUIRED) }
            .sortedByDescending { it.completedAtMillis }
            .forEach { rec ->
                latestAttentionByAutomation.putIfAbsent(rec.automationId, rec)
            }
        latestAttentionByAutomation.values.forEach { rec ->
            val dedupKey = "run_attn:${rec.runId}"
            if (seenKeys.add(dedupKey)) {
                val needsReconnect = rec.status == AutomationRunStatus.RECONNECT_REQUIRED
                items += UnifiedInboxItem(
                    id = dedupKey,
                    sourceId = rec.runId,
                    category = ActionInboxCategory.NEEDS_ATTENTION,
                    title = rec.automationName,
                    subtitle = "${rec.actionLabel} · ${rec.pluginSummary}",
                    detail = rec.errorDetails.ifBlank { rec.resultSummary },
                    timestampMillis = rec.completedAtMillis,
                    statusBadge = if (needsReconnect) "Needs connection" else "Failed",
                    canRetry = !needsReconnect && rec.canSafeRetry,
                    canOpenPlugins = needsReconnect,
                    canDismiss = true,
                    rawRunRecord = rec
                )
            }
        }

        // 3. Upcoming Scheduled Tasks (active only)
        scheduledTasks
            .filter { it.isActiveTabTask }
            .sortedBy { it.nextExecutionAt }
            .take(10)
            .forEach { task ->
                val dedupKey = "schedule:${task.taskId}"
                if (seenKeys.add(dedupKey)) {
                    items += UnifiedInboxItem(
                        id = dedupKey,
                        sourceId = task.taskId,
                        category = ActionInboxCategory.UPCOMING_SCHEDULE,
                        title = task.title,
                        subtitle = "Scheduled · ${formatInboxTime(task.nextExecutionAt)}",
                        detail = task.description.ifBlank { task.actionPlan.objective },
                        timestampMillis = task.nextExecutionAt,
                        statusBadge = "Upcoming",
                        canOpenSchedule = true
                    )
                }
            }

        // 4. Completed Automation Outputs Requiring Review (recent non-dismissed)
        runHistory
            .filter { !it.dismissedFromInbox && it.status == AutomationRunStatus.COMPLETED }
            .sortedByDescending { it.completedAtMillis }
            .take(10)
            .forEach { rec ->
                val dedupKey = "run_done:${rec.runId}"
                if (seenKeys.add(dedupKey)) {
                    items += UnifiedInboxItem(
                        id = dedupKey,
                        sourceId = rec.runId,
                        category = ActionInboxCategory.COMPLETED_REVIEW,
                        title = rec.automationName,
                        subtitle = "Completed · ${formatInboxTime(rec.completedAtMillis)}",
                        detail = rec.resultSummary,
                        timestampMillis = rec.completedAtMillis,
                        statusBadge = "Output ready",
                        canDismiss = true,
                        rawRunRecord = rec
                    )
                }
            }

        return items.sortedWith(
            compareBy<UnifiedInboxItem> {
                when (it.category) {
                    ActionInboxCategory.PENDING_APPROVAL -> 0
                    ActionInboxCategory.NEEDS_ATTENTION -> 1
                    ActionInboxCategory.UPCOMING_SCHEDULE -> 2
                    ActionInboxCategory.COMPLETED_REVIEW -> 3
                    ActionInboxCategory.ALL -> 4
                }
            }.thenByDescending { it.timestampMillis }
        )
    }
}

/**
 * Part 10 — Unified Action Inbox:
 * Accessible from Sidebar -> My Tools -> Action Inbox.
 * Centralizes real pending approvals, failed / needs-input automations, upcoming scheduled tasks,
 * and completed automation outputs without duplicating data or fabricating alerts.
 */
@Composable
fun UnifiedActionInboxScreen(
    onBack: () -> Unit,
    onOpenApprovals: () -> Unit,
    onOpenMissionControl: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenSchedule: () -> Unit,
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

    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf(ActionInboxCategory.ALL) }
    var expandedItemId by remember { mutableStateOf<String?>(null) }

    val isOffline = remember(context) { !GeminiRestClient.isNetworkAvailable(context) }

    LaunchedEffect(context) {
        try {
            ActionApprovalManager.ensureInitialized(context)
            SparkAutomationsEngine.ensureInitialized(context)
            loadError = null
        } catch (e: Exception) {
            loadError = e.localizedMessage ?: "Couldn't load inbox sources."
        } finally {
            isLoading = false
        }
    }

    val approvals by ActionApprovalManager.approvals.collectAsState()
    val runHistory by SparkAutomationsEngine.runHistory.collectAsState()
    val automations by SparkAutomationsEngine.automations.collectAsState()
    val scheduledTasks by remember(scheduleRepo, ownerId) {
        scheduleRepo.observeTasks(ownerId)
    }.collectAsState(initial = emptyList())

    val allItems = remember(approvals, runHistory, scheduledTasks) {
        UnifiedActionInboxAggregator.aggregate(
            approvals = approvals,
            runHistory = runHistory,
            scheduledTasks = scheduledTasks
        )
    }

    val visibleItems = remember(allItems, selectedCategory) {
        if (selectedCategory == ActionInboxCategory.ALL) allItems
        else allItems.filter { it.category == selectedCategory }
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
            .testTag("unified_action_inbox_screen")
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
                    modifier = Modifier.testTag("action_inbox_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = tokens.text
                    )
                }
                Column {
                    Text(
                        text = "Action Inbox",
                        style = typo.sectionHeading,
                        color = tokens.text
                    )
                    Text(
                        text = if (allItems.isEmpty()) "All clear" else "${allItems.size} items from your workspace",
                        style = typo.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(surfaceMuted)
                    .border(1.dp, borderColor, RoundedCornerShape(100.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenMissionControl()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("action_inbox_open_mission_control")
            ) {
                Text(
                    text = "Mission Control",
                    style = typo.uiLabel,
                    color = tokens.text
                )
            }
        }

        // Offline indicator
        if (isOffline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("action_inbox_offline_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WifiOff,
                    contentDescription = "Offline",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Offline mode · Showing cached approvals, schedules, and run history.",
                    style = typo.uiSecondary,
                    color = tokens.text
                )
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionInboxCategory.entries.forEach { cat ->
                val count = if (cat == ActionInboxCategory.ALL) allItems.size else allItems.count { it.category == cat }
                val selected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (selected) accentColor else cardColor)
                        .border(1.dp, if (selected) accentColor else borderColor, RoundedCornerShape(100.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            selectedCategory = cat
                        }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                        .testTag("action_inbox_filter_${cat.name.lowercase(Locale.US)}")
                ) {
                    Text(
                        text = if (count > 0) "${cat.label} · $count" else cat.label,
                        style = typo.uiLabel,
                        color = if (selected) onAccentColor else tokens.text
                    )
                }
            }
        }

        if (actionFeedback != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (tokens.isDark) 0.16f else 0.10f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = actionFeedback.orEmpty(),
                    style = typo.uiSecondary,
                    color = tokens.text,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Dismiss",
                    style = typo.uiLabel,
                    color = accentColor,
                    modifier = Modifier
                        .clickable { actionFeedback = null }
                        .padding(start = 10.dp)
                )
            }
        }

        // Content States: Loading / Error / Empty / List
        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accentColor)
                }
            }

            loadError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = tokens.danger,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = loadError.orEmpty(),
                        style = typo.uiBody,
                        color = tokens.text
                    )
                }
            }

            visibleItems.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                        .padding(26.dp)
                        .testTag("action_inbox_empty_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = null,
                        tint = tokens.tertiary,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Your Action Inbox is clear",
                        style = typo.subHeading,
                        color = tokens.text
                    )
                    Text(
                        text = "Pending approvals, failed runs, upcoming scheduled tasks, and completed automation outputs will appear here automatically.",
                        style = typo.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        val isExpanded = expandedItemId == item.id
                        InboxItemCard(
                            item = item,
                            expanded = isExpanded,
                            cardColor = cardColor,
                            surfaceMuted = surfaceMuted,
                            borderColor = borderColor,
                            accentColor = accentColor,
                            onAccentColor = onAccentColor,
                            tokens = tokens,
                            onToggleExpand = {
                                expandedItemId = if (isExpanded) null else item.id
                            },
                            onApprove = {
                                val apr = item.rawApproval ?: return@InboxItemCard
                                SparkHaptics.tick(context)
                                ActionApprovalManager.markApproved(context, apr.id)
                                actionFeedback = "Approved: ${apr.proposedActionTitle}"
                            },
                            onReject = {
                                val apr = item.rawApproval ?: return@InboxItemCard
                                SparkHaptics.tick(context)
                                ActionApprovalManager.rejectApproval(context, apr.id)
                                actionFeedback = "Rejected: ${apr.proposedActionTitle}"
                            },
                            onRetry = {
                                val rec = item.rawRunRecord ?: return@InboxItemCard
                                SparkHaptics.tick(context)
                                scope.launch {
                                    val auto = automations.firstOrNull { it.id == rec.automationId }
                                    if (auto != null) {
                                        SparkAutomationsEngine.launchAutomationAsync(context, auto)
                                        actionFeedback = "Retrying ${auto.name}..."
                                    } else {
                                        actionFeedback = "Source automation no longer exists."
                                    }
                                }
                            },
                            onOpenSource = {
                                SparkHaptics.tick(context)
                                when (item.category) {
                                    ActionInboxCategory.PENDING_APPROVAL -> onOpenApprovals()
                                    ActionInboxCategory.UPCOMING_SCHEDULE -> onOpenSchedule()
                                    ActionInboxCategory.NEEDS_ATTENTION -> {
                                        if (item.canOpenPlugins) onOpenPlugins() else onOpenMissionControl()
                                    }
                                    else -> onOpenMissionControl()
                                }
                            },
                            onDismiss = {
                                val rec = item.rawRunRecord ?: return@InboxItemCard
                                SparkHaptics.tick(context)
                                SparkAutomationsEngine.dismissRunFromInbox(context, rec.runId)
                                actionFeedback = "Dismissed ${rec.automationName}."
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxItemCard(
    item: UnifiedInboxItem,
    expanded: Boolean,
    cardColor: Color,
    surfaceMuted: Color,
    borderColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    tokens: SparkTokens,
    onToggleExpand: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRetry: () -> Unit,
    onOpenSource: () -> Unit,
    onDismiss: () -> Unit
) {
    val typo = LocalSparkTypography.current
    val badgeColor = when (item.category) {
        ActionInboxCategory.PENDING_APPROVAL -> accentColor
        ActionInboxCategory.NEEDS_ATTENTION -> if (item.canOpenPlugins) Color(0xFFF59E0B) else tokens.danger
        ActionInboxCategory.UPCOMING_SCHEDULE -> tokens.secondary
        ActionInboxCategory.COMPLETED_REVIEW -> Color(0xFF22C55E)
        ActionInboxCategory.ALL -> tokens.secondary
    }
    val leadingIcon = when (item.category) {
        ActionInboxCategory.PENDING_APPROVAL -> Icons.Outlined.VerifiedUser
        ActionInboxCategory.NEEDS_ATTENTION -> if (item.canOpenPlugins) Icons.Outlined.LinkOff else Icons.Outlined.ErrorOutline
        ActionInboxCategory.UPCOMING_SCHEDULE -> Icons.Outlined.Schedule
        ActionInboxCategory.COMPLETED_REVIEW -> Icons.Outlined.CheckCircle
        ActionInboxCategory.ALL -> Icons.Outlined.Inbox
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onToggleExpand)
            .padding(14.dp)
            .testTag("inbox_item_${item.sourceId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = item.statusBadge,
                tint = badgeColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = typo.uiBody,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text,
                    maxLines = if (expanded) 4 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = item.statusBadge,
                    style = typo.uiLabel,
                    color = badgeColor
                )
            }
        }

        if (item.detail.isNotBlank()) {
            Text(
                text = item.detail,
                style = typo.uiSecondary,
                color = tokens.secondary,
                maxLines = if (expanded) 10 else 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.canApprove) {
                InboxActionButton(
                    label = "Approve",
                    icon = Icons.Outlined.Check,
                    bg = accentColor,
                    fg = onAccentColor,
                    tag = "inbox_approve_${item.sourceId}",
                    onClick = onApprove
                )
                InboxActionButton(
                    label = "Reject",
                    icon = Icons.Outlined.Close,
                    bg = tokens.danger.copy(alpha = 0.12f),
                    fg = tokens.danger,
                    tag = "inbox_reject_${item.sourceId}",
                    onClick = onReject
                )
            }
            if (item.canRetry) {
                InboxActionButton(
                    label = "Retry",
                    icon = Icons.Outlined.Refresh,
                    bg = accentColor.copy(alpha = 0.14f),
                    fg = accentColor,
                    tag = "inbox_retry_${item.sourceId}",
                    onClick = onRetry
                )
            }
            InboxActionButton(
                label = if (item.canOpenPlugins) "Connect" else "Open",
                icon = Icons.Outlined.OpenInNew,
                bg = surfaceMuted,
                fg = tokens.text,
                tag = "inbox_open_${item.sourceId}",
                onClick = onOpenSource
            )
            if (item.canDismiss) {
                InboxActionButton(
                    label = "Dismiss",
                    icon = Icons.Outlined.Close,
                    bg = Color.Transparent,
                    fg = tokens.secondary,
                    tag = "inbox_dismiss_${item.sourceId}",
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
private fun InboxActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bg: Color,
    fg: Color,
    tag: String,
    onClick: () -> Unit
) {
    val typo = LocalSparkTypography.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = typo.uiLabel,
            color = fg
        )
    }
}

private fun formatInboxTime(millis: Long): String {
    if (millis <= 0L) return "Scheduled"
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(millis))
}
