package com.example.data.taskspine

import java.util.UUID
import org.json.JSONObject

/**
 * Step 2 (Phase B) — Spark Core Shared Task Spine Contracts.
 *
 * Single unified Task / Event / Artifact model shared across:
 * - Chat & Think Harder
 * - Web Research & Visual Analysis (Phase D)
 * - Online Vibe Coding & Cloud Workspaces (Phase C)
 * - Data Analysis & Automations
 */
enum class SparkTaskType(val wireName: String) {
    CHAT("chat"),
    WEB_RESEARCH("web_research"),
    VIBE_CODING("vibe_coding"),
    DEEP_THINK("deep_think"),
    DATA_ANALYSIS("data_analysis"),
    AUTOMATION("automation");

    companion object {
        fun fromWireName(raw: String?): SparkTaskType =
            entries.firstOrNull {
                it.wireName.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: CHAT
    }
}

enum class SparkTaskState(val label: String, val isTerminal: Boolean) {
    QUEUED("Queued", false),
    PLANNING("Planning", false),
    RUNNING("Running", false),
    AWAITING_APPROVAL("Awaiting Approval", false),
    VERIFYING("Verifying", false),
    PAUSED("Paused", false),
    COMPLETED("Completed", true),
    FAILED("Failed", true),
    CANCELLED("Cancelled", true);

    companion object {
        fun fromName(raw: String?): SparkTaskState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

enum class SparkTaskEventType(val wireName: String) {
    TASK_CREATED("task.created"),
    STAGE_CHANGED("stage.changed"),
    STEP_STARTED("step.started"),
    STEP_UPDATED("step.updated"),
    STEP_COMPLETED("step.completed"),
    STEP_FAILED("step.failed"),
    TOOL_CALL("tool.call"),
    TOOL_RESULT("tool.result"),
    CAPABILITY_NOTICE("capability.notice"),
    ARTIFACT_PRODUCED("artifact.produced"),
    APPROVAL_REQUIRED("approval.required"),
    APPROVAL_RESOLVED("approval.resolved"),
    HEARTBEAT("heartbeat"),
    TASK_PAUSED("task.paused"),
    TASK_COMPLETED("task.completed"),
    TASK_FAILED("task.failed"),
    TASK_CANCELLED("task.cancelled");

    companion object {
        fun fromWireName(raw: String?): SparkTaskEventType =
            entries.firstOrNull {
                it.wireName.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: STEP_UPDATED
    }
}

enum class SparkArtifactKind(val wireName: String) {
    SOURCE_FILE("source_file"),
    DIFF_PATCH("diff_patch"),
    PREVIEW_HTML("preview_html"),
    HOSTED_PREVIEW_URL("hosted_preview_url"),
    SCREENSHOT_IMAGE("screenshot_image"),
    WEB_CITATION("web_citation"),
    TERMINAL_LOG("terminal_log"),
    ZIP_ARCHIVE("zip_archive"),
    VERIFICATION_REPORT("verification_report"),
    JSON_PAYLOAD("json_payload");

    companion object {
        fun fromWireName(raw: String?): SparkArtifactKind =
            entries.firstOrNull {
                it.wireName.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: JSON_PAYLOAD
    }
}

data class SparkTaskRecord(
    val taskId: String = UUID.randomUUID().toString(),
    val uid: String,
    val conversationId: String,
    val messageId: String? = null,
    val projectId: String? = null,
    val type: SparkTaskType,
    val state: SparkTaskState = SparkTaskState.QUEUED,
    val title: String,
    val activeStageLabel: String = "Queued",
    val idempotencyKey: String = "",
    val backendTaskId: String? = null,
    val modelId: String = "",
    val reasoningLevel: String = "medium",
    val latestSequence: Long = 0L,
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs,
    val completedAtMs: Long? = null
) {
    val elapsedMs: Long
        get() = ((completedAtMs ?: System.currentTimeMillis()) - createdAtMs).coerceAtLeast(0L)
}

data class SparkTaskEventRecord(
    val eventId: String = UUID.randomUUID().toString(),
    val uid: String,
    val taskId: String,
    val sequence: Long,
    val type: SparkTaskEventType,
    val stageLabel: String = "",
    val actor: String = "orchestrator",
    val toolName: String = "",
    val message: String = "",
    val payloadJson: String = "{}",
    val createdAtMs: Long = System.currentTimeMillis(),
    val eventType: String = type.wireName,
    val status: String = ""
) {
    fun toSseFrame(): String {
        val dataObj = JSONObject().apply {
            put("eventId", eventId)
            put("taskId", taskId)
            put("sequence", sequence)
            put("sequenceNumber", sequence)
            put("eventType", eventType)
            put("stage", stageLabel)
            put("status", status)
            put("timestamp", createdAtMs)
            put("type", type.wireName)
            put("stageLabel", stageLabel)
            put("actor", actor)
            put("toolName", toolName)
            put("message", message)
            put("payload", runCatching { JSONObject(payloadJson) }.getOrElse { JSONObject() })
            put("createdAtMs", createdAtMs)
        }
        return "id: $sequence\nevent: $eventType\ndata: $dataObj\n\n"
    }

    companion object {
        fun fromSseFrame(
            eventName: String?,
            idHeader: String?,
            dataRaw: String,
            uid: String,
            fallbackTaskId: String
        ): SparkTaskEventRecord? {
            if (dataRaw.isBlank()) return null
            val obj = runCatching { JSONObject(dataRaw) }.getOrNull() ?: return null
            val seq = obj.optLong("sequenceNumber", obj.optLong("sequence", -1L)).takeIf { it > 0L }
                ?: idHeader?.trim()?.toLongOrNull()
                ?: return null
            if (seq <= 0) return null
            val wire = obj.optString("eventType").ifBlank { obj.optString("type").ifBlank { eventName.orEmpty() } }
            val resolvedType = SparkTaskEventType.fromWireName(wire)
            val payload = obj.optJSONObject("payload")
            val timestamp = obj.optLong("timestamp", -1).takeIf { it > 0 }
                ?: runCatching { java.time.Instant.parse(obj.optString("timestamp")).toEpochMilli() }.getOrNull()
                ?: obj.optLong("createdAtMs", System.currentTimeMillis())
            val payloadStr = when {
                obj.has("payload") && obj.optJSONObject("payload") != null ->
                    obj.getJSONObject("payload").toString()
                obj.has("payloadJson") -> obj.optString("payloadJson", "{}")
                else -> "{}"
            }
            return SparkTaskEventRecord(
                eventId = obj.optString("eventId").ifBlank { "${fallbackTaskId}_seq_$seq" },
                uid = uid,
                taskId = obj.optString("taskId").ifBlank { fallbackTaskId },
                sequence = seq,
                type = resolvedType,
                stageLabel = obj.optString("stage", obj.optString("stageLabel")),
                actor = obj.optString("actor", "remote_worker"),
                toolName = obj.optString("toolName").ifBlank { payload?.optString("tool").orEmpty() },
                message = obj.optString("message").ifBlank { payload?.optString("message").orEmpty() },
                payloadJson = payloadStr,
                eventType = wire.ifBlank { resolvedType.wireName },
                status = obj.optString("status"),
                createdAtMs = timestamp
            )
        }
    }
}

data class SparkTaskArtifactRecord(
    val artifactId: String = UUID.randomUUID().toString(),
    val uid: String,
    val taskId: String,
    val kind: SparkArtifactKind,
    val title: String,
    val mimeType: String = "application/octet-stream",
    val pathOrUrl: String,
    val sha256Checksum: String = "",
    val byteSize: Long = 0L,
    val metadataJson: String = "{}",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class SparkTaskSnapshot(
    val task: SparkTaskRecord,
    val events: List<SparkTaskEventRecord>,
    val artifacts: List<SparkTaskArtifactRecord>,
    val isRemoteBacked: Boolean = !task.backendTaskId.isNullOrBlank(),
    val remoteBackendHost: String? = null
)

data class RemoteTaskCreateRequest(
    val taskId: String,
    val conversationId: String,
    val projectId: String? = null,
    val type: SparkTaskType,
    val prompt: String,
    val idempotencyKey: String,
    val modelId: String = "",
    val reasoningLevel: String = "medium",
    val metadata: Map<String, String> = emptyMap()
)

enum class SparkBackendAvailability {
    CONFIGURED,
    UNAVAILABLE
}

data class SparkBackendCallResult<T>(
    val availability: SparkBackendAvailability,
    val value: T? = null,
    val httpCode: Int? = null,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = availability == SparkBackendAvailability.CONFIGURED && value != null
}
