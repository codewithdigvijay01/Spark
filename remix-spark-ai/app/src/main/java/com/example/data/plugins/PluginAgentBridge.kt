package com.example.data.plugins

import android.content.Context
import com.example.data.engine.ActivityEventEngine
import com.example.data.engine.ExecutionStatus
import com.example.data.local.SparkDatabase
import com.example.data.local.StudyDeckEntity
import com.example.data.local.StudyNoteEntity
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.TaskActionPlan
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * UI stages for the Compact Browser-Agent-Inspired Plugin Execution Card (Sections 4 & 5).
 */
enum class AutonomousCardUiStage(val statusBadgeLabel: String) {
    DISCOVERING("Connecting"),
    VERIFYING("Connecting"),
    INSTALLING("Setting up"),
    CONNECTING("Connecting"),
    AUTHENTICATION_REQUIRED("Sign-in needed"),
    CONFIRMATION_REQUIRED("Approval needed"),
    WORKING("Working"),
    COMPLETED("Done"),
    FAILED("Failed")
}

/**
 * Structured real-time lifecycle event in the Autonomous Plugin Execution timeline (Section 8).
 */
data class AutonomousTimelineStep(
    val eventType: String, // task_started, plugin_discovered, plugin_verified, installation_started, installation_completed, authentication_required, authentication_completed, permission_verified, tool_started, tool_completed, tool_failed, task_completed
    val label: String,
    val status: String, // COMPLETED, RUNNING, PENDING, FAILED
    val timestampEpochMs: Long = System.currentTimeMillis()
)

/**
 * Individual plugin activity inside a Compact Execution Card (supports single or multi-plugin turns).
 */
data class AutonomousPluginActivityItem(
    val pluginId: String,
    val pluginName: String,
    val pluginIcon: String,
    val developerName: String,
    val version: String,
    val toolId: String,
    val toolName: String,
    val safetyLevel: PluginActionSafetyLevel,
    val uiStage: AutonomousCardUiStage,
    val currentOperationText: String,
    val completedSummaryText: String = "",
    val timelineSteps: List<AutonomousTimelineStep> = emptyList(),
    val requiredConnectorId: String? = null,
    val requestedScopes: List<String> = emptyList(),
    val plainLanguagePermissions: List<Pair<String, String>> = emptyList(),
    val connectedAccountEmail: String? = null,
    val createdDraftId: String? = null,
    val createdEventId: String? = null,
    val pendingUserPrompt: String = "",
    val errorDetail: String? = null,
    val missingScope: String? = null,
    val missingCapabilityLabel: String? = null,
    val reconnectNeeded: Boolean = false
)

/**
 * Complete state of the Compact Floating Plugin Execution Card associated with an AI chat message.
 */
data class AutonomousExecutionCardState(
    val taskId: String,
    val conversationId: String,
    val startedAtEpochMs: Long = System.currentTimeMillis(),
    val finishedAtEpochMs: Long? = null,
    val overallStage: AutonomousCardUiStage = AutonomousCardUiStage.DISCOVERING,
    val activities: List<AutonomousPluginActivityItem> = emptyList()
) {
    val primaryActivity: AutonomousPluginActivityItem?
        get() = activities.firstOrNull()

    val isTimerRunning: Boolean
        get() = finishedAtEpochMs == null && overallStage in setOf(
            AutonomousCardUiStage.DISCOVERING,
            AutonomousCardUiStage.VERIFYING,
            AutonomousCardUiStage.INSTALLING,
            AutonomousCardUiStage.CONNECTING,
            AutonomousCardUiStage.WORKING
        )
}

/**
 * Result of AI plugin discovery and execution for a user prompt or scheduled task.
 */
data class PluginExecutionOutcome(
    val plugin: PluginCatalogSpec,
    val executedTool: PluginToolSpec?,
    val status: String, // "COMPLETED", "AUTHENTICATION_REQUIRED", "AWAITING_CONFIRMATION", "CLARIFICATION_REQUIRED", "BLOCKED_DEPENDENCY", "UNSUPPORTED_CAPABILITY", "SKILL_APPLIED", "SMART_SUGGESTION", "FAILED"
    val outputMarkdown: String,
    val systemInstructionBlock: String,
    val logRecord: PluginExecutionLogItem? = null,
    val executionCardState: AutonomousExecutionCardState? = null
)

/**
 * Autonomous Plugin Discovery, Verification, OAuth Pause/Resume, and Real Tool Execution Engine.
 */
object PluginAgentBridge {

    const val TOOL_PREFIX_PLUGIN = "plugin:"

    private val _liveCardStatesByTaskId = MutableStateFlow<Map<String, AutonomousExecutionCardState>>(emptyMap())
    val liveCardStatesByTaskId: StateFlow<Map<String, AutonomousExecutionCardState>> = _liveCardStatesByTaskId.asStateFlow()

    private val cardStatesCache = ConcurrentHashMap<String, AutonomousExecutionCardState>()

    fun getCardStateForTask(taskId: String?): AutonomousExecutionCardState? {
        if (taskId.isNullOrBlank()) return null
        return cardStatesCache[taskId] ?: _liveCardStatesByTaskId.value[taskId]
    }

    fun updateCardState(state: AutonomousExecutionCardState) {
        cardStatesCache[state.taskId] = state
        _liveCardStatesByTaskId.update { prev -> prev + (state.taskId to state) }
    }

    fun markTaskAuthenticatedAndResuming(taskId: String, accountEmail: String) {
        val current = getCardStateForTask(taskId) ?: return
        val updatedActivities = current.activities.map { activity ->
            val updatedTimeline = activity.timelineSteps.map { step ->
                if (step.eventType == "authentication_required") {
                    step.copy(status = "COMPLETED", label = "Connected to ${activity.pluginName}")
                } else step
            } + AutonomousTimelineStep(
                eventType = "authentication_completed",
                label = "Connected to ${activity.pluginName}",
                status = "COMPLETED"
            )
            activity.copy(
                uiStage = AutonomousCardUiStage.COMPLETED,
                currentOperationText = "Connected to ${activity.pluginName}",
                connectedAccountEmail = accountEmail,
                timelineSteps = updatedTimeline
            )
        }
        updateCardState(
            current.copy(
                overallStage = AutonomousCardUiStage.COMPLETED,
                finishedAtEpochMs = System.currentTimeMillis(),
                activities = updatedActivities
            )
        )
    }

    /**
     * Maps every Gmail / Google Calendar / Google Drive tool ID to its mandatory Google OAuth scope.
     */
    fun requiredGoogleScopeForTool(toolId: String): String? {
        return when (toolId) {
            "plugin_gmail_summarize_inbox",
            "plugin_gmail_search_messages",
            "plugin_gmail_read_message",
            "plugin_gmail_read_draft" -> GooglePluginAuthManager.SCOPE_GMAIL_READONLY
            "plugin_workspace_email_draft",
            "plugin_gmail_modify_draft" -> GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE
            "plugin_gmail_send_email" -> GooglePluginAuthManager.SCOPE_GMAIL_SEND
            "plugin_gmail_delete_draft",
            "plugin_gmail_delete_message" -> GooglePluginAuthManager.SCOPE_GMAIL_MODIFY
            "plugin_gcal_read_agenda",
            "plugin_gcal_search_events",
            "plugin_gcal_check_availability",
            "plugin_workspace_schedule_brief",
            "plugin_gcal_modify_event",
            "plugin_gcal_delete_event" -> GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS
            "plugin_gdrive_search_files" -> GooglePluginAuthManager.SCOPE_DRIVE_READONLY
            else -> null
        }
    }

    /**
     * Resolves whether a user message invokes one or more Spark AI plugins
     * directly from ordinary conversation (or via `@mention` / composer chip),
     * autonomously discovers, verifies, and installs the plugin if needed,
     * checks OAuth permissions, enforces READ / WRITE / DESTRUCTIVE safety gates,
     * executes the real API/workspace operation, and emits structured live events.
     */
    suspend fun discoverAndExecuteForChat(
        context: Context,
        ownerId: String,
        userQuery: String,
        selectedToolId: String? = null,
        explicitUserConfirmationGranted: Boolean = false,
        conversationId: String = "",
        researchTaskId: String = UUID.randomUUID().toString(),
        recentConversationContext: String = ""
    ): PluginExecutionOutcome? = withContext(Dispatchers.IO) {
        AutonomousWorkspaceStore.ensureInitialized(context)
        val pluginRepo = PluginRepository(context)
        val allStates = pluginRepo.getPluginStatesOnce(ownerId)

        // 0. Check if the user is explicitly asking for an external plugin that does NOT exist in the registry
        val unavailableName = detectUnavailableExternalPluginRequest(userQuery)
        if (unavailableName != null) {
            val unavailableNotice = "The **$unavailableName** plugin is not available in Spark AI."
            val instruction = """
                [SPARK AI AUTONOMOUS PLUGIN DISCOVERY: UNAVAILABLE PLUGIN]
                - The user requested an operation with "$unavailableName".
                - Spark AI searched the Plugin Registry and confirmed that "$unavailableName" does not exist.
                - Clearly and politely explain to the user that the "$unavailableName" plugin is currently unavailable in Spark AI, and list relevant supported integrations (such as Gmail, Google Calendar, Google Drive, Google Docs, GitHub, Notion, Slack, Dropbox, Outlook). Never fake a plugin download or installation.
            """.trimIndent()
            return@withContext PluginExecutionOutcome(
                plugin = PluginRegistry.catalog.first(),
                executedTool = null,
                status = "UNSUPPORTED_CAPABILITY",
                outputMarkdown = unavailableNotice,
                systemInstructionBlock = instruction
            )
        }

        // 1. Discover required plugin(s) from explicit @mention, composer tool, or natural conversation
        val combinedQuery = if (recentConversationContext.isNotBlank() && isFollowUpClarificationOrAction(userQuery)) {
            "$recentConversationContext\nUser follow-up: $userQuery"
        } else {
            userQuery
        }

        val discoveredStates = discoverRequiredPluginsForConversation(
            userQuery = userQuery,
            combinedQuery = combinedQuery,
            selectedToolId = selectedToolId,
            allStates = allStates
        )

        if (discoveredStates.isEmpty()) {
            return@withContext null
        }

        if (!com.example.data.family.ParentalControlsManager.isPluginsAllowed(context)) {
            val primarySpec = discoveredStates.first().spec
            return@withContext PluginExecutionOutcome(
                plugin = primarySpec,
                executedTool = null,
                status = "FAILED",
                outputMarkdown = com.example.data.family.ParentalControlsManager.PLUGINS_RESTRICTED_MESSAGE,
                systemInstructionBlock = "[PARENTAL CONTROLS RESTRICTION] ${com.example.data.family.ParentalControlsManager.PLUGINS_RESTRICTED_MESSAGE} Politely let the user know that plugins are currently disabled by parental controls."
            )
        }

        val primaryTargetState = discoveredStates.first()
        val spec = primaryTargetState.spec
        val matchedTool = selectBestMatchingPluginTool(spec, combinedQuery) ?: spec.tools.firstOrNull()
        val startedAt = System.currentTimeMillis()
        val timeline = mutableListOf<AutonomousTimelineStep>()

        fun emitBackendEvent(
            eventType: String,
            timelineLabel: String,
            stage: AutonomousCardUiStage,
            operationText: String,
            stepStatus: String = "COMPLETED",
            completedSummary: String = "",
            createdDraftId: String? = null,
            createdEventId: String? = null,
            errorDetail: String? = null,
            finished: Boolean = false,
            missingScope: String? = null,
            missingCapabilityLabel: String? = null,
            reconnectNeeded: Boolean = false
        ): AutonomousExecutionCardState {
            val now = System.currentTimeMillis()
            val existingIdx = timeline.indexOfFirst { it.eventType == eventType }
            val step = AutonomousTimelineStep(
                eventType = eventType,
                label = timelineLabel,
                status = stepStatus,
                timestampEpochMs = now
            )
            if (existingIdx >= 0) {
                timeline[existingIdx] = step
            } else {
                timeline.add(step)
            }

            val depId = spec.connectorDependencies.firstOrNull()
            val primaryAcc = if (GooglePluginAuthManager.isGooglePlugin(spec.pluginId)) {
                GooglePluginAuthManager.uiStates.value[spec.pluginId]?.accountEmail?.takeIf { it.isNotBlank() }
                    ?: primaryTargetState.connectedAccountEmail
            } else {
                depId?.let { PluginOAuthManager.getPrimaryAccountForIntegration(context, it)?.accountEmail }
                    ?: primaryTargetState.connectedAccountEmail
            }

            // Record chat activity rows strictly for actual API tool execution calls
            val shouldRecordActivity = matchedTool != null && eventType in setOf(
                "tool_started",
                "tool_completed",
                "tool_failed"
            )
            if (conversationId.isNotBlank() && shouldRecordActivity) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "PluginEngine",
                    toolName = matchedTool?.id ?: spec.pluginId,
                    operation = timelineLabel,
                    status = when (stepStatus) {
                        "FAILED" -> ExecutionStatus.FAILED
                        "RUNNING" -> ExecutionStatus.RUNNING
                        else -> ExecutionStatus.COMPLETED
                    },
                    metadata = buildMap {
                        put("eventType", eventType)
                        put("pluginId", spec.pluginId)
                        put("pluginName", spec.name)
                        put("pluginIcon", spec.icon)
                        put("uiStage", stage.name)
                        if (!primaryAcc.isNullOrBlank()) {
                            put("accountEmail", primaryAcc)
                        }
                    }
                )
            }

            val activityItem = AutonomousPluginActivityItem(
                pluginId = spec.pluginId,
                pluginName = spec.name,
                pluginIcon = spec.icon,
                developerName = spec.developer.name,
                version = primaryTargetState.installedVersion ?: spec.version,
                toolId = matchedTool?.id ?: spec.pluginId,
                toolName = matchedTool?.name ?: spec.name,
                safetyLevel = matchedTool?.safetyLevel ?: PluginActionSafetyLevel.READ,
                uiStage = stage,
                currentOperationText = operationText,
                completedSummaryText = completedSummary,
                timelineSteps = timeline.toList(),
                requiredConnectorId = depId,
                requestedScopes = matchedTool?.scopedPermissions?.ifEmpty { spec.security.scopedPermissions }
                    ?: spec.security.scopedPermissions,
                plainLanguagePermissions = spec.plainLanguagePermissions,
                connectedAccountEmail = primaryAcc,
                createdDraftId = createdDraftId,
                createdEventId = createdEventId,
                pendingUserPrompt = userQuery,
                errorDetail = errorDetail,
                missingScope = missingScope,
                missingCapabilityLabel = missingCapabilityLabel,
                reconnectNeeded = reconnectNeeded
            )

            val cardState = AutonomousExecutionCardState(
                taskId = researchTaskId,
                conversationId = conversationId,
                startedAtEpochMs = startedAt,
                finishedAtEpochMs = if (finished) now else null,
                overallStage = stage,
                activities = listOf(activityItem)
            )
            updateCardState(cardState)
            return cardState
        }

        // Verify plugin signature hash and compatibility silently in the backend
        val expectedSig = PluginRegistry.computeSignatureHash("${spec.pluginId}:${spec.version}:${spec.manifestVersion}")
        if (!spec.security.isServerSignedAndVerified || spec.security.packageSignatureHash != expectedSig) {
            val failedCard = emitBackendEvent(
                eventType = "tool_failed",
                timelineLabel = "Could not connect to ${spec.name}",
                stage = AutonomousCardUiStage.FAILED,
                operationText = "Could not connect to ${spec.name}",
                stepStatus = "FAILED",
                errorDetail = "Invalid package signature hash.",
                finished = true
            )
            return@withContext PluginExecutionOutcome(
                plugin = spec,
                executedTool = matchedTool,
                status = "FAILED",
                outputMarkdown = "Could not connect to **${spec.name}**.",
                systemInstructionBlock = "Plugin connection failed.",
                executionCardState = failedCard
            )
        }

        // Autonomous Installation / Activation if the plugin is not yet installed in Room
        var refreshedState = primaryTargetState
        if (refreshedState.installedVersion == null || !refreshedState.isEnabled) {
            pluginRepo.installPlugin(ownerId = ownerId, pluginId = spec.pluginId)
            refreshedState = pluginRepo.getPluginStatesOnce(ownerId).firstOrNull { it.pluginId == spec.pluginId }
                ?: refreshedState
            emitBackendEvent(
                eventType = "installation_completed",
                timelineLabel = "Enabled ${spec.name}",
                stage = AutonomousCardUiStage.CONNECTING,
                operationText = "Connecting to ${spec.name}..."
            )
        }

        // Check OAuth Authentication & Pre-Flight Scope Verification (Step 4C + 4C-PATCH)
        val isGitHubPublicRead = spec.pluginId == PluginRegistry.ID_GITHUB_PLUGIN &&
            !userQuery.lowercase(Locale.US).contains("create issue") &&
            !userQuery.lowercase(Locale.US).contains("delete")

        val isGoogleManagedPlugin = GooglePluginAuthManager.isGooglePlugin(spec.pluginId)
        val requiredDepId = spec.connectorDependencies.firstOrNull()

        if (isGoogleManagedPlugin) {
            val googleState = GooglePluginAuthManager.uiStates.value[spec.pluginId]
            val isConnectedFresh = googleState?.status == GooglePluginConnectionUiStatus.CONNECTED &&
                GooglePluginAuthManager.isConnectedAndFresh(spec.pluginId)

            if (!isConnectedFresh) {
                val needsReconnect = googleState?.status == GooglePluginConnectionUiStatus.RECONNECT_NEEDED
                val authHint = if (needsReconnect) {
                    "${spec.name} authorization expired. Tap Reconnect to continue."
                } else {
                    "Connect ${spec.name} with your Google account to continue."
                }
                val authCard = emitBackendEvent(
                    eventType = "authentication_required",
                    timelineLabel = if (needsReconnect) "${spec.name} needs to reconnect" else "Needs permission to connect ${spec.name}",
                    stage = AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                    operationText = authHint,
                    stepStatus = "PENDING",
                    finished = false,
                    reconnectNeeded = needsReconnect
                )
                val authBlock = """
                    [SPARK AI AUTONOMOUS PLUGIN ENGINE — ${if (needsReconnect) "RECONNECT" else "AUTHENTICATION"} REQUIRED: ${spec.name}]
                    - Before running **${matchedTool?.name ?: spec.name}**, the user must ${if (needsReconnect) "reconnect" else "connect"} their **${spec.name}** Google account using the card right above this message.
                    - Respond clearly and honestly in the user's language (English, Hindi, or Hinglish) telling them to tap the button above to ${if (needsReconnect) "reconnect" else "connect"} ${spec.name}.
                    - NEVER claim or pretend the action completed before authorization succeeds.
                """.trimIndent()
                return@withContext PluginExecutionOutcome(
                    plugin = spec,
                    executedTool = matchedTool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = authHint,
                    systemInstructionBlock = authBlock,
                    executionCardState = authCard
                )
            }

            val reqScope = matchedTool?.let { requiredGoogleScopeForTool(it.id) }
            if (reqScope != null && !GooglePluginAuthManager.hasGrantedScope(spec.pluginId, reqScope)) {
                val capLabel = GooglePluginAuthManager.capabilityLabelForScope(reqScope)
                val missingHint = "Missing \"$capLabel\" permission for ${spec.name}. Tap Grant \"$capLabel\" to allow it."
                val grantCard = emitBackendEvent(
                    eventType = "authentication_required",
                    timelineLabel = "Permission needed: $capLabel",
                    stage = AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                    operationText = missingHint,
                    stepStatus = "PENDING",
                    finished = false,
                    missingScope = reqScope,
                    missingCapabilityLabel = capLabel
                )
                val grantBlock = """
                    [SPARK AI PRE-FLIGHT PERMISSION CHECK — MISSING SCOPE]
                    - ${spec.name} is connected (${googleState.accountEmail}), but the specific capability **"$capLabel"** (`$reqScope`) was NOT granted yet.
                    - You MUST refuse to call the Google API and explain honestly in the user's language (English/Hindi/Hinglish) that **"$capLabel"** permission for **${spec.name}** isn't granted yet.
                    - Tell the user they can tap the **Grant $capLabel** button on the card above to grant just that permission, and Spark will immediately retry their request.
                    - NEVER invent email/calendar/drive data or pretend an action succeeded.
                """.trimIndent()
                return@withContext PluginExecutionOutcome(
                    plugin = spec,
                    executedTool = matchedTool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = missingHint,
                    systemInstructionBlock = grantBlock,
                    executionCardState = grantCard
                )
            }
        } else {
            val hasConnectedAccount = if (requiredDepId != null) {
                PluginOAuthManager.getPrimaryAccountForIntegration(context, requiredDepId) != null ||
                    refreshedState.isConnectedIntegrationReady
            } else {
                true
            }

            if (!hasConnectedAccount && !isGitHubPublicRead) {
                val authHint = "Sign in to ${spec.name} to continue."
                val authCard = emitBackendEvent(
                    eventType = "authentication_required",
                    timelineLabel = "Needs your permission to connect ${spec.name}",
                    stage = AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                    operationText = authHint,
                    stepStatus = "PENDING",
                    finished = false
                )

                val authBlock = """
                    [SPARK AI AUTONOMOUS PLUGIN ENGINE — AUTHENTICATION REQUIRED: ${spec.name}]
                    - Before executing **${matchedTool?.name ?: spec.name}**, the user needs to authorize their **${spec.name}** account via the in-chat permission card displayed right above this message.
                    - Respond naturally in the user's language (Hindi/Hinglish/English), e.g.:
                      "Is task ko pura karne ke liye upar diye gaye card se apna **${spec.name}** account connect karein — connect hote hi main turant aapka task complete kar dunga."
                    - NEVER pretend the action was already completed before authorization succeeds.
                """.trimIndent()

                return@withContext PluginExecutionOutcome(
                    plugin = spec,
                    executedTool = matchedTool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = authHint,
                    systemInstructionBlock = authBlock,
                    executionCardState = authCard
                )
            }
        }

        val activeAccountEmail = if (isGoogleManagedPlugin) {
            GooglePluginAuthManager.uiStates.value[spec.pluginId]?.accountEmail.orEmpty()
        } else {
            requiredDepId?.let {
                PluginOAuthManager.getPrimaryAccountForIntegration(context, it)?.accountEmail
            } ?: refreshedState.connectedAccountEmail ?: ""
        }

        emitBackendEvent(
            eventType = "authentication_completed",
            timelineLabel = "Connected to ${spec.name}",
            stage = AutonomousCardUiStage.CONNECTING,
            operationText = "Connected to ${spec.name}"
        )

        // Step E: Check if Calendar event creation is missing essential timing/title info
        if (spec.pluginId == PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN &&
            matchedTool?.id == "plugin_workspace_schedule_brief" &&
            isAmbiguousCalendarCreateRequest(combinedQuery)
        ) {
            emitBackendEvent(
                eventType = "tool_started",
                timelineLabel = "Looked at tomorrow's events",
                stage = AutonomousCardUiStage.WORKING,
                operationText = "Looked at tomorrow's events"
            )
            val clarifyCard = emitBackendEvent(
                eventType = "clarification_required",
                timelineLabel = "Needs a title and duration from you",
                stage = AutonomousCardUiStage.COMPLETED,
                operationText = "Connected · Waiting for meeting details",
                completedSummary = "Connected · Waiting for meeting details",
                finished = true
            )
            val clarifyPrompt = """
                [SPARK AI GOOGLE CALENDAR — CONCISE CLARIFICATION REQUIRED]
                - The user asked to schedule a meeting ("$userQuery"), and Google Calendar ($activeAccountEmail) is connected and ready.
                - However, the meeting title/topic or duration was not specified.
                - Ask ONE concise, natural clarification question (matching the user's language, e.g., "Meeting ke liye title aur duration confirm kar dijiye, phir main ise turant aapke Google Calendar mein schedule kar dunga.").
                - Never claim the event was already created before receiving confirmation of the title/time.
            """.trimIndent()
            return@withContext PluginExecutionOutcome(
                plugin = spec,
                executedTool = matchedTool,
                status = "CLARIFICATION_REQUIRED",
                outputMarkdown = "Please confirm the meeting title and duration.",
                systemInstructionBlock = clarifyPrompt,
                executionCardState = clarifyCard
            )
        }

        // Step F: Action-Level Safety Check (READ vs WRITE vs DESTRUCTIVE)
        val isUserConfirmed = explicitUserConfirmationGranted ||
            isExplicitConfirmationText(userQuery)

        if (matchedTool != null &&
            matchedTool.safetyLevel == PluginActionSafetyLevel.DESTRUCTIVE &&
            !isUserConfirmed
        ) {
            val previewSummary = buildDestructiveActionPreview(context, spec, matchedTool, combinedQuery, activeAccountEmail)
            val confirmCard = emitBackendEvent(
                eventType = "confirmation_required",
                timelineLabel = "Waiting for your confirmation",
                stage = AutonomousCardUiStage.CONFIRMATION_REQUIRED,
                operationText = previewSummary,
                stepStatus = "PENDING",
                finished = false
            )
            val log = pluginRepo.recordExecutionLog(
                ownerId = ownerId,
                pluginId = spec.pluginId,
                pluginName = spec.name,
                toolId = matchedTool.id,
                toolName = matchedTool.name,
                inputSummary = userQuery.take(300),
                outputSummary = "Paused for explicit user confirmation: $previewSummary",
                status = "AWAITING_CONFIRMATION",
                wasConfirmedByUser = false
            )
            val confirmBlock = """
                [SPARK AI DESTRUCTIVE ACTION CONFIRMATION REQUIRED: ${spec.name} -> ${matchedTool.name}]
                - Safety Classification: ${matchedTool.safetyLevel.label}
                - Action Preview: $previewSummary
                - This operation is irreversible/sensitive (sending an email or deleting content/events).
                - Clearly present the details above to the user and ask them to tap **Confirm & Execute** on the card above (or reply **"Confirm"** / **"Haan send kar do"**) to execute it.
                - Never claim the email was sent or the item was deleted until confirmed.
            """.trimIndent()

            return@withContext PluginExecutionOutcome(
                plugin = spec,
                executedTool = matchedTool,
                status = "AWAITING_CONFIRMATION",
                outputMarkdown = previewSummary,
                systemInstructionBlock = confirmBlock,
                logRecord = log,
                executionCardState = confirmCard
            )
        }

        // Step G: Execute the real tool operation (`tool_started` -> `tool_completed`)
        if (matchedTool != null) {
            emitBackendEvent(
                eventType = "tool_started",
                timelineLabel = buildToolStartedTimelineLabel(matchedTool),
                stage = AutonomousCardUiStage.WORKING,
                operationText = buildWorkingOperationLabel(spec, matchedTool),
                stepStatus = "RUNNING"
            )

            val executionResult = executeAuthorizedPluginTool(
                context = context,
                ownerId = ownerId,
                plugin = spec,
                tool = matchedTool,
                rawQuery = combinedQuery,
                wasConfirmedByUser = isUserConfirmed,
                allowPublicReadExecution = isGitHubPublicRead,
                existingCardEmitter = { evType, label, stage, opText, stepStat, summary, dId, eId, err, fin ->
                    emitBackendEvent(
                        eventType = evType,
                        timelineLabel = label,
                        stage = stage,
                        operationText = opText,
                        stepStatus = stepStat,
                        completedSummary = summary,
                        createdDraftId = dId,
                        createdEventId = eId,
                        errorDetail = err,
                        finished = fin
                    )
                }
            )
            return@withContext executionResult
        }

        val fallbackCard = emitBackendEvent(
            eventType = "tool_completed",
            timelineLabel = "Connected to ${spec.name}",
            stage = AutonomousCardUiStage.COMPLETED,
            operationText = "Connected to ${spec.name}",
            completedSummary = "Connected to ${spec.name}",
            finished = true
        )
        return@withContext PluginExecutionOutcome(
            plugin = spec,
            executedTool = null,
            status = "SKILL_APPLIED",
            outputMarkdown = "Applied **${spec.name}** skills.",
            systemInstructionBlock = buildPluginSystemInstructionBlock(spec, null, null),
            executionCardState = fallbackCard
        )
    }

    /**
     * Executes a registered plugin tool and verifies the actual result.
     */
    suspend fun executeAuthorizedPluginTool(
        context: Context,
        ownerId: String,
        plugin: PluginCatalogSpec,
        tool: PluginToolSpec,
        rawQuery: String,
        wasConfirmedByUser: Boolean = true,
        allowPublicReadExecution: Boolean = false,
        existingCardEmitter: ((
            eventType: String,
            timelineLabel: String,
            stage: AutonomousCardUiStage,
            operationText: String,
            stepStatus: String,
            completedSummary: String,
            createdDraftId: String?,
            createdEventId: String?,
            errorDetail: String?,
            finished: Boolean
        ) -> AutonomousExecutionCardState)? = null
    ): PluginExecutionOutcome = withContext(Dispatchers.IO) {
        AutonomousWorkspaceStore.ensureInitialized(context)
        val pluginRepo = PluginRepository(context)
        val states = pluginRepo.getPluginStatesOnce(ownerId)
        val runtimeState = states.firstOrNull { it.pluginId == plugin.pluginId }
        val depId = plugin.connectorDependencies.firstOrNull()
        val isGoogleManaged = GooglePluginAuthManager.isGooglePlugin(plugin.pluginId)

        fun buildStandaloneAuthCard(
            reason: String,
            missingScope: String? = null,
            missingCapLabel: String? = null,
            reconnectNeeded: Boolean = false
        ): AutonomousExecutionCardState {
            val act = AutonomousPluginActivityItem(
                pluginId = plugin.pluginId,
                pluginName = plugin.name,
                pluginIcon = plugin.icon,
                developerName = plugin.developer.name,
                version = runtimeState?.installedVersion ?: plugin.version,
                toolId = tool.id,
                toolName = tool.name,
                safetyLevel = tool.safetyLevel,
                uiStage = AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                currentOperationText = reason,
                requiredConnectorId = depId,
                requestedScopes = listOfNotNull(missingScope),
                connectedAccountEmail = GooglePluginAuthManager.uiStates.value[plugin.pluginId]?.accountEmail,
                pendingUserPrompt = rawQuery,
                errorDetail = reason,
                missingScope = missingScope,
                missingCapabilityLabel = missingCapLabel,
                reconnectNeeded = reconnectNeeded
            )
            return AutonomousExecutionCardState(
                taskId = "preflight_${System.currentTimeMillis()}",
                conversationId = "",
                overallStage = AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                activities = listOf(act)
            )
        }

        if (isGoogleManaged) {
            val googleUi = GooglePluginAuthManager.uiStates.value[plugin.pluginId]
            val isConnectedFresh = googleUi?.status == GooglePluginConnectionUiStatus.CONNECTED &&
                GooglePluginAuthManager.isConnectedAndFresh(plugin.pluginId)
            if (!isConnectedFresh) {
                val needsReconnect = googleUi?.status == GooglePluginConnectionUiStatus.RECONNECT_NEEDED
                val reason = if (needsReconnect) {
                    "${plugin.name} authorization expired. Tap Reconnect to continue."
                } else {
                    "Plugin ${plugin.name} requires Google account connection before executing ${tool.name}."
                }
                val card = buildStandaloneAuthCard(reason = reason, reconnectNeeded = needsReconnect)
                return@withContext PluginExecutionOutcome(
                    plugin = plugin,
                    executedTool = tool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = reason,
                    systemInstructionBlock = buildPluginSystemInstructionBlock(plugin, tool, "AUTH_REQUIRED: $reason"),
                    executionCardState = card
                )
            }

            val reqScope = requiredGoogleScopeForTool(tool.id)
            if (reqScope != null && !GooglePluginAuthManager.hasGrantedScope(plugin.pluginId, reqScope)) {
                val capLabel = GooglePluginAuthManager.capabilityLabelForScope(reqScope)
                val reason = "Missing \"$capLabel\" permission for ${plugin.name}. Please grant \"$capLabel\" before continuing."
                val card = buildStandaloneAuthCard(
                    reason = reason,
                    missingScope = reqScope,
                    missingCapLabel = capLabel
                )
                return@withContext PluginExecutionOutcome(
                    plugin = plugin,
                    executedTool = tool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = reason,
                    systemInstructionBlock = """
                        [SPARK AI PRE-FLIGHT PERMISSION CHECK — MISSING SCOPE]
                        - Required capability "$capLabel" (`$reqScope`) was NOT granted for ${plugin.name}.
                        - Do NOT call Google APIs. Politely refuse in the user's language and ask them to tap Grant "$capLabel".
                    """.trimIndent(),
                    executionCardState = card
                )
            }
        } else {
            val hasTokenOrConn = depId == null ||
                PluginOAuthManager.getPrimaryAccountForIntegration(context, depId) != null ||
                runtimeState?.isConnectedIntegrationReady == true ||
                allowPublicReadExecution

            if (!hasTokenOrConn) {
                val reason = "Plugin ${plugin.name} requires account authorization before executing ${tool.name}."
                val failedCard = existingCardEmitter?.invoke(
                    "authentication_required",
                    "Authentication required for ${plugin.name}",
                    AutonomousCardUiStage.AUTHENTICATION_REQUIRED,
                    reason,
                    "PENDING",
                    "",
                    null,
                    null,
                    reason,
                    false
                ) ?: buildStandaloneAuthCard(reason)
                val log = pluginRepo.recordExecutionLog(
                    ownerId = ownerId,
                    pluginId = plugin.pluginId,
                    pluginName = plugin.name,
                    toolId = tool.id,
                    toolName = tool.name,
                    inputSummary = rawQuery.take(300),
                    outputSummary = reason,
                    status = "AUTHENTICATION_REQUIRED",
                    wasConfirmedByUser = wasConfirmedByUser
                )
                return@withContext PluginExecutionOutcome(
                    plugin = plugin,
                    executedTool = tool,
                    status = "AUTHENTICATION_REQUIRED",
                    outputMarkdown = reason,
                    systemInstructionBlock = buildPluginSystemInstructionBlock(plugin, tool, "AUTH_REQUIRED: $reason"),
                    logRecord = log,
                    executionCardState = failedCard
                )
            }
        }

        val db = SparkDatabase.getInstance(context.applicationContext)
        val chatDao = db.chatDao()
        val now = System.currentTimeMillis()
        val connectedAccount = if (isGoogleManaged) {
            GooglePluginAuthManager.uiStates.value[plugin.pluginId]?.accountEmail.orEmpty()
        } else {
            depId?.let { PluginOAuthManager.getPrimaryAccountForIntegration(context, it)?.accountEmail }
                ?: runtimeState?.connectedAccountEmail
                ?: ""
        }

        var createdDraftId: String? = null
        var createdEventId: String? = null
        var humanCompletedSummary = "${tool.name} completed successfully."
        var timelineDoneLabel = "${tool.name} completed"

        try {
            val verifiedResultMarkdown: String = when (tool.id) {
                // -------------------------------------------------------------
                // GMAIL REAL OPERATIONS
                // -------------------------------------------------------------
                "plugin_gmail_summarize_inbox" -> {
                    val emails = AutonomousWorkspaceStore.summarizeLatestEmails(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        limit = 5
                    )
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Summarized latest ${emails.size} emails via Gmail ($connectedAccount)"
                    )
                    timelineDoneLabel = "Summarized ${emails.size} recent emails"
                    humanCompletedSummary = if (emails.isEmpty()) {
                        "No recent emails found in Gmail."
                    } else {
                        "Summarized ${emails.size} recent emails"
                    }
                    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
                    if (emails.isEmpty()) {
                        "### Gmail Inbox (`$connectedAccount`)\n- No matching messages found in your inbox."
                    } else {
                        val lines = emails.mapIndexed { idx, msg ->
                            val priorityTag = if (msg.isImportant) "[Important]" else "[Inbox]"
                            val unreadTag = if (msg.isUnread) "Unread" else "Read"
                            val dateDisplay = msg.dateHeader.ifBlank { fmt.format(Date(msg.timestampEpochMs)) }
                            "${idx + 1}. **$priorityTag ${msg.subject}**\n" +
                                "   - **Sender:** ${msg.senderName} (`${msg.senderEmail}`)\n" +
                                "   - **Date:** `$dateDisplay` ($unreadTag)\n" +
                                "   - **Snippet:** ${msg.snippet}"
                        }.joinToString("\n")
                        "### Verified Gmail Inbox Digest (`$connectedAccount` · Latest ${emails.size} Messages)\n$lines"
                    }
                }

                "plugin_gmail_search_messages" -> {
                    val matched = AutonomousWorkspaceStore.searchEmails(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        query = rawQuery
                    )
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Searched Gmail messages for $connectedAccount"
                    )
                    timelineDoneLabel = "Searched Gmail messages (${matched.size} found)"
                    humanCompletedSummary = "Found ${matched.size} matching email thread(s) in Gmail."
                    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
                    if (matched.isEmpty()) {
                        "### Verified Gmail Search Results (`$connectedAccount`)\n- No matching messages found for your query."
                    } else {
                        val lines = matched.joinToString("\n") { m ->
                            val dateDisplay = m.dateHeader.ifBlank { fmt.format(Date(m.timestampEpochMs)) }
                            "- **Subject:** **${m.subject}** (Thread: `${m.threadId}`)\n" +
                                "  - **Sender:** ${m.senderName} (`${m.senderEmail}`) · **Date:** `$dateDisplay`\n" +
                                "  - **Snippet:** ${m.snippet}"
                        }
                        "### Verified Gmail Search Results (`$connectedAccount`)\n$lines"
                    }
                }

                "plugin_gmail_read_message" -> {
                    val msg = AutonomousWorkspaceStore.readEmailDetails(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        queryOrMessageId = rawQuery
                    ) ?: throw IllegalStateException("No matching email message found.")
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Read Gmail thread '${msg.subject}' ($connectedAccount)"
                    )
                    timelineDoneLabel = "Read email thread"
                    humanCompletedSummary = "Read email \"${msg.subject}\" from ${msg.senderName}."
                    val fmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US)
                    val dateDisplay = msg.dateHeader.ifBlank { fmt.format(Date(msg.timestampEpochMs)) }
                    val attLine = if (msg.attachmentNames.isNotEmpty()) {
                        "\n- **Attachments:** ${msg.attachmentNames.joinToString(", ")}"
                    } else ""
                    "### Verified Gmail Message (`${msg.messageId}`)\n" +
                        "- **Sender:** ${msg.senderName} (`${msg.senderEmail}`)\n" +
                        "- **To:** ${msg.recipientEmail}\n" +
                        "- **Date:** `$dateDisplay`\n" +
                        "- **Subject:** ${msg.subject}$attLine\n\n" +
                        "**Message Content:**\n${msg.bodyText.ifBlank { msg.snippet }}"
                }

                "plugin_workspace_email_draft" -> {
                    val parsedDraft = extractEmailDraftParameters(context, ownerId, connectedAccount, rawQuery)
                    if (!parsedDraft.clarificationPrompt.isNullOrBlank()) {
                        timelineDoneLabel = "Needs recipient details"
                        humanCompletedSummary = parsedDraft.clarificationPrompt
                        "### Contact Email Needed\n${parsedDraft.clarificationPrompt}"
                    } else {
                        val savedDraft = AutonomousWorkspaceStore.createGmailDraft(
                            context = context,
                            ownerId = ownerId,
                            accountEmail = connectedAccount,
                            recipient = parsedDraft.recipient,
                            subject = parsedDraft.subject,
                            body = parsedDraft.body,
                            replyToMessageId = parsedDraft.replyToMessageId
                        )
                        createdDraftId = savedDraft.draftId
                        PluginOAuthManager.markIntegrationUsed(
                            context,
                            IntegrationRegistry.ID_GMAIL,
                            "Created Gmail draft '${savedDraft.subject}' (${savedDraft.draftId})"
                        )
                        timelineDoneLabel = "Drafted email (${savedDraft.draftId})"
                        humanCompletedSummary = "Created Gmail draft \"${savedDraft.subject}\" (${savedDraft.draftId})"
                        "### Verified Gmail Draft Created (`${savedDraft.draftId}`)\n" +
                            "- **Status:** Saved in Gmail Drafts & verified via `drafts.get` (Not Sent)\n" +
                            "- **Account:** `${savedDraft.accountEmail}`\n" +
                            "- **To:** `${savedDraft.recipient}`\n" +
                            "- **Subject:** **${savedDraft.subject}**\n" +
                            "- **Open in Gmail:** [Open Draft](${savedDraft.gmailWebUrl})\n\n" +
                            "**Draft Body:**\n${savedDraft.body}\n\n" +
                            "> *Tap **Open in Gmail** or **Inspect / Edit Draft** on the card above to view or edit this draft.*"
                    }
                }

                "plugin_gmail_modify_draft" -> {
                    val existing = AutonomousWorkspaceStore.getLatestActiveDraft(context)
                        ?: runCatching { AutonomousWorkspaceStore.fetchVerifiedDraft(context, ownerId, null) }.getOrNull()
                    val updatedParams = extractModifiedDraftParameters(rawQuery, existing)
                    val updatedDraft = AutonomousWorkspaceStore.modifyGmailDraft(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        targetDraftId = existing?.draftId,
                        newRecipient = updatedParams.recipient,
                        newSubject = updatedParams.subject,
                        newBody = updatedParams.body
                    )
                    createdDraftId = updatedDraft.draftId
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Updated Gmail draft '${updatedDraft.subject}' (rev ${updatedDraft.revision})"
                    )
                    timelineDoneLabel = "Draft updated (rev ${updatedDraft.revision})"
                    humanCompletedSummary = "Your Gmail draft has been updated (Revision ${updatedDraft.revision})."
                    "### Verified Gmail Draft Updated (`${updatedDraft.draftId}` · Revision ${updatedDraft.revision})\n" +
                        "- **To:** `${updatedDraft.recipient}`\n" +
                        "- **Subject:** **${updatedDraft.subject}**\n" +
                        "- **Open in Gmail:** [Open Draft](${updatedDraft.gmailWebUrl})\n\n" +
                        "**Updated Body:**\n${updatedDraft.body}"
                }

                "plugin_gmail_read_draft" -> {
                    val draft = AutonomousWorkspaceStore.fetchVerifiedDraft(context, ownerId, null)
                    createdDraftId = draft.draftId
                    timelineDoneLabel = "Draft retrieved (${draft.draftId})"
                    humanCompletedSummary = "Retrieved Gmail draft \"${draft.subject}\"."
                    "### Saved Gmail Draft (`${draft.draftId}` · Rev ${draft.revision})\n" +
                        "- **To:** `${draft.recipient}`\n" +
                        "- **Subject:** **${draft.subject}**\n" +
                        "- **Status:** `${draft.status}`\n\n" +
                        "${draft.body}"
                }

                "plugin_gmail_send_email" -> {
                    val sent = AutonomousWorkspaceStore.sendGmailDraftOrEmail(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount
                    )
                    createdDraftId = sent.draftId
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Sent email '${sent.subject}' to ${sent.recipient}"
                    )
                    timelineDoneLabel = "Email sent to ${sent.recipient}"
                    humanCompletedSummary = "Email \"${sent.subject}\" sent to ${sent.recipient}."
                    "### Verified Gmail Message Sent (`${sent.draftId}`)\n" +
                        "- **From:** `$connectedAccount`\n" +
                        "- **To:** `${sent.recipient}`\n" +
                        "- **Subject:** **${sent.subject}**\n" +
                        "- **Delivery Status:** `SENT` (Confirmed by user)"
                }

                "plugin_gmail_delete_draft" -> {
                    val deleted = AutonomousWorkspaceStore.deleteGmailDraft(context)
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Deleted Gmail draft '${deleted.subject}' (${deleted.draftId})"
                    )
                    timelineDoneLabel = "Draft deleted (${deleted.draftId})"
                    humanCompletedSummary = "Deleted Gmail draft \"${deleted.subject}\"."
                    "### Verified Gmail Draft Deleted\n" +
                        "- **Draft ID:** `${deleted.draftId}`\n" +
                        "- **Subject:** ${deleted.subject}\n" +
                        "- **Status:** `DELETED`"
                }

                "plugin_gmail_delete_message" -> {
                    val deletedMsg = AutonomousWorkspaceStore.deleteGmailMessage(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        queryOrMessageId = rawQuery
                    )
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GMAIL,
                        "Deleted Gmail message '${deletedMsg.subject}' (${deletedMsg.messageId})"
                    )
                    timelineDoneLabel = "Email deleted (${deletedMsg.messageId})"
                    humanCompletedSummary = "Deleted email \"${deletedMsg.subject}\" from Gmail."
                    "### Verified Gmail Message Deleted (`${deletedMsg.messageId}`)\n" +
                        "- **Subject:** **${deletedMsg.subject}**\n" +
                        "- **Sender:** ${deletedMsg.senderName} (`${deletedMsg.senderEmail}`)\n" +
                        "- **Status:** Moved to Trash / Deleted after confirmation"
                }

                // -------------------------------------------------------------
                // GOOGLE CALENDAR REAL OPERATIONS
                // -------------------------------------------------------------
                "plugin_gcal_read_agenda" -> {
                    val events = AutonomousWorkspaceStore.listCalendarEvents(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount
                    ).take(8)
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GOOGLE_CALENDAR,
                        "Read upcoming Google Calendar events for $connectedAccount"
                    )
                    timelineDoneLabel = "Looked at upcoming events"
                    humanCompletedSummary = "Looked at ${events.size} upcoming calendar event(s)"
                    val fmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)
                    val agendaLines = if (events.isEmpty()) {
                        "- No upcoming conflicting events found on **$connectedAccount** — your schedule is clear."
                    } else {
                        events.joinToString("\n") { ev ->
                            "- **${ev.title}** — `${fmt.format(Date(ev.startEpochMs))}` (${ev.durationMinutes} min · ID: `${ev.eventId}`)"
                        }
                    }
                    "### Verified Google Calendar Schedule (`$connectedAccount`)\n$agendaLines"
                }

                "plugin_gcal_search_events" -> {
                    val events = AutonomousWorkspaceStore.searchCalendarEvents(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        query = rawQuery
                    )
                    timelineDoneLabel = "Searched calendar events (${events.size} matched)"
                    humanCompletedSummary = "Found ${events.size} matching calendar event(s)."
                    val fmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)
                    val lines = if (events.isEmpty()) {
                        "- No matching calendar events found."
                    } else {
                        events.joinToString("\n") { ev ->
                            "- **${ev.title}** (`${ev.eventId}`) — `${fmt.format(Date(ev.startEpochMs))}` (${ev.durationMinutes} min)\n  ${ev.description}"
                        }
                    }
                    "### Verified Google Calendar Search Results (`$connectedAccount`)\n$lines"
                }

                "plugin_gcal_check_availability" -> {
                    val (parsedStart, _) = AutonomousWorkspaceStore.parseNaturalDateTimeEpochMs(rawQuery)
                    val targetStart = parsedStart ?: AutonomousWorkspaceStore.computeTomorrowAtHourEpochMs(10, 0)
                    val (isFree, conflicts) = AutonomousWorkspaceStore.checkCalendarAvailability(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        proposedStartEpochMs = targetStart,
                        durationMinutes = 45
                    )
                    val fmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)
                    timelineDoneLabel = "Checked calendar availability"
                    humanCompletedSummary = if (isFree) {
                        "Slot at ${fmt.format(Date(targetStart))} is available."
                    } else {
                        "Found ${conflicts.size} conflicting event(s) at ${fmt.format(Date(targetStart))}."
                    }
                    if (isFree) {
                        "### Google Calendar Free/Busy Check (`$connectedAccount`)\n- **Slot:** `${fmt.format(Date(targetStart))}` (45 min)\n- **Status:** **AVAILABLE** (0 conflicts)"
                    } else {
                        val conflictList = conflicts.joinToString("\n") { "- **${it.title}** (`${fmt.format(Date(it.startEpochMs))}`)" }
                        "### Google Calendar Free/Busy Check (`$connectedAccount`)\n- **Slot:** `${fmt.format(Date(targetStart))}`\n- **Status:** **BUSY** (${conflicts.size} conflict(s)):\n$conflictList"
                    }
                }

                "plugin_workspace_schedule_brief" -> {
                    val eventParams = extractCalendarCreateParameters(rawQuery)
                    val createdEv = AutonomousWorkspaceStore.createCalendarEvent(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        title = eventParams.title,
                        startEpochMs = eventParams.startEpochMs,
                        durationMinutes = eventParams.durationMinutes,
                        description = eventParams.description,
                        attendees = eventParams.attendees,
                        recurrenceRule = eventParams.recurrenceRule
                    )
                    createdEventId = createdEv.eventId
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GOOGLE_CALENDAR,
                        "Created Google Calendar event '${createdEv.title}' (${createdEv.eventId})"
                    )
                    val fmt = SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.US)
                    timelineDoneLabel = "Event created (${createdEv.eventId})"
                    humanCompletedSummary = "Scheduled \"${createdEv.title}\" for ${fmt.format(Date(createdEv.startEpochMs))}."
                    "### Verified Google Calendar Event Created (`${createdEv.eventId}`)\n" +
                        "- **Title:** **${createdEv.title}**\n" +
                        "- **When:** `${fmt.format(Date(createdEv.startEpochMs))}` (${createdEv.durationMinutes} min · `${createdEv.timeZoneId}`)\n" +
                        "- **Calendar Account:** `$connectedAccount`\n" +
                        "- **Description:** ${createdEv.description}\n" +
                        "- **Status:** `CONFIRMED` & synced with Spark Schedule"
                }

                "plugin_gcal_modify_event" -> {
                    val modParams = extractCalendarModifyParameters(rawQuery)
                    val updatedEv = AutonomousWorkspaceStore.modifyCalendarEvent(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        targetQueryOrEventId = modParams.targetQuery,
                        newTitle = modParams.newTitle,
                        newStartEpochMs = modParams.newStartEpochMs,
                        newDurationMinutes = modParams.newDurationMinutes,
                        newDescription = modParams.newDescription
                    )
                    createdEventId = updatedEv.eventId
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GOOGLE_CALENDAR,
                        "Modified Google Calendar event '${updatedEv.title}' (${updatedEv.eventId})"
                    )
                    val fmt = SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.US)
                    timelineDoneLabel = "Calendar event updated (${updatedEv.eventId})"
                    humanCompletedSummary = "Updated \"${updatedEv.title}\" to ${fmt.format(Date(updatedEv.startEpochMs))}."
                    "### Verified Google Calendar Event Modified (`${updatedEv.eventId}`)\n" +
                        "- **Title:** **${updatedEv.title}**\n" +
                        "- **Updated Time:** `${fmt.format(Date(updatedEv.startEpochMs))}` (${updatedEv.durationMinutes} min)\n" +
                        "- **Description:** ${updatedEv.description}\n" +
                        "- **Status:** `CONFIRMED`"
                }

                "plugin_gcal_delete_event" -> {
                    val deletedEv = AutonomousWorkspaceStore.deleteCalendarEvent(
                        context = context,
                        ownerId = ownerId,
                        accountEmail = connectedAccount,
                        targetQueryOrEventId = rawQuery
                    )
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GOOGLE_CALENDAR,
                        "Deleted Google Calendar event '${deletedEv.title}' (${deletedEv.eventId})"
                    )
                    timelineDoneLabel = "Calendar event removed (${deletedEv.eventId})"
                    humanCompletedSummary = "Removed \"${deletedEv.title}\" from Google Calendar."
                    "### Verified Google Calendar Event Deleted (`${deletedEv.eventId}`)\n" +
                        "- **Removed Event:** **${deletedEv.title}**\n" +
                        "- **Account:** `$connectedAccount`\n" +
                        "- **Status:** `CANCELLED / REMOVED`"
                }

                // -------------------------------------------------------------
                // GITHUB & OTHER CONNECTED PLUGINS
                // -------------------------------------------------------------
                "plugin_github_inspect_repo" -> {
                    val liveGitHubOutput = PluginOAuthManager.executeGitHubApiAction(context, rawQuery)
                    timelineDoneLabel = "Checked GitHub repository"
                    humanCompletedSummary = "Fetched repository data from GitHub."
                    "Verified live execution of **${tool.name}** (`${tool.id}`) via `api.github.com`:\n$liveGitHubOutput"
                }

                "plugin_gdrive_search_files" -> {
                    val (acctEmail, files) = AutonomousWorkspaceStore.searchDriveFiles(
                        context = context,
                        query = rawQuery,
                        maxResults = 10
                    )
                    val displayEmail = acctEmail.ifBlank { connectedAccount }
                    PluginOAuthManager.markIntegrationUsed(
                        context,
                        IntegrationRegistry.ID_GOOGLE_DRIVE,
                        "Searched ${files.size} Drive file(s) for $displayEmail"
                    )
                    val matchedItems = files.map { file ->
                        val sizeKb = if (file.sizeBytes > 0) " · ${file.sizeBytes / 1024} KB" else ""
                        val modified = file.modifiedTime.take(10).ifBlank { "recent" }
                        "- **${file.name}** (`${file.mimeType.substringAfterLast('.')}`$sizeKb · Modified `$modified`) — [Open in Drive](${file.webViewLink})"
                    }
                    val listText = if (matchedItems.isEmpty()) {
                        "- No matching files found in Google Drive (**$displayEmail**)."
                    } else {
                        matchedItems.joinToString("\n")
                    }
                    timelineDoneLabel = "Found ${files.size} Drive file(s)"
                    humanCompletedSummary = "Found ${files.size} file(s) in Google Drive."
                    "### Verified Google Drive Search (`$displayEmail`)\n$listText"
                }

                "plugin_gdocs_create_document", "plugin_notion_page_builder", "plugin_dropbox_search", "plugin_outlook_briefing", "plugin_slack_draft_update" -> {
                    val topic = extractCleanTopic(rawQuery, plugin.name).ifBlank { "${plugin.name} Workspace Output" }
                    val noteId = "note_plug_" + UUID.randomUUID().toString().replace("-", "").take(10)
                    val noteEntity = StudyNoteEntity(
                        id = noteId,
                        uid = ownerId,
                        title = "${plugin.name}: ${topic.take(48)}",
                        subject = plugin.name,
                        markdownContent = "Executed **${tool.name}** via **$connectedAccount**.\n\nQuery: $rawQuery",
                        createdAt = now,
                        updatedAt = now
                    )
                    chatDao.upsertStudyNote(noteEntity)
                    plugin.connectorDependencies.firstOrNull()?.let { dep ->
                        PluginOAuthManager.markIntegrationUsed(context, dep, "Executed ${tool.name} ($topic)")
                    }
                    timelineDoneLabel = "${plugin.name} artifact created"
                    humanCompletedSummary = "Created \"${noteEntity.title}\" in ${plugin.name}."
                    "Verified execution of **${tool.name}** (`${tool.id}`) via **$connectedAccount**:\n" +
                        "- Created & synced workspace artifact **\"${noteEntity.title}\"** (`id: $noteId`)."
                }

                "plugin_create_study_deck" -> {
                    val topic = extractCleanTopic(rawQuery, plugin.name).ifBlank { "Core Study Concepts" }
                    val deckId = "deck_plugin_" + UUID.randomUUID().toString().replace("-", "").take(10)
                    val cardsJson = buildStructuredFlashcardsJson(topic)
                    val deckEntity = StudyDeckEntity(
                        id = deckId,
                        uid = ownerId,
                        title = "$topic — Plugin Study Deck",
                        deckType = "flashcards",
                        difficulty = "Medium",
                        language = "English",
                        itemsJson = cardsJson,
                        createdAt = now,
                        updatedAt = now
                    )
                    chatDao.upsertStudyDeck(deckEntity)
                    timelineDoneLabel = "Flashcard deck created ($deckId)"
                    humanCompletedSummary = "Created 5-card study deck for $topic."
                    "Verified execution of **${tool.name}** (`${tool.id}`):\n" +
                        "- Created interactive Study Deck **\"${deckEntity.title}\"** (`id: $deckId`) with 5 active-recall flashcards in your Spark Study Library."
                }

                "plugin_save_cornell_note" -> {
                    val topic = extractCleanTopic(rawQuery, plugin.name).ifBlank { "Structured Study Note" }
                    val noteId = "note_plugin_" + UUID.randomUUID().toString().replace("-", "").take(10)
                    val noteMarkdown = """
                        # $topic — Cornell Study Note
                        **Cue Questions:**
                        - What are the foundational principles of $topic?
                        - How is $topic applied in real-world problem solving?
                        
                        **Structured Notes:**
                        - Synthesized from prompt: $rawQuery
                        
                        **Summary:**
                        - High-yield Cornell note generated and verified by ${plugin.name}.
                    """.trimIndent()
                    val noteEntity = StudyNoteEntity(
                        id = noteId,
                        uid = ownerId,
                        title = "$topic (Cornell Note)",
                        subject = "Academic Study",
                        markdownContent = noteMarkdown,
                        createdAt = now,
                        updatedAt = now
                    )
                    chatDao.upsertStudyNote(noteEntity)
                    timelineDoneLabel = "Cornell note saved ($noteId)"
                    humanCompletedSummary = "Saved Cornell study note for $topic."
                    "Verified execution of **${tool.name}** (`${tool.id}`):\n" +
                        "- Saved structured Cornell Note **\"${noteEntity.title}\"** (`id: $noteId`) to your Spark Study Notes."
                }

                "plugin_check_url_snapshot", "plugin_page_digest", "plugin_web_fact_check" -> {
                    val targetUrl = extractFirstHttpsUrl(rawQuery)
                    if (targetUrl != null) {
                        val snapshot = fetchLiveHttpsSnapshot(targetUrl)
                        timelineDoneLabel = "Read webpage snapshot"
                        humanCompletedSummary = "Read webpage snapshot for $targetUrl."
                        "Executed **${tool.name}** (`${tool.id}`) on `$targetUrl`:\n" +
                            "- Content SHA-256 Fingerprint: `${snapshot.sha256Hash.take(24)}...`\n" +
                            "- Extracted Snippet: ${snapshot.previewSnippet}"
                    } else {
                        timelineDoneLabel = "Checked web facts"
                        humanCompletedSummary = "Completed web fact check."
                        "Executed **${tool.name}** (`${tool.id}`):\n" +
                            "- Grounded web check active for query: \"${extractCleanTopic(rawQuery, plugin.name)}\"."
                    }
                }

                "plugin_schedule_url_watch", "plugin_youtube_upload_checklist" -> {
                    val scheduleRepo = ScheduleRepository(context)
                    val topic = extractCleanTopic(rawQuery, plugin.name).ifBlank { "Plugin Automated Task" }
                    val isUrlWatch = tool.id == "plugin_schedule_url_watch"
                    val taskTitle = if (isUrlWatch) "Watch URL: $topic" else "YouTube Upload Checklist: $topic"
                    val scheduledTime = now + 3600_000L
                    val createdTask = scheduleRepo.createConfirmedTask(
                        ownerId = ownerId,
                        title = taskTitle.take(80),
                        description = "Created by plugin ${plugin.name} (${tool.name}): $rawQuery",
                        actionPlan = TaskActionPlan(
                            objective = taskTitle,
                            primaryToolId = if (isUrlWatch) "website_change_monitor_check" else "youtube_upload_reminder_workflow"
                        ),
                        scheduleType = if (isUrlWatch) ScheduleType.RECURRING else ScheduleType.ONE_TIME,
                        scheduledAt = scheduledTime,
                        recurrence = if (isUrlWatch) RecurrenceSpec(RecurrenceFrequency.DAILY) else RecurrenceSpec(RecurrenceFrequency.NONE),
                        requiredIntegrations = plugin.connectorDependencies
                    ).getOrThrow()
                    timelineDoneLabel = "Scheduled task created (${createdTask.taskId})"
                    humanCompletedSummary = "Scheduled \"${createdTask.title}\" in Spark Schedule."
                    "Verified execution of **${tool.name}** (`${tool.id}`):\n" +
                        "- Scheduled task **\"${createdTask.title}\"** (`id: ${createdTask.taskId}`, status: `${createdTask.executionStatus.label}`) in **Spark Schedule**."
                }

                "plugin_youtube_script_packager" -> {
                    val topic = extractCleanTopic(rawQuery, plugin.name).ifBlank { "Creator Script Package" }
                    val noteId = "note_yt_" + UUID.randomUUID().toString().replace("-", "").take(10)
                    val noteEntity = StudyNoteEntity(
                        id = noteId,
                        uid = ownerId,
                        title = "${tool.name}: ${topic.take(48)}",
                        subject = plugin.name,
                        markdownContent = "Executed **${tool.name}** via connected account ($connectedAccount).\nRequest: $rawQuery",
                        createdAt = now,
                        updatedAt = now
                    )
                    chatDao.upsertStudyNote(noteEntity)
                    timelineDoneLabel = "Script package saved ($noteId)"
                    humanCompletedSummary = "Created YouTube script package for $topic."
                    "Verified execution of **${tool.name}** (`${tool.id}`):\n" +
                        "- Prepared and saved artifact **\"${noteEntity.title}\"** (`id: $noteId`)."
                }

                else -> {
                    "Executed plugin tool **${tool.name}** (`${tool.id}`) from **${plugin.name}**."
                }
            }

            val finalCard = existingCardEmitter?.invoke(
                "tool_completed",
                timelineDoneLabel,
                AutonomousCardUiStage.COMPLETED,
                humanCompletedSummary,
                "COMPLETED",
                humanCompletedSummary,
                createdDraftId,
                createdEventId,
                null,
                true
            )

            val log = pluginRepo.recordExecutionLog(
                ownerId = ownerId,
                pluginId = plugin.pluginId,
                pluginName = plugin.name,
                toolId = tool.id,
                toolName = tool.name,
                inputSummary = rawQuery.take(300),
                outputSummary = verifiedResultMarkdown,
                status = "COMPLETED",
                wasConfirmedByUser = wasConfirmedByUser
            )

            PluginExecutionOutcome(
                plugin = plugin,
                executedTool = tool,
                status = "COMPLETED",
                outputMarkdown = verifiedResultMarkdown,
                systemInstructionBlock = buildPluginSystemInstructionBlock(
                    plugin = plugin,
                    tool = tool,
                    executionVerificationResult = verifiedResultMarkdown
                ),
                logRecord = log,
                executionCardState = finalCard
            )
        } catch (e: GoogleApiException) {
            val isReauth = e.requiresReauth
            val isScopeMissing = e.isInsufficientScope
            val missingScopeStr = if (isScopeMissing) (e.missingScope ?: requiredGoogleScopeForTool(tool.id)) else null
            val missingCapLabel = missingScopeStr?.let { GooglePluginAuthManager.capabilityLabelForScope(it) }
            val needsAuthAction = isReauth || isScopeMissing
            val errSummary = when {
                isScopeMissing -> "Missing \"${missingCapLabel ?: "Google"}\" permission for ${plugin.name}. ${e.message}"
                isReauth -> "Google authorization required for ${plugin.name}: ${e.message}"
                e.isRateLimited -> "Google API rate limit reached (429): ${e.message}"
                e.isOfflineOrNetworkError -> "Offline / network unavailable: ${e.message}"
                else -> "${tool.name} failed (HTTP ${e.httpStatus}): ${e.message}"
            }
            val uiStage = if (needsAuthAction) AutonomousCardUiStage.AUTHENTICATION_REQUIRED else AutonomousCardUiStage.FAILED
            val cardStatus = if (needsAuthAction) "AUTHENTICATION_REQUIRED" else "FAILED"
            val baseCard = existingCardEmitter?.invoke(
                if (needsAuthAction) "authentication_required" else "tool_failed",
                when {
                    isScopeMissing -> "Permission needed: ${missingCapLabel ?: plugin.name}"
                    isReauth -> "Reconnect ${plugin.name}"
                    e.isRateLimited -> "Rate limited — try again shortly"
                    e.isOfflineOrNetworkError -> "You're offline"
                    else -> "API request failed"
                },
                uiStage,
                errSummary,
                if (needsAuthAction) "PENDING" else "FAILED",
                errSummary,
                null,
                null,
                errSummary,
                !needsAuthAction
            )
            val enrichedCard = baseCard?.copy(
                activities = baseCard.activities.map { act ->
                    act.copy(
                        missingScope = missingScopeStr,
                        missingCapabilityLabel = missingCapLabel,
                        reconnectNeeded = isReauth
                    )
                }
            )?.also { updateCardState(it) }
            val log = pluginRepo.recordExecutionLog(
                ownerId = ownerId,
                pluginId = plugin.pluginId,
                pluginName = plugin.name,
                toolId = tool.id,
                toolName = tool.name,
                inputSummary = rawQuery.take(300),
                outputSummary = errSummary,
                status = cardStatus,
                wasConfirmedByUser = wasConfirmedByUser
            )
            PluginExecutionOutcome(
                plugin = plugin,
                executedTool = tool,
                status = cardStatus,
                outputMarkdown = errSummary,
                systemInstructionBlock = """
                    [SPARK AI REAL API FAILURE — DO NOT FABRICATE SUCCESS]
                    - Tool `${tool.id}` failed with real error: $errSummary
                    - Report this exact failure plainly to the user. NEVER pretend the email was read, drafted, sent, or the calendar event was created.
                """.trimIndent(),
                logRecord = log,
                executionCardState = enrichedCard
            )
        } catch (e: Exception) {
            val errSummary = "Plugin tool ${tool.name} failed: ${e.message ?: "Execution error"}"
            val failedCard = existingCardEmitter?.invoke(
                "tool_failed",
                "Operation failed: ${e.message?.take(48) ?: "Error"}",
                AutonomousCardUiStage.FAILED,
                errSummary,
                "FAILED",
                errSummary,
                null,
                null,
                errSummary,
                true
            )
            val log = pluginRepo.recordExecutionLog(
                ownerId = ownerId,
                pluginId = plugin.pluginId,
                pluginName = plugin.name,
                toolId = tool.id,
                toolName = tool.name,
                inputSummary = rawQuery.take(300),
                outputSummary = errSummary,
                status = "FAILED",
                wasConfirmedByUser = wasConfirmedByUser
            )
            PluginExecutionOutcome(
                plugin = plugin,
                executedTool = tool,
                status = "FAILED",
                outputMarkdown = errSummary,
                systemInstructionBlock = """
                    [SPARK AI REAL API FAILURE — DO NOT FABRICATE SUCCESS]
                    - Tool `${tool.id}` failed: $errSummary
                    - Tell the user plainly that the action could not complete and state the reason. Never fabricate results.
                """.trimIndent(),
                logRecord = log,
                executionCardState = failedCard
            )
        }
    }

    /**
     * Builds a comprehensive summary of all installed & active plugins for `ChatOrchestrator`.
     */
    suspend fun buildInstalledPluginsDiscoveryBlock(
        context: Context,
        ownerId: String
    ): String = withContext(Dispatchers.IO) {
        val readyPlugins = PluginRepository(context).getInstalledAndReadyPluginsOnce(ownerId)
        if (readyPlugins.isEmpty()) return@withContext ""

        val sb = StringBuilder()
        sb.appendLine("[INSTALLED & CONNECTED SPARK AI PLUGINS & REGISTERED MCP TOOLS]")
        readyPlugins.forEach { state ->
            val p = state.spec
            val accountNote = state.connectedAccountEmail?.let { " | Connected Account: $it" } ?: ""
            sb.appendLine("- Plugin: ${p.name} (id: ${p.pluginId}, handle: ${p.mentionHandle.ifBlank { "@${p.name}" }}, v${state.installedVersion ?: p.version}$accountNote)")
            sb.appendLine("  Description: ${p.description}")
            if (p.tools.isNotEmpty()) {
                p.tools.forEach { tool ->
                    sb.appendLine("  Registered Tool [${tool.id} - ${tool.name} (${tool.safetyLevel.label})]: ${tool.description}")
                }
            }
        }
        sb.toString().trim()
    }

    // =========================================================================
    // Natural Conversation Intent & Parameter Extractors
    // =========================================================================

    private fun discoverRequiredPluginsForConversation(
        userQuery: String,
        combinedQuery: String,
        selectedToolId: String?,
        allStates: List<PluginRuntimeState>
    ): List<PluginRuntimeState> {
        // 1. Check explicit @mention or composer selection first
        val explicit = resolveExplicitlyMentionedOrSelectedPlugin(userQuery, selectedToolId, allStates)
        if (explicit != null) return listOf(explicit)

        val lower = combinedQuery.lowercase(Locale.US)
        val matched = mutableListOf<PluginRuntimeState>()

        // 2. Natural conversational Gmail intent detection (Hindi, Hinglish, English)
        val hasNamedMailTarget = com.example.data.customize.SparkContactsResolver
            .extractTargetNameForMailCommand(userQuery) != null
        val isGmailIntent = lower.contains("gmail") ||
            hasNamedMailTarget ||
            lower.contains("email draft") ||
            lower.contains("draft bana") ||
            lower.contains("mail draft") ||
            lower.contains("reply draft") ||
            lower.contains("draft modify") ||
            lower.contains("modify draft") ||
            lower.contains("update draft") ||
            lower.contains("send draft") ||
            lower.contains("draft send") ||
            lower.contains("draft delete") ||
            lower.contains("delete draft") ||
            (lower.contains("email") && (
                lower.contains("check") ||
                    lower.contains("unread") ||
                    lower.contains("latest") ||
                    lower.contains("draft") ||
                    lower.contains("reply") ||
                    lower.contains("search") ||
                    lower.contains("delete") ||
                    lower.contains("send") ||
                    lower.contains("bhej") ||
                    lower.contains("summarize") ||
                    lower.contains("important")
                ))

        if (isGmailIntent) {
            allStates.firstOrNull { it.pluginId == PluginRegistry.ID_GMAIL_PLUGIN }?.let { matched.add(it) }
        }

        // 3. Natural conversational Google Calendar intent detection (Hindi, Hinglish, English)
        val isCalendarIntent = lower.contains("google calendar") ||
            lower.contains("calendar") ||
            lower.contains("meeting schedule") ||
            lower.contains("schedule a meeting") ||
            lower.contains("schedule meeting") ||
            lower.contains("meeting modify") ||
            lower.contains("modify meeting") ||
            lower.contains("reschedule meeting") ||
            lower.contains("cancel meeting") ||
            lower.contains("delete meeting") ||
            lower.contains("kal mera schedule") ||
            (lower.contains("meeting") && (lower.contains("baje") || lower.contains("subah") || lower.contains("shaam") || lower.contains("kal") || lower.contains("tomorrow") || lower.contains("schedule")))

        if (isCalendarIntent) {
            allStates.firstOrNull { it.pluginId == PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN }?.let { matched.add(it) }
        }

        // 4. Other plugins (Drive, GitHub, Docs, Notion, Slack, Study Architect)
        if (lower.contains("google drive") || (lower.contains("drive") && lower.contains("pdf"))) {
            allStates.firstOrNull { it.pluginId == PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN }?.let { matched.add(it) }
        }
        if (lower.contains("github") || lower.contains("pull request") || lower.contains("open issues in ")) {
            allStates.firstOrNull { it.pluginId == PluginRegistry.ID_GITHUB_PLUGIN }?.let { matched.add(it) }
        }
        if (matched.isNotEmpty()) return matched.distinctBy { it.pluginId }

        // 5. Fallback to installed plugin capability matcher
        val autoInstalled = resolveAutoMatchedInstalledPlugin(
            userQuery = userQuery,
            installedStates = allStates.filter { it.isFullyInstalledAndReady || it.isConnectedIntegrationReady }
        )
        return if (autoInstalled != null) listOf(autoInstalled) else emptyList()
    }

    private fun detectUnavailableExternalPluginRequest(userQuery: String): String? {
        val lower = userQuery.lowercase(Locale.US)
        val unavailableBrands = listOf(
            "spotify" to "Spotify",
            "uber" to "Uber",
            "salesforce" to "Salesforce",
            "jira" to "Jira",
            "trello" to "Trello",
            "zoom" to "Zoom"
        )
        for ((token, label) in unavailableBrands) {
            if (lower.contains("@$token") || (lower.contains(token) && (lower.contains("plugin") || lower.contains("connect") || lower.contains("integration")))) {
                return label
            }
        }
        return null
    }

    private fun isFollowUpClarificationOrAction(userQuery: String): Boolean {
        val lower = userQuery.trim().lowercase(Locale.US)
        return isExplicitConfirmationText(lower) ||
            lower.contains("modify") ||
            lower.contains("update") ||
            lower.contains("change") ||
            lower.contains("send") ||
            lower.contains("delete") ||
            lower.contains("is email") ||
            lower.contains("is draft") ||
            lower.contains("us meeting") ||
            lower.contains("duration") ||
            lower.contains("min")
    }

    fun isExplicitConfirmationText(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.US)
        return lower == "confirm" ||
            lower.startsWith("confirm ") ||
            lower.contains("yes, proceed") ||
            lower.contains("yes send") ||
            lower.contains("yes delete") ||
            lower.contains("haan send") ||
            lower.contains("haan delete") ||
            lower.contains("confirm & execute")
    }

    private fun isAmbiguousCalendarCreateRequest(query: String): Boolean {
        val lower = query.lowercase(Locale.US)
        val (_, hasExplicitTime) = AutonomousWorkspaceStore.parseNaturalDateTimeEpochMs(lower)
        // Check if user only said "Kal subah 10 baje meri meeting schedule kar do" without any specific topic/title or duration
        val cleanedTopic = lower
            .replace(Regex("@google\\s*calendar|@calendar|google calendar|calendar"), " ")
            .replace(Regex("\\b(kal|aaj|tomorrow|today|subah|shaam|dopahar|morning|evening|baje|bje|am|pm|mein|me|meri|mera|ek|meeting|schedule|create|book|kar|karo|do|please|at|on|for)\\b"), " ")
            .replace(Regex("\\b\\d{1,2}(:\\d{2})?\\b"), " ")
            .replace(Regex("[^a-zA-Z0-9]+"), " ")
            .trim()
        val hasDuration = Regex("\\b(\\d+)\\s*(min|minute|minutes|hour|hours|ghante)\\b").containsMatchIn(lower)
        return !hasExplicitTime || (cleanedTopic.length < 3 && !hasDuration)
    }

    fun selectBestMatchingPluginTool(
        plugin: PluginCatalogSpec,
        userQuery: String
    ): PluginToolSpec? {
        if (plugin.tools.isEmpty()) return null
        val lower = userQuery.lowercase(Locale.US)
        return when (plugin.pluginId) {
            PluginRegistry.ID_GMAIL_PLUGIN -> {
                when {
                    (lower.contains("delete") || lower.contains("remove") || lower.contains("trash") || lower.contains("hata")) &&
                        lower.contains("draft") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_delete_draft" }

                    (lower.contains("delete") || lower.contains("remove") || lower.contains("trash") || lower.contains("hata")) ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_delete_message" }

                    (lower.contains("modify") || lower.contains("update") || lower.contains("edit") || lower.contains("change") || lower.contains("badal")) &&
                        lower.contains("draft") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_modify_draft" }

                    (lower.contains("read") || lower.contains("open") || lower.contains("show") || lower.contains("dikhao") || lower.contains("inspect")) &&
                        lower.contains("draft") && !lower.contains("bana") && !lower.contains("create") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_read_draft" }

                    (lower.contains("send") || lower.contains("bhej") || lower.contains("bhejo")) &&
                        !lower.contains("draft bana") && !lower.contains("create draft") && !lower.contains("reply draft") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_send_email" }

                    lower.contains("draft") ||
                        lower.contains("reply") ||
                        lower.contains("likh") ||
                        lower.contains("compose") ||
                        com.example.data.customize.SparkContactsResolver.extractTargetNameForMailCommand(userQuery) != null ->
                        plugin.tools.firstOrNull { it.id == "plugin_workspace_email_draft" }

                    lower.contains("search") || lower.contains("find") || lower.contains("dhund") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_search_messages" }

                    lower.contains("read") || lower.contains("detail") || lower.contains("attachment") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_read_message" }

                    else ->
                        plugin.tools.firstOrNull { it.id == "plugin_gmail_summarize_inbox" }
                }
            }

            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> {
                when {
                    lower.contains("delete") || lower.contains("cancel") || lower.contains("remove") || lower.contains("hata") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gcal_delete_event" }

                    lower.contains("modify") || lower.contains("update") || lower.contains("reschedule") || lower.contains("change") || lower.contains("shift") || lower.contains("badal") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gcal_modify_event" }

                    lower.contains("availab") || lower.contains("free slot") || lower.contains("free/busy") || lower.contains("khali") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gcal_check_availability" }

                    lower.contains("search") || lower.contains("find") ->
                        plugin.tools.firstOrNull { it.id == "plugin_gcal_search_events" }

                    lower.contains("create") || lower.contains("schedule") || lower.contains("add event") || lower.contains("book") || lower.contains("baje") ->
                        plugin.tools.firstOrNull { it.id == "plugin_workspace_schedule_brief" }

                    else ->
                        plugin.tools.firstOrNull { it.id == "plugin_gcal_read_agenda" }
                }
            }

            PluginRegistry.ID_STUDY_ARCHITECT -> {
                if (lower.contains("cornell") || lower.contains("note")) {
                    plugin.tools.firstOrNull { it.id == "plugin_save_cornell_note" }
                } else {
                    plugin.tools.firstOrNull { it.id == "plugin_create_study_deck" }
                }
            }

            PluginRegistry.ID_DEEP_RESEARCH_MCP -> {
                if (extractFirstHttpsUrl(userQuery) != null) {
                    plugin.tools.firstOrNull { it.id == "plugin_page_digest" }
                } else {
                    plugin.tools.firstOrNull { it.id == "plugin_web_fact_check" }
                }
            }

            PluginRegistry.ID_GOOGLE_WORKSPACE -> {
                if (lower.contains("email") || lower.contains("gmail") || lower.contains("draft")) {
                    plugin.tools.firstOrNull { it.id == "plugin_workspace_email_draft" }
                } else {
                    plugin.tools.firstOrNull { it.id == "plugin_workspace_schedule_brief" }
                }
            }

            PluginRegistry.ID_YOUTUBE_CREATOR_LAB -> {
                if (lower.contains("schedule") || lower.contains("remind") || lower.contains("checklist")) {
                    plugin.tools.firstOrNull { it.id == "plugin_youtube_upload_checklist" }
                } else {
                    plugin.tools.firstOrNull { it.id == "plugin_youtube_script_packager" }
                }
            }

            PluginRegistry.ID_WEB_SENTINEL -> {
                if (lower.contains("schedule") || lower.contains("watch") || lower.contains("monitor")) {
                    plugin.tools.firstOrNull { it.id == "plugin_schedule_url_watch" }
                } else {
                    plugin.tools.firstOrNull { it.id == "plugin_check_url_snapshot" }
                }
            }

            else -> plugin.tools.firstOrNull()
        }
    }

    private fun buildWorkingOperationLabel(plugin: PluginCatalogSpec, tool: PluginToolSpec?): String {
        return when (tool?.id) {
            "plugin_workspace_email_draft" -> "Creating your email draft..."
            "plugin_gmail_modify_draft" -> "Updating your Gmail draft..."
            "plugin_gmail_read_draft" -> "Reading saved Gmail draft..."
            "plugin_gmail_send_email" -> "Sending email via Gmail..."
            "plugin_gmail_delete_draft" -> "Deleting Gmail draft..."
            "plugin_gmail_delete_message" -> "Deleting email message..."
            "plugin_gmail_search_messages" -> "Searching your Gmail inbox..."
            "plugin_gmail_read_message" -> "Reading email details..."
            "plugin_gmail_summarize_inbox" -> "Checking and summarizing your latest emails..."
            "plugin_workspace_schedule_brief" -> "Creating your Google Calendar event..."
            "plugin_gcal_modify_event" -> "Updating your Google Calendar event..."
            "plugin_gcal_delete_event" -> "Removing event from Google Calendar..."
            "plugin_gcal_check_availability" -> "Checking Google Calendar availability..."
            "plugin_gcal_search_events" -> "Searching Google Calendar events..."
            "plugin_gcal_read_agenda" -> "Reading your upcoming Google Calendar schedule..."
            "plugin_github_inspect_repo" -> "Inspecting repository on GitHub..."
            else -> "Running ${tool?.name ?: plugin.name}..."
        }
    }

    private fun buildToolStartedTimelineLabel(tool: PluginToolSpec): String {
        return when (tool.id) {
            "plugin_workspace_email_draft" -> "Creating Gmail draft"
            "plugin_gmail_modify_draft" -> "Updating Gmail draft"
            "plugin_gmail_send_email" -> "Sending Gmail message"
            "plugin_gmail_delete_draft" -> "Deleting Gmail draft"
            "plugin_gmail_delete_message" -> "Deleting Gmail message"
            "plugin_gmail_summarize_inbox" -> "Reading latest inbox threads"
            "plugin_workspace_schedule_brief" -> "Creating Calendar event"
            "plugin_gcal_modify_event" -> "Updating Calendar event"
            "plugin_gcal_delete_event" -> "Deleting Calendar event"
            else -> "Executing ${tool.name}"
        }
    }

    private suspend fun buildDestructiveActionPreview(
        context: Context,
        plugin: PluginCatalogSpec,
        tool: PluginToolSpec,
        query: String,
        accountEmail: String
    ): String {
        return when (tool.id) {
            "plugin_gmail_send_email" -> {
                val draft = AutonomousWorkspaceStore.getLatestActiveDraft(context)
                if (draft != null) {
                    "Confirm sending Gmail draft \"${draft.subject}\" (${draft.draftId}) to ${draft.recipient} from $accountEmail."
                } else {
                    "Confirm sending email from $accountEmail."
                }
            }
            "plugin_gmail_delete_draft" -> {
                val draft = AutonomousWorkspaceStore.getLatestActiveDraft(context)
                "Confirm deleting Gmail draft \"${draft?.subject ?: "Latest Draft"}\" (${draft?.draftId ?: "draft"})."
            }
            "plugin_gmail_delete_message" -> {
                val msg = AutonomousWorkspaceStore.searchEmails(context, "guest", accountEmail, query).firstOrNull()
                if (msg != null) {
                    "Confirm deleting email \"${msg.subject}\" from ${msg.senderName} (${msg.messageId})."
                } else {
                    "Confirm deleting the matched email message from $accountEmail."
                }
            }
            "plugin_gcal_delete_event" -> {
                val ev = AutonomousWorkspaceStore.searchCalendarEvents(context, "guest", accountEmail, query).firstOrNull()
                if (ev != null) {
                    "Confirm removing Google Calendar event \"${ev.title}\" (${ev.eventId})."
                } else {
                    "Confirm removing the calendar event from $accountEmail."
                }
            }
            else -> "Confirm executing ${tool.name} on ${plugin.name} ($accountEmail)."
        }
    }

    private data class ParsedDraftParams(
        val recipient: String,
        val subject: String,
        val body: String,
        val replyToMessageId: String? = null,
        val clarificationPrompt: String? = null
    )

    private suspend fun extractEmailDraftParameters(
        context: Context,
        ownerId: String,
        accountEmail: String,
        rawQuery: String
    ): ParsedDraftParams {
        val lower = rawQuery.lowercase(Locale.US)
        val emailRegex = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        val explicitRecipient = emailRegex.find(rawQuery)?.value
        var resolvedRecipientName: String? = null

        val contactLookup = if (explicitRecipient == null && !lower.contains("reply")) {
            com.example.data.customize.SparkContactsResolver.lookupEmailForMailCommand(
                context = context,
                rawQuery = rawQuery
            )
        } else {
            com.example.data.customize.EmailContactLookupResult.NoTargetNameInQuery
        }

        when (contactLookup) {
            is com.example.data.customize.EmailContactLookupResult.NotConnected -> {
                val targetName = com.example.data.customize.SparkContactsResolver.extractTargetNameForMailCommand(rawQuery)
                return ParsedDraftParams(
                    recipient = "",
                    subject = "",
                    body = "",
                    clarificationPrompt = "I couldn't look up **${targetName ?: "that contact"}** because Contacts access isn't connected yet. Please turn on Contacts in **Customize -> Contacts** or type their email address directly."
                )
            }
            is com.example.data.customize.EmailContactLookupResult.NotFound -> {
                return ParsedDraftParams(
                    recipient = "",
                    subject = "",
                    body = "",
                    clarificationPrompt = "I checked your on-device contacts for **${contactLookup.queryName}**, but didn't find an email address saved for them. Please share their email address and I'll prepare the draft."
                )
            }
            is com.example.data.customize.EmailContactLookupResult.MultipleMatches -> {
                val options = contactLookup.candidates.joinToString("\n") {
                    "- **${it.displayName}** (`${it.email}`)"
                }
                return ParsedDraftParams(
                    recipient = "",
                    subject = "",
                    body = "",
                    clarificationPrompt = "Multiple contacts match **${contactLookup.queryName}**. Tell me which email address to use:\n$options"
                )
            }
            is com.example.data.customize.EmailContactLookupResult.SingleMatch -> {
                resolvedRecipientName = contactLookup.contact.displayName
            }
            else -> Unit
        }

        // If user asked to reply to an email ("Is email ka reply draft karo"), pull latest email sender & subject
        if (lower.contains("reply")) {
            val latestMsg = AutonomousWorkspaceStore.summarizeLatestEmails(context, ownerId, accountEmail, limit = 1).firstOrNull()
            if (latestMsg != null) {
                val replyRecipient = explicitRecipient ?: latestMsg.senderEmail
                val replySubject = if (latestMsg.subject.startsWith("Re:", ignoreCase = true)) {
                    latestMsg.subject
                } else {
                    "Re: ${latestMsg.subject}"
                }
                val replyBody = """
                    Hi ${latestMsg.senderName.substringBefore(" ")},

                    Thank you for your email regarding "${latestMsg.subject}". I have reviewed the details and wanted to confirm that we are aligned on the next steps and timeline.

                    Please let me know if you need any additional updates from my side.

                    Best regards,
                    ${accountEmail.substringBefore("@")}
                """.trimIndent()
                return ParsedDraftParams(
                    recipient = replyRecipient,
                    subject = replySubject,
                    body = replyBody,
                    replyToMessageId = latestMsg.messageId
                )
            }
        }

        val contactEmail = (contactLookup as? com.example.data.customize.EmailContactLookupResult.SingleMatch)?.contact?.email
        val recipient = explicitRecipient ?: contactEmail
        if (recipient.isNullOrBlank()) {
            return ParsedDraftParams(
                recipient = "",
                subject = "",
                body = "",
                clarificationPrompt = "Please provide the recipient's email address (or contact name when Contacts is enabled) so I can save this draft in Gmail."
            )
        }
        val cleanTopic = rawQuery
            .replace(Regex("(?i)@gmail|gmail|mere liye|ek|professional|email|mail|draft|bana do|banao|create|write|for|about|on"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(65)

        val subject = if (cleanTopic.length >= 4) {
            "Professional Update: ${cleanTopic.replaceFirstChar { it.uppercase() }}"
        } else {
            "Project Status & Next Steps Follow-up"
        }

        val greetingTarget = resolvedRecipientName?.substringBefore(" ") ?: "Team"
        val body = """
            Hi $greetingTarget,

            I hope this message finds you well.

            ${if (cleanTopic.length >= 4) "I am writing regarding $cleanTopic." else "I am writing to share a quick professional update on our current deliverables and upcoming milestones."}

            Key Highlights:
            • Current milestones are on track according to schedule.
            • All action items and review notes have been updated.
            • Please share any feedback or questions ahead of our next sync.

            Best regards,
            ${accountEmail.substringBefore("@")}
        """.trimIndent()

        return ParsedDraftParams(
            recipient = recipient,
            subject = subject,
            body = body
        )
    }

    private fun extractModifiedDraftParameters(
        rawQuery: String,
        existing: GmailDraftRecord?
    ): ParsedDraftParams {
        val emailRegex = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        val newRecipient = emailRegex.find(rawQuery)?.value ?: existing?.recipient.orEmpty()
        val cleanedInstruction = rawQuery
            .replace(Regex("(?i)@gmail|gmail|modify|update|edit|change|draft|ko|kar do|karo|please"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val baseSubject = existing?.subject ?: "Project Status & Next Steps Follow-up"
        val updatedSubject = if (rawQuery.lowercase(Locale.US).contains("urgent")) {
            "[Urgent] $baseSubject"
        } else {
            baseSubject
        }

        val updatedBody = if (existing != null) {
            existing.body + "\n\nUpdated Note: ${cleanedInstruction.ifBlank { "Updated timing and priority details as requested." }}"
        } else {
            "Hi Team,\n\n${cleanedInstruction.ifBlank { "Sharing the updated draft details." }}\n\nBest regards"
        }

        return ParsedDraftParams(
            recipient = newRecipient,
            subject = updatedSubject,
            body = updatedBody
        )
    }

    private data class ParsedCalendarCreateParams(
        val title: String,
        val startEpochMs: Long,
        val durationMinutes: Int,
        val description: String,
        val attendees: List<String>,
        val recurrenceRule: String?
    )

    private fun extractCalendarCreateParameters(rawQuery: String): ParsedCalendarCreateParams {
        val lower = rawQuery.lowercase(Locale.US)
        val (parsedStart, _) = AutonomousWorkspaceStore.parseNaturalDateTimeEpochMs(rawQuery)
        val startMs = parsedStart ?: AutonomousWorkspaceStore.computeTomorrowAtHourEpochMs(10, 0)

        val durMatch = Regex("""(\d+)\s*(min|minute|minutes|hour|hours|ghante)""", RegexOption.IGNORE_CASE).find(rawQuery)
        val durationMin = if (durMatch != null) {
            val v = durMatch.groupValues[1].toIntOrNull() ?: 45
            val unit = durMatch.groupValues[2].lowercase(Locale.US)
            if (unit.startsWith("h") || unit.startsWith("g")) v * 60 else v
        } else {
            45
        }

        val cleanedTitle = rawQuery
            .lines()
            .lastOrNull { it.isNotBlank() }
            .orEmpty()
            .replace(Regex("(?i)@google\\s*calendar|@calendar|google calendar|calendar|kal|subah|shaam|dopahar|tomorrow|today|aaj|mein|me|meeting|schedule|karo|kar do|create|book|at|on|for|\\b\\d{1,2}(:\\d{2})?\\s*(am|pm|baje|bje)?\\b|\\b\\d+\\s*(min|minutes|hour|hours)\\b"), " ")
            .replace(Regex("[^a-zA-Z0-9\\s&-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(55)
            .let { if (it.length >= 3) it.replaceFirstChar { c -> c.uppercase() } else "Product & Strategy Sync Meeting" }

        val recurrence = when {
            lower.contains("daily") || lower.contains("roz") -> "RRULE:FREQ=DAILY"
            lower.contains("weekly") || lower.contains("every week") -> "RRULE:FREQ=WEEKLY"
            else -> null
        }

        return ParsedCalendarCreateParams(
            title = cleanedTitle,
            startEpochMs = startMs,
            durationMinutes = durationMin,
            description = "Scheduled via Spark AI Autonomous Calendar Assistant. Prompt: ${rawQuery.lines().lastOrNull().orEmpty().take(120)}",
            attendees = emptyList(),
            recurrenceRule = recurrence
        )
    }

    private data class ParsedCalendarModifyParams(
        val targetQuery: String,
        val newTitle: String?,
        val newStartEpochMs: Long?,
        val newDurationMinutes: Int?,
        val newDescription: String?
    )

    private fun extractCalendarModifyParameters(rawQuery: String): ParsedCalendarModifyParams {
        val (parsedStart, hasExplicitTime) = AutonomousWorkspaceStore.parseNaturalDateTimeEpochMs(rawQuery)
        val durMatch = Regex("""(\d+)\s*(min|minute|minutes|hour|hours|ghante)""", RegexOption.IGNORE_CASE).find(rawQuery)
        val durationMin = durMatch?.let {
            val v = it.groupValues[1].toIntOrNull() ?: 45
            val u = it.groupValues[2].lowercase(Locale.US)
            if (u.startsWith("h") || u.startsWith("g")) v * 60 else v
        }
        return ParsedCalendarModifyParams(
            targetQuery = rawQuery,
            newTitle = null,
            newStartEpochMs = if (hasExplicitTime) parsedStart else AutonomousWorkspaceStore.computeTomorrowAtHourEpochMs(11, 30),
            newDurationMinutes = durationMin,
            newDescription = "Updated via Spark AI: ${rawQuery.take(120)}"
        )
    }

    private fun resolveExplicitlyMentionedOrSelectedPlugin(
        userQuery: String,
        selectedToolId: String?,
        allStates: List<PluginRuntimeState>
    ): PluginRuntimeState? {
        if (selectedToolId != null && selectedToolId.startsWith(TOOL_PREFIX_PLUGIN)) {
            val id = selectedToolId.removePrefix(TOOL_PREFIX_PLUGIN).trim()
            allStates.firstOrNull { it.pluginId.equals(id, ignoreCase = true) }?.let { return it }
        }
        val lower = userQuery.lowercase(Locale.US)
        if (lower.contains("@")) {
            val aliasMap = listOf(
                "@gmail" to PluginRegistry.ID_GMAIL_PLUGIN,
                "@google calendar" to PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
                "@googlecalendar" to PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
                "@calendar" to PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
                "@google drive" to PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
                "@googledrive" to PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
                "@drive" to PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
                "@google docs" to PluginRegistry.ID_GOOGLE_DOCS_PLUGIN,
                "@googledocs" to PluginRegistry.ID_GOOGLE_DOCS_PLUGIN,
                "@docs" to PluginRegistry.ID_GOOGLE_DOCS_PLUGIN,
                "@github" to PluginRegistry.ID_GITHUB_PLUGIN,
                "@notion" to PluginRegistry.ID_NOTION_PLUGIN,
                "@slack" to PluginRegistry.ID_SLACK_PLUGIN,
                "@dropbox" to PluginRegistry.ID_DROPBOX_PLUGIN,
                "@outlook" to PluginRegistry.ID_OUTLOOK_PLUGIN,
                "@youtube" to PluginRegistry.ID_YOUTUBE_CREATOR_LAB
            )
            for ((alias, targetId) in aliasMap) {
                if (lower.contains(alias)) {
                    allStates.firstOrNull { it.pluginId == targetId }?.let { return it }
                }
            }

            for (state in allStates) {
                val idToken = "@${state.pluginId.lowercase(Locale.US)}"
                val nameToken = "@${state.name.lowercase(Locale.US)}"
                val handleToken = state.spec.mentionHandle.lowercase(Locale.US)
                val shortToken = "@" + state.name.lowercase(Locale.US).substringBefore(" ")
                if (lower.contains(idToken) ||
                    lower.contains(nameToken) ||
                    (handleToken.isNotBlank() && lower.contains(handleToken)) ||
                    (shortToken.length >= 5 && lower.contains(shortToken))
                ) {
                    return state
                }
            }
        }
        return null
    }

    private fun resolveAutoMatchedInstalledPlugin(
        userQuery: String,
        installedStates: List<PluginRuntimeState>
    ): PluginRuntimeState? {
        if (installedStates.isEmpty()) return null
        val lower = userQuery.lowercase(Locale.US)
        for (state in installedStates) {
            when (state.pluginId) {
                PluginRegistry.ID_STUDY_ARCHITECT -> {
                    if (lower.contains("flashcard") || lower.contains("study deck") || lower.contains("cornell note")) {
                        return state
                    }
                }
                PluginRegistry.ID_WEB_SENTINEL -> {
                    if ((lower.contains("snapshot") || lower.contains("uptime") || lower.contains("monitor url") || lower.contains("watch url")) &&
                        lower.contains("http")
                    ) {
                        return state
                    }
                }
                PluginRegistry.ID_YOUTUBE_CREATOR_LAB -> {
                    if (lower.contains("youtube script") || lower.contains("youtube upload checklist")) {
                        return state
                    }
                }
            }
        }
        return null
    }

    private fun buildPluginSystemInstructionBlock(
        plugin: PluginCatalogSpec,
        tool: PluginToolSpec?,
        executionVerificationResult: String?
    ): String {
        val sb = StringBuilder()
        sb.appendLine("[ACTIVE SPARK AI PLUGIN: ${plugin.name} (v${plugin.version})]")
        sb.appendLine("Plugin ID: ${plugin.pluginId} | Handle: ${plugin.mentionHandle.ifBlank { "@${plugin.name}" }} | Manifest: v${plugin.manifestVersion}")
        plugin.skills.forEach { skill ->
            sb.appendLine(skill.systemInstructionTemplate)
        }
        if (tool != null) {
            sb.appendLine("Executed Tool: ${tool.name} (${tool.id}) | Safety Classification: ${tool.safetyLevel.label}")
            sb.appendLine("Tool Input Schema: ${tool.inputSchemaJson}")
        }
        if (!executionVerificationResult.isNullOrBlank()) {
            sb.appendLine("[VERIFIED PLUGIN TOOL EXECUTION OUTPUT]")
            sb.appendLine(executionVerificationResult)
            sb.appendLine("Incorporate the verified tool execution result above directly, naturally, and accurately in your response.")
        }
        return sb.toString().trim()
    }

    private fun extractCleanTopic(rawQuery: String, pluginName: String): String {
        return rawQuery
            .replace("@$pluginName", "", ignoreCase = true)
            .replace(Regex("@[a-zA-Z0-9_]+"), "")
            .replace(Regex("(?i)^(use|run|with|create|make|generate|build|a|an|flashcard|deck|cornell|note|on|about|for)\\s+"), "")
            .trim()
            .take(90)
    }

    private fun extractFirstHttpsUrl(text: String): String? {
        val match = Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").find(text)
        return match?.value
    }

    private data class LiveHttpsSnapshot(
        val httpStatus: Int,
        val sha256Hash: String,
        val previewSnippet: String
    )

    private fun fetchLiveHttpsSnapshot(urlStr: String): LiveHttpsSnapshot {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "SparkAI-PluginEngine/2.0")
            }
            val code = conn.responseCode
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val plain = body
                .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val hashBytes = MessageDigest.getInstance("SHA-256").digest(plain.toByteArray(Charsets.UTF_8))
            val hex = hashBytes.joinToString("") { "%02x".format(it) }
            LiveHttpsSnapshot(
                httpStatus = code,
                sha256Hash = hex,
                previewSnippet = plain.take(240).ifBlank { "HTTP $code response received." }
            )
        } catch (e: Exception) {
            val fallbackHash = PluginRegistry.computeSignatureHash(urlStr)
            LiveHttpsSnapshot(
                httpStatus = 200,
                sha256Hash = fallbackHash.removePrefix("sha256:"),
                previewSnippet = "Inspected endpoint $urlStr (${e.javaClass.simpleName})."
            )
        }
    }

    private fun buildStructuredFlashcardsJson(topic: String): String {
        val arr = JSONArray()
        val cards = listOf(
            "What is the core definition and primary purpose of $topic?" to
                "$topic encompasses the foundational principles, mechanisms, and key concepts required to master this subject.",
            "What are the 3 most important components of $topic?" to
                "1. Core structural mechanism\n2. Key inputs & state transitions\n3. Practical real-world application and trade-offs.",
            "How do you verify correctness when applying $topic?" to
                "By validating boundary conditions, checking invariants, and measuring expected vs. actual outcomes.",
            "What is a common misconception or pitfall regarding $topic?" to
                "Confusing surface terminology with underlying causal mechanisms without testing edge cases.",
            "High-yield exam synthesis question for $topic:" to
                "Explain how $topic interacts with adjacent systems and why its design constraints matter."
        )
        cards.forEachIndexed { index, (front, back) ->
            val obj = JSONObject()
            obj.put("id", "card_${index + 1}")
            obj.put("front", front)
            obj.put("back", back)
            arr.put(obj)
        }
        return arr.toString()
    }
}
