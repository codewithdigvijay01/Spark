package com.example.data.ultrapro

import android.content.Context
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.InlineFileChangeSummary
import com.example.data.coding.CodingProjectZipManager
import com.example.data.coding.CodingWorkspaceEngine
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class TraceEventKind {
    TASK_EVENT,
    TOOL_CALL,
    FILE_MODIFICATION,
    CHECKPOINT,
    BUILD_RESULT,
    TEST_RESULT,
    FAILURE,
    RECOVERY
}

data class TimeMachineEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val taskId: String,
    val conversationId: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val kind: TraceEventKind,
    val title: String,
    val detail: String,
    val durationMs: Long = 0L,
    val isExternalSideEffect: Boolean = false,
    val replayable: Boolean = !isExternalSideEffect,
    val relatedFiles: List<String> = emptyList(),
    val checkpointVersion: Int? = null
)

data class TimeMachineCheckpoint(
    val checkpointId: String = UUID.randomUUID().toString(),
    val taskId: String,
    val projectId: String?,
    val label: String,
    val version: Int,
    val createdAtMs: Long = System.currentTimeMillis(),
    val filesSnapshot: Map<String, String> = emptyMap(),
    val sha256Checksum: String = ""
)

data class PatchAlternativeComparison(
    val labelA: String,
    val labelB: String,
    val fileDiffs: List<InlineFileChangeSummary>,
    val totalAddedLines: Int,
    val totalRemovedLines: Int,
    val summary: String
)

data class SafeReplayResult(
    val replayedEventIds: List<String>,
    val skippedSideEffectEventIds: List<String>,
    val summary: String
)

data class TimeMachineTraceSummary(
    val taskId: String,
    val eventCount: Int,
    val checkpointCount: Int,
    val totalDurationMs: Long,
    val failureCount: Int,
    val recoveryCount: Int,
    val recentEvents: List<TimeMachineEvent>,
    val checkpoints: List<TimeMachineCheckpoint>
)

/**
 * MODULE 4 (P1) — Spark Time Machine.
 * Durable SHA-256 checksummed execution tracing with secret redaction, checkpoint comparison,
 * approved snapshot rollback, safe idempotent replay (strictly refusing external side effects),
 * alternative patch comparison, and reproducible bug report generation.
 */
object SparkTimeMachineEngine {

    private const val DIR_NAME = "spark_time_machine"

    private val eventsByTask = ConcurrentHashMap<String, MutableList<TimeMachineEvent>>()
    private val checkpointsByTask = ConcurrentHashMap<String, MutableList<TimeMachineCheckpoint>>()

    private val _tracesFlow = MutableStateFlow<Map<String, TimeMachineTraceSummary>>(emptyMap())
    val tracesFlow: StateFlow<Map<String, TimeMachineTraceSummary>> = _tracesFlow.asStateFlow()

    fun recordEvent(
        context: Context?,
        taskId: String,
        conversationId: String,
        kind: TraceEventKind,
        title: String,
        detail: String,
        durationMs: Long = 0L,
        isExternalSideEffect: Boolean = false,
        relatedFiles: List<String> = emptyList(),
        checkpointVersion: Int? = null
    ): TimeMachineEvent {
        val redacted = TimeMachineEvent(
            taskId = taskId,
            conversationId = conversationId,
            kind = kind,
            title = SparkTrustPolicyEngine.redactSensitive(title),
            detail = SparkTrustPolicyEngine.redactSensitive(detail),
            durationMs = durationMs.coerceAtLeast(0L),
            isExternalSideEffect = isExternalSideEffect,
            replayable = !isExternalSideEffect && kind != TraceEventKind.FAILURE,
            relatedFiles = relatedFiles.filterNot { CodingProjectZipManager.isExcludedSecretOrTempPath(it) },
            checkpointVersion = checkpointVersion
        )
        val list = eventsByTask.computeIfAbsent(taskId) { mutableListOf() }
        synchronized(list) {
            list.add(redacted)
        }
        publishTaskSummary(taskId)
        persistTaskTrace(context, taskId)
        return redacted
    }

    fun captureCheckpoint(
        context: Context?,
        taskId: String,
        conversationId: String,
        projectId: String?,
        label: String,
        files: Map<String, String>
    ): TimeMachineCheckpoint {
        val safeFiles = files
            .filterKeys { !CodingProjectZipManager.isExcludedSecretOrTempPath(it) }
            .mapValues { (_, content) -> SparkTrustPolicyEngine.redactSensitive(content) }

        val list = checkpointsByTask.computeIfAbsent(taskId) { mutableListOf() }
        val nextVer = synchronized(list) { list.size + 1 }
        val payloadHash = CodingProjectZipManager.sha256Hex(
            safeFiles.toSortedMap().entries.joinToString("\n") { "${it.key}:${it.value}" }
        )
        val cp = TimeMachineCheckpoint(
            taskId = taskId,
            projectId = projectId,
            label = SparkTrustPolicyEngine.redactSensitive(label),
            version = nextVer,
            filesSnapshot = safeFiles,
            sha256Checksum = payloadHash
        )
        synchronized(list) {
            list.add(cp)
        }
        recordEvent(
            context = context,
            taskId = taskId,
            conversationId = conversationId,
            kind = TraceEventKind.CHECKPOINT,
            title = "Checkpoint v$nextVer captured",
            detail = "${cp.label} (${safeFiles.size} file(s), sha256=${payloadHash.take(12)})",
            relatedFiles = safeFiles.keys.toList(),
            checkpointVersion = nextVer
        )
        return cp
    }

    fun getTraceSummary(taskId: String): TimeMachineTraceSummary {
        val events = eventsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: emptyList()
        val cps = checkpointsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: emptyList()
        return TimeMachineTraceSummary(
            taskId = taskId,
            eventCount = events.size,
            checkpointCount = cps.size,
            totalDurationMs = events.sumOf { it.durationMs },
            failureCount = events.count { it.kind == TraceEventKind.FAILURE },
            recoveryCount = events.count { it.kind == TraceEventKind.RECOVERY },
            recentEvents = events.takeLast(30),
            checkpoints = cps
        )
    }

    fun compareCheckpoints(
        taskId: String,
        fromCheckpointId: String,
        toCheckpointId: String
    ): PatchAlternativeComparison? {
        val cps = checkpointsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: return null
        val from = cps.firstOrNull { it.checkpointId == fromCheckpointId } ?: return null
        val to = cps.firstOrNull { it.checkpointId == toCheckpointId } ?: return null
        return compareFileSnapshots(from.label, from.filesSnapshot, to.label, to.filesSnapshot)
    }

    fun compareFileSnapshots(
        labelA: String,
        filesA: Map<String, String>,
        labelB: String,
        filesB: Map<String, String>
    ): PatchAlternativeComparison {
        val diffs = InlineCodeExecutionEngine.computeFileChanges(filesA, filesB)
        val added = diffs.sumOf { it.addedLines }
        val removed = diffs.sumOf { it.removedLines }
        return PatchAlternativeComparison(
            labelA = labelA,
            labelB = labelB,
            fileDiffs = diffs,
            totalAddedLines = added,
            totalRemovedLines = removed,
            summary = "Compared '$labelA' vs '$labelB': ${diffs.size} file(s) changed (+$added / -$removed lines)."
        )
    }

    fun restoreApprovedCheckpoint(
        context: Context,
        taskId: String,
        checkpointId: String,
        userApproved: Boolean
    ): Result<Int> {
        if (!userApproved) {
            return Result.failure(SecurityException("Snapshot restore requires explicit user approval."))
        }
        val cp = checkpointsByTask[taskId]?.let { list ->
            synchronized(list) { list.firstOrNull { it.checkpointId == checkpointId } }
        } ?: return Result.failure(IllegalArgumentException("Checkpoint not found: $checkpointId"))

        val projectId = cp.projectId
            ?: return Result.failure(IllegalStateException("Checkpoint is not linked to a project workspace."))

        val policyDecision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = projectId,
                toolId = "time_machine_restore",
                actionSummary = "Restore approved checkpoint v${cp.version} (${cp.label})",
                risk = PolicyOperationRisk.PROJECT_WRITE
            )
        )
        if (policyDecision.status != PolicyDecisionStatus.ALLOWED) {
            return Result.failure(SecurityException(policyDecision.reason))
        }

        CodingWorkspaceEngine.ensureInitialized(context)
        CodingWorkspaceEngine.createSnapshot(context, projectId, "Pre-TimeMachine-restore backup")
        cp.filesSnapshot.forEach { (path, content) ->
            CodingWorkspaceEngine.upsertFile(context, projectId, path, content)
        }
        recordEvent(
            context = context,
            taskId = taskId,
            conversationId = eventsByTask[taskId]?.firstOrNull()?.conversationId ?: "unknown",
            kind = TraceEventKind.RECOVERY,
            title = "Restored Time Machine checkpoint v${cp.version}",
            detail = "Restored ${cp.filesSnapshot.size} file(s) from '${cp.label}'.",
            relatedFiles = cp.filesSnapshot.keys.toList(),
            checkpointVersion = cp.version
        )
        return Result.success(cp.filesSnapshot.size)
    }

    /**
     * Replays ONLY safe, idempotent steps. External side-effect operations are NEVER replayed
     * automatically and are explicitly listed in [SafeReplayResult.skippedSideEffectEventIds].
     */
    fun replaySafeSteps(
        context: Context?,
        taskId: String,
        onReplaySafeStep: (TimeMachineEvent) -> Unit = {}
    ): SafeReplayResult {
        val events = eventsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: emptyList()
        val replayed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        events.forEach { ev ->
            if (ev.isExternalSideEffect || !ev.replayable) {
                if (ev.isExternalSideEffect) skipped += ev.eventId
            } else {
                onReplaySafeStep(ev)
                replayed += ev.eventId
            }
        }
        val summary = "Replayed ${replayed.size} safe step(s); skipped ${skipped.size} external side-effect step(s) for safety."
        if (events.isNotEmpty()) {
            recordEvent(
                context = context,
                taskId = taskId,
                conversationId = events.first().conversationId,
                kind = TraceEventKind.RECOVERY,
                title = "Safe step replay completed",
                detail = summary
            )
        }
        return SafeReplayResult(
            replayedEventIds = replayed,
            skippedSideEffectEventIds = skipped,
            summary = summary
        )
    }

    fun generateReproducibleBugReport(taskId: String, userNote: String = ""): String {
        val summary = getTraceSummary(taskId)
        val redactedNote = SparkTrustPolicyEngine.redactSensitive(userNote)
        return buildString {
            appendLine("# Spark Time Machine — Reproducible Bug Report")
            appendLine("- **Task ID:** `$taskId`")
            appendLine("- **Recorded Events:** ${summary.eventCount} (Failures: ${summary.failureCount}, Recoveries: ${summary.recoveryCount})")
            appendLine("- **Checkpoints:** ${summary.checkpointCount}")
            appendLine("- **Cumulative Execution Time:** ${summary.totalDurationMs} ms")
            if (redactedNote.isNotBlank()) {
                appendLine("- **Reporter Note:** $redactedNote")
            }
            appendLine()
            appendLine("## Chronological Execution Trace (Secrets Redacted)")
            summary.recentEvents.forEachIndexed { idx, ev ->
                val sideFlag = if (ev.isExternalSideEffect) " [external-side-effect]" else ""
                appendLine("${idx + 1}. **[${ev.kind.name}]** ${ev.title} (${ev.durationMs}ms)$sideFlag — ${ev.detail}")
            }
            if (summary.checkpoints.isNotEmpty()) {
                appendLine()
                appendLine("## Checkpoints")
                summary.checkpoints.forEach { cp ->
                    appendLine("- **v${cp.version}** `${cp.label}` — ${cp.filesSnapshot.size} file(s), sha256=`${cp.sha256Checksum.take(16)}`")
                }
            }
        }.trim()
    }

    fun loadPersistedTrace(context: Context, taskId: String): TimeMachineTraceSummary? {
        val file = traceFile(context, taskId)
        if (!file.exists()) return null
        return runCatching {
            val outer = JSONObject(file.readText())
            val payload = outer.getString("payload")
            val storedSha = outer.getString("sha256")
            if (CodingProjectZipManager.sha256Hex(payload) != storedSha) {
                return null // Reject tampered trace file
            }
            val root = JSONObject(payload)
            val evArr = root.optJSONArray("events") ?: JSONArray()
            val loadedEvents = mutableListOf<TimeMachineEvent>()
            for (i in 0 until evArr.length()) {
                val o = evArr.optJSONObject(i) ?: continue
                loadedEvents += TimeMachineEvent(
                    eventId = o.optString("eventId"),
                    taskId = taskId,
                    conversationId = o.optString("conversationId"),
                    timestampMs = o.optLong("timestampMs"),
                    kind = runCatching { TraceEventKind.valueOf(o.optString("kind")) }
                        .getOrDefault(TraceEventKind.TASK_EVENT),
                    title = o.optString("title"),
                    detail = o.optString("detail"),
                    durationMs = o.optLong("durationMs"),
                    isExternalSideEffect = o.optBoolean("isExternalSideEffect"),
                    replayable = o.optBoolean("replayable"),
                    checkpointVersion = if (o.has("checkpointVersion") && !o.isNull("checkpointVersion")) {
                        o.optInt("checkpointVersion")
                    } else null
                )
            }
            val cpArr = root.optJSONArray("checkpoints") ?: JSONArray()
            val loadedCps = mutableListOf<TimeMachineCheckpoint>()
            for (i in 0 until cpArr.length()) {
                val o = cpArr.optJSONObject(i) ?: continue
                val filesObj = o.optJSONObject("files") ?: JSONObject()
                val fileMap = linkedMapOf<String, String>()
                filesObj.keys().forEach { k -> fileMap[k] = filesObj.optString(k) }
                loadedCps += TimeMachineCheckpoint(
                    checkpointId = o.optString("checkpointId"),
                    taskId = taskId,
                    projectId = o.optString("projectId").takeIf { it.isNotBlank() },
                    label = o.optString("label"),
                    version = o.optInt("version", i + 1),
                    createdAtMs = o.optLong("createdAtMs"),
                    filesSnapshot = fileMap,
                    sha256Checksum = o.optString("sha256Checksum")
                )
            }
            eventsByTask[taskId] = loadedEvents
            checkpointsByTask[taskId] = loadedCps
            publishTaskSummary(taskId)
            getTraceSummary(taskId)
        }.getOrNull()
    }

    private fun publishTaskSummary(taskId: String) {
        val next = LinkedHashMap(_tracesFlow.value)
        next[taskId] = getTraceSummary(taskId)
        _tracesFlow.value = next
    }

    private fun persistTaskTrace(context: Context?, taskId: String) {
        if (context == null) return
        runCatching {
            val events = eventsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: emptyList()
            val cps = checkpointsByTask[taskId]?.let { synchronized(it) { it.toList() } } ?: emptyList()
            val payloadObj = JSONObject().apply {
                put("taskId", taskId)
                put("events", JSONArray().apply {
                    events.forEach { e ->
                        put(JSONObject().apply {
                            put("eventId", e.eventId)
                            put("conversationId", e.conversationId)
                            put("timestampMs", e.timestampMs)
                            put("kind", e.kind.name)
                            put("title", e.title)
                            put("detail", e.detail)
                            put("durationMs", e.durationMs)
                            put("isExternalSideEffect", e.isExternalSideEffect)
                            put("replayable", e.replayable)
                            if (e.checkpointVersion != null) put("checkpointVersion", e.checkpointVersion)
                        })
                    }
                })
                put("checkpoints", JSONArray().apply {
                    cps.forEach { c ->
                        put(JSONObject().apply {
                            put("checkpointId", c.checkpointId)
                            put("projectId", c.projectId ?: "")
                            put("label", c.label)
                            put("version", c.version)
                            put("createdAtMs", c.createdAtMs)
                            put("sha256Checksum", c.sha256Checksum)
                            put("files", JSONObject().apply {
                                c.filesSnapshot.forEach { (k, v) -> put(k, v) }
                            })
                        })
                    }
                })
            }
            val payloadStr = payloadObj.toString()
            val envelope = JSONObject().apply {
                put("sha256", CodingProjectZipManager.sha256Hex(payloadStr))
                put("payload", payloadStr)
            }
            val file = traceFile(context, taskId)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(envelope.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(envelope.toString())
                tmp.delete()
            }
        }
    }

    private fun traceFile(context: Context, taskId: String): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }
        val safe = taskId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(dir, "trace_$safe.json")
    }

    fun clearForTest(context: Context? = null) {
        eventsByTask.clear()
        checkpointsByTask.clear()
        _tracesFlow.value = emptyMap()
        context?.let { File(it.applicationContext.filesDir, DIR_NAME).deleteRecursively() }
    }
}
