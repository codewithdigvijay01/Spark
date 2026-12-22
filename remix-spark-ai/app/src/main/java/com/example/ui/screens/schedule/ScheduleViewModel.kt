package com.example.ui.screens.schedule

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.gemini.GeminiRestClient
import com.example.data.plugins.GoogleAuthLaunchOutcome
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.schedule.IntegrationCategory
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.IntegrationServiceState
import com.example.data.schedule.NewTaskAiParser
import com.example.data.schedule.NewTaskParseOutcome
import com.example.data.schedule.NotificationPreferencesSpec
import com.example.data.schedule.PermissionStatusSnapshot
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.SchedulePermissionManager
import com.example.data.schedule.ScheduleQuotaUsage
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleSoundEngine
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskExecutionHistoryItem
import com.example.data.schedule.TaskPreviewDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.ListenerRegistration
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ScheduleDashboardTab(val label: String, val displayTitle: String) {
    ACTIVE("ACTIVE", "Active"),
    PAUSED("PAUSED", "Paused"),
    COMPLETED("COMPLETED", "Completed")
}

enum class ScheduleTaskTypeFilter(val label: String, val scheduleType: ScheduleType?) {
    ALL("All", null),
    ONE_TIME("One-time", ScheduleType.ONE_TIME),
    RECURRING("Recurring", ScheduleType.RECURRING),
    CONDITIONAL("Conditional", ScheduleType.CONDITIONAL),
    WORKFLOW("Workflow", ScheduleType.MULTI_STEP_WORKFLOW)
}

enum class ScheduleSortOption(val label: String) {
    SOONEST("Soonest"),
    LATEST("Latest"),
    RECENTLY_CREATED("Recently Created"),
    ALPHABETICAL("A–Z")
}

data class SuggestedTaskTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val categoryLabel: String,
    val prefillPrompt: String,
    val iconKey: String
)

fun buildCapabilityAwareSuggestions(
    integrations: List<IntegrationServiceState> = emptyList()
): List<SuggestedTaskTemplate> {
    val connectedIds = integrations
        .filter { it.status == IntegrationConnectionStatus.CONNECTED }
        .map { it.spec.id }
        .toSet()

    return buildList {
        add(
            SuggestedTaskTemplate(
                id = "suggest_daily_progress",
                title = "Daily Project Progress Summary",
                subtitle = "Every day at 6:30 PM · Recap completed work & next priorities",
                categoryLabel = "Productivity",
                prefillPrompt = "Every day at 6:30 PM prepare my daily project progress summary and tomorrow's top priorities",
                iconKey = "sparkles"
            )
        )
        add(
            SuggestedTaskTemplate(
                id = "suggest_important_reminders",
                title = "Morning Priority Check-in",
                subtitle = "Tomorrow at 9:00 AM · Local device reminder with Soft Chime",
                categoryLabel = "Personal",
                prefillPrompt = "Remind me tomorrow at 9 AM to review my top three priority tasks with Soft Chime sound",
                iconKey = "bell"
            )
        )
        if (IntegrationRegistry.ID_GMAIL in connectedIds) {
            add(
                SuggestedTaskTemplate(
                    id = "suggest_gmail_digest",
                    title = "Daily Unread Gmail Digest",
                    subtitle = "Every morning at 8:30 AM · Summarize unread emails from Gmail",
                    categoryLabel = "Gmail",
                    prefillPrompt = "Every morning at 8:30 AM summarize my important unread Gmail messages",
                    iconKey = "mail"
                )
            )
        }
        if (IntegrationRegistry.ID_GOOGLE_CALENDAR in connectedIds) {
            add(
                SuggestedTaskTemplate(
                    id = "suggest_calendar_briefing",
                    title = "Daily Calendar Agenda Briefing",
                    subtitle = "Every morning at 8:00 AM · Review today's meetings & deadlines",
                    categoryLabel = "Calendar",
                    prefillPrompt = "Every morning at 8 AM summarize today's Google Calendar events and priorities",
                    iconKey = "calendar"
                )
            )
        }
        add(
            SuggestedTaskTemplate(
                id = "suggest_website_monitor",
                title = "Website Status Monitor",
                subtitle = "Conditional check · Alert when a tracked URL updates",
                categoryLabel = "Monitoring",
                prefillPrompt = "Monitor https://status.cloud.google.com when page changes and summarize updates for me",
                iconKey = "globe"
            )
        )
        add(
            SuggestedTaskTemplate(
                id = "suggest_daily_learning",
                title = "Daily Learning Reminder",
                subtitle = "Every evening at 8:30 PM · Focused study & AI reading digest",
                categoryLabel = "Learning",
                prefillPrompt = "Remind me every evening at 8:30 PM for my daily learning session and key topic summary",
                iconKey = "bell"
            )
        )
        add(
            SuggestedTaskTemplate(
                id = "suggest_weekly_review",
                title = "Weekly Workspace Review",
                subtitle = "Every Sunday at 7:00 PM · Plan next week's milestones",
                categoryLabel = "Planning",
                prefillPrompt = "Remind me every Sunday at 7 PM to review my weekly goals and plan next week",
                iconKey = "sparkles"
            )
        )
    }
}

fun defaultSuggestedTaskTemplates(): List<SuggestedTaskTemplate> = buildCapabilityAwareSuggestions()

data class NewTaskChatMessage(
    val id: String = "msg_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val role: String, // "user" or "assistant"
    val content: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val drafts: List<TaskPreviewDraft> = emptyList(),
    val suggestedQuickReplies: List<String> = emptyList(),
    val requiredPermissionSnapshots: List<PermissionStatusSnapshot> = emptyList(),
    val requiredIntegrationStates: List<IntegrationServiceState> = emptyList(),
    val showSignInRequirementCard: Boolean = false,
    val isInitialGreeting: Boolean = false
)

data class ScheduleUiState(
    val ownerId: String = ScheduleRepository.GUEST_OWNER_ID,
    val isSignedIn: Boolean = false,
    val signedInEmailOrName: String = "",
    val isLoading: Boolean = false,
    val statusBannerMessage: String? = null,
    val errorBannerMessage: String? = null,

    // Schedule Dashboard
    val selectedTab: ScheduleDashboardTab = ScheduleDashboardTab.ACTIVE,
    val searchQuery: String = "",
    val selectedTypeFilter: ScheduleTaskTypeFilter = ScheduleTaskTypeFilter.ALL,
    val sortOption: ScheduleSortOption = ScheduleSortOption.SOONEST,
    val sortAscendingByNextRun: Boolean = true,
    val allTasks: List<ScheduledTaskItem> = emptyList(),
    val allHistory: List<TaskExecutionHistoryItem> = emptyList(),
    val suggestedTasks: List<SuggestedTaskTemplate> = defaultSuggestedTaskTemplates(),
    val quotaUsage: ScheduleQuotaUsage = ScheduleQuotaUsage(
        isGuest = true,
        activeTaskCount = 0,
        maxActiveTasks = 5,
        todayExecutionsCount = 0,
        maxDailyExecutions = 30
    ),
    val selectedTaskForDetails: ScheduledTaskItem? = null,
    val taskPendingDeleteConfirmation: ScheduledTaskItem? = null,
    val taskBeingEdited: ScheduledTaskItem? = null,
    val showQuotaDialog: Boolean = false,

    // New Task AI Conversation
    val conversationMessages: List<NewTaskChatMessage> = emptyList(),
    val composerInput: String = "",
    val isParsingNewTask: Boolean = false,
    val pendingClarificationObjective: String? = null,
    val draftBeingEdited: TaskPreviewDraft? = null,
    val attachmentSummaryLabel: String? = null,
    val isEditingExistingTaskInConversation: Boolean = false,
    val editingConversationTaskId: String? = null,

    // Permissions & Integrations
    val permissionSnapshots: List<PermissionStatusSnapshot> = emptyList(),
    val integrations: List<IntegrationServiceState> = IntegrationRegistry.allServices.map {
        IntegrationServiceState(it, IntegrationConnectionStatus.DISCONNECTED)
    },
    val integrationSearchQuery: String = "",
    val selectedIntegrationCategory: IntegrationCategory? = null, // null = ALL
    val selectedIntegrationDetail: IntegrationServiceState? = null,
    val pendingGoogleAuthResolution: GoogleAuthLaunchOutcome.NeedsResolution? = null
) {
    val activeTaskCount: Int
        get() = allTasks.count { it.isActiveTabTask }

    val pausedTaskCount: Int
        get() = allTasks.count { it.isPausedTabTask }

    val completedTaskCount: Int
        get() = allTasks.count { it.isCompletedTabTask && !it.isActiveTabTask && !it.isPausedTabTask }

    fun countForTab(tab: ScheduleDashboardTab): Int = when (tab) {
        ScheduleDashboardTab.ACTIVE -> activeTaskCount
        ScheduleDashboardTab.PAUSED -> pausedTaskCount
        ScheduleDashboardTab.COMPLETED -> completedTaskCount
    }

    val filteredDashboardTasks: List<ScheduledTaskItem>
        get() {
            val tabTasks = allTasks.filter { task ->
                when (selectedTab) {
                    ScheduleDashboardTab.ACTIVE -> task.isActiveTabTask
                    ScheduleDashboardTab.PAUSED -> task.isPausedTabTask
                    ScheduleDashboardTab.COMPLETED -> task.isCompletedTabTask && !task.isActiveTabTask && !task.isPausedTabTask
                }
            }
            val typeFiltered = if (selectedTypeFilter.scheduleType == null) {
                tabTasks
            } else {
                tabTasks.filter { it.scheduleType == selectedTypeFilter.scheduleType }
            }
            val query = searchQuery.trim()
            val searchFiltered = if (query.isEmpty()) {
                typeFiltered
            } else {
                typeFiltered.filter {
                    it.title.contains(query, ignoreCase = true) ||
                        it.description.contains(query, ignoreCase = true) ||
                        it.requiredIntegrations.any { id -> id.contains(query, ignoreCase = true) }
                }
            }
            return when (sortOption) {
                ScheduleSortOption.SOONEST ->
                    searchFiltered.sortedBy { if (it.nextExecutionAt > 0L) it.nextExecutionAt else it.scheduledAt }
                ScheduleSortOption.LATEST ->
                    searchFiltered.sortedByDescending { if (it.nextExecutionAt > 0L) it.nextExecutionAt else it.scheduledAt }
                ScheduleSortOption.RECENTLY_CREATED ->
                    searchFiltered.sortedByDescending { it.createdAt }
                ScheduleSortOption.ALPHABETICAL ->
                    searchFiltered.sortedBy { it.title.lowercase() }
            }
        }

    val filteredIntegrations: List<IntegrationServiceState>
        get() {
            val categoryFiltered = if (selectedIntegrationCategory == null) {
                integrations
            } else {
                integrations.filter { it.spec.category == selectedIntegrationCategory }
            }
            val query = integrationSearchQuery.trim()
            return if (query.isEmpty()) {
                categoryFiltered
            } else {
                categoryFiltered.filter {
                    it.spec.title.contains(query, ignoreCase = true) ||
                        it.spec.shortDescription.contains(query, ignoreCase = true) ||
                        it.spec.category.label.contains(query, ignoreCase = true)
                }
            }
        }

    val connectedIntegrations: List<IntegrationServiceState>
        get() = filteredIntegrations.filter { it.isInConnectedSection }

    val needsAttentionIntegrations: List<IntegrationServiceState>
        get() = filteredIntegrations.filter { it.isInNeedsAttentionSection }

    val availableIntegrations: List<IntegrationServiceState>
        get() = filteredIntegrations.filter { it.isInAvailableSection }
}

class ScheduleViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = ScheduleRepository(appContext)
    private val geminiClient = GeminiRestClient(appContext)

    private val _uiState = MutableStateFlow(ScheduleUiState())
    val uiState: StateFlow<ScheduleUiState> = _uiState.asStateFlow()

    val playingSoundId: StateFlow<String?> = ScheduleSoundEngine.playingSoundId

    private var tasksObserverJob: Job? = null
    private var historyObserverJob: Job? = null
    private var integrationsObserverJob: Job? = null
    private var cloudListeners: List<ListenerRegistration> = emptyList()

    init {
        refreshAuthStateAndObservers()
        refreshPermissionSnapshots()
        resetNewTaskConversationIfEmpty()
        viewModelScope.launch {
            com.example.data.plugins.PluginOAuthManager.oauthCompletionEvents.collect { completion ->
                val ownerId = _uiState.value.ownerId
                val updated = repository.connectIntegration(
                    ownerId = ownerId,
                    integrationId = completion.integrationId,
                    connectedAccountLabel = completion.accountEmail,
                    grantedScopes = completion.grantedScopes
                ).getOrNull()
                if (updated != null) {
                    val refreshedMessages = _uiState.value.conversationMessages.map { msg ->
                        msg.copy(
                            requiredIntegrationStates = msg.requiredIntegrationStates.filterNot {
                                it.spec.id == completion.integrationId
                            }
                        )
                    }
                    _uiState.update {
                        it.copy(
                            conversationMessages = refreshedMessages,
                            selectedIntegrationDetail = if (it.selectedIntegrationDetail?.spec?.id == completion.integrationId) updated else it.selectedIntegrationDetail,
                            statusBannerMessage = completion.summaryMessage
                        )
                    }
                }
            }
        }
    }

    fun refreshAuthStateAndObservers() {
        val firebaseUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val signedIn = firebaseUser != null
        val ownerId = firebaseUser?.uid?.takeIf { it.isNotBlank() } ?: ScheduleRepository.GUEST_OWNER_ID
        val displayLabel = firebaseUser?.email ?: firebaseUser?.displayName ?: ""

        val previousOwner = _uiState.value.ownerId
        _uiState.update {
            it.copy(
                ownerId = ownerId,
                isSignedIn = signedIn,
                signedInEmailOrName = displayLabel
            )
        }

        if (signedIn && previousOwner == ScheduleRepository.GUEST_OWNER_ID) {
            viewModelScope.launch {
                repository.migrateGuestDataToSignedInUser(ownerId)
                refreshQuotaUsage(ownerId)
            }
        }

        startObservingOwner(ownerId, signedIn)
    }

    private fun startObservingOwner(ownerId: String, signedIn: Boolean) {
        tasksObserverJob?.cancel()
        historyObserverJob?.cancel()
        integrationsObserverJob?.cancel()
        cloudListeners.forEach {
            try {
                it.remove()
            } catch (_: Exception) {
            }
        }
        cloudListeners = if (signedIn) {
            repository.startCloudSyncListeners(ownerId)
        } else {
            emptyList()
        }

        tasksObserverJob = viewModelScope.launch {
            repository.observeTasks(ownerId).collectLatest { tasks ->
                val quota = repository.getQuotaUsage(ownerId)
                val updatedSelectedDetail = _uiState.value.selectedTaskForDetails?.let { sel ->
                    tasks.firstOrNull { it.taskId == sel.taskId }
                }
                _uiState.update {
                    it.copy(
                        allTasks = tasks,
                        quotaUsage = quota,
                        selectedTaskForDetails = updatedSelectedDetail
                    )
                }
            }
        }

        historyObserverJob = viewModelScope.launch {
            repository.observeExecutionHistory(ownerId).collectLatest { history ->
                _uiState.update { it.copy(allHistory = history) }
            }
        }

        integrationsObserverJob = viewModelScope.launch {
            repository.observeIntegrations(ownerId).collectLatest { states ->
                val updatedDetail = _uiState.value.selectedIntegrationDetail?.let { sel ->
                    states.firstOrNull { it.spec.id == sel.spec.id }
                }
                _uiState.update {
                    it.copy(
                        integrations = states,
                        suggestedTasks = buildCapabilityAwareSuggestions(states),
                        selectedIntegrationDetail = updatedDetail
                    )
                }
            }
        }
    }

    fun refreshPermissionSnapshots() {
        val snapshots = SchedulePermissionManager.inspectAllSchedulePermissions(appContext)
        _uiState.update {
            // Also refresh any inline permission cards in conversation messages
            val grantedKeys = snapshots.filter { s -> s.isGranted }.map { s -> s.permissionKey }.toSet()
            val updatedMessages = it.conversationMessages.map { msg ->
                if (msg.requiredPermissionSnapshots.isEmpty()) {
                    msg
                } else {
                    msg.copy(
                        requiredPermissionSnapshots = msg.requiredPermissionSnapshots.filterNot { snap ->
                            snap.permissionKey in grantedKeys
                        }
                    )
                }
            }
            it.copy(
                permissionSnapshots = snapshots,
                conversationMessages = updatedMessages
            )
        }
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            for (snap in snapshots) {
                repository.recordPermissionState(
                    ownerId = ownerId,
                    permissionKey = snap.permissionKey,
                    status = if (snap.isGranted) "GRANTED" else "REQUIRED"
                )
            }
        }
    }

    private suspend fun refreshQuotaUsage(ownerId: String = _uiState.value.ownerId) {
        val quota = repository.getQuotaUsage(ownerId)
        _uiState.update { it.copy(quotaUsage = quota) }
    }

    // -------------------------------------------------------------------------
    // Dashboard Controls
    // -------------------------------------------------------------------------

    fun selectDashboardTab(tab: ScheduleDashboardTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectTaskTypeFilter(filter: ScheduleTaskTypeFilter) {
        _uiState.update { it.copy(selectedTypeFilter = filter) }
    }

    fun selectSortOption(option: ScheduleSortOption) {
        _uiState.update {
            it.copy(
                sortOption = option,
                sortAscendingByNextRun = option == ScheduleSortOption.SOONEST
            )
        }
    }

    fun toggleSortOrder() {
        _uiState.update {
            val nextOption = when (it.sortOption) {
                ScheduleSortOption.SOONEST -> ScheduleSortOption.LATEST
                ScheduleSortOption.LATEST -> ScheduleSortOption.RECENTLY_CREATED
                ScheduleSortOption.RECENTLY_CREATED -> ScheduleSortOption.ALPHABETICAL
                ScheduleSortOption.ALPHABETICAL -> ScheduleSortOption.SOONEST
            }
            it.copy(
                sortOption = nextOption,
                sortAscendingByNextRun = nextOption == ScheduleSortOption.SOONEST
            )
        }
    }

    fun openTaskDetails(task: ScheduledTaskItem?) {
        _uiState.update { it.copy(selectedTaskForDetails = task) }
    }

    fun openTaskDetailsById(taskId: String) {
        viewModelScope.launch {
            val found = _uiState.value.allTasks.firstOrNull { it.taskId == taskId }
                ?: repository.getTaskById(taskId)
            if (found != null) {
                _uiState.update { it.copy(selectedTaskForDetails = found) }
            }
        }
    }

    fun requestDeleteTaskConfirmation(task: ScheduledTaskItem?) {
        _uiState.update { it.copy(taskPendingDeleteConfirmation = task) }
    }

    fun confirmDeleteTask() {
        val target = _uiState.value.taskPendingDeleteConfirmation ?: return
        _uiState.update { it.copy(taskPendingDeleteConfirmation = null) }
        viewModelScope.launch {
            repository.deleteTask(target.taskId)
            if (_uiState.value.selectedTaskForDetails?.taskId == target.taskId) {
                _uiState.update { it.copy(selectedTaskForDetails = null) }
            }
            _uiState.update { it.copy(statusBannerMessage = "Deleted \"${target.title}\"") }
        }
    }

    fun openEditTaskDialog(task: ScheduledTaskItem?) {
        _uiState.update { it.copy(taskBeingEdited = task) }
    }

    fun saveEditedTask(
        task: ScheduledTaskItem,
        newTitle: String,
        newDescription: String,
        newScheduledAtMillis: Long,
        newRecurrence: RecurrenceSpec,
        newTimezone: String,
        newNotificationPreferences: NotificationPreferencesSpec = task.notificationPreferences
    ) {
        viewModelScope.launch {
            val updatedScheduleType = when {
                task.actionPlan.conditionalTrigger != null -> ScheduleType.CONDITIONAL
                task.actionPlan.steps.size > 1 -> ScheduleType.MULTI_STEP_WORKFLOW
                newRecurrence.frequency != RecurrenceFrequency.NONE -> ScheduleType.RECURRING
                else -> ScheduleType.ONE_TIME
            }
            val updated = task.copy(
                title = newTitle.trim().ifBlank { task.title },
                description = newDescription.trim().ifBlank { task.description },
                scheduledAt = newScheduledAtMillis,
                nextExecutionAt = newScheduledAtMillis,
                recurrence = newRecurrence,
                scheduleType = updatedScheduleType,
                timezone = newTimezone.ifBlank { task.timezone },
                notificationPreferences = newNotificationPreferences
            )
            repository.updateTask(updated)
            _uiState.update {
                it.copy(
                    taskBeingEdited = null,
                    statusBannerMessage = "Updated \"${updated.title}\""
                )
            }
        }
    }

    fun pauseTask(task: ScheduledTaskItem) {
        viewModelScope.launch {
            repository.pauseTask(task.taskId)
            _uiState.update { it.copy(statusBannerMessage = "Paused \"${task.title}\"") }
        }
    }

    fun resumeTask(task: ScheduledTaskItem) {
        viewModelScope.launch {
            repository.resumeTask(task.taskId)
            _uiState.update { it.copy(statusBannerMessage = "Resumed \"${task.title}\"") }
        }
    }

    fun duplicateTask(task: ScheduledTaskItem) {
        viewModelScope.launch {
            val res = repository.duplicateTask(task.taskId)
            res.fold(
                onSuccess = { copy ->
                    _uiState.update { it.copy(statusBannerMessage = "Duplicated as \"${copy.title}\"") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
            )
        }
    }

    fun runTaskNow(task: ScheduledTaskItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBannerMessage = "Running \"${task.title}\"...") }
            val res = repository.runTaskNow(task.taskId)
            res.fold(
                onSuccess = { outcome ->
                    _uiState.update {
                        it.copy(
                            statusBannerMessage = "Execution finished (${outcome.updatedTask.executionStatus.label}): ${outcome.updatedTask.title}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message ?: "Execution failed") }
                }
            )
        }
    }

    fun approveExternalSendAndRun(task: ScheduledTaskItem) {
        viewModelScope.launch {
            val res = repository.approveExternalSendAndRun(task.taskId)
            res.fold(
                onSuccess = { outcome ->
                    _uiState.update {
                        it.copy(
                            statusBannerMessage = "Approved & executed: ${outcome.updatedTask.title}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
            )
        }
    }

    fun setShowQuotaDialog(show: Boolean) {
        _uiState.update { it.copy(showQuotaDialog = show) }
    }

    fun clearBannerMessages() {
        _uiState.update { it.copy(statusBannerMessage = null, errorBannerMessage = null) }
    }

    // -------------------------------------------------------------------------
    // Sound & Custom Ringtone Controls
    // -------------------------------------------------------------------------

    fun previewSound(soundId: String, customAudioUri: String? = null) {
        ScheduleSoundEngine.previewSound(appContext, soundId, customAudioUri)
    }

    fun stopSoundPreview() {
        ScheduleSoundEngine.stopPreview()
    }

    fun updateDraftNotificationSound(
        draftId: String,
        soundId: String,
        customAudioUri: String = "",
        customAudioName: String = "",
        customAudioDurationMs: Long = 0L
    ) {
        val newPrefs = NotificationPreferencesSpec(
            soundId = soundId,
            soundEnabled = soundId != ScheduleSoundEngine.SOUND_SILENT,
            customAudioUri = customAudioUri,
            customAudioName = customAudioName,
            customAudioDurationMs = customAudioDurationMs
        )
        val updatedMessages = _uiState.value.conversationMessages.map { msg ->
            if (msg.drafts.any { it.draftId == draftId }) {
                msg.copy(
                    drafts = msg.drafts.map { d ->
                        if (d.draftId == draftId) {
                            d.copy(notificationPreferences = newPrefs)
                        } else {
                            d
                        }
                    }
                )
            } else {
                msg
            }
        }
        val updatedEditingDraft = _uiState.value.draftBeingEdited?.let { d ->
            if (d.draftId == draftId) d.copy(notificationPreferences = newPrefs) else d
        }
        _uiState.update {
            it.copy(
                conversationMessages = updatedMessages,
                draftBeingEdited = updatedEditingDraft,
                statusBannerMessage = "Sound set to ${newPrefs.soundDisplayLabel()}"
            )
        }
    }

    fun updateTaskNotificationSound(
        task: ScheduledTaskItem,
        soundId: String,
        customAudioUri: String = "",
        customAudioName: String = "",
        customAudioDurationMs: Long = 0L
    ) {
        viewModelScope.launch {
            val newPrefs = task.notificationPreferences.copy(
                soundId = soundId,
                soundEnabled = soundId != ScheduleSoundEngine.SOUND_SILENT,
                customAudioUri = customAudioUri,
                customAudioName = customAudioName,
                customAudioDurationMs = customAudioDurationMs
            )
            val updated = task.copy(notificationPreferences = newPrefs)
            repository.updateTask(updated)
            _uiState.update {
                it.copy(
                    selectedTaskForDetails = if (it.selectedTaskForDetails?.taskId == task.taskId) updated else it.selectedTaskForDetails,
                    statusBannerMessage = "Notification sound updated to ${newPrefs.soundDisplayLabel()}"
                )
            }
        }
    }

    fun importCustomAudio(
        sourceUri: Uri,
        forDraftId: String? = null,
        forTask: ScheduledTaskItem? = null
    ) {
        viewModelScope.launch {
            val importResult = withContext(Dispatchers.IO) {
                ScheduleSoundEngine.importAndValidateCustomAudio(appContext, sourceUri)
            }
            if (importResult.isValid) {
                if (forDraftId != null) {
                    updateDraftNotificationSound(
                        draftId = forDraftId,
                        soundId = ScheduleSoundEngine.SOUND_CUSTOM_IMPORTED,
                        customAudioUri = importResult.localFileUri,
                        customAudioName = importResult.displayName,
                        customAudioDurationMs = importResult.durationMs
                    )
                } else if (forTask != null) {
                    updateTaskNotificationSound(
                        task = forTask,
                        soundId = ScheduleSoundEngine.SOUND_CUSTOM_IMPORTED,
                        customAudioUri = importResult.localFileUri,
                        customAudioName = importResult.displayName,
                        customAudioDurationMs = importResult.durationMs
                    )
                } else {
                    val latestDraft = findLatestUnconfirmedDraft()
                    if (latestDraft != null) {
                        updateDraftNotificationSound(
                            draftId = latestDraft.draftId,
                            soundId = ScheduleSoundEngine.SOUND_CUSTOM_IMPORTED,
                            customAudioUri = importResult.localFileUri,
                            customAudioName = importResult.displayName,
                            customAudioDurationMs = importResult.durationMs
                        )
                    } else {
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = importResult.warningOrErrorMessage
                                    ?: "Imported custom sound: ${importResult.displayName}"
                            )
                        }
                    }
                }
                ScheduleSoundEngine.previewSound(
                    context = appContext,
                    soundId = ScheduleSoundEngine.SOUND_CUSTOM_IMPORTED,
                    customAudioUri = importResult.localFileUri
                )
            } else {
                _uiState.update {
                    it.copy(
                        errorBannerMessage = importResult.warningOrErrorMessage
                            ?: "Could not import audio file"
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // New Task AI Conversation Controls
    // -------------------------------------------------------------------------

    fun resetNewTaskConversationIfEmpty() {
        if (_uiState.value.conversationMessages.isNotEmpty()) return
        startFreshNewTaskConversation()
    }

    fun startFreshNewTaskConversation(prefillPrompt: String? = null) {
        ScheduleSoundEngine.stopPreview()
        val welcome = NewTaskChatMessage(
            role = "assistant",
            content = "What would you like me to schedule?\n\nTell me naturally in English or Hinglish — for example \"Every morning at 9 AM prepare my daily summary\" or \"Kal subah 8 baje gym yaad dilana\".",
            suggestedQuickReplies = listOf(
                "Every morning at 9 AM, prepare my daily project summary.",
                "Kal subah 8 baje workout yaad dilana",
                "Remind me every Sunday at 7 PM to review my weekly goals.",
                "Every Friday at 5 PM, prepare five fresh content ideas."
            ),
            isInitialGreeting = true
        )
        _uiState.update {
            it.copy(
                conversationMessages = listOf(welcome),
                composerInput = prefillPrompt?.trim() ?: "",
                pendingClarificationObjective = null,
                draftBeingEdited = null,
                attachmentSummaryLabel = null,
                isEditingExistingTaskInConversation = false,
                editingConversationTaskId = null
            )
        }
    }

    /**
     * Opens an existing scheduled task inside the conversational task flow so the user can
     * modify time, recurrence, sound, end date, or instructions naturally (e.g., "Change the time to 9 PM")
     * or via the inline schedule card.
     */
    fun startConversationalEditForTask(task: ScheduledTaskItem) {
        ScheduleSoundEngine.stopPreview()
        val existingDraft = TaskPreviewDraft(
            title = task.title,
            description = task.description,
            scheduleType = task.scheduleType,
            scheduledAtMillis = if (task.nextExecutionAt > 0L) task.nextExecutionAt else task.scheduledAt,
            timezone = task.timezone,
            recurrence = task.recurrence,
            actionPlan = task.actionPlan,
            requiredIntegrations = task.requiredIntegrations,
            requiredPermissions = task.actionPlan.requiredPermissions,
            requiresSignInForCloudExecution = task.requiredIntegrations.any { id ->
                IntegrationRegistry.getServiceById(id)?.requiresAccountConnection == true
            },
            isConfirmed = false,
            notificationPreferences = task.notificationPreferences,
            editingExistingTaskId = task.taskId
        )
        val editGreeting = NewTaskChatMessage(
            role = "assistant",
            content = "Here is your current schedule for \"${task.title}\". Tell me what you'd like to change — such as \"Change the time to 9 PM\", \"Make it every Saturday\", \"Stop this task after December\", or \"Change the notification sound to Aurora\" — or tap Edit Schedule below.",
            drafts = listOf(existingDraft),
            suggestedQuickReplies = listOf(
                "Change the time to 9:00 PM",
                "Make it every Saturday",
                "Change the notification sound to Aurora",
                "Stop this task after December"
            )
        )
        _uiState.update {
            it.copy(
                conversationMessages = listOf(editGreeting),
                composerInput = "",
                pendingClarificationObjective = null,
                draftBeingEdited = null,
                attachmentSummaryLabel = null,
                isEditingExistingTaskInConversation = true,
                editingConversationTaskId = task.taskId
            )
        }
    }

    fun updateComposerInput(text: String) {
        _uiState.update { it.copy(composerInput = text) }
    }

    fun attachContextNoteToNewTask(label: String) {
        _uiState.update { it.copy(attachmentSummaryLabel = label) }
    }

    private fun findLatestUnconfirmedDraft(): TaskPreviewDraft? {
        return _uiState.value.conversationMessages
            .asReversed()
            .firstNotNullOfOrNull { msg ->
                msg.drafts.lastOrNull { !it.isConfirmed }
            }
    }

    fun sendNewTaskMessage(explicitMessage: String? = null) {
        val raw = (explicitMessage ?: _uiState.value.composerInput).trim()
        if (raw.isEmpty() || _uiState.value.isParsingNewTask) return

        val attachmentContext = _uiState.value.attachmentSummaryLabel
        val fullUserText = if (!attachmentContext.isNullOrBlank()) {
            "$raw (Attached context: $attachmentContext)"
        } else {
            raw
        }

        val userMsg = NewTaskChatMessage(
            role = "user",
            content = fullUserText
        )

        val pendingObjective = _uiState.value.pendingClarificationObjective
        val activeDraft = findLatestUnconfirmedDraft()

        _uiState.update {
            it.copy(
                conversationMessages = it.conversationMessages + userMsg,
                composerInput = "",
                attachmentSummaryLabel = null,
                isParsingNewTask = true
            )
        }

        viewModelScope.launch {
            val outcome = NewTaskAiParser.parseUserScheduleRequest(
                userMessage = fullUserText,
                pendingObjectiveFromEarlierTurn = pendingObjective,
                activeDraftForModification = activeDraft,
                nowMillis = System.currentTimeMillis(),
                timezoneId = ZoneId.systemDefault().id,
                geminiClient = geminiClient
            )

            refreshPermissionSnapshots()
            val allPermSnapshots = _uiState.value.permissionSnapshots
            val allIntegrations = _uiState.value.integrations
            val isSignedIn = _uiState.value.isSignedIn

            when (outcome) {
                is NewTaskParseOutcome.ClarificationRequired -> {
                    val assistantReply = NewTaskChatMessage(
                        role = "assistant",
                        content = outcome.assistantQuestion,
                        suggestedQuickReplies = outcome.suggestedQuickReplies
                    )
                    _uiState.update {
                        it.copy(
                            conversationMessages = it.conversationMessages + assistantReply,
                            pendingClarificationObjective = outcome.pendingObjective,
                            isParsingNewTask = false
                        )
                    }
                }

                is NewTaskParseOutcome.DraftsReady -> {
                    val neededPermKeys = outcome.drafts.flatMap { it.requiredPermissions }.toSet()
                    val ungrantedPermCards = allPermSnapshots.filter { snap ->
                        snap.permissionKey in neededPermKeys && !snap.isGranted
                    }

                    val neededIntegrationIds = outcome.drafts.flatMap { it.requiredIntegrations }.toSet()
                    val unconnectedIntegrations = allIntegrations.filter { state ->
                        state.spec.id in neededIntegrationIds &&
                            state.spec.requiresAccountConnection &&
                            state.status != IntegrationConnectionStatus.CONNECTED
                    }

                    val needsSignInCard = !isSignedIn &&
                        outcome.drafts.any { it.requiresSignInForCloudExecution }

                    val assistantReply = NewTaskChatMessage(
                        role = "assistant",
                        content = outcome.assistantSummary,
                        drafts = outcome.drafts,
                        requiredPermissionSnapshots = ungrantedPermCards,
                        requiredIntegrationStates = unconnectedIntegrations,
                        showSignInRequirementCard = needsSignInCard
                    )

                    _uiState.update {
                        it.copy(
                            conversationMessages = it.conversationMessages + assistantReply,
                            pendingClarificationObjective = null,
                            isParsingNewTask = false
                        )
                    }
                }
            }
        }
    }

    fun openEditDraftDialog(draft: TaskPreviewDraft?) {
        _uiState.update { it.copy(draftBeingEdited = draft) }
    }

    fun saveEditedDraft(
        draftId: String,
        newTitle: String,
        newDescription: String,
        newScheduledAtMillis: Long,
        newRecurrence: RecurrenceSpec,
        newNotificationPreferences: NotificationPreferencesSpec? = null
    ) {
        val updatedMessages = _uiState.value.conversationMessages.map { msg ->
            if (msg.drafts.any { it.draftId == draftId }) {
                val updatedDrafts = msg.drafts.map { d ->
                    if (d.draftId == draftId) {
                        val newType = when {
                            d.actionPlan.conditionalTrigger != null -> ScheduleType.CONDITIONAL
                            d.actionPlan.steps.size > 1 -> ScheduleType.MULTI_STEP_WORKFLOW
                            newRecurrence.frequency != RecurrenceFrequency.NONE -> ScheduleType.RECURRING
                            else -> ScheduleType.ONE_TIME
                        }
                        d.copy(
                            title = newTitle.trim().ifBlank { d.title },
                            description = newDescription.trim().ifBlank { d.description },
                            scheduledAtMillis = newScheduledAtMillis,
                            recurrence = newRecurrence,
                            scheduleType = newType,
                            notificationPreferences = newNotificationPreferences ?: d.notificationPreferences
                        )
                    } else {
                        d
                    }
                }
                msg.copy(drafts = updatedDrafts)
            } else {
                msg
            }
        }
        _uiState.update {
            it.copy(
                conversationMessages = updatedMessages,
                draftBeingEdited = null
            )
        }
    }

    fun confirmSingleDraft(
        draft: TaskPreviewDraft,
        onTaskScheduledSuccess: ((ScheduledTaskItem) -> Unit)? = null
    ) {
        if (draft.isConfirmed) return
        viewModelScope.launch {
            val existingTaskId = draft.editingExistingTaskId ?: _uiState.value.editingConversationTaskId
            val existingTask = existingTaskId?.let { id ->
                _uiState.value.allTasks.firstOrNull { it.taskId == id } ?: repository.getTaskById(id)
            }

            val result = if (existingTask != null) {
                val updatedItem = existingTask.copy(
                    title = draft.title.trim().ifBlank { existingTask.title },
                    description = draft.description.trim().ifBlank { existingTask.description },
                    actionPlan = draft.actionPlan,
                    scheduleType = draft.scheduleType,
                    scheduledAt = draft.scheduledAtMillis,
                    nextExecutionAt = draft.scheduledAtMillis,
                    timezone = draft.timezone,
                    recurrence = draft.recurrence,
                    requiredIntegrations = draft.requiredIntegrations,
                    notificationPreferences = draft.notificationPreferences
                )
                repository.updateTask(updatedItem)
            } else {
                val ownerId = _uiState.value.ownerId
                repository.createConfirmedTask(
                    ownerId = ownerId,
                    title = draft.title,
                    description = draft.description,
                    actionPlan = draft.actionPlan,
                    scheduleType = draft.scheduleType,
                    scheduledAt = draft.scheduledAtMillis,
                    timezone = draft.timezone,
                    recurrence = draft.recurrence,
                    requiredIntegrations = draft.requiredIntegrations,
                    notificationPreferences = draft.notificationPreferences
                )
            }

            result.fold(
                onSuccess = { saved ->
                    markDraftConfirmedInMessages(setOf(draft.draftId))
                    val actionVerb = if (existingTask != null) "Updated" else "Scheduled"
                    val confirmMsg = NewTaskChatMessage(
                        role = "assistant",
                        content = "$actionVerb \"${saved.title}\" for ${saved.formattedScheduleDate()} at ${saved.formattedLocalTime()}."
                    )
                    _uiState.update {
                        it.copy(
                            conversationMessages = it.conversationMessages + confirmMsg,
                            statusBannerMessage = "Task ${actionVerb.lowercase()}: ${saved.title}",
                            isEditingExistingTaskInConversation = false,
                            editingConversationTaskId = null
                        )
                    }
                    onTaskScheduledSuccess?.invoke(saved)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(errorBannerMessage = err.message ?: "Could not schedule task")
                    }
                }
            )
        }
    }

    fun confirmAllDraftsInMessage(
        messageId: String,
        onAllConfirmed: (() -> Unit)? = null
    ) {
        val message = _uiState.value.conversationMessages.firstOrNull { it.id == messageId } ?: return
        val unconfirmed = message.drafts.filter { !it.isConfirmed }
        if (unconfirmed.isEmpty()) return

        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            val confirmedIds = mutableSetOf<String>()
            var lastError: String? = null

            for (draft in unconfirmed) {
                val res = repository.createConfirmedTask(
                    ownerId = ownerId,
                    title = draft.title,
                    description = draft.description,
                    actionPlan = draft.actionPlan,
                    scheduleType = draft.scheduleType,
                    scheduledAt = draft.scheduledAtMillis,
                    timezone = draft.timezone,
                    recurrence = draft.recurrence,
                    requiredIntegrations = draft.requiredIntegrations,
                    notificationPreferences = draft.notificationPreferences
                )
                res.fold(
                    onSuccess = { confirmedIds.add(draft.draftId) },
                    onFailure = { err -> lastError = err.message }
                )
            }

            if (confirmedIds.isNotEmpty()) {
                markDraftConfirmedInMessages(confirmedIds)
                val confirmMsg = NewTaskChatMessage(
                    role = "assistant",
                    content = "Confirmed and scheduled ${confirmedIds.size} tasks."
                )
                _uiState.update {
                    it.copy(
                        conversationMessages = it.conversationMessages + confirmMsg,
                        statusBannerMessage = "Scheduled ${confirmedIds.size} tasks"
                    )
                }
                onAllConfirmed?.invoke()
            }
            if (lastError != null) {
                _uiState.update { it.copy(errorBannerMessage = lastError) }
            }
        }
    }

    private fun markDraftConfirmedInMessages(confirmedDraftIds: Set<String>) {
        val updated = _uiState.value.conversationMessages.map { msg ->
            if (msg.drafts.any { it.draftId in confirmedDraftIds }) {
                msg.copy(
                    drafts = msg.drafts.map { d ->
                        if (d.draftId in confirmedDraftIds) d.copy(isConfirmed = true) else d
                    }
                )
            } else {
                msg
            }
        }
        _uiState.update { it.copy(conversationMessages = updated) }
    }

    // -------------------------------------------------------------------------
    // Integrations Hub Controls
    // -------------------------------------------------------------------------

    fun updateIntegrationSearchQuery(query: String) {
        _uiState.update { it.copy(integrationSearchQuery = query) }
    }

    fun selectIntegrationCategory(category: IntegrationCategory?) {
        _uiState.update { it.copy(selectedIntegrationCategory = category) }
    }

    fun openIntegrationDetail(state: IntegrationServiceState?) {
        _uiState.update { it.copy(selectedIntegrationDetail = state) }
    }

    fun connectOrReconnectIntegration(
        integrationId: String,
        accountLabelOverride: String? = null
    ) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            val spec = IntegrationRegistry.getServiceById(integrationId) ?: return@launch

            if (com.example.data.plugins.PluginOAuthManager.isGoogleIntegration(integrationId)) {
                val pluginId = GooglePluginAuthManager.canonicalPluginId(integrationId)
                val defaultScopes = GooglePluginAuthManager.defaultRequestedScopesForPlugin(pluginId)
                when (
                    val outcome = GooglePluginAuthManager.beginAuthorization(
                        context = appContext,
                        ownerId = ownerId,
                        pluginIdOrIntegrationId = integrationId,
                        requestedScopes = defaultScopes,
                        isIncrementalGrant = false
                    )
                ) {
                    is GoogleAuthLaunchOutcome.NeedsResolution -> {
                        _uiState.update { it.copy(pendingGoogleAuthResolution = outcome, errorBannerMessage = null) }
                    }
                    is GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                        val refreshedMessages = _uiState.value.conversationMessages.map { msg ->
                            msg.copy(
                                requiredIntegrationStates = msg.requiredIntegrationStates.filterNot {
                                    it.spec.id == integrationId
                                }
                            )
                        }
                        _uiState.update {
                            it.copy(
                                conversationMessages = refreshedMessages,
                                errorBannerMessage = null,
                                statusBannerMessage = "Connected ${spec.title} (${outcome.accountEmail})"
                            )
                        }
                    }
                    is GoogleAuthLaunchOutcome.Failed -> {
                        _uiState.update { it.copy(errorBannerMessage = outcome.userMessage) }
                    }
                    null -> Unit
                }
                return@launch
            }

            val defaultAccountLabel = accountLabelOverride?.takeIf { it.isNotBlank() }
                ?: _uiState.value.signedInEmailOrName.ifBlank {
                    if (spec.requiresAccountConnection) "Connected Account" else "Built-in Spark AI Engine"
                }

            val result = repository.connectIntegration(
                ownerId = ownerId,
                integrationId = integrationId,
                connectedAccountLabel = defaultAccountLabel,
                grantedScopes = spec.leastPrivilegeScopes
            )
            result.fold(
                onSuccess = { updated ->
                    val refreshedMessages = _uiState.value.conversationMessages.map { msg ->
                        msg.copy(
                            requiredIntegrationStates = msg.requiredIntegrationStates.filterNot {
                                it.spec.id == integrationId
                            }
                        )
                    }
                    _uiState.update {
                        it.copy(
                            conversationMessages = refreshedMessages,
                            selectedIntegrationDetail = if (it.selectedIntegrationDetail?.spec?.id == integrationId) updated else it.selectedIntegrationDetail,
                            statusBannerMessage = "Connected ${spec.title}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(errorBannerMessage = err.message ?: "Connection unavailable")
                    }
                }
            )
        }
    }

    fun handleGoogleResolutionResult(resultCode: Int, data: Intent?) {
        val pending = _uiState.value.pendingGoogleAuthResolution ?: return
        _uiState.update { it.copy(pendingGoogleAuthResolution = null) }
        viewModelScope.launch {
            val outcome = GooglePluginAuthManager.handleResolutionActivityResult(
                context = appContext,
                ownerId = _uiState.value.ownerId,
                pendingRequest = pending.pendingRequest,
                resultCode = resultCode,
                data = data
            )
            val integrationId = GooglePluginAuthManager.integrationIdForPlugin(pending.pendingRequest.pluginId)
            val title = IntegrationRegistry.getServiceById(integrationId)?.title ?: "Google"
            when (outcome) {
                is GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                    val refreshedMessages = _uiState.value.conversationMessages.map { msg ->
                        msg.copy(
                            requiredIntegrationStates = msg.requiredIntegrationStates.filterNot {
                                it.spec.id == integrationId
                            }
                        )
                    }
                    _uiState.update {
                        it.copy(
                            conversationMessages = refreshedMessages,
                            errorBannerMessage = null,
                            statusBannerMessage = "Connected $title (${outcome.accountEmail})"
                        )
                    }
                }
                is GoogleAuthLaunchOutcome.Failed -> {
                    _uiState.update {
                        it.copy(errorBannerMessage = outcome.userMessage)
                    }
                }
                else -> Unit
            }
        }
    }

    fun disconnectIntegration(integrationId: String) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            val spec = IntegrationRegistry.getServiceById(integrationId) ?: return@launch
            if (com.example.data.plugins.PluginOAuthManager.isGoogleIntegration(integrationId)) {
                GooglePluginAuthManager.disconnectPlugin(appContext, ownerId, integrationId)
                    .onSuccess {
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = "Disconnected ${spec.title}"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(errorBannerMessage = err.message) }
                    }
                return@launch
            }
            com.example.data.plugins.PluginOAuthManager.revokeAndDisconnectIntegration(
                context = appContext,
                integrationId = integrationId,
                providerName = spec.title
            )
            val result = repository.disconnectIntegration(ownerId, integrationId)
            result.fold(
                onSuccess = { updated ->
                    _uiState.update {
                        it.copy(
                            selectedIntegrationDetail = if (it.selectedIntegrationDetail?.spec?.id == integrationId) updated else it.selectedIntegrationDetail,
                            statusBannerMessage = "Disconnected ${spec.title}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorBannerMessage = err.message) }
                }
            )
        }
    }

    fun simulateIntegrationExpiredForTesting(integrationId: String) {
        viewModelScope.launch {
            val ownerId = _uiState.value.ownerId
            repository.markIntegrationNeedsReauth(
                ownerId = ownerId,
                integrationId = integrationId,
                reason = "OAuth token expired — tap Reconnect to restore least-privilege access."
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        ScheduleSoundEngine.stopPreview()
        cloudListeners.forEach {
            try {
                it.remove()
            } catch (_: Exception) {
            }
        }
    }
}
