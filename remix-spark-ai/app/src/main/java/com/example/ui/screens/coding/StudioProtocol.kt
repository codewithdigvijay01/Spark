package com.example.ui.screens.coding

import com.example.data.taskspine.SparkTaskEventRecord
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal const val META_ID = "meta/muse-ember-1.1"
internal val developmentModels = linkedMapOf(
    "z-ai/glm-5.3:free" to "GLM 5.3",
    "recursive/flint-v1.1:free" to "Flint 1.1",
    "nvidia/nemotron-3-ultra-550b-a55b:free" to "Nemotron 3 Ultra"
)
internal val terminalStates = setOf("verified", "warnings", "partial", "blocked", "failed", "cancelled")
internal fun String.humanize() = when (this) {
    "warnings" -> "Completed with warnings"
    "partial" -> "Partially completed"
    "waiting_approval" -> "Awaiting approval"
    "inspect" -> "Inspecting repository"
    "plan" -> "Planning changes"
    "preflight" -> "Reviewing the plan"
    "implement" -> "Implementing changes"
    "verify" -> "Checking the project"
    "visual" -> "Reviewing the interface"
    "final" -> "Final verification"
    else -> replace('_', ' ').replace('.', ' ').replaceFirstChar { it.uppercase() }
}

internal enum class CodingWorkspaceTab(val label: String) {
    ACTIVITY("Activity"), PREVIEW("Preview"), FILES("Files"), LOGS("Logs")
}

internal enum class BuildDepth(val label: String, val minutes: Int, val tokens: Int) {
    QUICK("Quick Edit", 15, 36000),
    STANDARD("Standard Build", 60, 120000),
    DEEP("Deep Build", 120, 260000),
    AUTONOMOUS("Autonomous Build", 240, 480000);
    val wire get() = name.lowercase(Locale.ROOT)
}

internal fun JSONArray?.entries(): List<JSONObject> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}
internal fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).map { array.getString(it) }
}
internal fun JSONObject.optionalText(key: String): String = if (isNull(key)) "" else optString(key)

internal data class StudioModel(
    val id: String, val name: String, val enabled: Boolean, val reason: String,
    val balance: Double? = null, val vision: Boolean = false
)
internal data class StudioCatalog(
    val models: List<StudioModel> = emptyList(),
    val worker: Boolean = false,
    val qaLimit: Double = 0.0,
    val optionalQa: Boolean = false
) {
    val qa get() = models.singleOrNull { it.id == META_ID }
    fun ready(id: String, requestQa: Boolean = !optionalQa) = worker && id in developmentModels &&
        (if (requestQa) qa?.enabled == true && qaLimit.isFinite() && qaLimit > 0 else optionalQa) &&
        models.singleOrNull { it.id == id }?.enabled == true
    fun model(id: String) = models.singleOrNull { it.id == id }

    companion object {
        fun parse(json: JSONObject): StudioCatalog {
            val entries = json.optJSONArray("models").entries()
            return StudioCatalog((developmentModels.keys + META_ID).map { id ->
                val info = entries.singleOrNull { it.optString("id") == id }
                val priceOk = info != null && info.has("paid") && info.optBoolean("paid") == (id == META_ID)
                val valid = priceOk && info?.optBoolean("enabled") == true
                StudioModel(id, info?.optionalText("label").orEmpty().ifBlank { developmentModels[id] ?: "Meta QA" },
                    valid, info?.optionalText("reason").orEmpty().ifBlank {
                        if (valid) "Available" else "Awaiting provider validation"
                    }, info?.optDouble("remainingUsd")?.takeIf { it.isFinite() },
                    info?.optBoolean("vision") == true)
            }, json.optBoolean("worker"), json.optDouble("qaCap", 0.0), json.optBoolean("optionalQa", false))
        }
    }
}

internal data class RecentTask(
    val id: String, val project: String, val name: String, val status: String,
    val stage: String, val model: String, val updated: Long
) {
    val finished get() = status in terminalStates
    companion object {
        fun parse(json: JSONObject) = RecentTask(json.getString("taskId"), json.getString("projectId"),
            json.getString("name"), json.getString("status"), json.getString("stage"),
            json.getString("modelId"), json.optLong("updated"))
    }
}

internal data class StudioNode(
    val key: String, val title: String, val role: String, val status: String,
    val weight: Int, val paths: List<String>, val depends: List<String>, val acceptance: String = ""
)
internal data class StudioCheck(val action: String, val exit: Int?, val skipped: Boolean, val output: String) {
    val label get() = when {
        skipped -> "Skipped"
        exit == null -> "No exit code"
        exit == 0 -> "Passed"
        else -> "Failed · $exit"
    }
}
internal data class Snapshot(val id: String, val label: String, val at: Long)
internal data class StudioTask(
    val recent: RecentTask, val seq: Long, val prompt: String, val rules: String,
    val steps: List<StudioNode>, val active: Set<String>, val checks: List<StudioCheck>,
    val changes: List<String>, val snapshots: List<Snapshot>, val approval: JSONObject?,
    val plan: JSONObject?, val queued: Int, val hasPreview: Boolean,
    val used: Int, val budget: Int, val spent: Double, val calls: Int, val elapsed: Long,
    val runningSince: Long, val deadline: Long, val depth: String, val minutes: Int,
    val reports: List<JSONObject>, val filesCount: Int, val hasBefore: Boolean,
    val activeWorkers: Int, val pendingChecks: List<String>, val passedTests: Int?,
    val qaEnabled: Boolean = true
) {
    val id get() = recent.id
    val status get() = recent.status
    val finished get() = recent.finished
    val done get() = steps.count { it.status == "done" }
    val progress: Float? get() {
        val total = steps.sumOf { it.weight.toLong() }
        return if (steps.isEmpty() || total <= 0) null else
            steps.filter { it.status == "done" }.sumOf { it.weight.toLong() }.toFloat() / total
    }
    fun duration(nowMs: Long): Long = elapsed +
        if (runningSince > 0 && !finished) (nowMs - runningSince).coerceAtLeast(0L) else 0L

    companion object {
        fun parse(json: JSONObject) = StudioTask(
            RecentTask.parse(json), json.getLong("seq"), json.getString("prompt"), json.optionalText("rules"),
            json.optJSONArray("tasks").entries().map {
                StudioNode(it.getString("key"), it.getString("title"), it.optString("role"),
                    it.optString("status"), it.optInt("weight", 1).coerceAtLeast(0), it.strings("paths"),
                    it.strings("depends"), it.optionalText("acceptance"))
            }, json.strings("active").toSet(), json.optJSONArray("checks").entries().map {
                StudioCheck(it.optString("action"), if (it.isNull("exit")) null else it.getInt("exit"),
                    it.optBoolean("skipped"), it.optionalText("output"))
            }, json.strings("changes"), json.optJSONArray("checkpoints").entries().map {
                Snapshot(it.getString("id"), it.optString("label"), it.optLong("atMs"))
            }, json.optJSONObject("approval"), json.optJSONObject("plan"), json.optInt("queuedInstructions"),
            json.optBoolean("hasPreview"), json.optInt("used"), json.optInt("tokens"),
            json.optDouble("spent", 0.0), json.optInt("calls"), json.optLong("runMs"),
            json.optLong("runningSince"), json.optLong("deadline"), json.optString("depth"),
            json.optInt("minutes"), json.optJSONArray("reports").entries(), json.optInt("filesCount"),
            json.optBoolean("hasBefore"), json.optInt("activeWorkers", 0).coerceAtLeast(0),
            json.optJSONObject("verification")?.strings("pending").orEmpty(),
            json.optJSONObject("verification")?.optInt("verifiedChecks", -1)?.takeIf { it >= 0 },
            json.optBoolean("qaEnabled", true))
    }
}

internal data class FileChange(val kind: String, val patch: String, val added: Int, val removed: Int)
internal data class StudioFiles(
    val files: Map<String, String> = emptyMap(), val changes: Map<String, FileChange> = emptyMap(),
    val sequence: Long = -1
) {
    companion object {
        fun parse(json: JSONObject): StudioFiles {
            val raw = json.getJSONObject("files")
            val files = raw.keys().asSequence().associateWith { raw.getString(it) }
            return StudioFiles(files, json.optJSONArray("changes").entries().associate {
                it.getString("path") to FileChange(it.getString("kind"), it.getString("patch"),
                    it.optInt("added"), it.optInt("removed"))
            }, json.getLong("sequenceNumber"))
        }
    }
}

/** Summaries may be newer than the event cursor. Only contiguous events advance replay. */
internal data class StudioTimeline(
    val taskId: String, val uid: String, val sequence: Long = 0,
    val events: List<SparkTaskEventRecord> = emptyList(), val lastEdit: Long = 0
) {
    fun reduce(event: SparkTaskEventRecord): StudioTimeline {
        if (event.taskId != taskId || event.uid != uid || event.sequence <= sequence) return this
        if (event.sequence != sequence + 1) throw MissingStudioEvent()
        val edit = event.eventType in setOf("file.modified", "task.restored", "task.edited")
        return copy(sequence = event.sequence, events = (events + event).takeLast(1000),
            lastEdit = if (edit) event.sequence else lastEdit)
    }
}

internal class MissingStudioEvent : Exception()
internal fun studioDuration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    val hours = seconds / 3600
    return (if (hours > 0) "${hours}h " else "") + "${seconds / 60 % 60}m ${seconds % 60}s"
}
