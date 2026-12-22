package com.example.ui.screens.workspace

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.plugins.AutonomousWorkspaceStore
import com.example.data.plugins.PluginOAuthManager
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.ScheduleRepository
import com.example.data.workspace.ActionApprovalManager
import com.example.data.workspace.ApprovalDecisionStatus
import com.example.data.workspace.PendingActionApproval
import com.example.data.workspace.SensitiveActionType
import com.example.ui.theme.LocalSparkTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ApprovalTab(val label: String) {
    PENDING("Pending"),
    HISTORY("History")
}

@Composable
fun ActionApprovalCenterScreen(
    onBack: () -> Unit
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
        ActionApprovalManager.ensureInitialized(context)
    }

    val approvals by ActionApprovalManager.approvals.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(ApprovalTab.PENDING) }
    var busyApprovalIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val pendingItems = remember(approvals) {
        approvals.filter { it.status == ApprovalDecisionStatus.PENDING }
    }
    val historyItems = remember(approvals) {
        approvals.filter { it.status != ApprovalDecisionStatus.PENDING }
    }
    val displayed = if (selectedTab == ApprovalTab.PENDING) pendingItems else historyItems
    val dateFmt = remember { SimpleDateFormat("MMM d • h:mm a", Locale.US) }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .testTag("action_approval_center_screen"),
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
                            .testTag("approval_center_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = inkPrimary)
                    }
                    Text(
                        text = "Action Approvals",
                        color = inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    if (selectedTab == ApprovalTab.HISTORY && historyItems.isNotEmpty()) {
                        TextButton(
                            onClick = { ActionApprovalManager.clearCompletedHistory(context) },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Text("Clear", color = inkSecondary, fontSize = 13.sp)
                        }
                    }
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
            // Segmented tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ApprovalTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val count = if (tab == ApprovalTab.PENDING) pendingItems.size else historyItems.size
                    Surface(
                        onClick = { selectedTab = tab },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) inkPrimary else surfaceCard,
                        border = BorderStroke(0.8.dp, if (selected) inkPrimary else borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approval_tab_${tab.name.lowercase(Locale.ROOT)}")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${tab.label} ($count)",
                                color = if (selected) bgPrimary else inkSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(surfaceCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color(0xFF1E8E3E), modifier = Modifier.size(24.dp))
                        }
                        Text(
                            text = if (selectedTab == ApprovalTab.PENDING) "No pending approvals" else "No approval history yet",
                            color = inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Sending emails, creating or editing calendar events, or modifying connected external data will always pause here for your explicit confirmation.",
                            color = inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(displayed, key = { it.id }) { item ->
                        val isBusy = item.id in busyApprovalIds
                        ApprovalItemCard(
                            item = item,
                            isBusy = isBusy,
                            dateLabel = dateFmt.format(Date(item.createdAtMillis)),
                            surfaceElevated = surfaceElevated,
                            surfaceCard = surfaceCard,
                            inkPrimary = inkPrimary,
                            inkSecondary = inkSecondary,
                            borderSubtle = borderSubtle,
                            bgPrimary = bgPrimary,
                            onApprove = {
                                scope.launch {
                                    busyApprovalIds = busyApprovalIds + item.id
                                    val msg = executeApprovedAction(context, item)
                                    busyApprovalIds = busyApprovalIds - item.id
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onReject = {
                                ActionApprovalManager.rejectApproval(context, item.id, "Rejected by user.")
                                Toast.makeText(context, "Action rejected", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalItemCard(
    item: PendingActionApproval,
    isBusy: Boolean,
    dateLabel: String,
    surfaceElevated: Color,
    surfaceCard: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    borderSubtle: Color,
    bgPrimary: Color,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceElevated,
        border = BorderStroke(0.9.dp, borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("approval_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(16.dp))
                    Text(
                        text = "${item.connectedService} · ${item.sourceKind}",
                        color = inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(text = dateLabel, color = inkSecondary, fontSize = 11.5.sp)
            }

            Text(
                text = item.proposedActionTitle,
                color = inkPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )

            if (item.targetSummary.isNotBlank()) {
                Text(text = item.targetSummary, color = inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }

            if (item.dataUsedPreview.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaceCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.dataUsedPreview,
                        color = inkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (item.expectedOutcome.isNotBlank()) {
                Text(
                    text = "Outcome: ${item.expectedOutcome}",
                    color = inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            if (item.status == ApprovalDecisionStatus.PENDING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onReject,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approval_reject_${item.id}")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reject", color = Color(0xFFDC2626), fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onApprove,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = inkPrimary,
                            contentColor = bgPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approval_approve_${item.id}")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = bgPrimary, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Approve", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                val badgeColor = when (item.status) {
                    ApprovalDecisionStatus.EXECUTED, ApprovalDecisionStatus.APPROVED -> Color(0xFF1E8E3E)
                    else -> Color(0xFFDC2626)
                }
                Text(
                    text = "${item.status.label}: ${item.resultSummary}",
                    color = badgeColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

private suspend fun executeApprovedAction(
    context: android.content.Context,
    item: PendingActionApproval
): String = withContext(Dispatchers.IO) {
    val appCtx = context.applicationContext
    try {
        if (item.sourceKind == "Schedule" && item.sourceId.isNotBlank()) {
            val repo = ScheduleRepository(appCtx)
            val result = repo.approveExternalSendAndRun(item.sourceId)
            return@withContext result.fold(
                onSuccess = { outcome ->
                    val summary = outcome.historyRecord.resultSummary.ifBlank { "Scheduled action executed." }
                    ActionApprovalManager.markApprovedAndExecuted(appCtx, item.id, summary)
                    "Approved & executed"
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Execution failed"
                    ActionApprovalManager.markExecutionFailed(appCtx, item.id, msg)
                    msg
                }
            )
        }

        val payload = runCatching { JSONObject(item.payloadJson) }.getOrElse { JSONObject() }
        when (item.actionType) {
            SensitiveActionType.SEND_EMAIL -> {
                val accountEmail = PluginOAuthManager.getPrimaryAccountForIntegration(
                    appCtx, IntegrationRegistry.ID_GMAIL
                )?.accountEmail.orEmpty()
                val recipient = payload.optString("recipient").trim()
                val subject = payload.optString("subject", item.sourceTitle)
                val body = payload.optString("body", item.dataUsedPreview)
                if (accountEmail.isBlank() || !recipient.contains("@")) {
                    val err = "Connect Gmail and provide a valid recipient email first."
                    ActionApprovalManager.markExecutionFailed(appCtx, item.id, err)
                    return@withContext err
                }
                val draft = AutonomousWorkspaceStore.createGmailDraft(
                    context = appCtx,
                    ownerId = item.ownerId,
                    accountEmail = accountEmail,
                    recipient = recipient,
                    subject = subject,
                    body = body
                )
                val summary = "Prepared approved Gmail draft (${draft.draftId}) for $recipient."
                ActionApprovalManager.markApprovedAndExecuted(appCtx, item.id, summary)
                summary
            }

            SensitiveActionType.CREATE_OR_MODIFY_CALENDAR_EVENT -> {
                val accountEmail = PluginOAuthManager.getPrimaryAccountForIntegration(
                    appCtx, IntegrationRegistry.ID_GOOGLE_CALENDAR
                )?.accountEmail.orEmpty()
                if (accountEmail.isBlank()) {
                    val err = "Connect Google Calendar in Plugins first."
                    ActionApprovalManager.markExecutionFailed(appCtx, item.id, err)
                    return@withContext err
                }
                val title = payload.optString("title", item.sourceTitle).ifBlank { "Spark AI Event" }
                val description = payload.optString("description", item.dataUsedPreview)
                val created = AutonomousWorkspaceStore.createCalendarEvent(
                    context = appCtx,
                    ownerId = item.ownerId,
                    accountEmail = accountEmail,
                    title = title,
                    startEpochMs = System.currentTimeMillis() + 60 * 60_000L,
                    durationMinutes = 45,
                    description = description
                )
                val summary = "Created Google Calendar event \"${created.title}\" (${created.eventId})."
                ActionApprovalManager.markApprovedAndExecuted(appCtx, item.id, summary)
                summary
            }

            else -> {
                ActionApprovalManager.markApproved(appCtx, item.id, "Approved by user.")
                "Approved"
            }
        }
    } catch (e: Exception) {
        val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not execute approved action."
        ActionApprovalManager.markExecutionFailed(appCtx, item.id, msg)
        msg
    }
}
