package com.example.ui.screens.schedule

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.NotificationPreferencesSpec
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleQuotaUsage
import com.example.data.schedule.ScheduleSoundEngine
import com.example.data.schedule.ScheduleTimeCalculator
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskExecutionHistoryItem
import com.example.data.schedule.TaskExecutionStatus
import com.example.ui.theme.LocalSparkTokens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

// Premium Adaptive Light (#FFFFFF) & OLED Dark (#000000) Design Tokens
internal val ScheduleBgWhite: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
internal val ScheduleSurfaceSecondary: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
internal val ScheduleSurfaceSubtle: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF1B1B20) else Color(0xFFF8F9FB)
internal val ScheduleTextPrimary: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFFF5F5F7) else Color(0xFF171717)
internal val ScheduleTextSecondary: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF9E9EA7) else Color(0xFF8E8E93)
internal val ScheduleBorderSubtle: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF2A2A30) else Color(0xFFE5E5EA)
internal val ScheduleAccentBlue = Color(0xFF0A84FF)
internal val ScheduleSuccessGreen = Color(0xFF1E8E3E)
internal val ScheduleWarningAmber = Color(0xFFD97706)
internal val ScheduleDangerRed = Color(0xFFDC2626)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleDashboardScreen(
    viewModel: ScheduleViewModel,
    onBack: () -> Unit,
    onOpenNewTaskConversation: () -> Unit,
    onOpenIntegrations: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playingSoundId by viewModel.playingSoundId.collectAsStateWithLifecycle()

    var showSuggestionsSection by rememberSaveable { mutableStateOf(true) }
    var taskForSoundPicker by remember { mutableStateOf<ScheduledTaskItem?>(null) }

    BackHandler {
        if (uiState.selectedTaskForDetails != null) {
            viewModel.openTaskDetails(null)
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopSoundPreview()
        }
    }

    val tasks = uiState.filteredDashboardTasks
    val hasSearchOrFilter = uiState.searchQuery.isNotBlank() ||
        uiState.selectedTypeFilter != ScheduleTaskTypeFilter.ALL
    // BUG B FIX: Never render two simultaneous "New Task" buttons.
    // When empty-state primary CTA is shown, hide the floating FAB.
    val showEmptyStatePrimaryCta = tasks.isEmpty() &&
        uiState.selectedTab == ScheduleDashboardTab.ACTIVE &&
        !hasSearchOrFilter

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ScheduleBgWhite)
            .testTag("schedule_dashboard_screen"),
        containerColor = ScheduleBgWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ScheduleTopHeaderBar(
                onBack = onBack,
                onInfoClick = { viewModel.setShowQuotaDialog(true) }
            )
        },
        floatingActionButton = {
            if (!showEmptyStatePrimaryCta) {
                Surface(
                    onClick = {
                        viewModel.startFreshNewTaskConversation()
                        onOpenNewTaskConversation()
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = ScheduleTextPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp, end = 6.dp)
                        .height(50.dp)
                        .testTag("schedule_new_task_fab")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Task",
                            tint = ScheduleBgWhite,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = "New Task",
                            color = ScheduleBgWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScheduleBgWhite)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                // Status / Error Toast Banner
                AnimatedVisibility(
                    visible = uiState.statusBannerMessage != null || uiState.errorBannerMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val isError = uiState.errorBannerMessage != null
                    val message = uiState.errorBannerMessage ?: uiState.statusBannerMessage.orEmpty()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isError) Color(0xFFFEF2F2) else ScheduleSurfaceSecondary,
                        border = BorderStroke(1.dp, if (isError) Color(0xFFFECACA) else ScheduleBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isError) ScheduleDangerRed else ScheduleTextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = message,
                                color = if (isError) Color(0xFF991B1B) else ScheduleTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearBannerMessages() },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss message",
                                    tint = ScheduleTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Segmented Tabs: Active | Paused | Completed (with real task counts)
                ScheduleSegmentedTabs(
                    selectedTab = uiState.selectedTab,
                    activeCount = uiState.activeTaskCount,
                    pausedCount = uiState.pausedTaskCount,
                    completedCount = uiState.completedTaskCount,
                    onSelectTab = { viewModel.selectDashboardTab(it) }
                )

                // Search, Sort & Filter Row
                ScheduleSearchAndFilterSection(
                    searchQuery = uiState.searchQuery,
                    onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                    selectedFilter = uiState.selectedTypeFilter,
                    onSelectFilter = { viewModel.selectTaskTypeFilter(it) },
                    sortOption = uiState.sortOption,
                    onSelectSortOption = { viewModel.selectSortOption(it) }
                )

                val groupedTasks = remember(tasks, uiState.sortOption) {
                    if (uiState.sortOption == ScheduleSortOption.ALPHABETICAL ||
                        uiState.sortOption == ScheduleSortOption.RECENTLY_CREATED
                    ) {
                        listOf("" to tasks)
                    } else {
                        val zone = ZoneId.systemDefault()
                        val today = LocalDate.now(zone)
                        val tomorrow = today.plusDays(1)
                        val weekAhead = today.plusDays(7)
                        val bucketOrder = listOf("Today", "Tomorrow", "Upcoming", "Later")
                        val buckets = tasks.groupBy { task ->
                            val epoch = if (task.nextExecutionAt > 0L) task.nextExecutionAt else task.scheduledAt
                            val d = Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate()
                            when {
                                !d.isAfter(today) -> "Today"
                                d == tomorrow -> "Tomorrow"
                                !d.isAfter(weekAhead) -> "Upcoming"
                                else -> "Later"
                            }
                        }
                        bucketOrder.mapNotNull { label ->
                            buckets[label]?.takeIf { it.isNotEmpty() }?.let { label to it }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("schedule_tasks_list"),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 6.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Smart AI Suggestions ("Suggested for You")
                    if (uiState.selectedTab == ScheduleDashboardTab.ACTIVE && uiState.searchQuery.isBlank()) {
                        item(key = "suggested_for_you_section") {
                            SuggestedForYouSection(
                                suggestions = uiState.suggestedTasks,
                                isExpanded = showSuggestionsSection,
                                onToggleExpanded = { showSuggestionsSection = !showSuggestionsSection },
                                onSelectSuggestion = { suggestion ->
                                    viewModel.startFreshNewTaskConversation(prefillPrompt = suggestion.prefillPrompt)
                                    onOpenNewTaskConversation()
                                }
                            )
                        }
                    }

                    if (tasks.isEmpty()) {
                        item(key = "empty_schedule_state") {
                            ScheduleEmptyStateCard(
                                selectedTab = uiState.selectedTab,
                                hasSearchOrFilter = hasSearchOrFilter,
                                onCreateFirstTask = {
                                    viewModel.startFreshNewTaskConversation()
                                    onOpenNewTaskConversation()
                                }
                            )
                        }
                    } else {
                        groupedTasks.forEach { (sectionLabel, sectionTasks) ->
                            if (sectionLabel.isNotBlank()) {
                                item(key = "date_header_$sectionLabel") {
                                    Text(
                                        text = sectionLabel.uppercase(),
                                        color = ScheduleTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 2.dp)
                                    )
                                }
                            }
                            items(sectionTasks, key = { it.taskId }) { task ->
                                ScheduledTaskCard(
                                    task = task,
                                    onClick = { viewModel.openTaskDetails(task) },
                                    onEditInConversation = {
                                        viewModel.startConversationalEditForTask(task)
                                        onOpenNewTaskConversation()
                                    },
                                    onQuickEdit = { viewModel.openEditTaskDialog(task) },
                                    onChangeSound = { taskForSoundPicker = task },
                                    onPause = { viewModel.pauseTask(task) },
                                    onResume = { viewModel.resumeTask(task) },
                                    onRunNow = { viewModel.runTaskNow(task) },
                                    onDuplicate = { viewModel.duplicateTask(task) },
                                    onDelete = { viewModel.requestDeleteTaskConfirmation(task) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Schedule Detail Screen / Sheet (Section 8)
    val detailTask = uiState.selectedTaskForDetails
    if (detailTask != null) {
        val taskHistory = remember(detailTask.taskId, uiState.allHistory) {
            uiState.allHistory.filter { it.taskId == detailTask.taskId }
        }
        TaskDetailBottomSheet(
            task = detailTask,
            history = taskHistory,
            onDismiss = { viewModel.openTaskDetails(null) },
            onEditConversationally = {
                val target = detailTask
                viewModel.openTaskDetails(null)
                viewModel.startConversationalEditForTask(target)
                onOpenNewTaskConversation()
            },
            onQuickEdit = {
                val target = detailTask
                viewModel.openTaskDetails(null)
                viewModel.openEditTaskDialog(target)
            },
            onOpenSoundPicker = {
                taskForSoundPicker = detailTask
            },
            onPause = { viewModel.pauseTask(detailTask) },
            onResume = { viewModel.resumeTask(detailTask) },
            onRunNow = { viewModel.runTaskNow(detailTask) },
            onApproveAndSend = { viewModel.approveExternalSendAndRun(detailTask) },
            onDuplicate = { viewModel.duplicateTask(detailTask) },
            onDelete = { viewModel.requestDeleteTaskConfirmation(detailTask) },
            onOpenIntegrations = {
                viewModel.openTaskDetails(null)
                onOpenIntegrations()
            }
        )
    }

    // Quick Edit Task Dialog
    val editingTask = uiState.taskBeingEdited
    if (editingTask != null) {
        EditScheduledTaskDialog(
            task = editingTask,
            onDismiss = { viewModel.openEditTaskDialog(null) },
            onOpenConversationalEdit = {
                val target = editingTask
                viewModel.openEditTaskDialog(null)
                viewModel.startConversationalEditForTask(target)
                onOpenNewTaskConversation()
            },
            onSave = { title, desc, nextRunMillis, recurrence, tz ->
                viewModel.saveEditedTask(
                    task = editingTask,
                    newTitle = title,
                    newDescription = desc,
                    newScheduledAtMillis = nextRunMillis,
                    newRecurrence = recurrence,
                    newTimezone = tz
                )
            }
        )
    }

    // Notification Sound & Custom Audio Picker Sheet (Section 6)
    val soundPickerTargetTask = taskForSoundPicker
    if (soundPickerTargetTask != null) {
        ScheduleSoundPickerSheet(
            currentPreferences = soundPickerTargetTask.notificationPreferences,
            playingSoundId = playingSoundId,
            onPreviewSound = { soundId, customUri ->
                viewModel.previewSound(soundId, customUri)
            },
            onStopPreview = { viewModel.stopSoundPreview() },
            onSelectSound = { soundId, customUri, customName, customDuration ->
                viewModel.updateTaskNotificationSound(
                    task = soundPickerTargetTask,
                    soundId = soundId,
                    customAudioUri = customUri,
                    customAudioName = customName,
                    customAudioDurationMs = customDuration
                )
                taskForSoundPicker = null
            },
            onImportCustomAudioUri = { uri ->
                viewModel.importCustomAudio(sourceUri = uri, forTask = soundPickerTargetTask)
                taskForSoundPicker = null
            },
            onDismiss = {
                viewModel.stopSoundPreview()
                taskForSoundPicker = null
            }
        )
    }

    // Delete Confirmation Dialog
    val pendingDelete = uiState.taskPendingDeleteConfirmation
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { viewModel.requestDeleteTaskConfirmation(null) },
            containerColor = ScheduleBgWhite,
            titleContentColor = ScheduleTextPrimary,
            textContentColor = ScheduleTextSecondary,
            title = {
                Text(
                    text = "Delete scheduled task?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = "\"${pendingDelete.title}\" and its upcoming alarms will be permanently removed.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDeleteTask() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScheduleDangerRed,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_delete_task_button")
                ) {
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.requestDeleteTaskConfirmation(null) }) {
                    Text("Cancel", color = ScheduleTextPrimary)
                }
            }
        )
    }

    // Info / Quota Dialog
    if (uiState.showQuotaDialog) {
        ScheduleQuotaInfoDialog(
            quota = uiState.quotaUsage,
            isSignedIn = uiState.isSignedIn,
            accountLabel = uiState.signedInEmailOrName,
            onOpenIntegrations = {
                viewModel.setShowQuotaDialog(false)
                onOpenIntegrations()
            },
            onDismiss = { viewModel.setShowQuotaDialog(false) }
        )
    }
}

@Composable
private fun ScheduleTopHeaderBar(
    onBack: () -> Unit,
    onInfoClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ScheduleBgWhite)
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
                    .testTag("schedule_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ScheduleTextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Text(
                text = "Schedule",
                color = ScheduleTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                modifier = Modifier.align(Alignment.Center)
            )

            IconButton(
                onClick = onInfoClick,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(48.dp)
                    .testTag("schedule_quota_info_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Schedule info",
                    tint = ScheduleTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        HorizontalDivider(color = ScheduleBorderSubtle, thickness = 0.6.dp)
    }
}

@Composable
private fun ScheduleSegmentedTabs(
    selectedTab: ScheduleDashboardTab,
    activeCount: Int,
    pausedCount: Int,
    completedCount: Int,
    onSelectTab: (ScheduleDashboardTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ScheduleSurfaceSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScheduleDashboardTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val count = when (tab) {
                        ScheduleDashboardTab.ACTIVE -> activeCount
                        ScheduleDashboardTab.PAUSED -> pausedCount
                        ScheduleDashboardTab.COMPLETED -> completedCount
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) ScheduleBgWhite else Color.Transparent)
                            .then(
                                if (selected) {
                                    Modifier.shadow(1.dp, RoundedCornerShape(9.dp), clip = false)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onSelectTab(tab) }
                            .testTag("schedule_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = tab.displayTitle,
                                color = if (selected) ScheduleTextPrimary else ScheduleTextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                            if (count > 0) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) ScheduleSurfaceSecondary else Color(0xFFEAECEF)
                                ) {
                                    Text(
                                        text = count.toString(),
                                        color = if (selected) ScheduleTextPrimary else ScheduleTextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleSearchAndFilterSection(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedFilter: ScheduleTaskTypeFilter,
    onSelectFilter: (ScheduleTaskTypeFilter) -> Unit,
    sortOption: ScheduleSortOption,
    onSelectSortOption: (ScheduleSortOption) -> Unit
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Search input
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                color = ScheduleSurfaceSecondary,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = ScheduleTextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search scheduled tasks",
                                color = ScheduleTextSecondary,
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = ScheduleTextPrimary,
                                fontSize = 14.sp
                            ),
                            cursorBrush = SolidColor(ScheduleAccentBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("schedule_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = ScheduleTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // Sort selector button + menu
            Box {
                Surface(
                    onClick = { sortMenuExpanded = true },
                    shape = RoundedCornerShape(12.dp),
                    color = ScheduleSurfaceSecondary,
                    border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("schedule_sort_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = "Sort tasks",
                            tint = ScheduleTextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = sortOption.label,
                            color = ScheduleTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    modifier = Modifier.background(ScheduleBgWhite)
                ) {
                    ScheduleSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = option.label,
                                        color = ScheduleTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (option == sortOption) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    if (option == sortOption) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = ScheduleAccentBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSelectSortOption(option)
                            }
                        )
                    }
                }
            }
        }

        // Filter chips: All | One-time | Recurring | Conditional
        val displayFilters = remember {
            listOf(
                ScheduleTaskTypeFilter.ALL,
                ScheduleTaskTypeFilter.ONE_TIME,
                ScheduleTaskTypeFilter.RECURRING,
                ScheduleTaskTypeFilter.CONDITIONAL
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 10.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            displayFilters.forEach { filter ->
                val selected = filter == selectedFilter
                Surface(
                    onClick = { onSelectFilter(filter) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) ScheduleTextPrimary else ScheduleSurfaceSubtle,
                    border = BorderStroke(
                        0.8.dp,
                        if (selected) ScheduleTextPrimary else ScheduleBorderSubtle
                    ),
                    modifier = Modifier.testTag("schedule_filter_${filter.name.lowercase()}")
                ) {
                    Text(
                        text = filter.label,
                        color = if (selected) ScheduleBgWhite else ScheduleTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestedForYouSection(
    suggestions: List<SuggestedTaskTemplate>,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectSuggestion: (SuggestedTaskTemplate) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleExpanded() }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = ScheduleAccentBlue,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Suggested for You",
                    color = ScheduleTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse suggestions" else "Expand suggestions",
                tint = ScheduleTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("schedule_suggestions_row"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(suggestions, key = { it.id }) { suggestion ->
                    Surface(
                        onClick = { onSelectSuggestion(suggestion) },
                        shape = RoundedCornerShape(14.dp),
                        color = ScheduleSurfaceSubtle,
                        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                        modifier = Modifier
                            .width(236.dp)
                            .testTag("schedule_suggestion_${suggestion.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(ScheduleBgWhite)
                                        .border(0.6.dp, ScheduleBorderSubtle, RoundedCornerShape(7.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconForTaskKey(suggestion.iconKey),
                                        contentDescription = null,
                                        tint = ScheduleTextPrimary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = suggestion.categoryLabel,
                                    color = ScheduleAccentBlue,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = suggestion.title,
                                color = ScheduleTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = suggestion.subtitle,
                                color = ScheduleTextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduledTaskCard(
    task: ScheduledTaskItem,
    onClick: () -> Unit,
    onEditInConversation: () -> Unit,
    onQuickEdit: () -> Unit,
    onChangeSound: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRunNow: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("schedule_task_card_${task.taskId}"),
        shape = RoundedCornerShape(16.dp),
        color = ScheduleBgWhite,
        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
        shadowElevation = 0.5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Task Icon
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(ScheduleSurfaceSecondary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconForTaskKey(task.actionPlan.iconKey),
                        contentDescription = null,
                        tint = ScheduleTextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Title & Short AI Description
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        color = ScheduleTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = task.description.ifBlank { task.actionPlan.objective },
                        color = ScheduleTextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Status badge
                TaskStatusPill(status = task.executionStatus)

                // Contextual 3-dot menu
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("schedule_task_menu_${task.taskId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreHoriz,
                            contentDescription = "Task options",
                            tint = ScheduleTextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(ScheduleBgWhite)
                    ) {
                        DropdownMenuItem(
                            text = { Text("View Details", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onEditInConversation()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Quick Edit Form", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onQuickEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Notification Sound", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onChangeSound()
                            }
                        )
                        if (task.executionStatus == TaskExecutionStatus.PAUSED) {
                            DropdownMenuItem(
                                text = { Text("Resume", fontSize = 14.sp, color = ScheduleTextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onResume()
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Pause", fontSize = 14.sp, color = ScheduleTextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onPause()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Run Now", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onRunNow()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate", fontSize = 14.sp, color = ScheduleTextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            }
                        )
                        HorizontalDivider(color = ScheduleBorderSubtle, thickness = 0.6.dp)
                        DropdownMenuItem(
                            text = { Text("Delete", fontSize = 14.sp, color = ScheduleDangerRed) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = ScheduleSurfaceSecondary, thickness = 1.dp)
            Spacer(modifier = Modifier.height(9.dp))

            // Compact Metadata Row: Next execution date & time | Recurrence | Sound | Integration
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = null,
                        tint = ScheduleAccentBlue,
                        modifier = Modifier.size(13.5.dp)
                    )
                    Text(
                        text = "${task.formattedScheduleDate()} · ${task.formattedLocalTime()}",
                        color = ScheduleTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Text(text = "•", color = ScheduleBorderSubtle, fontSize = 12.sp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = ScheduleTextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = task.recurrence.toSummaryLabel(),
                        color = ScheduleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Sound badge (tappable to change/preview)
                Surface(
                    onClick = onChangeSound,
                    shape = RoundedCornerShape(8.dp),
                    color = ScheduleSurfaceSubtle,
                    border = BorderStroke(0.6.dp, ScheduleBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (task.notificationPreferences.soundEnabled) {
                                Icons.Default.NotificationsNone
                            } else {
                                Icons.Default.NotificationsOff
                            },
                            contentDescription = "Notification sound",
                            tint = ScheduleTextSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = task.notificationPreferences.soundDisplayLabel(),
                            color = ScheduleTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val isCloudBacked = task.requiredIntegrations.any { id ->
                IntegrationRegistry.getServiceById(id)?.requiresAccountConnection == true
            } || task.actionPlan.primaryToolId in setOf(
                "web_research",
                "document_generator",
                "gmail_composer",
                "google_calendar_event"
            )
            Text(
                text = if (isCloudBacked) {
                    "Cloud AI Automation · Requires internet & connected service"
                } else {
                    "Local Device Reminder · Runs while device is powered on"
                },
                color = ScheduleTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TaskStatusPill(status: TaskExecutionStatus) {
    val (bgColor, textColor) = when (status) {
        TaskExecutionStatus.SCHEDULED, TaskExecutionStatus.QUEUED ->
            Color(0xFFEFF6FF) to ScheduleAccentBlue
        TaskExecutionStatus.RUNNING, TaskExecutionStatus.RETRYING ->
            Color(0xFFFEF3C7) to ScheduleWarningAmber
        TaskExecutionStatus.COMPLETED ->
            Color(0xFFECFDF5) to ScheduleSuccessGreen
        TaskExecutionStatus.FAILED ->
            Color(0xFFFEF2F2) to ScheduleDangerRed
        TaskExecutionStatus.PAUSED, TaskExecutionStatus.CANCELLED ->
            ScheduleSurfaceSecondary to ScheduleTextSecondary
        TaskExecutionStatus.AWAITING_PERMISSION, TaskExecutionStatus.AWAITING_USER_APPROVAL ->
            Color(0xFFFFFBEB) to ScheduleWarningAmber
        else -> ScheduleSurfaceSecondary to ScheduleTextSecondary
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor
    ) {
        Text(
            text = status.label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ScheduleEmptyStateCard(
    selectedTab: ScheduleDashboardTab,
    hasSearchOrFilter: Boolean,
    onCreateFirstTask: () -> Unit
) {
    val (headline, subtitle) = when {
        hasSearchOrFilter ->
            "No matching schedules" to "Try adjusting your search query or task filter."
        selectedTab == ScheduleDashboardTab.ACTIVE ->
            "No active schedules" to "Tell Spark AI what you want done and when — from recurring reminders to autonomous reports."
        selectedTab == ScheduleDashboardTab.PAUSED ->
            "No paused schedules" to "Tasks you pause will stay here until you resume them."
        else ->
            "No completed tasks yet" to "Executed schedules and their output summaries will appear here."
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        shape = RoundedCornerShape(18.dp),
        color = ScheduleSurfaceSubtle,
        border = BorderStroke(0.8.dp, ScheduleBorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ScheduleBgWhite)
                    .border(0.8.dp, ScheduleBorderSubtle, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = ScheduleTextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = headline,
                color = ScheduleTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = ScheduleTextSecondary,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            if (selectedTab == ScheduleDashboardTab.ACTIVE && !hasSearchOrFilter) {
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onCreateFirstTask,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScheduleTextPrimary,
                        contentColor = ScheduleBgWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("empty_state_new_task_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Task", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Schedule Detail Screen / Sheet (Section 8)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDetailBottomSheet(
    task: ScheduledTaskItem,
    history: List<TaskExecutionHistoryItem>,
    onDismiss: () -> Unit,
    onEditConversationally: () -> Unit,
    onQuickEdit: () -> Unit,
    onOpenSoundPicker: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRunNow: () -> Unit,
    onApproveAndSend: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onOpenIntegrations: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val connectedServiceLabel = remember(task.requiredIntegrations) {
        if (task.requiredIntegrations.isEmpty()) {
            "Spark AI Local Engine"
        } else {
            task.requiredIntegrations.joinToString(", ") { id ->
                IntegrationRegistry.getServiceById(id)?.title ?: id
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ScheduleBgWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding()
                .testTag("schedule_task_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(ScheduleSurfaceSecondary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconForTaskKey(task.actionPlan.iconKey),
                        contentDescription = null,
                        tint = ScheduleTextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        color = ScheduleTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = task.scheduleType.displayLabel,
                        color = ScheduleTextSecondary,
                        fontSize = 12.5.sp
                    )
                }
                TaskStatusPill(status = task.executionStatus)
            }

            // Description
            if (task.description.isNotBlank()) {
                Text(
                    text = task.description,
                    color = ScheduleTextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }

            // Schedule Metadata Card (Section 8)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ScheduleSurfaceSubtle,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetadataRow(
                        label = "Next Execution",
                        value = "${task.formattedScheduleDate()} at ${task.formattedLocalTime()}"
                    )
                    DetailMetadataRow(
                        label = "Recurrence",
                        value = task.recurrence.toSummaryLabel()
                    )
                    DetailMetadataRow(
                        label = "Timezone",
                        value = task.timezone
                    )
                    DetailMetadataRow(
                        label = "Created",
                        value = "${ScheduleTimeCalculator.formatShortDate(task.createdAt, task.timezone)} · ${ScheduleTimeCalculator.formatLocalTime(task.createdAt, task.timezone)}"
                    )
                    DetailMetadataRow(
                        label = "Last Execution",
                        value = if (task.lastExecutedAt > 0L) {
                            "${ScheduleTimeCalculator.formatRelativeDate(task.lastExecutedAt, task.timezone)} at ${ScheduleTimeCalculator.formatLocalTime(task.lastExecutedAt, task.timezone)}"
                        } else {
                            "Not yet executed"
                        }
                    )
                    DetailMetadataRow(
                        label = "Next Execution Status",
                        value = task.executionStatus.label
                    )

                    HorizontalDivider(color = ScheduleBorderSubtle, thickness = 0.6.dp)

                    // Interactive Notification Sound Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSoundPicker() }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Notification Sound",
                            color = ScheduleTextSecondary,
                            fontSize = 13.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = null,
                                tint = ScheduleAccentBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = task.notificationPreferences.soundDisplayLabel(),
                                color = ScheduleAccentBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Connected Integration Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenIntegrations() }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Integration",
                            color = ScheduleTextSecondary,
                            fontSize = 13.sp
                        )
                        Text(
                            text = connectedServiceLabel,
                            color = ScheduleTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Activity Timeline (Section 8: Task Created -> Schedule Confirmed -> Last Executed -> Next Execution)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ScheduleBgWhite,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Activity Timeline",
                        color = ScheduleTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    ActivityTimelineStep(
                        title = "Task Created",
                        subtitle = "${ScheduleTimeCalculator.formatShortDate(task.createdAt, task.timezone)} · ${ScheduleTimeCalculator.formatLocalTime(task.createdAt, task.timezone)}",
                        isDone = true
                    )
                    ActivityTimelineStep(
                        title = "Schedule Confirmed",
                        subtitle = "${task.recurrence.toInlineRepeatsLabel()} (${task.timezone})",
                        isDone = true
                    )
                    ActivityTimelineStep(
                        title = "Last Executed",
                        subtitle = if (task.lastExecutedAt > 0L) {
                            "${ScheduleTimeCalculator.formatRelativeDate(task.lastExecutedAt, task.timezone)} at ${ScheduleTimeCalculator.formatLocalTime(task.lastExecutedAt, task.timezone)}"
                        } else {
                            "Awaiting first scheduled run"
                        },
                        isDone = task.lastExecutedAt > 0L
                    )
                    ActivityTimelineStep(
                        title = "Next Execution",
                        subtitle = if (task.executionStatus == TaskExecutionStatus.PAUSED) {
                            "Paused"
                        } else {
                            "${task.formattedScheduleDate()} at ${task.formattedLocalTime()}"
                        },
                        isDone = false,
                        isHighlighted = task.executionStatus != TaskExecutionStatus.PAUSED
                    )
                }
            }

            // Approval Required Card if external action awaits confirmation
            if (task.executionStatus == TaskExecutionStatus.AWAITING_USER_APPROVAL) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFFFBEB),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Approval Required Before Sending",
                            color = Color(0xFF92400E),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = task.lastResultSummary.ifBlank {
                                "Spark AI prepared your draft and is waiting for your approval."
                            },
                            color = Color(0xFF78350F),
                            fontSize = 12.5.sp
                        )
                        Button(
                            onClick = onApproveAndSend,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ScheduleTextPrimary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Approve & Execute Now", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Latest Result / Output Summary
            if (task.lastResultSummary.isNotBlank() || task.lastErrorReason.isNotBlank()) {
                val isError = task.lastErrorReason.isNotBlank() && task.executionStatus == TaskExecutionStatus.FAILED
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isError) Color(0xFFFEF2F2) else ScheduleSurfaceSubtle,
                    border = BorderStroke(0.8.dp, if (isError) Color(0xFFFECACA) else ScheduleBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isError) "Last Execution Issue" else "Latest Task Output",
                            color = if (isError) ScheduleDangerRed else ScheduleTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isError) task.lastErrorReason else task.lastResultSummary,
                            color = if (isError) Color(0xFF991B1B) else ScheduleTextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }

            // Execution History Log
            if (history.isNotEmpty()) {
                Text(
                    text = "Recent Runs (${history.size})",
                    color = ScheduleTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                history.take(5).forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ScheduleSurfaceSubtle,
                        border = BorderStroke(0.6.dp, ScheduleBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${ScheduleTimeCalculator.formatRelativeDate(item.startedAt, task.timezone)} · ${ScheduleTimeCalculator.formatLocalTime(item.startedAt, task.timezone)}",
                                    color = ScheduleTextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TaskStatusPill(status = item.status)
                            }
                            if (item.resultSummary.isNotBlank()) {
                                Text(
                                    text = item.resultSummary,
                                    color = ScheduleTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Action Buttons (Section 8: Edit, Pause/Resume, Run Now, Duplicate, Delete)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRunNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("detail_run_now_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScheduleTextPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Run Now", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }

                    OutlinedButton(
                        onClick = if (task.executionStatus == TaskExecutionStatus.PAUSED) onResume else onPause,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("detail_pause_resume_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ScheduleBorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ScheduleTextPrimary)
                    ) {
                        Icon(
                            imageVector = if (task.executionStatus == TaskExecutionStatus.PAUSED) {
                                Icons.Default.PlayArrow
                            } else {
                                Icons.Default.Pause
                            },
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (task.executionStatus == TaskExecutionStatus.PAUSED) "Resume" else "Pause",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditConversationally,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ScheduleTextPrimary)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Edit", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }

                    OutlinedButton(
                        onClick = onDuplicate,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ScheduleTextPrimary)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Duplicate", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }

                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, Color(0xFFFECACA)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ScheduleDangerRed)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Delete", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                TextButton(
                    onClick = onQuickEdit,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "Open Quick Form Editor",
                        color = ScheduleTextSecondary,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityTimelineStep(
    title: String,
    subtitle: String,
    isDone: Boolean,
    isHighlighted: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isHighlighted -> ScheduleAccentBlue.copy(alpha = 0.14f)
                        isDone -> ScheduleSurfaceSecondary
                        else -> ScheduleSurfaceSubtle
                    }
                )
                .border(
                    width = 1.dp,
                    color = when {
                        isHighlighted -> ScheduleAccentBlue
                        isDone -> ScheduleTextPrimary
                        else -> ScheduleBorderSubtle
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isDone) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = ScheduleTextPrimary,
                    modifier = Modifier.size(11.dp)
                )
            } else if (isHighlighted) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ScheduleAccentBlue)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isHighlighted) ScheduleAccentBlue else ScheduleTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = ScheduleTextSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun DetailMetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = ScheduleTextSecondary,
            fontSize = 13.sp
        )
        Text(
            text = value,
            color = ScheduleTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

/**
 * Smart Ringtone & Notification Sound Picker Sheet (Section 6)
 * Shared between ScheduleDashboardScreen and NewTaskConversationScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleSoundPickerSheet(
    currentPreferences: NotificationPreferencesSpec,
    playingSoundId: String?,
    onPreviewSound: (soundId: String, customUri: String?) -> Unit,
    onStopPreview: () -> Unit,
    onSelectSound: (soundId: String, customUri: String, customName: String, customDurationMs: Long) -> Unit,
    onImportCustomAudioUri: (android.net.Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSoundId by remember(currentPreferences) {
        mutableStateOf(
            if (!currentPreferences.soundEnabled) ScheduleSoundEngine.SOUND_SILENT
            else currentPreferences.soundId
        )
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportCustomAudioUri(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ScheduleBgWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding()
                .testTag("schedule_sound_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Notification Sound",
                        color = ScheduleTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Preview and choose a sound for this schedule",
                        color = ScheduleTextSecondary,
                        fontSize = 13.sp
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = ScheduleTextSecondary
                    )
                }
            }

            // Custom Audio Import Card
            Surface(
                onClick = {
                    audioPickerLauncher.launch(
                        arrayOf(
                            "audio/mpeg",
                            "audio/mp3",
                            "audio/wav",
                            "audio/x-wav",
                            "audio/mp4",
                            "audio/x-m4a",
                            "audio/aac",
                            "audio/*"
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                color = ScheduleSurfaceSubtle,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_custom_audio_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ScheduleBgWhite)
                            .border(0.6.dp, ScheduleBorderSubtle, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = null,
                            tint = ScheduleAccentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Import Audio (MP3, WAV, M4A)",
                            color = ScheduleTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (currentPreferences.customAudioName.isNotBlank()) {
                                "Current file: ${currentPreferences.customAudioName}"
                            } else {
                                "Select a custom ringtone or notification sound from your device"
                            },
                            color = ScheduleTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Built-in 8 Sound Options + Silent
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ScheduleSurfaceSubtle,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ScheduleSoundEngine.builtInOptions.forEachIndexed { index, option ->
                        val isCustomOption = option.id == ScheduleSoundEngine.SOUND_CUSTOM_IMPORTED
                        if (isCustomOption && currentPreferences.customAudioUri.isBlank()) {
                            return@forEachIndexed
                        }
                        val isSelected = selectedSoundId == option.id
                        val isPlaying = playingSoundId == option.id

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedSoundId = option.id
                                    if (option.id != ScheduleSoundEngine.SOUND_SILENT) {
                                        onPreviewSound(
                                            option.id,
                                            currentPreferences.customAudioUri.takeIf { it.isNotBlank() }
                                        )
                                    } else {
                                        onStopPreview()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (option.id == ScheduleSoundEngine.SOUND_SILENT) {
                                    Icons.Default.NotificationsOff
                                } else {
                                    Icons.Default.MusicNote
                                },
                                contentDescription = null,
                                tint = if (isSelected) ScheduleAccentBlue else ScheduleTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isCustomOption && currentPreferences.customAudioName.isNotBlank()) {
                                        "Custom (${currentPreferences.customAudioName})"
                                    } else {
                                        option.title
                                    },
                                    color = ScheduleTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                Text(
                                    text = option.subtitle,
                                    color = ScheduleTextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            if (option.id != ScheduleSoundEngine.SOUND_SILENT) {
                                IconButton(
                                    onClick = {
                                        if (isPlaying) {
                                            onStopPreview()
                                        } else {
                                            onPreviewSound(
                                                option.id,
                                                currentPreferences.customAudioUri.takeIf { it.isNotBlank() }
                                            )
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Stop preview" else "Play preview",
                                        tint = if (isPlaying) ScheduleAccentBlue else ScheduleTextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(4.dp))
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = ScheduleAccentBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.size(18.dp))
                            }
                        }

                        if (index < ScheduleSoundEngine.builtInOptions.lastIndex) {
                            HorizontalDivider(
                                color = ScheduleBorderSubtle,
                                thickness = 0.6.dp,
                                modifier = Modifier.padding(start = 44.dp)
                            )
                        }
                    }
                }
            }

            // Platform Notification Note
            Text(
                text = "Note: Spark AI plays your selected tone or imported audio when your scheduled notification triggers. Ensure device Do Not Disturb is off for audible alerts.",
                color = ScheduleTextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )

            Button(
                onClick = {
                    onStopPreview()
                    onSelectSound(
                        selectedSoundId,
                        currentPreferences.customAudioUri,
                        currentPreferences.customAudioName,
                        currentPreferences.customAudioDurationMs
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(bottom = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScheduleTextPrimary,
                    contentColor = Color.White
                )
            ) {
                Text("Save Sound Preference", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun EditScheduledTaskDialog(
    task: ScheduledTaskItem,
    onDismiss: () -> Unit,
    onOpenConversationalEdit: () -> Unit,
    onSave: (String, String, Long, RecurrenceSpec, String) -> Unit
) {
    val zone = remember(task.timezone) { ScheduleTimeCalculator.resolveZoneId(task.timezone) }
    val initialZdt = remember(task.nextExecutionAt, task.scheduledAt, zone) {
        val millis = if (task.nextExecutionAt > 0L) task.nextExecutionAt else task.scheduledAt
        Instant.ofEpochMilli(millis).atZone(zone)
    }

    var title by remember { mutableStateOf(task.title) }
    var description by remember { mutableStateOf(task.description) }
    var hour by remember { mutableIntStateOf(initialZdt.hour) }
    var minute by remember { mutableIntStateOf(initialZdt.minute) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var selectedFrequency by remember { mutableStateOf(task.recurrence.frequency) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ScheduleBgWhite,
        title = {
            Text(
                text = "Edit Scheduled Task",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = ScheduleTextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onOpenConversationalEdit,
                    shape = RoundedCornerShape(10.dp),
                    color = ScheduleSurfaceSubtle,
                    border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = ScheduleAccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Prefer natural chat? Tap to edit with AI conversation",
                            color = ScheduleAccentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ScheduleTextPrimary,
                        unfocusedTextColor = ScheduleTextPrimary,
                        focusedBorderColor = ScheduleAccentBlue,
                        unfocusedBorderColor = ScheduleBorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description / Instructions") },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ScheduleTextPrimary,
                        unfocusedTextColor = ScheduleTextPrimary,
                        focusedBorderColor = ScheduleAccentBlue,
                        unfocusedBorderColor = ScheduleBorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Schedule Day",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScheduleTextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Same Day", 1 to "+1 Day", 7 to "+1 Week").forEach { (offset, label) ->
                        val selected = dayOffset == offset
                        Surface(
                            onClick = { dayOffset = offset },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) ScheduleTextPrimary else ScheduleSurfaceSecondary
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else ScheduleTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Time (24h): %02d:%02d".format(hour, minute),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScheduleTextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { hour = (hour + 23) % 24 },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("-1h", fontSize = 12.sp, color = ScheduleTextPrimary) }
                    OutlinedButton(
                        onClick = { hour = (hour + 1) % 24 },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("+1h", fontSize = 12.sp, color = ScheduleTextPrimary) }
                    OutlinedButton(
                        onClick = { minute = (minute + 15) % 60 },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("+15m", fontSize = 12.sp, color = ScheduleTextPrimary) }
                }

                Text(
                    text = "Recurrence",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScheduleTextSecondary
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        RecurrenceFrequency.NONE,
                        RecurrenceFrequency.DAILY,
                        RecurrenceFrequency.WEEKLY,
                        RecurrenceFrequency.MONTHLY
                    ).forEach { freq ->
                        val selected = selectedFrequency == freq
                        Surface(
                            onClick = { selectedFrequency = freq },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) ScheduleTextPrimary else ScheduleSurfaceSecondary
                        ) {
                            Text(
                                text = freq.label,
                                color = if (selected) Color.White else ScheduleTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetDate = initialZdt.toLocalDate().plusDays(dayOffset.toLong())
                    val updatedZdt = ZonedDateTime.of(
                        targetDate,
                        java.time.LocalTime.of(hour, minute),
                        zone
                    )
                    val updatedRecurrence = task.recurrence.copy(frequency = selectedFrequency)
                    onSave(
                        title,
                        description,
                        updatedZdt.toInstant().toEpochMilli(),
                        updatedRecurrence,
                        task.timezone
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScheduleTextPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save Changes", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ScheduleTextSecondary)
            }
        }
    )
}

@Composable
private fun ScheduleQuotaInfoDialog(
    quota: ScheduleQuotaUsage,
    isSignedIn: Boolean,
    accountLabel: String,
    onOpenIntegrations: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ScheduleBgWhite,
        title = {
            Text(
                text = "Schedule System Status",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = ScheduleTextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isSignedIn) {
                        "Signed in ($accountLabel). Cloud sync and background execution are active."
                    } else {
                        "Local Mode. Tasks run reliably on this device using WorkManager and AlarmManager."
                    },
                    fontSize = 13.5.sp,
                    color = ScheduleTextSecondary,
                    lineHeight = 19.sp
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ScheduleSurfaceSubtle,
                    border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailMetadataRow(
                            label = "Active Schedules",
                            value = "${quota.activeTaskCount} / ${quota.maxActiveTasks}"
                        )
                        DetailMetadataRow(
                            label = "Daily Runs Today",
                            value = "${quota.todayExecutionsCount} / ${quota.maxDailyExecutions}"
                        )
                    }
                }
                TextButton(
                    onClick = onOpenIntegrations,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        text = "Manage Connected Services & Integrations →",
                        color = ScheduleAccentBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScheduleTextPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Done")
            }
        }
    )
}

internal fun iconForTaskKey(iconKey: String): ImageVector {
    return when (iconKey.lowercase()) {
        "calendar" -> Icons.Default.CalendarToday
        "mail" -> Icons.Default.MailOutline
        "video" -> Icons.Default.Videocam
        "folder" -> Icons.Default.Folder
        "globe" -> Icons.Default.Language
        "sparkles" -> Icons.Default.AutoAwesome
        else -> Icons.Default.NotificationsNone
    }
}
