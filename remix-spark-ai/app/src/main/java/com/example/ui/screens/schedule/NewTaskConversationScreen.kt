package com.example.ui.screens.schedule

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.schedule.IntegrationServiceState
import com.example.data.schedule.NotificationPreferencesSpec
import com.example.data.schedule.PermissionStatusSnapshot
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.SchedulePermissionManager
import com.example.data.schedule.ScheduleTimeCalculator
import com.example.data.schedule.TaskPreviewDraft
import java.time.Instant
import java.time.ZonedDateTime

@Composable
fun NewTaskConversationScreen(
    viewModel: ScheduleViewModel,
    onBackToScheduleDashboard: () -> Unit,
    onOpenIntegrations: () -> Unit,
    onRequestSignIn: () -> Unit
) {
    BackHandler(onBack = onBackToScheduleDashboard)

    val uiStateForResolution by viewModel.uiState.collectAsStateWithLifecycle()
    val googleResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleGoogleResolutionResult(result.resultCode, result.data)
    }
    LaunchedEffect(uiStateForResolution.pendingGoogleAuthResolution) {
        val pending = uiStateForResolution.pendingGoogleAuthResolution ?: return@LaunchedEffect
        runCatching {
            googleResolutionLauncher.launch(pending.intentSenderRequest)
        }.onFailure {
            viewModel.handleGoogleResolutionResult(Activity.RESULT_CANCELED, null)
        }
    }
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playingSoundId by viewModel.playingSoundId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var headerMenuExpanded by remember { mutableStateOf(false) }
    var draftForSoundPicker by remember { mutableStateOf<TaskPreviewDraft?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopSoundPreview()
        }
    }

    // Runtime permission launchers
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshPermissionSnapshots()
    }

    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                val combined = if (state.composerInput.isBlank()) spoken else "${state.composerInput} $spoken"
                viewModel.updateComposerInput(combined)
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissionSnapshots()
        if (granted) {
            try {
                val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe the task and schedule time...")
                }
                speechRecognizerLauncher.launch(speechIntent)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(state.conversationMessages.size) {
        if (state.conversationMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.conversationMessages.size - 1)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ScheduleBgWhite)
            .testTag("new_task_conversation_screen"),
        containerColor = ScheduleBgWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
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
                        .padding(horizontal = 10.dp)
                ) {
                    IconButton(
                        onClick = onBackToScheduleDashboard,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(48.dp)
                            .testTag("new_task_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Schedule",
                            tint = ScheduleTextPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Text(
                        text = if (state.isEditingExistingTaskInConversation) {
                            "Edit scheduled task"
                        } else {
                            "New scheduled task"
                        },
                        color = ScheduleTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        IconButton(
                            onClick = { headerMenuExpanded = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("new_task_more_menu")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreHoriz,
                                contentDescription = "More options",
                                tint = ScheduleTextSecondary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = headerMenuExpanded,
                            onDismissRequest = { headerMenuExpanded = false },
                            modifier = Modifier.background(ScheduleBgWhite)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Start fresh conversation", fontSize = 14.sp, color = ScheduleTextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = ScheduleTextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    viewModel.startFreshNewTaskConversation()
                                }
                            )
                            val latestDraft = state.conversationMessages
                                .asReversed()
                                .firstNotNullOfOrNull { msg -> msg.drafts.lastOrNull() }
                            if (latestDraft != null) {
                                DropdownMenuItem(
                                    text = { Text("Notification sound", fontSize = 14.sp, color = ScheduleTextPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.VolumeUp,
                                            contentDescription = null,
                                            tint = ScheduleTextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        headerMenuExpanded = false
                                        draftForSoundPicker = latestDraft
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Connected integrations", fontSize = 14.sp, color = ScheduleTextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Extension,
                                        contentDescription = null,
                                        tint = ScheduleTextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    onOpenIntegrations()
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(color = ScheduleBorderSubtle, thickness = 0.6.dp)
            }
        },
        bottomBar = {
            MinimalScheduleComposerBar(
                inputText = state.composerInput,
                onInputChange = { viewModel.updateComposerInput(it) },
                attachmentLabel = state.attachmentSummaryLabel,
                onClearAttachment = { viewModel.attachContextNoteToNewTask("") },
                onAttachContext = { label -> viewModel.attachContextNoteToNewTask(label) },
                onStartVoiceInput = {
                    if (SchedulePermissionManager.isMicrophonePermissionGranted(context)) {
                        try {
                            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe the task and schedule time...")
                            }
                            speechRecognizerLauncher.launch(speechIntent)
                        } catch (_: Exception) {
                        }
                    } else {
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onSend = { viewModel.sendNewTaskMessage() },
                isBusy = state.isParsingNewTask
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScheduleBgWhite)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("new_task_messages_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(state.conversationMessages, key = { it.id }) { msg ->
                    if (msg.role == "user") {
                        UserScheduleMessageBubble(content = msg.content)
                    } else {
                        AssistantScheduleMessageBlock(
                            message = msg,
                            onSelectQuickReply = { reply ->
                                viewModel.sendNewTaskMessage(explicitMessage = reply)
                            },
                            onEditDraft = { draft ->
                                viewModel.openEditDraftDialog(draft)
                            },
                            onOpenDraftSoundPicker = { draft ->
                                draftForSoundPicker = draft
                            },
                            onConfirmDraft = { draft ->
                                viewModel.confirmSingleDraft(draft)
                            },
                            onConfirmAllDrafts = {
                                viewModel.confirmAllDraftsInMessage(msg.id)
                            },
                            onRequestPermission = { permSnapshot ->
                                when (permSnapshot.permissionKey) {
                                    "POST_NOTIFICATIONS" -> {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            try {
                                                context.startActivity(
                                                    SchedulePermissionManager.openNotificationSettingsIntent(context)
                                                )
                                            } catch (_: Exception) {
                                            }
                                        }
                                    }
                                    "SCHEDULE_EXACT_ALARM" -> {
                                        try {
                                            context.startActivity(
                                                SchedulePermissionManager.openExactAlarmSettingsIntent(context)
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                    else -> {
                                        try {
                                            context.startActivity(
                                                SchedulePermissionManager.openAppDetailsSettingsIntent(context)
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            },
                            onOpenNotificationSystemSettings = {
                                try {
                                    context.startActivity(
                                        SchedulePermissionManager.openNotificationSettingsIntent(context)
                                    )
                                } catch (_: Exception) {
                                }
                            },
                            onConnectIntegration = { serviceId ->
                                viewModel.connectOrReconnectIntegration(serviceId)
                            },
                            onOpenIntegrations = onOpenIntegrations,
                            onRequestSignIn = onRequestSignIn
                        )
                    }
                }

                if (state.isParsingNewTask) {
                    item(key = "parsing_indicator") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ScheduleTextPrimary
                            )
                            Text(
                                text = "Preparing your schedule...",
                                color = ScheduleTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // Edit Draft Dialog
    val editingDraft = state.draftBeingEdited
    if (editingDraft != null) {
        EditDraftScheduleDialog(
            draft = editingDraft,
            onDismiss = { viewModel.openEditDraftDialog(null) },
            onOpenSoundPicker = {
                viewModel.openEditDraftDialog(null)
                draftForSoundPicker = editingDraft
            },
            onSave = { title, desc, nextMillis, recurrence ->
                viewModel.saveEditedDraft(
                    draftId = editingDraft.draftId,
                    newTitle = title,
                    newDescription = desc,
                    newScheduledAtMillis = nextMillis,
                    newRecurrence = recurrence
                )
            }
        )
    }

    // Sound & Custom Ringtone Picker Sheet for Draft (Section 6)
    val soundTargetDraft = draftForSoundPicker
    if (soundTargetDraft != null) {
        ScheduleSoundPickerSheet(
            currentPreferences = soundTargetDraft.notificationPreferences,
            playingSoundId = playingSoundId,
            onPreviewSound = { soundId, customUri ->
                viewModel.previewSound(soundId, customUri)
            },
            onStopPreview = { viewModel.stopSoundPreview() },
            onSelectSound = { soundId, customUri, customName, customDuration ->
                viewModel.updateDraftNotificationSound(
                    draftId = soundTargetDraft.draftId,
                    soundId = soundId,
                    customAudioUri = customUri,
                    customAudioName = customName,
                    customAudioDurationMs = customDuration
                )
                draftForSoundPicker = null
            },
            onImportCustomAudioUri = { uri ->
                viewModel.importCustomAudio(
                    sourceUri = uri,
                    forDraftId = soundTargetDraft.draftId
                )
                draftForSoundPicker = null
            },
            onDismiss = {
                viewModel.stopSoundPreview()
                draftForSoundPicker = null
            }
        )
    }
}

@Composable
private fun UserScheduleMessageBubble(content: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 5.dp
            ),
            color = ScheduleSurfaceSecondary,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Text(
                text = content,
                color = ScheduleTextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)
            )
        }
    }
}

@Composable
private fun AssistantScheduleMessageBlock(
    message: NewTaskChatMessage,
    onSelectQuickReply: (String) -> Unit,
    onEditDraft: (TaskPreviewDraft) -> Unit,
    onOpenDraftSoundPicker: (TaskPreviewDraft) -> Unit,
    onConfirmDraft: (TaskPreviewDraft) -> Unit,
    onConfirmAllDrafts: () -> Unit,
    onRequestPermission: (PermissionStatusSnapshot) -> Unit,
    onOpenNotificationSystemSettings: () -> Unit,
    onConnectIntegration: (String) -> Unit,
    onOpenIntegrations: () -> Unit,
    onRequestSignIn: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (message.isInitialGreeting) {
            // Section 4: Initial Assistant Message
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "What would you like me to take care of?",
                    color = ScheduleTextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    lineHeight = 28.sp
                )
                Text(
                    text = "Tell me naturally what you want me to do and when. I'll help you set everything up.",
                    color = ScheduleTextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
            }
        } else {
            Text(
                text = message.content,
                color = ScheduleTextPrimary,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
        }

        // Quick Reply / Suggestion Chips
        if (message.suggestedQuickReplies.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                message.suggestedQuickReplies.forEach { reply ->
                    Surface(
                        onClick = { onSelectQuickReply(reply) },
                        shape = RoundedCornerShape(14.dp),
                        color = ScheduleSurfaceSubtle,
                        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = reply,
                                color = ScheduleTextPrimary,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = null,
                                tint = ScheduleTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Inline Contextual Permission Cards (Section 9)
        message.requiredPermissionSnapshots.forEach { perm ->
            InlinePermissionRequestCard(
                snapshot = perm,
                onAllowClick = { onRequestPermission(perm) },
                onOpenSettingsClick = onOpenNotificationSystemSettings
            )
        }

        // Inline Sign-In Requirement Card (for external cloud integrations)
        if (message.showSignInRequirementCard) {
            InlineSignInRequiredCard(onSignInClick = onRequestSignIn)
        }

        // Inline Integration Requirement Cards
        message.requiredIntegrationStates.forEach { integrationState ->
            InlineIntegrationConnectCard(
                state = integrationState,
                onConnectClick = { onConnectIntegration(integrationState.spec.id) },
                onManageClick = onOpenIntegrations
            )
        }

        // Batch Confirm All Banner when multiple tasks were parsed
        val unconfirmedCount = message.drafts.count { !it.isConfirmed }
        if (message.drafts.size > 1 && unconfirmedCount > 1) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ScheduleSurfaceSubtle,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$unconfirmedCount schedules ready",
                        color = ScheduleTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = onConfirmAllDrafts,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScheduleTextPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("confirm_all_drafts_button")
                    ) {
                        Text("Confirm All (${unconfirmedCount})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Inline Schedule Summary Cards (Section 4)
        message.drafts.forEach { draft ->
            InlineScheduleSummaryCard(
                draft = draft,
                onEditClick = { onEditDraft(draft) },
                onSoundClick = { onOpenDraftSoundPicker(draft) },
                onConfirmClick = { onConfirmDraft(draft) }
            )

            // Multi-turn conversational modification quick pills when draft is unconfirmed
            if (!draft.isConfirmed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "Change the time to 9 PM",
                        "Make it every Saturday",
                        "Change the notification sound to Aurora",
                        "Stop this task after December"
                    ).forEach { modPrompt ->
                        Surface(
                            onClick = { onSelectQuickReply(modPrompt) },
                            shape = RoundedCornerShape(999.dp),
                            color = ScheduleSurfaceSubtle,
                            border = BorderStroke(0.6.dp, ScheduleBorderSubtle)
                        ) {
                            Text(
                                text = modPrompt,
                                color = ScheduleTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Section 4: Inline Schedule Summary Card
 *
 * Example layout:
 * Weekly Progress Review
 * Sunday                8:00 PM
 * Repeats every Sunday
 * Timezone: Asia/Kolkata
 * Sound: Default
 * [Edit Schedule]   [Confirm Schedule]
 */
@Composable
private fun InlineScheduleSummaryCard(
    draft: TaskPreviewDraft,
    onEditClick: () -> Unit,
    onSoundClick: () -> Unit,
    onConfirmClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_preview_card_${draft.draftId}"),
        shape = RoundedCornerShape(18.dp),
        color = ScheduleSurfaceSubtle,
        border = BorderStroke(
            width = 1.dp,
            color = if (draft.isConfirmed) ScheduleSuccessGreen.copy(alpha = 0.35f) else ScheduleBorderSubtle
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Title + Confirmed badge if confirmed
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
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ScheduleBgWhite)
                            .border(0.6.dp, ScheduleBorderSubtle, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = iconForTaskKey(draft.actionPlan.iconKey),
                            contentDescription = null,
                            tint = ScheduleTextPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = draft.title,
                        color = ScheduleTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (draft.isConfirmed) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFFECFDF5)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = ScheduleSuccessGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Confirmed",
                                color = ScheduleSuccessGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Primary Schedule Time Box: Day/Date on left, Time on right
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = ScheduleBgWhite,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = draft.dayHeadline(),
                            color = ScheduleTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = ScheduleTimeCalculator.formatLocalTime(draft.scheduledAtMillis, draft.timezone),
                            color = ScheduleAccentBlue,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = draft.recurrence.toInlineRepeatsLabel(),
                        color = ScheduleTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Compact Metadata Lines: Timezone & Tappable Sound
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Timezone: ${draft.timezone}",
                        color = ScheduleTextSecondary,
                        fontSize = 12.5.sp
                    )
                    if (draft.requiredIntegrations.isNotEmpty()) {
                        Text(
                            text = draft.primaryIntegrationTitle,
                            color = ScheduleTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !draft.isConfirmed) { onSoundClick() }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = ScheduleTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Sound: ${draft.soundDisplayLabel()}",
                            color = ScheduleTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (!draft.isConfirmed) {
                        Text(
                            text = "Change",
                            color = ScheduleAccentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Action Buttons: [Edit Schedule] [Confirm Schedule]
            if (!draft.isConfirmed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("edit_draft_${draft.draftId}"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.9.dp, ScheduleBorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ScheduleBgWhite,
                            contentColor = ScheduleTextPrimary
                        )
                    ) {
                        Text(
                            text = "Edit Schedule",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = onConfirmClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("confirm_draft_${draft.draftId}"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScheduleTextPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = "Confirm Schedule",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Section 9: Contextual Inline Permission Card
 *
 * Notifications
 * Allow Spark AI to send scheduled reminders
 * [Allow Notifications]
 */
@Composable
private fun InlinePermissionRequestCard(
    snapshot: PermissionStatusSnapshot,
    onAllowClick: () -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    val isNotifications = snapshot.permissionKey == "POST_NOTIFICATIONS"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ScheduleSurfaceSubtle,
        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inline_permission_card_${snapshot.permissionKey}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ScheduleBgWhite)
                        .border(0.6.dp, ScheduleBorderSubtle, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = ScheduleTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isNotifications) "Notifications" else snapshot.title,
                        color = ScheduleTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isNotifications) {
                            "Allow Spark AI to send scheduled reminders"
                        } else {
                            snapshot.rationale
                        },
                        color = ScheduleTextSecondary,
                        fontSize = 12.5.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onAllowClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScheduleTextPrimary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(
                        text = if (isNotifications) "Allow Notifications" else snapshot.actionButtonLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (isNotifications) {
                    TextButton(
                        onClick = onOpenSettingsClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Open System Settings",
                            color = ScheduleTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineSignInRequiredCard(onSignInClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ScheduleSurfaceSubtle,
        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = ScheduleTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Account Sign-In Required",
                        color = ScheduleTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Sign in to authorize external cloud services for this schedule.",
                        color = ScheduleTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onSignInClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScheduleTextPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Sign In", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun InlineIntegrationConnectCard(
    state: IntegrationServiceState,
    onConnectClick: () -> Unit,
    onManageClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ScheduleSurfaceSubtle,
        border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inline_integration_card_${state.spec.id}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    tint = ScheduleTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Connect ${state.spec.title}",
                        color = ScheduleTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = state.spec.shortDescription,
                        color = ScheduleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onManageClick) {
                    Text("Details", color = ScheduleTextSecondary, fontSize = 12.sp)
                }
                Button(
                    onClick = onConnectClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScheduleTextPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Connect", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Section 5: Minimal Chat Composer
 *
 * Includes only:
 * - Plus attachment icon
 * - Text input field
 * - Microphone icon
 * - Send button
 */
@Composable
private fun MinimalScheduleComposerBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    attachmentLabel: String?,
    onClearAttachment: () -> Unit,
    onAttachContext: (String) -> Unit,
    onStartVoiceInput: () -> Unit,
    onSend: () -> Unit,
    isBusy: Boolean
) {
    var attachMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ScheduleBgWhite)
            .navigationBarsPadding()
            .imePadding()
    ) {
        HorizontalDivider(color = ScheduleBorderSubtle, thickness = 0.6.dp)

        // Optional attachment chip if user attached context
        if (!attachmentLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ScheduleSurfaceSecondary,
                    border = BorderStroke(0.6.dp, ScheduleBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = attachmentLabel,
                            color = ScheduleTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove attachment",
                            tint = ScheduleTextSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onClearAttachment() }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Plus Attachment Icon
            Box {
                Surface(
                    onClick = { attachMenuExpanded = true },
                    shape = CircleShape,
                    color = ScheduleSurfaceSecondary,
                    border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("new_task_attach_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Attach context",
                            tint = ScheduleTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = attachMenuExpanded,
                    onDismissRequest = { attachMenuExpanded = false },
                    modifier = Modifier.background(ScheduleBgWhite)
                ) {
                    DropdownMenuItem(
                        text = { Text("Attach project notes context", fontSize = 14.sp, color = ScheduleTextPrimary) },
                        onClick = {
                            attachMenuExpanded = false
                            onAttachContext("Project Notes")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Attach recent chat summary", fontSize = 14.sp, color = ScheduleTextPrimary) },
                        onClick = {
                            attachMenuExpanded = false
                            onAttachContext("Recent Chat Summary")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Attach weekly checklist template", fontSize = 14.sp, color = ScheduleTextPrimary) },
                        onClick = {
                            attachMenuExpanded = false
                            onAttachContext("Weekly Checklist")
                        }
                    )
                }
            }

            // Text Input + Microphone pill
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(22.dp),
                color = ScheduleSurfaceSecondary,
                border = BorderStroke(0.8.dp, ScheduleBorderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "Describe what to schedule and when...",
                                color = ScheduleTextSecondary,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = onInputChange,
                            maxLines = 4,
                            textStyle = TextStyle(
                                color = ScheduleTextPrimary,
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp
                            ),
                            cursorBrush = SolidColor(ScheduleAccentBlue),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank() && !isBusy) {
                                        onSend()
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_task_composer_input")
                        )
                    }

                    // Microphone button
                    IconButton(
                        onClick = onStartVoiceInput,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("new_task_mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice input",
                            tint = ScheduleTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Send Button
            val canSend = inputText.isNotBlank() && !isBusy
            Surface(
                onClick = { if (canSend) onSend() },
                shape = CircleShape,
                color = if (canSend) ScheduleTextPrimary else ScheduleSurfaceSecondary,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("new_task_send_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send",
                        tint = if (canSend) Color.White else ScheduleTextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditDraftScheduleDialog(
    draft: TaskPreviewDraft,
    onDismiss: () -> Unit,
    onOpenSoundPicker: () -> Unit,
    onSave: (String, String, Long, RecurrenceSpec) -> Unit
) {
    val zone = remember(draft.timezone) { ScheduleTimeCalculator.resolveZoneId(draft.timezone) }
    val initialZdt = remember(draft.scheduledAtMillis, zone) {
        Instant.ofEpochMilli(draft.scheduledAtMillis).atZone(zone)
    }

    var title by remember { mutableStateOf(draft.title) }
    var description by remember { mutableStateOf(draft.description) }
    var hour by remember { mutableIntStateOf(initialZdt.hour) }
    var minute by remember { mutableIntStateOf(initialZdt.minute) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var frequency by remember { mutableStateOf(draft.recurrence.frequency) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ScheduleBgWhite,
        title = {
            Text(
                text = "Edit Schedule Preview",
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
                    label = { Text("Task Instructions") },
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
                    text = "Day Offset",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScheduleTextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Target Day", 1 to "+1 Day", 7 to "+1 Week").forEach { (offset, label) ->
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
                        val selected = frequency == freq
                        Surface(
                            onClick = { frequency = freq },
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

                Surface(
                    onClick = onOpenSoundPicker,
                    shape = RoundedCornerShape(10.dp),
                    color = ScheduleSurfaceSubtle,
                    border = BorderStroke(0.8.dp, ScheduleBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = null,
                                tint = ScheduleTextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Sound: ${draft.soundDisplayLabel()}",
                                color = ScheduleTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = "Change",
                            color = ScheduleAccentBlue,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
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
                    onSave(
                        title,
                        description,
                        updatedZdt.toInstant().toEpochMilli(),
                        draft.recurrence.copy(frequency = frequency)
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScheduleTextPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Update Preview", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ScheduleTextSecondary)
            }
        }
    )
}
