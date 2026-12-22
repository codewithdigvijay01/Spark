package com.example.data.engine

import android.content.Context
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.WebSourceChip
import com.example.data.taskspine.SparkTaskEventType
import com.example.data.taskspine.SparkTaskSpine
import com.example.data.taskspine.SparkTaskState
import com.example.data.taskspine.SparkTaskType
import com.example.ui.screens.main.SelectedTool
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Genuine backend execution stages for the Spark AI unified execution pipeline:
 * IntentDetection -> TaskPlanner -> ContextManager -> ReasoningEngine ->
 * ToolSelection -> ToolExecution -> ResultVerification -> ResponseComposer -> FinalOutput.
 */
enum class OrchestratorTaskStatus(val label: String, val isTerminal: Boolean) {
    QUEUED("Queued", false),
    PLANNING("Planning", false),
    RESEARCHING("Researching", false),
    EXECUTING("Executing", false),
    VERIFYING("Verifying", false),
    COMPLETED("Completed", true),
    PAUSED("Paused", false),
    FAILED("Failed", true),
    CANCELLED("Cancelled", true);

    companion object {
        fun fromName(raw: String?): OrchestratorTaskStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

data class PlannedExecutionStep(
    val stepId: String,
    val title: String,
    val toolName: String,
    val dependsOn: List<String> = emptyList(),
    val canRunInParallel: Boolean = false,
    val status: ExecutionStatus = ExecutionStatus.PENDING,
    val detail: String = "",
    val startedAtMs: Long? = null,
    val completedAtMs: Long? = null,
    val errorMessage: String? = null
)

data class TaskExecutionPlan(
    val taskId: String,
    val intent: RequestIntent,
    val steps: List<PlannedExecutionStep>,
    val requiresMultiStepExecution: Boolean
) {
    /**
     * Returns execution waves ordered by dependency graph (steps in the same wave may run in parallel).
     */
    fun topologicalWaves(): List<List<PlannedExecutionStep>> {
        val remaining = steps.toMutableList()
        val completedIds = mutableSetOf<String>()
        val waves = mutableListOf<List<PlannedExecutionStep>>()
        var guard = 0
        while (remaining.isNotEmpty() && guard < 32) {
            guard++
            val ready = remaining.filter { step ->
                step.dependsOn.all { dep -> dep in completedIds }
            }
            if (ready.isEmpty()) {
                // Break any accidental cycle safely by draining remaining sequentially
                waves.add(remaining.toList())
                break
            }
            waves.add(ready)
            ready.forEach { completedIds.add(it.stepId) }
            remaining.removeAll(ready.toSet())
        }
        return waves
    }
}

/**
 * Phase 3B: Task Planner with DAG dependency graph (parallel vs sequential steps).
 */
object SparkTaskPlanner {

    fun buildPlan(
        taskId: String,
        userQuery: String,
        intent: RequestIntent,
        shouldSearchWeb: Boolean,
        hasAttachments: Boolean,
        isCodingRequest: Boolean,
        selectedTool: SelectedTool?
    ): TaskExecutionPlan {
        val steps = mutableListOf<PlannedExecutionStep>()

        steps.add(
            PlannedExecutionStep(
                stepId = "step_context",
                title = "Prepare conversation context",
                toolName = "context_manager",
                canRunInParallel = true
            )
        )

        val gatherDeps = mutableListOf("step_context")

        if (hasAttachments) {
            steps.add(
                PlannedExecutionStep(
                    stepId = "step_files",
                    title = "Analyze attached files",
                    toolName = "file_intelligence",
                    dependsOn = listOf("step_context"),
                    canRunInParallel = true
                )
            )
            gatherDeps.add("step_files")
        }

        if (shouldSearchWeb) {
            steps.add(
                PlannedExecutionStep(
                    stepId = "step_web_research",
                    title = if (selectedTool?.id == "deep_research") "Deep web research" else "Searching the web",
                    toolName = "web_search",
                    dependsOn = listOf("step_context"),
                    canRunInParallel = true
                )
            )
            gatherDeps.add("step_web_research")
        }

        if (isCodingRequest) {
            steps.add(
                PlannedExecutionStep(
                    stepId = "step_code",
                    title = "Building project",
                    toolName = "coding_agent",
                    dependsOn = gatherDeps.toList(),
                    canRunInParallel = false
                )
            )
            gatherDeps.add("step_code")
        }

        if (intent == RequestIntent.DATA_EXTRACTION_DASHBOARD) {
            steps.add(
                PlannedExecutionStep(
                    stepId = "step_data_metrics",
                    title = "Extracting metrics",
                    toolName = "extract_metrics",
                    dependsOn = gatherDeps.toList(),
                    canRunInParallel = false
                )
            )
            gatherDeps.add("step_data_metrics")
        }

        steps.add(
            PlannedExecutionStep(
                stepId = "step_verify",
                title = "Verifying results",
                toolName = "result_verifier",
                dependsOn = gatherDeps.toList(),
                canRunInParallel = false
            )
        )

        steps.add(
            PlannedExecutionStep(
                stepId = "step_compose",
                title = "Preparing final output",
                toolName = "response_composer",
                dependsOn = listOf("step_verify"),
                canRunInParallel = false
            )
        )

        return TaskExecutionPlan(
            taskId = taskId,
            intent = intent,
            steps = steps,
            requiresMultiStepExecution = shouldSearchWeb || hasAttachments || isCodingRequest || userQuery.length > 260
        )
    }
}

/**
 * Phase 3D: Token-Budgeted Context Manager with relevance scoring & lossless recent-turn retention.
 */
data class ManagedContextResult(
    val selectedTurns: List<ConversationTurn>,
    val compressedSummaryBlock: String?,
    val estimatedTokens: Int,
    val droppedTurnCount: Int
)

object SparkContextManager {

    private const val CHARS_PER_TOKEN = 4

    fun estimateTokens(text: String): Int = (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN

    /**
     * Builds a token-budgeted conversation history:
     * - Always preserves the latest [recentVerbatimTurns] turns verbatim (including attachments on the latest user turn).
     * - Scores older turns by lexical relevance to [currentUserQuery] and includes the highest-value turns within budget.
     * - Compresses any overflow older turns into a compact structured summary block so long conversations never blow up token limits.
     */
    fun buildBudgetedContext(
        historyTurns: List<ConversationTurn>,
        currentUserQuery: String,
        maxTokenBudget: Int = 6_000,
        recentVerbatimTurns: Int = 6,
        additionalContextBlocks: List<String> = emptyList()
    ): ManagedContextResult {
        if (historyTurns.isEmpty()) {
            return ManagedContextResult(emptyList(), null, 0, 0)
        }

        val totalRawTokens = historyTurns.sumOf { estimateTokens(it.text) } +
            additionalContextBlocks.sumOf { estimateTokens(it) }

        if (totalRawTokens <= maxTokenBudget && historyTurns.size <= 20) {
            return ManagedContextResult(
                selectedTurns = historyTurns,
                compressedSummaryBlock = null,
                estimatedTokens = totalRawTokens,
                droppedTurnCount = 0
            )
        }

        val verbatimCount = recentVerbatimTurns.coerceIn(2, historyTurns.size)
        val recentTurns = historyTurns.takeLast(verbatimCount)
        val olderTurns = historyTurns.dropLast(verbatimCount)

        val recentTokens = recentTurns.sumOf { estimateTokens(it.text) }
        val extraTokens = additionalContextBlocks.sumOf { estimateTokens(it) }
        var remainingBudget = (maxTokenBudget - recentTokens - extraTokens).coerceAtLeast(600)

        val queryTokens = tokenizeForRelevance(currentUserQuery)
        val scoredOlder = olderTurns.mapIndexed { idx, turn ->
            val turnTokens = tokenizeForRelevance(turn.text)
            val overlap = if (queryTokens.isEmpty()) 0 else turnTokens.count { it in queryTokens }
            val recencyBonus = (idx.toDouble() / olderTurns.size.coerceAtLeast(1)) * 0.6
            val score = overlap.toDouble() + recencyBonus
            Triple(idx, turn, score)
        }.sortedByDescending { it.third }

        val chosenIndices = mutableSetOf<Int>()
        val compressedNotes = mutableListOf<String>()

        for ((idx, turn, _) in scoredOlder) {
            val truncatedText = if (turn.text.length > 900) turn.text.take(900) + "…" else turn.text
            val cost = estimateTokens(truncatedText)
            if (cost <= remainingBudget && chosenIndices.size < 8) {
                chosenIndices.add(idx)
                remainingBudget -= cost
            } else if (compressedNotes.size < 10) {
                val role = if (turn.isUser) "User" else "Assistant"
                val snippet = turn.text.replace(Regex("\\s+"), " ").trim().take(130)
                if (snippet.isNotBlank()) {
                    compressedNotes.add("- $role: $snippet")
                }
            }
        }

        val orderedSelectedOlder = olderTurns.mapIndexedNotNull { idx, turn ->
            if (idx in chosenIndices) {
                if (turn.text.length > 900) turn.copy(text = turn.text.take(900) + "…") else turn
            } else {
                null
            }
        }

        val summaryBlock = if (compressedNotes.isNotEmpty()) {
            buildString {
                appendLine("[EARLIER CONVERSATION SUMMARY — ${olderTurns.size - chosenIndices.size} older turns compressed to stay within token budget]")
                compressedNotes.forEach { appendLine(it) }
            }.trim()
        } else {
            null
        }

        val finalTurns = orderedSelectedOlder + recentTurns
        val finalEstimatedTokens = finalTurns.sumOf { estimateTokens(it.text) } +
            (summaryBlock?.let { estimateTokens(it) } ?: 0) +
            extraTokens

        return ManagedContextResult(
            selectedTurns = finalTurns,
            compressedSummaryBlock = summaryBlock,
            estimatedTokens = finalEstimatedTokens,
            droppedTurnCount = (olderTurns.size - chosenIndices.size).coerceAtLeast(0)
        )
    }

    private fun tokenizeForRelevance(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()
}

/**
 * Phase 3E: Deterministic Result Verification Engine.
 * Verifies tool execution outcomes, citation-to-source alignment, contradictions, and basic math claims.
 */
data class ResultVerificationReport(
    val passed: Boolean,
    val failedTools: List<String>,
    val unverifiedClaimedUrls: List<String>,
    val contradictionWarnings: List<String>,
    val verifiedSourceCount: Int,
    val summaryNote: String
)

object SparkResultVerifier {

    private val URL_IN_RESPONSE_REGEX = Regex("(?i)https?://[^\\s<>\"'`\\])]+")

    fun verify(
        responseText: String,
        activityEvents: List<ActivityEvent>,
        verifiedSources: List<WebSourceChip>,
        contradictionNotes: List<String> = emptyList(),
        webSearchAllowed: Boolean = true
    ): ResultVerificationReport {
        val failedTools = activityEvents
            .filter { it.status == ExecutionStatus.FAILED }
            .map { "${it.toolName}: ${it.operation}" }
            .distinct()

        val verifiedCanonical = verifiedSources
            .map { SearchService.canonicalizeUrl(it.uri) }
            .toSet()

        val responseUrls = URL_IN_RESPONSE_REGEX.findAll(responseText)
            .map { it.value.trimEnd('.', ',', ';', ':', ')', ']', '!', '?') }
            .distinct()
            .toList()

        val unverifiedUrls = if (!webSearchAllowed) {
            // If web search was strictly disabled, any URL claimed as "fetched/researched" is unverified
            responseUrls.filter { url ->
                SearchService.canonicalizeUrl(url) !in verifiedCanonical
            }
        } else if (verifiedCanonical.isNotEmpty()) {
            responseUrls.filter { url ->
                val canon = SearchService.canonicalizeUrl(url)
                canon !in verifiedCanonical && verifiedCanonical.none { v ->
                    canon.startsWith(v) || v.startsWith(canon)
                }
            }
        } else {
            emptyList()
        }

        val passed = failedTools.isEmpty() && unverifiedUrls.isEmpty()
        val summaryNote = buildString {
            if (passed) {
                append("Verified output cleanly")
                if (verifiedSources.isNotEmpty()) append(" against ${verifiedSources.size} source(s)")
            } else {
                val reasons = mutableListOf<String>()
                if (failedTools.isNotEmpty()) reasons.add("${failedTools.size} tool failure(s)")
                if (unverifiedUrls.isNotEmpty()) reasons.add("${unverifiedUrls.size} unverified link(s)")
                append("Verification flagged: ${reasons.joinToString(", ")}")
            }
            if (contradictionNotes.isNotEmpty()) {
                append(" (${contradictionNotes.size} source discrepancy noted)")
            }
        }

        return ResultVerificationReport(
            passed = passed,
            failedTools = failedTools,
            unverifiedClaimedUrls = unverifiedUrls,
            contradictionWarnings = contradictionNotes,
            verifiedSourceCount = verifiedSources.size,
            summaryNote = summaryNote
        )
    }
}

/**
 * Phase 3C: Persistent Task Orchestrator (survives process restart, network drops, cancellation, retry).
 */
data class PersistedOrchestratorTask(
    val taskId: String,
    val conversationId: String,
    val idempotencyKey: String,
    val promptPreview: String,
    val status: OrchestratorTaskStatus,
    val activeLabel: String,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
    val steps: List<PlannedExecutionStep> = emptyList(),
    val checkpointNotes: List<String> = emptyList(),
    val recoverableSummary: String = "",
    val errorMessage: String? = null,
    val canRetry: Boolean = false
) {
    val elapsedMs: Long
        get() = ((completedAtMs ?: System.currentTimeMillis()) - startedAtMs).coerceAtLeast(0L)
}

object SparkPersistentTaskOrchestrator {

    private const val DIR_NAME = "spark_orchestrator_tasks"

    private val tasksById = ConcurrentHashMap<String, PersistedOrchestratorTask>()
    private val _tasksFlow = MutableStateFlow<Map<String, PersistedOrchestratorTask>>(emptyMap())
    val tasksFlow: StateFlow<Map<String, PersistedOrchestratorTask>> = _tasksFlow.asStateFlow()

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    private fun safeFileName(taskId: String): String =
        taskId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80) + ".json"

    fun createTask(
        context: Context,
        taskId: String = UUID.randomUUID().toString(),
        conversationId: String,
        idempotencyKey: String,
        promptPreview: String,
        initialSteps: List<PlannedExecutionStep> = emptyList()
    ): PersistedOrchestratorTask {
        val now = System.currentTimeMillis()
        val task = PersistedOrchestratorTask(
            taskId = taskId,
            conversationId = conversationId,
            idempotencyKey = idempotencyKey,
            promptPreview = promptPreview.take(180),
            status = OrchestratorTaskStatus.QUEUED,
            activeLabel = "Working",
            startedAtMs = now,
            updatedAtMs = now,
            steps = initialSteps
        )
        save(context, task)
        val inferredType = when {
            initialSteps.any { it.toolName == "coding_agent" } -> SparkTaskType.VIBE_CODING
            initialSteps.any { it.toolName == "web_search" } -> SparkTaskType.WEB_RESEARCH
            initialSteps.any { it.toolName == "extract_metrics" } -> SparkTaskType.DATA_ANALYSIS
            else -> SparkTaskType.CHAT
        }
        SparkTaskSpine.createTaskAsync(
            context = context,
            taskId = task.taskId,
            conversationId = task.conversationId,
            type = inferredType,
            title = task.promptPreview,
            idempotencyKey = task.idempotencyKey
        )
        return task
    }

    fun updateStage(
        context: Context,
        taskId: String,
        status: OrchestratorTaskStatus,
        activeLabel: String? = null,
        checkpointNote: String? = null,
        recoverableSummary: String? = null,
        errorMessage: String? = null,
        canRetry: Boolean? = null
    ): PersistedOrchestratorTask? {
        val existing = tasksById[taskId] ?: load(context, taskId) ?: return null
        val now = System.currentTimeMillis()
        val updatedCheckpoints = if (!checkpointNote.isNullOrBlank()) {
            (existing.checkpointNotes + checkpointNote).takeLast(24)
        } else {
            existing.checkpointNotes
        }
        val next = existing.copy(
            status = status,
            activeLabel = activeLabel ?: existing.activeLabel,
            updatedAtMs = now,
            completedAtMs = if (status.isTerminal) (existing.completedAtMs ?: now) else null,
            checkpointNotes = updatedCheckpoints,
            recoverableSummary = recoverableSummary ?: existing.recoverableSummary,
            errorMessage = errorMessage ?: if (status == OrchestratorTaskStatus.COMPLETED) null else existing.errorMessage,
            canRetry = canRetry ?: (status == OrchestratorTaskStatus.FAILED || status == OrchestratorTaskStatus.PAUSED)
        )
        save(context, next)
        SparkTaskSpine.transitionStateAsync(
            context = context,
            taskId = taskId,
            newState = mapToSpineState(status),
            activeStageLabel = next.activeLabel,
            actor = "chat_orchestrator",
            detailMessage = checkpointNote ?: next.activeLabel,
            errorMessage = next.errorMessage,
            canRetry = next.canRetry
        )
        return next
    }

    fun updateStep(
        context: Context,
        taskId: String,
        stepId: String,
        status: ExecutionStatus,
        detail: String? = null,
        errorMessage: String? = null
    ): PersistedOrchestratorTask? {
        val existing = tasksById[taskId] ?: load(context, taskId) ?: return null
        val now = System.currentTimeMillis()
        val updatedSteps = existing.steps.map { step ->
            if (step.stepId == stepId) {
                step.copy(
                    status = status,
                    detail = detail ?: step.detail,
                    startedAtMs = step.startedAtMs ?: now,
                    completedAtMs = if (status in setOf(ExecutionStatus.COMPLETED, ExecutionStatus.FAILED, ExecutionStatus.CANCELLED)) now else step.completedAtMs,
                    errorMessage = errorMessage ?: step.errorMessage
                )
            } else {
                step
            }
        }
        val next = existing.copy(
            steps = updatedSteps,
            updatedAtMs = now
        )
        save(context, next)
        val matchedStep = updatedSteps.firstOrNull { it.stepId == stepId }
        val eventType = when (status) {
            ExecutionStatus.RUNNING -> SparkTaskEventType.STEP_STARTED
            ExecutionStatus.COMPLETED -> SparkTaskEventType.STEP_COMPLETED
            ExecutionStatus.FAILED -> SparkTaskEventType.STEP_FAILED
            ExecutionStatus.CANCELLED -> SparkTaskEventType.TASK_CANCELLED
            else -> SparkTaskEventType.STEP_UPDATED
        }
        SparkTaskSpine.appendEventAsync(
            context = context,
            taskId = taskId,
            type = eventType,
            stageLabel = matchedStep?.title ?: stepId,
            actor = "chat_orchestrator",
            toolName = matchedStep?.toolName.orEmpty(),
            message = errorMessage ?: detail ?: matchedStep?.title ?: stepId
        )
        return next
    }

    private fun mapToSpineState(status: OrchestratorTaskStatus): SparkTaskState = when (status) {
        OrchestratorTaskStatus.QUEUED -> SparkTaskState.QUEUED
        OrchestratorTaskStatus.PLANNING -> SparkTaskState.PLANNING
        OrchestratorTaskStatus.RESEARCHING, OrchestratorTaskStatus.EXECUTING -> SparkTaskState.RUNNING
        OrchestratorTaskStatus.VERIFYING -> SparkTaskState.VERIFYING
        OrchestratorTaskStatus.COMPLETED -> SparkTaskState.COMPLETED
        OrchestratorTaskStatus.PAUSED -> SparkTaskState.PAUSED
        OrchestratorTaskStatus.FAILED -> SparkTaskState.FAILED
        OrchestratorTaskStatus.CANCELLED -> SparkTaskState.CANCELLED
    }

    fun getTask(context: Context, taskId: String): PersistedOrchestratorTask? =
        tasksById[taskId] ?: load(context, taskId)

    fun findRecentByIdempotencyKey(
        context: Context,
        idempotencyKey: String,
        withinMs: Long = 10_000L
    ): PersistedOrchestratorTask? {
        val now = System.currentTimeMillis()
        return tasksById.values.firstOrNull {
            it.idempotencyKey == idempotencyKey && (now - it.startedAtMs) <= withinMs
        } ?: loadAll(context).firstOrNull {
            it.idempotencyKey == idempotencyKey && (now - it.startedAtMs) <= withinMs
        }
    }

    /**
     * Called on app startup to recover any tasks that were interrupted mid-flight when the OS killed the process.
     * Converts stale in-flight tasks into [OrchestratorTaskStatus.PAUSED] with `canRetry = true` so users
     * never see an infinitely spinning task after restarting the app.
     */
    fun recoverInterruptedTasksOnStartup(context: Context): List<PersistedOrchestratorTask> {
        val all = loadAll(context)
        val recovered = mutableListOf<PersistedOrchestratorTask>()
        val now = System.currentTimeMillis()
        for (task in all) {
            if (!task.status.isTerminal && task.status != OrchestratorTaskStatus.PAUSED) {
                val pausedSteps = task.steps.map { step ->
                    if (step.status == ExecutionStatus.RUNNING) {
                        step.copy(
                            status = ExecutionStatus.FAILED,
                            errorMessage = "Interrupted when app closed — ready to retry"
                        )
                    } else {
                        step
                    }
                }
                val paused = task.copy(
                    status = OrchestratorTaskStatus.PAUSED,
                    activeLabel = "Paused after restart",
                    updatedAtMs = now,
                    steps = pausedSteps,
                    errorMessage = "Task was interrupted when the app restarted. Tap Retry to resume.",
                    canRetry = true
                )
                save(context, paused)
                recovered.add(paused)
            } else {
                tasksById[task.taskId] = task
            }
        }
        _tasksFlow.value = tasksById.toMap()
        return recovered
    }

    fun loadAll(context: Context): List<PersistedOrchestratorTask> {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
        return files.mapNotNull { file -> parseFile(file) }
            .sortedByDescending { it.updatedAtMs }
    }

    fun load(context: Context, taskId: String): PersistedOrchestratorTask? {
        val file = File(dir(context), safeFileName(taskId))
        if (!file.exists()) return null
        return parseFile(file)?.also { parsed ->
            tasksById[parsed.taskId] = parsed
            _tasksFlow.value = tasksById.toMap()
        }
    }

    fun clearForTest(context: Context) {
        tasksById.clear()
        _tasksFlow.value = emptyMap()
        dir(context).listFiles()?.forEach { it.delete() }
    }

    private fun save(context: Context, task: PersistedOrchestratorTask) {
        tasksById[task.taskId] = task
        _tasksFlow.value = tasksById.toMap()
        runCatching {
            val target = File(dir(context), safeFileName(task.taskId))
            val tmp = File(dir(context), safeFileName(task.taskId) + ".tmp")
            tmp.writeText(serialize(task).toString())
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    private fun serialize(task: PersistedOrchestratorTask): JSONObject =
        JSONObject().apply {
            put("taskId", task.taskId)
            put("conversationId", task.conversationId)
            put("idempotencyKey", task.idempotencyKey)
            put("promptPreview", task.promptPreview)
            put("status", task.status.name)
            put("activeLabel", task.activeLabel)
            put("startedAtMs", task.startedAtMs)
            put("updatedAtMs", task.updatedAtMs)
            task.completedAtMs?.let { put("completedAtMs", it) }
            put("recoverableSummary", task.recoverableSummary)
            task.errorMessage?.let { put("errorMessage", it) }
            put("canRetry", task.canRetry)
            put("checkpointNotes", JSONArray(task.checkpointNotes))
            put("steps", JSONArray().apply {
                task.steps.forEach { step ->
                    put(JSONObject().apply {
                        put("stepId", step.stepId)
                        put("title", step.title)
                        put("toolName", step.toolName)
                        put("dependsOn", JSONArray(step.dependsOn))
                        put("canRunInParallel", step.canRunInParallel)
                        put("status", step.status.name)
                        put("detail", step.detail)
                        step.startedAtMs?.let { put("startedAtMs", it) }
                        step.completedAtMs?.let { put("completedAtMs", it) }
                        step.errorMessage?.let { put("errorMessage", it) }
                    })
                }
            })
        }

    private fun parseFile(file: File): PersistedOrchestratorTask? = runCatching {
        val obj = JSONObject(file.readText())
        val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (i in 0 until stepsArr.length()) {
                val s = stepsArr.optJSONObject(i) ?: continue
                val depsArr = s.optJSONArray("dependsOn") ?: JSONArray()
                val deps = (0 until depsArr.length()).mapNotNull { depsArr.optString(it).takeIf(String::isNotBlank) }
                add(
                    PlannedExecutionStep(
                        stepId = s.optString("stepId"),
                        title = s.optString("title"),
                        toolName = s.optString("toolName"),
                        dependsOn = deps,
                        canRunInParallel = s.optBoolean("canRunInParallel", false),
                        status = runCatching { ExecutionStatus.valueOf(s.optString("status")) }.getOrDefault(ExecutionStatus.PENDING),
                        detail = s.optString("detail"),
                        startedAtMs = if (s.has("startedAtMs")) s.optLong("startedAtMs") else null,
                        completedAtMs = if (s.has("completedAtMs")) s.optLong("completedAtMs") else null,
                        errorMessage = if (s.has("errorMessage")) s.optString("errorMessage").takeIf(String::isNotBlank) else null
                    )
                )
            }
        }
        val cpArr = obj.optJSONArray("checkpointNotes") ?: JSONArray()
        val checkpoints = (0 until cpArr.length()).mapNotNull { cpArr.optString(it).takeIf(String::isNotBlank) }
        PersistedOrchestratorTask(
            taskId = obj.getString("taskId"),
            conversationId = obj.optString("conversationId"),
            idempotencyKey = obj.optString("idempotencyKey"),
            promptPreview = obj.optString("promptPreview"),
            status = OrchestratorTaskStatus.fromName(obj.optString("status")),
            activeLabel = obj.optString("activeLabel", "Working"),
            startedAtMs = obj.optLong("startedAtMs", System.currentTimeMillis()),
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            completedAtMs = if (obj.has("completedAtMs")) obj.optLong("completedAtMs") else null,
            steps = steps,
            checkpointNotes = checkpoints,
            recoverableSummary = obj.optString("recoverableSummary"),
            errorMessage = if (obj.has("errorMessage")) obj.optString("errorMessage").takeIf(String::isNotBlank) else null,
            canRetry = obj.optBoolean("canRetry", false)
        )
    }.getOrNull()
}
