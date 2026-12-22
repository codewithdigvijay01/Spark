package com.example.data.automations

import android.content.Context
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.plugins.AutonomousWorkspaceStore
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.PluginOAuthManager
import com.example.data.plugins.PluginRegistry
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.NotificationPreferencesSpec
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.TaskActionPlan
import com.example.data.schedule.WorkflowStepSpec
import com.example.data.workspace.ActionApprovalManager
import com.example.data.workspace.PendingActionApproval
import com.example.data.workspace.SensitiveActionType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Only genuinely supported trigger types in Spark AI.
 */
enum class AutomationTriggerType(val label: String, val subtitle: String) {
    MANUAL("Manual Run", "Run on demand from Automations or Chat"),
    DAILY_SCHEDULE("Daily Schedule", "Runs every day at a chosen time"),
    WEEKLY_SCHEDULE("Weekly Schedule", "Runs on selected days of the week"),
    GMAIL_UNREAD_CHECK("Gmail Inbox Check", "Checks connected Gmail for unread/important mail"),
    CALENDAR_AGENDA_CHECK("Calendar Agenda Check", "Reviews upcoming events on connected Google Calendar")
}

/**
 * Only genuinely supported action types in Spark AI.
 */
enum class AutomationActionType(
    val label: String,
    val requiresApproval: Boolean,
    val defaultService: String
) {
    AI_SUMMARY_NOTIFICATION("Summarize & Notify", false, "Spark AI"),
    PREPARE_GMAIL_DRAFT("Prepare Gmail Draft", false, "Gmail"),
    SEND_GMAIL_WITH_APPROVAL("Send Email (Requires Approval)", true, "Gmail"),
    CREATE_CALENDAR_EVENT_WITH_APPROVAL("Create Calendar Event (Requires Approval)", true, "Google Calendar"),
    GENERATE_PROJECT_REPORT("Generate Project Report", false, "Spark Projects"),
    CREATE_LOCAL_REMINDER("Create Device Reminder", false, "Spark Schedule")
}

enum class AutomationRunStatus(val label: String) {
    COMPLETED("Completed"),
    AWAITING_APPROVAL("Awaiting Approval"),
    RECONNECT_REQUIRED("Needs Connection"),
    FAILED("Failed")
}

data class SparkAutomation(
    val id: String = "auto_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val name: String,
    val description: String,
    val triggerType: AutomationTriggerType,
    val triggerSummary: String,
    val triggerHour: Int = 9,
    val triggerMinute: Int = 0,
    val conditionSummary: String = "",
    val aiProcessingPrompt: String,
    val actionType: AutomationActionType,
    val actionTarget: String = "", // recipient email or project name
    val requiredPluginIds: List<String> = emptyList(),
    val isActive: Boolean = true,
    val linkedScheduleTaskId: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastRunAtMillis: Long = 0L,
    val lastRunStatus: AutomationRunStatus? = null,
    val lastResultSummary: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("description", description)
        put("triggerType", triggerType.name)
        put("triggerSummary", triggerSummary)
        put("triggerHour", triggerHour)
        put("triggerMinute", triggerMinute)
        put("conditionSummary", conditionSummary)
        put("aiProcessingPrompt", aiProcessingPrompt)
        put("actionType", actionType.name)
        put("actionTarget", actionTarget)
        put("requiredPluginIds", JSONArray(requiredPluginIds))
        put("isActive", isActive)
        put("linkedScheduleTaskId", linkedScheduleTaskId)
        put("createdAtMillis", createdAtMillis)
        put("lastRunAtMillis", lastRunAtMillis)
        put("lastRunStatus", lastRunStatus?.name ?: "")
        put("lastResultSummary", lastResultSummary)
    }

    companion object {
        fun fromJson(obj: JSONObject): SparkAutomation? = runCatching {
            val pluginsArr = obj.optJSONArray("requiredPluginIds") ?: JSONArray()
            val plugins = buildList {
                for (i in 0 until pluginsArr.length()) {
                    val v = pluginsArr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
            SparkAutomation(
                id = obj.optString("id").ifBlank { "auto_${UUID.randomUUID().toString().take(8)}" },
                name = obj.optString("name", "Automation"),
                description = obj.optString("description", ""),
                triggerType = runCatching { AutomationTriggerType.valueOf(obj.optString("triggerType")) }
                    .getOrDefault(AutomationTriggerType.MANUAL),
                triggerSummary = obj.optString("triggerSummary", "Manual run"),
                triggerHour = obj.optInt("triggerHour", 9),
                triggerMinute = obj.optInt("triggerMinute", 0),
                conditionSummary = obj.optString("conditionSummary", ""),
                aiProcessingPrompt = obj.optString("aiProcessingPrompt", ""),
                actionType = runCatching { AutomationActionType.valueOf(obj.optString("actionType")) }
                    .getOrDefault(AutomationActionType.AI_SUMMARY_NOTIFICATION),
                actionTarget = obj.optString("actionTarget", ""),
                requiredPluginIds = plugins,
                isActive = obj.optBoolean("isActive", true),
                linkedScheduleTaskId = obj.optString("linkedScheduleTaskId", ""),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                lastRunAtMillis = obj.optLong("lastRunAtMillis", 0L),
                lastRunStatus = obj.optString("lastRunStatus").takeIf { it.isNotBlank() }?.let {
                    runCatching { AutomationRunStatus.valueOf(it) }.getOrNull()
                },
                lastResultSummary = obj.optString("lastResultSummary", "")
            )
        }.getOrNull()
    }
}

data class LiveAutomationExecution(
    val automationId: String,
    val automationName: String,
    val currentStepIndex: Int,
    val totalSteps: Int,
    val stageLabel: String,
    val logs: List<String> = emptyList(),
    val startedAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isCanceling: Boolean = false
) {
    val stepText: String
        get() = if (totalSteps > 0 && currentStepIndex > 0) {
            "Step $currentStepIndex of $totalSteps"
        } else {
            "In progress"
        }
}

data class SidebarAutomationSummary(
    val runningCount: Int,
    val activeCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
    val awaitingApprovalCount: Int,
    val badgeText: String?
)

/**
 * Part 8 — Genuinely calculated Automation Health Score.
 * Based strictly on real executed runs (never fabricated when evaluatedExecutions == 0,
 * and never hides failed or reconnect-required runs).
 */
data class AutomationHealthReport(
    val scorePercent: Int?, // null when evaluatedExecutions == 0
    val statusLabel: String,
    val evaluatedExecutions: Int,
    val successfulRuns: Int,
    val failedRuns: Int,
    val reconnectRequiredRuns: Int,
    val recentReliabilityPercent: Int?,
    val activeAutomationsCount: Int,
    val latestErrorSummary: String?
)

data class AutomationRunRecord(
    val runId: String = "arun_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val automationId: String,
    val automationName: String,
    val triggerSummary: String,
    val actionLabel: String,
    val pluginSummary: String,
    val status: AutomationRunStatus,
    val resultSummary: String,
    val errorDetails: String = "",
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val canSafeRetry: Boolean = false,
    val executionLogs: List<String> = emptyList(),
    val dismissedFromInbox: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("runId", runId)
        put("automationId", automationId)
        put("automationName", automationName)
        put("triggerSummary", triggerSummary)
        put("actionLabel", actionLabel)
        put("pluginSummary", pluginSummary)
        put("status", status.name)
        put("resultSummary", resultSummary)
        put("errorDetails", errorDetails)
        put("startedAtMillis", startedAtMillis)
        put("completedAtMillis", completedAtMillis)
        put("canSafeRetry", canSafeRetry)
        put("executionLogs", JSONArray(executionLogs))
        put("dismissedFromInbox", dismissedFromInbox)
    }

    companion object {
        fun fromJson(obj: JSONObject): AutomationRunRecord? = runCatching {
            val logsArr = obj.optJSONArray("executionLogs") ?: JSONArray()
            val logs = buildList {
                for (i in 0 until logsArr.length()) {
                    val line = logsArr.optString(i)
                    if (line.isNotBlank()) add(line)
                }
            }
            AutomationRunRecord(
                runId = obj.optString("runId"),
                automationId = obj.optString("automationId"),
                automationName = obj.optString("automationName"),
                triggerSummary = obj.optString("triggerSummary"),
                actionLabel = obj.optString("actionLabel"),
                pluginSummary = obj.optString("pluginSummary"),
                status = runCatching { AutomationRunStatus.valueOf(obj.optString("status")) }
                    .getOrDefault(AutomationRunStatus.COMPLETED),
                resultSummary = obj.optString("resultSummary"),
                errorDetails = obj.optString("errorDetails"),
                startedAtMillis = obj.optLong("startedAtMillis"),
                completedAtMillis = obj.optLong("completedAtMillis"),
                canSafeRetry = obj.optBoolean("canSafeRetry", false),
                executionLogs = logs,
                dismissedFromInbox = obj.optBoolean("dismissedFromInbox", false)
            )
        }.getOrNull()
    }
}

/**
 * Spark Automations Engine:
 * TRIGGER -> CONDITION -> AI PROCESSING -> ACTION -> RESULT
 *
 * Persists locally (SharedPreferences JSON) and syncs to Firestore for signed-in users.
 * Executes real Gemini synthesis, real Gmail/Calendar API reads (when connected),
 * and routes all sensitive external writes through [ActionApprovalManager].
 */
object SparkAutomationsEngine {

    private const val PREFS_NAME = "spark_automations_v1"
    private const val KEY_AUTOMATIONS = "automations_json"
    private const val KEY_HISTORY = "automation_runs_json"
    private const val MAX_HISTORY = 120

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _automations = MutableStateFlow<List<SparkAutomation>>(emptyList())
    val automations: StateFlow<List<SparkAutomation>> = _automations.asStateFlow()

    private val _runHistory = MutableStateFlow<List<AutomationRunRecord>>(emptyList())
    val runHistory: StateFlow<List<AutomationRunRecord>> = _runHistory.asStateFlow()

    private val _runningAutomationIds = MutableStateFlow<Set<String>>(emptySet())
    val runningAutomationIds: StateFlow<Set<String>> = _runningAutomationIds.asStateFlow()

    private val _liveExecutions = MutableStateFlow<Map<String, LiveAutomationExecution>>(emptyMap())
    val liveExecutions: StateFlow<Map<String, LiveAutomationExecution>> = _liveExecutions.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var initialized = false

    fun buildSidebarSummary(
        automations: List<SparkAutomation> = _automations.value,
        runningIds: Set<String> = _runningAutomationIds.value,
        pendingApprovals: List<PendingActionApproval> = ActionApprovalManager.approvals.value
    ): SidebarAutomationSummary {
        val running = runningIds.size
        val active = automations.count { it.isActive }
        val paused = automations.count { !it.isActive }
        val failed = automations.count { it.lastRunStatus == AutomationRunStatus.FAILED }
        val awaitingApproval = pendingApprovals.count {
            it.status == com.example.data.workspace.ApprovalDecisionStatus.PENDING &&
                it.sourceKind.equals("Automation", ignoreCase = true)
        }
        val badge = when {
            running > 0 -> "$running Running"
            awaitingApproval > 0 -> "$awaitingApproval Needs Approval"
            failed > 0 -> "$failed Failed"
            active > 0 -> "$active Active"
            paused > 0 -> "$paused Paused"
            else -> null
        }
        return SidebarAutomationSummary(
            runningCount = running,
            activeCount = active,
            pausedCount = paused,
            failedCount = failed,
            awaitingApprovalCount = awaitingApproval,
            badgeText = badge
        )
    }

    fun launchAutomationAsync(context: Context, automation: SparkAutomation): Job {
        ensureInitialized(context)
        activeJobs[automation.id]?.cancel()
        val job = ioScope.launch {
            runAutomationNow(context, automation)
        }
        activeJobs[automation.id] = job
        return job
    }

    suspend fun pauseAutomation(context: Context, automationId: String): Boolean {
        ensureInitialized(context)
        val target = _automations.value.firstOrNull { it.id == automationId } ?: return false
        if (!target.isActive) return true
        saveAutomation(context, target.copy(isActive = false))
        return true
    }

    suspend fun resumeAutomation(context: Context, automationId: String): Boolean {
        ensureInitialized(context)
        val target = _automations.value.firstOrNull { it.id == automationId } ?: return false
        if (target.isActive) return true
        saveAutomation(context, target.copy(isActive = true))
        return true
    }

    suspend fun cancelRunningAutomation(context: Context, automationId: String): Boolean {
        ensureInitialized(context)
        val existing = _liveExecutions.value[automationId]
        val job = activeJobs.remove(automationId)
        if (existing == null && job == null && automationId !in _runningAutomationIds.value) {
            return false
        }
        if (existing != null) {
            _liveExecutions.value = _liveExecutions.value + (
                automationId to existing.copy(
                    stageLabel = "Canceling...",
                    updatedAtMillis = System.currentTimeMillis(),
                    isCanceling = true,
                    logs = existing.logs + "Cancel requested by user"
                )
            )
        }
        job?.cancel(CancellationException("Cancelled by user"))
        _runningAutomationIds.value = _runningAutomationIds.value - automationId
        _liveExecutions.value = _liveExecutions.value - automationId
        val automation = _automations.value.firstOrNull { it.id == automationId }
        if (automation != null && existing != null) {
            recordOutcome(
                context = context.applicationContext,
                automation = automation,
                pluginLabel = automation.requiredPluginIds.ifEmpty { listOf("Spark AI") }.joinToString(", "),
                status = AutomationRunStatus.FAILED,
                resultSummary = "Cancelled by user during ${existing.stageLabel}.",
                errorDetails = "Cancelled by user",
                startedAt = existing.startedAtMillis,
                canSafeRetry = true,
                executionLogs = existing.logs + "Cancelled by user"
            )
        }
        return true
    }

    suspend fun retryAutomation(context: Context, automationId: String): AutomationRunRecord? {
        ensureInitialized(context)
        val target = _automations.value.firstOrNull { it.id == automationId } ?: return null
        return runAutomationNow(context, target)
    }

    fun dismissRunFromInbox(context: Context, runId: String) {
        ensureInitialized(context)
        val updated = _runHistory.value.map { rec ->
            if (rec.runId == runId) rec.copy(dismissedFromInbox = true) else rec
        }
        _runHistory.value = updated
        persistHistoryLocal(context.applicationContext, updated)
    }

    internal fun setLiveExecutionForTest(execution: LiveAutomationExecution?) {
        if (execution == null) {
            _liveExecutions.value = emptyMap()
            _runningAutomationIds.value = emptySet()
        } else {
            _liveExecutions.value = _liveExecutions.value + (execution.automationId to execution)
            _runningAutomationIds.value = _runningAutomationIds.value + execution.automationId
        }
    }

    internal fun clearStateForTest(context: Context) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _automations.value = emptyList()
        _runHistory.value = emptyList()
        _runningAutomationIds.value = emptySet()
        _liveExecutions.value = emptyMap()
        initialized = false
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            _automations.value = loadAutomationsLocal(appCtx)
            _runHistory.value = loadHistoryLocal(appCtx)
            initialized = true
        }
    }

    /**
     * Parses an English or Hindi/Hinglish natural-language automation command into a clean [SparkAutomation] draft.
     */
    fun parseNaturalLanguageAutomation(prompt: String): SparkAutomation {
        val raw = prompt.trim()
        val lower = raw.lowercase(Locale.US)

        val usesGmail = lower.contains("gmail") || lower.contains("email") || lower.contains("mail") || lower.contains("inbox")
        val usesCalendar = lower.contains("calendar") || lower.contains("meeting") || lower.contains("agenda") || lower.contains("schedule")
        val isDaily = lower.contains("daily") || lower.contains("every day") || lower.contains("every morning") ||
            lower.contains("roz") || lower.contains("har din") || lower.contains("subah")
        val isWeekly = lower.contains("weekly") || lower.contains("every sunday") || lower.contains("every monday") ||
            lower.contains("har sunday") || lower.contains("har monday") || lower.contains("har hafte")

        val hour = extractHour(lower) ?: if (lower.contains("evening") || lower.contains("shaam") || lower.contains("night") || lower.contains("raat")) 20 else 9
        val minute = extractMinute(lower) ?: 0
        val timeFormatted = formatHourMinute(hour, minute)

        val triggerType = when {
            usesGmail && !isDaily && !isWeekly -> AutomationTriggerType.GMAIL_UNREAD_CHECK
            usesCalendar && !isDaily && !isWeekly -> AutomationTriggerType.CALENDAR_AGENDA_CHECK
            isWeekly -> AutomationTriggerType.WEEKLY_SCHEDULE
            isDaily -> AutomationTriggerType.DAILY_SCHEDULE
            else -> AutomationTriggerType.MANUAL
        }

        val triggerSummary = when (triggerType) {
            AutomationTriggerType.DAILY_SCHEDULE -> "Every day at $timeFormatted"
            AutomationTriggerType.WEEKLY_SCHEDULE -> "Every week at $timeFormatted"
            AutomationTriggerType.GMAIL_UNREAD_CHECK -> "When checking unread Gmail messages"
            AutomationTriggerType.CALENDAR_AGENDA_CHECK -> "When checking upcoming Calendar events"
            AutomationTriggerType.MANUAL -> "Manual trigger"
        }

        val actionType = when {
            usesGmail && (lower.contains("send ") || lower.contains("bhej")) -> AutomationActionType.SEND_GMAIL_WITH_APPROVAL
            usesGmail && lower.contains("draft") -> AutomationActionType.PREPARE_GMAIL_DRAFT
            usesCalendar && (lower.contains("create") || lower.contains("add event") || lower.contains("book")) ->
                AutomationActionType.CREATE_CALENDAR_EVENT_WITH_APPROVAL
            lower.contains("project") || lower.contains("report") -> AutomationActionType.GENERATE_PROJECT_REPORT
            lower.contains("remind") || lower.contains("yaad") -> AutomationActionType.CREATE_LOCAL_REMINDER
            else -> AutomationActionType.AI_SUMMARY_NOTIFICATION
        }

        val requiredPlugins = buildList {
            if (usesGmail) add(PluginRegistry.ID_GMAIL_PLUGIN)
            if (usesCalendar) add(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
        }

        val emailMatch = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""").find(raw)?.value.orEmpty()

        val cleanName = raw
            .replace(Regex("^(every day|daily|roz|har din|every morning|har sunday|har monday|please|mujhe)\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            .take(54)
            .ifBlank { "Custom Spark Automation" }

        val condition = when {
            lower.contains("unread") || lower.contains("important") -> "Only if unread or important items exist"
            lower.contains("if ") || lower.contains("agar ") -> "Run when specified condition matches"
            else -> "Always run when triggered"
        }

        return SparkAutomation(
            name = cleanName,
            description = raw,
            triggerType = triggerType,
            triggerSummary = triggerSummary,
            triggerHour = hour,
            triggerMinute = minute,
            conditionSummary = condition,
            aiProcessingPrompt = raw,
            actionType = actionType,
            actionTarget = emailMatch,
            requiredPluginIds = requiredPlugins,
            isActive = true
        )
    }

    suspend fun saveAutomation(context: Context, automation: SparkAutomation): SparkAutomation {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val existingIdx = _automations.value.indexOfFirst { it.id == automation.id }
        val updated = if (existingIdx >= 0) {
            _automations.value.toMutableList().apply { set(existingIdx, automation) }
        } else {
            listOf(automation) + _automations.value
        }
        _automations.value = updated
        persistAutomationsLocal(appCtx, updated)
        syncAutomationToFirestoreIfSignedIn(appCtx, automation)
        return automation
    }

    suspend fun duplicateAutomation(context: Context, automation: SparkAutomation): SparkAutomation {
        val copy = automation.copy(
            id = "auto_" + UUID.randomUUID().toString().replace("-", "").take(12),
            name = "${automation.name} (Copy)",
            createdAtMillis = System.currentTimeMillis(),
            lastRunAtMillis = 0L,
            lastRunStatus = null,
            lastResultSummary = ""
        )
        return saveAutomation(context, copy)
    }

    suspend fun toggleActive(context: Context, automationId: String, active: Boolean) {
        ensureInitialized(context)
        val target = _automations.value.firstOrNull { it.id == automationId } ?: return
        saveAutomation(context, target.copy(isActive = active))
    }

    suspend fun deleteAutomation(context: Context, automationId: String) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val updated = _automations.value.filterNot { it.id == automationId }
        _automations.value = updated
        persistAutomationsLocal(appCtx, updated)
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (user != null && !user.isAnonymous) {
            ioScope.launch {
                runCatching {
                    Firebase.firestore(appCtx.getString(com.example.R.string.firestore_database_id)).collection("users").document(user.uid)
                        .collection("automations").document(automationId).delete()
                }
            }
        }
    }

    /**
     * Executes a Spark Automation end-to-end:
     * 1. Validates connected plugins (never fakes connected data).
     * 2. Gathers live data from Gmail / Calendar when connected.
     * 3. Runs Gemini AI synthesis.
     * 4. Performs safe action OR queues sensitive external action in [ActionApprovalManager].
     */
    suspend fun runAutomationNow(
        context: Context,
        automation: SparkAutomation
    ): AutomationRunRecord = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        ActionApprovalManager.ensureInitialized(context)
        val appCtx = context.applicationContext
        val startedAt = System.currentTimeMillis()
        val runLogs = mutableListOf<String>()
        fun emitStage(stepIndex: Int, stageLabel: String, logDetail: String) {
            val now = System.currentTimeMillis()
            runLogs += "Step $stepIndex/3 · $logDetail"
            _liveExecutions.value = _liveExecutions.value + (
                automation.id to LiveAutomationExecution(
                    automationId = automation.id,
                    automationName = automation.name,
                    currentStepIndex = stepIndex,
                    totalSteps = 3,
                    stageLabel = stageLabel,
                    logs = runLogs.toList(),
                    startedAtMillis = startedAt,
                    updatedAtMillis = now
                )
            )
        }
        _runningAutomationIds.value = _runningAutomationIds.value + automation.id
        emitStage(1, "Checking connections & context", "Validating required plugins and workspace context")

        val pluginLabel = if (automation.requiredPluginIds.isEmpty()) {
            "Spark AI"
        } else {
            automation.requiredPluginIds.joinToString(", ") { id ->
                when (id) {
                    PluginRegistry.ID_GMAIL_PLUGIN -> "Gmail"
                    PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> "Google Calendar"
                    PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> "Google Drive"
                    else -> id
                }
            }
        }

        try {
            // Step 1: Validate required plugin connections
            val ownerId = currentOwnerId()
            val gatheredContext = StringBuilder()

            if (PluginRegistry.ID_GMAIL_PLUGIN in automation.requiredPluginIds) {
                if (!GooglePluginAuthManager.isConnectedAndFresh(PluginRegistry.ID_GMAIL_PLUGIN)) {
                    runLogs += "Gmail plugin not connected or authorization expired"
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.RECONNECT_REQUIRED,
                        resultSummary = "Gmail is not connected or its authorization expired. Connect Gmail in Plugins first.",
                        errorDetails = "Gmail connection required",
                        startedAt = startedAt,
                        canSafeRetry = false,
                        executionLogs = runLogs.toList()
                    )
                }
                val accountEmail = PluginOAuthManager.getPrimaryAccountForIntegration(
                    appCtx, IntegrationRegistry.ID_GMAIL
                )?.accountEmail.orEmpty()
                val messages = AutonomousWorkspaceStore.summarizeLatestEmails(
                    context = appCtx,
                    ownerId = ownerId,
                    accountEmail = accountEmail,
                    limit = 5
                )
                if (messages.isEmpty()) {
                    gatheredContext.appendLine("Connected Gmail ($accountEmail): No recent inbox messages found.")
                } else {
                    gatheredContext.appendLine("Connected Gmail ($accountEmail) recent messages (${messages.size}):")
                    messages.forEach { msg ->
                        val senderLabel = msg.senderName.ifBlank { msg.senderEmail }
                        gatheredContext.appendLine("- From: $senderLabel | Subject: ${msg.subject} | Snippet: ${msg.snippet.take(160)}")
                    }
                }
            }

            if (PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN in automation.requiredPluginIds) {
                if (!GooglePluginAuthManager.isConnectedAndFresh(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)) {
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.RECONNECT_REQUIRED,
                        resultSummary = "Google Calendar is not connected or needs reconnection. Connect it in Plugins first.",
                        errorDetails = "Google Calendar connection required",
                        startedAt = startedAt,
                        canSafeRetry = false
                    )
                }
                val accountEmail = PluginOAuthManager.getPrimaryAccountForIntegration(
                    appCtx, IntegrationRegistry.ID_GOOGLE_CALENDAR
                )?.accountEmail.orEmpty()
                val events = AutonomousWorkspaceStore.listCalendarEvents(
                    context = appCtx,
                    ownerId = ownerId,
                    accountEmail = accountEmail
                )
                if (events.isEmpty()) {
                    gatheredContext.appendLine("Connected Google Calendar ($accountEmail): No upcoming events found.")
                } else {
                    gatheredContext.appendLine("Connected Google Calendar ($accountEmail) events (${events.size}):")
                    events.forEach { ev ->
                        gatheredContext.appendLine("- ${ev.title} (${ev.durationMinutes} min)")
                    }
                }
            }

            // Step 2: AI Processing via Gemini
            emitStage(2, "Running AI synthesis", "Processing prompt and context with Spark AI")
            val aiOutput = runAiSynthesis(
                context = appCtx,
                automation = automation,
                gatheredContext = gatheredContext.toString()
            )

            // Step 3: Action Execution (with mandatory Approval Gate for sensitive writes)
            emitStage(3, "Applying ${automation.actionType.label}", "Executing configured automation action")
            when (automation.actionType) {
                AutomationActionType.SEND_GMAIL_WITH_APPROVAL -> {
                    val recipient = automation.actionTarget.ifBlank { "Selected recipient" }
                    ActionApprovalManager.enqueueApproval(
                        context = appCtx,
                        request = PendingActionApproval(
                            ownerId = ownerId,
                            sourceKind = "Automation",
                            sourceId = automation.id,
                            sourceTitle = automation.name,
                            actionType = SensitiveActionType.SEND_EMAIL,
                            proposedActionTitle = "Send Email: ${automation.name}",
                            connectedService = "Gmail",
                            targetSummary = "Recipient: $recipient",
                            dataUsedPreview = aiOutput.take(360),
                            expectedOutcome = "Sends an email through your connected Gmail account after your approval.",
                            payloadJson = JSONObject().apply {
                                put("recipient", recipient)
                                put("subject", automation.name)
                                put("body", aiOutput)
                            }.toString()
                        )
                    )
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.AWAITING_APPROVAL,
                        resultSummary = "Prepared email content and queued for your approval in Action Approval Center.",
                        errorDetails = "",
                        startedAt = startedAt,
                        canSafeRetry = false
                    )
                }

                AutomationActionType.CREATE_CALENDAR_EVENT_WITH_APPROVAL -> {
                    ActionApprovalManager.enqueueApproval(
                        context = appCtx,
                        request = PendingActionApproval(
                            ownerId = ownerId,
                            sourceKind = "Automation",
                            sourceId = automation.id,
                            sourceTitle = automation.name,
                            actionType = SensitiveActionType.CREATE_OR_MODIFY_CALENDAR_EVENT,
                            proposedActionTitle = "Create Calendar Event: ${automation.name}",
                            connectedService = "Google Calendar",
                            targetSummary = automation.triggerSummary,
                            dataUsedPreview = aiOutput.take(360),
                            expectedOutcome = "Creates a new event on your connected Google Calendar once approved.",
                            payloadJson = JSONObject().apply {
                                put("title", automation.name)
                                put("description", aiOutput)
                            }.toString()
                        )
                    )
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.AWAITING_APPROVAL,
                        resultSummary = "Prepared calendar event details and queued for your approval in Action Approval Center.",
                        errorDetails = "",
                        startedAt = startedAt,
                        canSafeRetry = false
                    )
                }

                AutomationActionType.PREPARE_GMAIL_DRAFT -> {
                    val recipient = automation.actionTarget.trim()
                    val accountEmail = PluginOAuthManager.getPrimaryAccountForIntegration(
                        appCtx, IntegrationRegistry.ID_GMAIL
                    )?.accountEmail.orEmpty()
                    if (accountEmail.isNotBlank() && recipient.contains("@")) {
                        val draft = AutonomousWorkspaceStore.createGmailDraft(
                            context = appCtx,
                            ownerId = ownerId,
                            accountEmail = accountEmail,
                            recipient = recipient,
                            subject = automation.name,
                            body = aiOutput
                        )
                        return@withContext recordOutcome(
                            context = appCtx,
                            automation = automation,
                            pluginLabel = pluginLabel,
                            status = AutomationRunStatus.COMPLETED,
                            resultSummary = "Saved Gmail draft (${draft.draftId}) for $recipient.",
                            errorDetails = "",
                            startedAt = startedAt,
                            canSafeRetry = false
                        )
                    } else {
                        return@withContext recordOutcome(
                            context = appCtx,
                            automation = automation,
                            pluginLabel = pluginLabel,
                            status = AutomationRunStatus.COMPLETED,
                            resultSummary = aiOutput,
                            errorDetails = "",
                            startedAt = startedAt,
                            canSafeRetry = true
                        )
                    }
                }

                AutomationActionType.CREATE_LOCAL_REMINDER -> {
                    val repo = ScheduleRepository(appCtx)
                    val targetMillis = System.currentTimeMillis() + 60 * 60_000L
                    repo.createConfirmedTask(
                        ownerId = ownerId,
                        title = automation.name,
                        description = aiOutput.take(240),
                        actionPlan = TaskActionPlan(
                            objective = automation.aiProcessingPrompt,
                            primaryToolId = "device_notification",
                            steps = listOf(
                                WorkflowStepSpec(
                                    id = "step_auto_1",
                                    title = automation.name,
                                    toolId = "device_notification",
                                    inputQuery = aiOutput.take(240)
                                )
                            )
                        ),
                        scheduleType = ScheduleType.ONE_TIME,
                        scheduledAt = targetMillis,
                        timezone = ZoneId.systemDefault().id,
                        recurrence = RecurrenceSpec(RecurrenceFrequency.NONE),
                        requiredIntegrations = emptyList(),
                        notificationPreferences = NotificationPreferencesSpec()
                    )
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.COMPLETED,
                        resultSummary = "Created local reminder and generated summary:\n${aiOutput.take(280)}",
                        errorDetails = "",
                        startedAt = startedAt,
                        canSafeRetry = false
                    )
                }

                AutomationActionType.AI_SUMMARY_NOTIFICATION,
                AutomationActionType.GENERATE_PROJECT_REPORT -> {
                    return@withContext recordOutcome(
                        context = appCtx,
                        automation = automation,
                        pluginLabel = pluginLabel,
                        status = AutomationRunStatus.COMPLETED,
                        resultSummary = aiOutput,
                        errorDetails = "",
                        startedAt = startedAt,
                        canSafeRetry = true
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val safeError = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Automation failed due to an unexpected error."
            runLogs += "Error: $safeError"
            return@withContext recordOutcome(
                context = appCtx,
                automation = automation,
                pluginLabel = pluginLabel,
                status = AutomationRunStatus.FAILED,
                resultSummary = safeError,
                errorDetails = safeError,
                startedAt = startedAt,
                canSafeRetry = !automation.actionType.requiresApproval,
                executionLogs = runLogs.toList()
            )
        } finally {
            activeJobs.remove(automation.id)
            _runningAutomationIds.value = _runningAutomationIds.value - automation.id
            _liveExecutions.value = _liveExecutions.value - automation.id
        }
    }

    private suspend fun runAiSynthesis(
        context: Context,
        automation: SparkAutomation,
        gatheredContext: String
    ): String {
        if (!GeminiRestClient.isNetworkAvailable(context)) {
            throw IllegalStateException("Internet connection unavailable. Please reconnect and retry.")
        }
        val prompt = buildString {
            appendLine("Execute this Spark Automation concisely and cleanly:")
            appendLine("Automation: ${automation.name}")
            appendLine("Instruction: ${automation.aiProcessingPrompt.ifBlank { automation.description }}")
            if (automation.conditionSummary.isNotBlank()) {
                appendLine("Condition: ${automation.conditionSummary}")
            }
            if (gatheredContext.isNotBlank()) {
                appendLine("\nLive Connected Data:")
                appendLine(gatheredContext)
            }
            appendLine("\nReturn a crisp, scannable markdown summary with concrete next actions.")
        }
        val client = GeminiRestClient(context)
        val collected = StringBuilder()
        val result = withTimeoutOrNull(30_000L) {
            client.streamChat(
                historyLast20 = listOf(ConversationTurn(isUser = true, text = prompt)),
                selectedTool = null,
                webSearchEnabled = false
            ).collect { event ->
                when (event) {
                    is GeminiStreamEvent.TextChunk -> {
                        collected.clear()
                        collected.append(event.accumulatedText)
                    }
                    is GeminiStreamEvent.Completed -> {
                        if (event.fullText.isNotBlank()) {
                            collected.clear()
                            collected.append(event.fullText)
                        }
                    }
                    else -> Unit
                }
            }
            collected.toString().trim()
        }
        return result?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("AI synthesis timed out. Please try again.")
    }

    private suspend fun recordOutcome(
        context: Context,
        automation: SparkAutomation,
        pluginLabel: String,
        status: AutomationRunStatus,
        resultSummary: String,
        errorDetails: String,
        startedAt: Long,
        canSafeRetry: Boolean,
        executionLogs: List<String> = emptyList()
    ): AutomationRunRecord {
        val completedAt = System.currentTimeMillis()
        val record = AutomationRunRecord(
            automationId = automation.id,
            automationName = automation.name,
            triggerSummary = automation.triggerSummary,
            actionLabel = automation.actionType.label,
            pluginSummary = pluginLabel,
            status = status,
            resultSummary = resultSummary,
            errorDetails = errorDetails,
            startedAtMillis = startedAt,
            completedAtMillis = completedAt,
            canSafeRetry = canSafeRetry,
            executionLogs = executionLogs
        )
        val nextHistory = (listOf(record) + _runHistory.value).take(MAX_HISTORY)
        _runHistory.value = nextHistory
        persistHistoryLocal(context, nextHistory)

        val updatedAutomation = automation.copy(
            lastRunAtMillis = completedAt,
            lastRunStatus = status,
            lastResultSummary = resultSummary.take(280)
        )
        saveAutomation(context, updatedAutomation)
        return record
    }

    private fun extractHour(lower: String): Int? {
        val amPm = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""").find(lower)
        if (amPm != null) {
            val h = amPm.groupValues[1].toIntOrNull() ?: return null
            val m = amPm.groupValues[3]
            return when {
                m == "am" && h == 12 -> 0
                m == "pm" && h < 12 -> h + 12
                else -> h.coerceIn(0, 23)
            }
        }
        val baje = Regex("""\b(\d{1,2})\s*baje\b""").find(lower)
        if (baje != null) {
            val h = baje.groupValues[1].toIntOrNull() ?: return null
            val isEveningOrNight = lower.contains("shaam") || lower.contains("raat") || lower.contains("dopahar")
            return if (isEveningOrNight && h in 1..11) h + 12 else h.coerceIn(0, 23)
        }
        return null
    }

    private fun extractMinute(lower: String): Int? {
        val amPm = Regex("""\b\d{1,2}:(\d{2})\s*(?:am|pm)?\b""").find(lower)
        return amPm?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59)
    }

    private fun formatHourMinute(hour24: Int, minute: Int): String {
        val isPm = hour24 >= 12
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, if (isPm) "PM" else "AM")
    }

    private fun currentOwnerId(): String {
        return runCatching { Firebase.auth.currentUser?.uid }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: ScheduleRepository.GUEST_OWNER_ID
    }

    private fun loadAutomationsLocal(context: Context): List<SparkAutomation> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_AUTOMATIONS, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { SparkAutomation.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistAutomationsLocal(context: Context, items: List<SparkAutomation>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTOMATIONS, arr.toString())
            .apply()
    }

    private fun loadHistoryLocal(context: Context): List<AutomationRunRecord> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { AutomationRunRecord.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistHistoryLocal(context: Context, items: List<AutomationRunRecord>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    /**
     * Part 8 — Computes genuine Automation Health strictly from actual execution history.
     * - Returns `scorePercent = null` and `"No executions yet"` when no terminal runs exist.
     * - Evaluates overall success ratio (60% weight) + recent last-10 reliability (40% weight),
     *   counting FAILED and RECONNECT_REQUIRED runs explicitly so failures are never hidden.
     */
    fun calculateHealthReport(
        history: List<AutomationRunRecord> = _runHistory.value,
        automations: List<SparkAutomation> = _automations.value
    ): AutomationHealthReport {
        val evaluated = history.filter {
            it.status == AutomationRunStatus.COMPLETED ||
                it.status == AutomationRunStatus.FAILED ||
                it.status == AutomationRunStatus.RECONNECT_REQUIRED
        }
        val activeCount = automations.count { it.isActive }
        if (evaluated.isEmpty()) {
            return AutomationHealthReport(
                scorePercent = null,
                statusLabel = "No executions yet",
                evaluatedExecutions = 0,
                successfulRuns = 0,
                failedRuns = 0,
                reconnectRequiredRuns = 0,
                recentReliabilityPercent = null,
                activeAutomationsCount = activeCount,
                latestErrorSummary = null
            )
        }
        val successCount = evaluated.count { it.status == AutomationRunStatus.COMPLETED }
        val failedCount = evaluated.count { it.status == AutomationRunStatus.FAILED }
        val reconnectCount = evaluated.count { it.status == AutomationRunStatus.RECONNECT_REQUIRED }

        val overallRatio = successCount.toDouble() / evaluated.size.toDouble()
        val recentWindow = evaluated.sortedByDescending { it.completedAtMillis }.take(10)
        val recentSuccess = recentWindow.count { it.status == AutomationRunStatus.COMPLETED }
        val recentRatio = recentSuccess.toDouble() / recentWindow.size.toDouble()
        val recentPct = (recentRatio * 100.0).toInt().coerceIn(0, 100)

        val weightedScore = ((overallRatio * 0.60 + recentRatio * 0.40) * 100.0).toInt().coerceIn(0, 100)
        val statusLabel = when {
            weightedScore >= 90 -> "Healthy"
            weightedScore >= 70 -> "Degraded"
            else -> "Needs Attention"
        }
        val latestError = evaluated
            .filter { it.status == AutomationRunStatus.FAILED || it.status == AutomationRunStatus.RECONNECT_REQUIRED }
            .maxByOrNull { it.completedAtMillis }
            ?.let { rec ->
                val detail = rec.errorDetails.ifBlank { rec.resultSummary }.take(96)
                "${rec.automationName}: $detail"
            }

        return AutomationHealthReport(
            scorePercent = weightedScore,
            statusLabel = statusLabel,
            evaluatedExecutions = evaluated.size,
            successfulRuns = successCount,
            failedRuns = failedCount,
            reconnectRequiredRuns = reconnectCount,
            recentReliabilityPercent = recentPct,
            activeAutomationsCount = activeCount,
            latestErrorSummary = latestError
        )
    }

    private fun syncAutomationToFirestoreIfSignedIn(context: Context, item: SparkAutomation) {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        if (user.isAnonymous) return
        ioScope.launch {
            runCatching {
                Firebase.firestore(context.getString(com.example.R.string.firestore_database_id))
                    .collection("users")
                    .document(user.uid)
                    .collection("automations")
                    .document(item.id)
                    .set(
                        hashMapOf(
                            "id" to item.id,
                            "name" to item.name,
                            "description" to item.description,
                            "triggerType" to item.triggerType.name,
                            "triggerSummary" to item.triggerSummary,
                            "triggerHour" to item.triggerHour,
                            "triggerMinute" to item.triggerMinute,
                            "conditionSummary" to item.conditionSummary,
                            "aiProcessingPrompt" to item.aiProcessingPrompt,
                            "actionType" to item.actionType.name,
                            "requiredPluginIds" to item.requiredPluginIds,
                            "isActive" to item.isActive,
                            "lastRunAtMillis" to item.lastRunAtMillis,
                            "lastRunStatus" to (item.lastRunStatus?.name ?: ""),
                            "updatedAt" to System.currentTimeMillis()
                        )
                    )
            }
        }
    }
}
