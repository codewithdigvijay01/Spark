package com.example.ui.screens.automations

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.automations.*
import com.example.data.plugins.PluginRegistry
import com.example.ui.theme.LocalSparkTokens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkAutomationsScreen(
    onBack: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenApprovals: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark

    val bgPrimary = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val surfaceCard = if (isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
    val surfaceElevated = if (isDark) Color(0xFF1C1C21) else Color(0xFFFFFFFF)
    val inkPrimary = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111111)
    val inkSecondary = if (isDark) Color(0xFF9E9EA7) else Color(0xFF6B7280)
    val borderSubtle = if (isDark) Color(0xFF2A2A30) else Color(0xFFE5E7EB)
    val accentBlue = Color(0xFF0A84FF)

    LaunchedEffect(Unit) {
        SparkAutomationsEngine.ensureInitialized(context)
    }

    val automations by SparkAutomationsEngine.automations.collectAsStateWithLifecycle()
    val runHistory by SparkAutomationsEngine.runHistory.collectAsStateWithLifecycle()
    val runningIds by SparkAutomationsEngine.runningAutomationIds.collectAsStateWithLifecycle()

    var naturalPrompt by remember { mutableStateOf("") }
    var editingAutomation by remember { mutableStateOf<SparkAutomation?>(null) }
    var showBuilderSheet by remember { mutableStateOf(false) }
    var selectedHistoryAutomation by remember { mutableStateOf<SparkAutomation?>(null) }

    BackHandler {
        when {
            showBuilderSheet -> {
                showBuilderSheet = false
                editingAutomation = null
            }
            selectedHistoryAutomation != null -> selectedHistoryAutomation = null
            else -> onBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .testTag("spark_automations_screen"),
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
                            .testTag("automations_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = inkPrimary
                        )
                    }

                    Text(
                        text = "Automations",
                        color = inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    TextButton(
                        onClick = {
                            editingAutomation = null
                            showBuilderSheet = true
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("automations_new_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = accentBlue, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New", color = accentBlue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                HorizontalDivider(color = borderSubtle, thickness = 0.6.dp)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Natural Language Creator Bar
                item(key = "nl_automation_creator") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = surfaceCard,
                        border = BorderStroke(1.dp, borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accentBlue, modifier = Modifier.size(17.dp))
                                Text(
                                    text = "Create with Natural Language",
                                    color = inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Describe any workflow in English or Hinglish. Sensitive external actions always wait for your approval.",
                                color = inkSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = surfaceElevated,
                                border = BorderStroke(1.dp, borderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (naturalPrompt.isEmpty()) {
                                            Text(
                                                text = "e.g., Every morning at 8 AM summarize unread Gmail",
                                                color = inkSecondary,
                                                fontSize = 13.5.sp
                                            )
                                        }
                                        BasicTextField(
                                            value = naturalPrompt,
                                            onValueChange = { naturalPrompt = it },
                                            textStyle = TextStyle(color = inkPrimary, fontSize = 13.5.sp),
                                            cursorBrush = SolidColor(accentBlue),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("automations_nl_input")
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            val parsed = SparkAutomationsEngine.parseNaturalLanguageAutomation(naturalPrompt)
                                            editingAutomation = parsed
                                            naturalPrompt = ""
                                            showBuilderSheet = true
                                        },
                                        enabled = naturalPrompt.trim().length >= 4,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = inkPrimary,
                                            contentColor = bgPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("automations_nl_parse_button")
                                    ) {
                                        Text("Build", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            // Quick starter examples
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "Daily 9 AM unread Gmail summary",
                                    "Morning Calendar agenda briefing",
                                    "Weekly project progress report"
                                ).forEach { sample ->
                                    Surface(
                                        onClick = {
                                            editingAutomation = SparkAutomationsEngine.parseNaturalLanguageAutomation(sample)
                                            showBuilderSheet = true
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = surfaceElevated,
                                        border = BorderStroke(0.8.dp, borderSubtle)
                                    ) {
                                        Text(
                                            text = sample,
                                            color = inkSecondary,
                                            fontSize = 11.5.sp,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Pipeline legend
                item(key = "pipeline_legend") {
                    Text(
                        text = "PIPELINE: TRIGGER → CONDITION → AI PROCESSING → ACTION → RESULT",
                        color = inkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }

                if (automations.isEmpty()) {
                    item(key = "automations_empty") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = surfaceCard,
                            border = BorderStroke(1.dp, borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, tint = accentBlue, modifier = Modifier.size(24.dp))
                                }
                                Text(
                                    text = "No automations yet",
                                    color = inkPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Automate Gmail summaries, Calendar briefings, project reports, and safe approval-gated actions.",
                                    color = inkSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                } else {
                    items(automations, key = { it.id }) { item ->
                        val isRunning = item.id in runningIds
                        AutomationCard(
                            automation = item,
                            isRunning = isRunning,
                            surfaceElevated = surfaceElevated,
                            surfaceCard = surfaceCard,
                            inkPrimary = inkPrimary,
                            inkSecondary = inkSecondary,
                            borderSubtle = borderSubtle,
                            accentBlue = accentBlue,
                            bgPrimary = bgPrimary,
                            onToggleActive = { active ->
                                scope.launch { SparkAutomationsEngine.toggleActive(context, item.id, active) }
                            },
                            onRunNow = {
                                scope.launch {
                                    val rec = SparkAutomationsEngine.runAutomationNow(context, item)
                                    val toastText = when (rec.status) {
                                        AutomationRunStatus.AWAITING_APPROVAL -> "Queued for approval in Action Approval Center"
                                        AutomationRunStatus.RECONNECT_REQUIRED -> "Connect required plugin first"
                                        AutomationRunStatus.COMPLETED -> "Automation completed"
                                        AutomationRunStatus.FAILED -> rec.errorDetails.ifBlank { "Automation failed" }
                                    }
                                    Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                                    if (rec.status == AutomationRunStatus.AWAITING_APPROVAL) {
                                        onOpenApprovals()
                                    } else if (rec.status == AutomationRunStatus.RECONNECT_REQUIRED) {
                                        onOpenPlugins()
                                    }
                                }
                            },
                            onEdit = {
                                editingAutomation = item
                                showBuilderSheet = true
                            },
                            onDuplicate = {
                                scope.launch { SparkAutomationsEngine.duplicateAutomation(context, item) }
                            },
                            onViewHistory = { selectedHistoryAutomation = item },
                            onDelete = {
                                scope.launch { SparkAutomationsEngine.deleteAutomation(context, item.id) }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showBuilderSheet) {
        AutomationBuilderBottomSheet(
            initial = editingAutomation,
            bgPrimary = bgPrimary,
            surfaceCard = surfaceCard,
            inkPrimary = inkPrimary,
            inkSecondary = inkSecondary,
            borderSubtle = borderSubtle,
            accentBlue = accentBlue,
            onDismiss = {
                showBuilderSheet = false
                editingAutomation = null
            },
            onSave = { built ->
                scope.launch {
                    SparkAutomationsEngine.saveAutomation(context, built)
                    showBuilderSheet = false
                    editingAutomation = null
                    Toast.makeText(context, "Automation saved", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    val historyTarget = selectedHistoryAutomation
    if (historyTarget != null) {
        val filteredHistory = remember(historyTarget.id, runHistory) {
            runHistory.filter { it.automationId == historyTarget.id }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedHistoryAutomation = null },
            containerColor = bgPrimary
        ) {
            val fmt = remember { SimpleDateFormat("MMM d • h:mm a", Locale.US) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Run History — ${historyTarget.name}",
                    color = inkPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                if (filteredHistory.isEmpty()) {
                    Text(
                        text = "No executions recorded yet. Tap Run Now to test this automation.",
                        color = inkSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    filteredHistory.take(15).forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = surfaceCard,
                            border = BorderStroke(0.8.dp, borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = rec.status.label,
                                        color = when (rec.status) {
                                            AutomationRunStatus.COMPLETED -> Color(0xFF1E8E3E)
                                            AutomationRunStatus.AWAITING_APPROVAL -> Color(0xFFD97706)
                                            else -> Color(0xFFDC2626)
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = fmt.format(Date(rec.completedAtMillis)),
                                        color = inkSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Text(
                                    text = rec.resultSummary,
                                    color = inkPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AutomationCard(
    automation: SparkAutomation,
    isRunning: Boolean,
    surfaceElevated: Color,
    surfaceCard: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    borderSubtle: Color,
    accentBlue: Color,
    bgPrimary: Color,
    onToggleActive: (Boolean) -> Unit,
    onRunNow: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onViewHistory: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceElevated,
        border = BorderStroke(0.9.dp, borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("automation_card_${automation.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(surfaceCard),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, tint = accentBlue, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = automation.name,
                        color = inkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${automation.triggerSummary} → ${automation.actionType.label}",
                        color = inkSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = automation.isActive,
                    onCheckedChange = onToggleActive
                )

                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = inkSecondary)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(surfaceElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit", color = inkPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = inkPrimary, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate", color = inkPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = inkPrimary, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onDuplicate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Run History", color = inkPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.History, null, tint = inkPrimary, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onViewHistory() }
                        )
                        HorizontalDivider(color = borderSubtle, thickness = 0.6.dp)
                        DropdownMenuItem(
                            text = { Text("Delete", color = Color(0xFFDC2626)) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }

            if (automation.actionType.requiresApproval) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(14.dp))
                    Text(
                        text = "Requires explicit user approval before external execution",
                        color = Color(0xFFD97706),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (automation.lastResultSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaceCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${automation.lastRunStatus?.label ?: "Result"}: ${automation.lastResultSummary}",
                        color = inkSecondary,
                        fontSize = 12.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pluginsLabel = if (automation.requiredPluginIds.isEmpty()) {
                    "Spark AI"
                } else {
                    automation.requiredPluginIds.joinToString(" · ") {
                        when (it) {
                            PluginRegistry.ID_GMAIL_PLUGIN -> "Gmail"
                            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> "Calendar"
                            else -> it
                        }
                    }
                }
                Text(
                    text = pluginsLabel,
                    color = inkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )

                Button(
                    onClick = onRunNow,
                    enabled = !isRunning,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = inkPrimary,
                        contentColor = bgPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("automation_run_now_${automation.id}")
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(color = bgPrimary, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Running...", fontSize = 12.sp)
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutomationBuilderBottomSheet(
    initial: SparkAutomation?,
    bgPrimary: Color,
    surfaceCard: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    borderSubtle: Color,
    accentBlue: Color,
    onDismiss: () -> Unit,
    onSave: (SparkAutomation) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var triggerType by remember(initial) { mutableStateOf(initial?.triggerType ?: AutomationTriggerType.DAILY_SCHEDULE) }
    var condition by remember(initial) { mutableStateOf(initial?.conditionSummary ?: "Always run when triggered") }
    var aiPrompt by remember(initial) { mutableStateOf(initial?.aiProcessingPrompt ?: "") }
    var actionType by remember(initial) { mutableStateOf(initial?.actionType ?: AutomationActionType.AI_SUMMARY_NOTIFICATION) }
    var actionTarget by remember(initial) { mutableStateOf(initial?.actionTarget ?: "") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = bgPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial != null) "Configure Automation" else "New Automation",
                    color = inkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = inkSecondary)
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Automation Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("1. TRIGGER", color = inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AutomationTriggerType.entries.forEach { t ->
                    val selected = triggerType == t
                    Surface(
                        onClick = { triggerType = t },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) inkPrimary else surfaceCard,
                        border = BorderStroke(0.8.dp, borderSubtle)
                    ) {
                        Text(
                            text = t.label,
                            color = if (selected) bgPrimary else inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = condition,
                onValueChange = { condition = it },
                label = { Text("2. Condition (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = aiPrompt,
                onValueChange = { aiPrompt = it },
                label = { Text("3. AI Processing Instruction") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Text("4. ACTION", color = inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AutomationActionType.entries.forEach { a ->
                    val selected = actionType == a
                    Surface(
                        onClick = { actionType = a },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accentBlue.copy(alpha = 0.14f) else surfaceCard,
                        border = BorderStroke(1.dp, if (selected) accentBlue else borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = a.label,
                                color = inkPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(text = a.defaultService, color = inkSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            if (actionType == AutomationActionType.PREPARE_GMAIL_DRAFT ||
                actionType == AutomationActionType.SEND_GMAIL_WITH_APPROVAL
            ) {
                OutlinedTextField(
                    value = actionTarget,
                    onValueChange = { actionTarget = it },
                    label = { Text("Recipient Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    val plugins = buildList {
                        if (triggerType == AutomationTriggerType.GMAIL_UNREAD_CHECK ||
                            actionType == AutomationActionType.PREPARE_GMAIL_DRAFT ||
                            actionType == AutomationActionType.SEND_GMAIL_WITH_APPROVAL
                        ) {
                            add(PluginRegistry.ID_GMAIL_PLUGIN)
                        }
                        if (triggerType == AutomationTriggerType.CALENDAR_AGENDA_CHECK ||
                            actionType == AutomationActionType.CREATE_CALENDAR_EVENT_WITH_APPROVAL
                        ) {
                            add(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
                        }
                    }
                    val built = (initial ?: SparkAutomation(
                        name = "",
                        description = "",
                        triggerType = triggerType,
                        triggerSummary = triggerType.label,
                        aiProcessingPrompt = aiPrompt,
                        actionType = actionType
                    )).copy(
                        name = name.trim().ifBlank { "Custom Automation" },
                        description = aiPrompt.trim().ifBlank { name.trim() },
                        triggerType = triggerType,
                        triggerSummary = initial?.triggerSummary?.takeIf { initial.triggerType == triggerType }
                            ?: triggerType.label,
                        conditionSummary = condition.trim(),
                        aiProcessingPrompt = aiPrompt.trim().ifBlank { name.trim() },
                        actionType = actionType,
                        actionTarget = actionTarget.trim(),
                        requiredPluginIds = plugins
                    )
                    onSave(built)
                },
                enabled = name.trim().isNotEmpty() || aiPrompt.trim().isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = inkPrimary,
                    contentColor = bgPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("automation_builder_save_button")
            ) {
                Text("Save Automation", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
