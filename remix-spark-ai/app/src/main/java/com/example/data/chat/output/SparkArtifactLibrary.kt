package com.example.data.chat.output

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

enum class SparkArtifactKind(val wireName: String, val label: String) {
    UI("ui", "UI"),
    CHART("chart", "Chart"),
    FILETREE("filetree", "Roadmap"),
    IMAGES("images", "Gallery"),
    COMPARE("compare", "Compare");

    companion object {
        fun fromWire(raw: String?): SparkArtifactKind =
            entries.firstOrNull { it.wireName.equals(raw?.trim(), ignoreCase = true) } ?: UI
    }
}

data class SparkArtifactVersion(
    val version: Int,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val note: String = ""
)

data class SparkArtifactRecord(
    val id: String,
    val kind: SparkArtifactKind,
    val title: String,
    val payloadJson: String,
    val versions: List<SparkArtifactVersion>,
    val chatId: String = "",
    val messageId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val latestVersionNumber: Int
        get() = versions.maxOfOrNull { it.version } ?: 1
}

/**
 * §6 A2 — Tracks which UI artifact IDs have already auto-opened during this app session
 * so scrolling or re-entering a chat never unexpectedly re-opens an artifact.
 */
object SparkAutoOpenRegistry {
    private val openedIds = Collections.synchronizedSet(mutableSetOf<String>())

    fun tryClaimAutoOpen(artifactKey: String): Boolean {
        if (artifactKey.isBlank()) return false
        return openedIds.add(artifactKey)
    }

    fun markOpened(artifactKey: String) {
        if (artifactKey.isNotBlank()) openedIds.add(artifactKey)
    }

    fun resetForTests() {
        openedIds.clear()
    }
}

/**
 * §6 — Enforces a hard maximum of 2 live sandboxed WebViews at any time to protect
 * low-RAM Android devices and prevent GPU surface bloat.
 */
object SparkWebViewGuard {
    const val MAX_ACTIVE_WEBVIEWS = 2
    private val activeCount = AtomicInteger(0)

    fun tryAcquire(): Boolean {
        while (true) {
            val current = activeCount.get()
            if (current >= MAX_ACTIVE_WEBVIEWS) return false
            if (activeCount.compareAndSet(current, current + 1)) return true
        }
    }

    fun release() {
        activeCount.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    fun currentCount(): Int = activeCount.get()
}

/**
 * §7 N2 — Local Artifact Library persisted cleanly in `context.filesDir/spark_artifact_library.json`.
 * Zero external permissions, instant search/filter/rename/duplicate/delete, and multi-version history.
 */
object SparkArtifactLibrary {
    private const val FILE_NAME = "spark_artifact_library.json"
    private const val MAX_RECORDS = 120

    private val _artifacts = MutableStateFlow<List<SparkArtifactRecord>>(emptyList())
    val artifacts: StateFlow<List<SparkArtifactRecord>> = _artifacts.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var storageFile: File? = null

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            storageFile = file
            _artifacts.value = readFromDisk(file)
            initialized = true
        }
    }

    fun upsertUiArtifact(
        context: Context,
        payload: SparkUiPreviewPayload,
        chatId: String = "",
        messageId: String = ""
    ) {
        ensureLoaded(context)
        val serialized = JSONObject().apply {
            put("id", payload.id)
            put("title", payload.title)
            put("html", payload.html)
            put("version", payload.version)
            put("note", payload.note)
        }.toString()
        upsertRecord(
            id = payload.id.ifBlank { "ui_${payload.title.hashCode()}" },
            kind = SparkArtifactKind.UI,
            title = payload.title.ifBlank { "Interactive UI" },
            payloadJson = serialized,
            versionNumber = payload.version.coerceAtLeast(1),
            chatId = chatId,
            messageId = messageId,
            note = payload.note
        )
    }

    fun upsertChartArtifact(
        context: Context,
        payload: SparkChartPayload,
        chatId: String = "",
        messageId: String = ""
    ) {
        ensureLoaded(context)
        val serialized = JSONObject().apply {
            put("id", payload.id)
            put("title", payload.title)
            put("variant", payload.chartType.wire)
            put("xLabel", payload.xLabel)
            put("yLabel", payload.yLabel)
            put("unit", payload.unit)
            payload.source?.let { put("source", it) }
            put("x", JSONArray(payload.labels))
            put("series", JSONArray().apply {
                payload.series.forEach { s ->
                    put(JSONObject().apply {
                        put("name", s.name)
                        put("values", JSONArray(s.values))
                    })
                }
            })
        }.toString()
        val stableId = "chart_${payload.title.lowercase().replace(Regex("[^a-z0-9]"), "").take(24)}_${payload.labels.size}"
        upsertRecord(
            id = stableId,
            kind = SparkArtifactKind.CHART,
            title = payload.title.ifBlank { "Chart" },
            payloadJson = serialized,
            versionNumber = 1,
            chatId = chatId,
            messageId = messageId
        )
    }

    fun upsertFileTreeArtifact(
        context: Context,
        payload: SparkFileTreePayload,
        chatId: String = "",
        messageId: String = ""
    ) {
        ensureLoaded(context)
        val serialized = JSONObject().apply {
            put("title", payload.title)
            put("phases", JSONArray().apply {
                payload.phases.forEach { phase ->
                    put(JSONObject().apply {
                        put("name", phase.name)
                        put("files", JSONArray().apply {
                            phase.items.forEach { item ->
                                put(JSONObject().apply {
                                    put("path", item.path)
                                    put("badge", item.action.badge)
                                    put("note", item.note)
                                    item.starterCode?.let { put("code", it) }
                                })
                            }
                        })
                    })
                }
            })
        }.toString()
        val stableId = "tree_${payload.title.lowercase().replace(Regex("[^a-z0-9]"), "").take(24)}"
        upsertRecord(
            id = stableId,
            kind = SparkArtifactKind.FILETREE,
            title = payload.title.ifBlank { "Roadmap" },
            payloadJson = serialized,
            versionNumber = 1,
            chatId = chatId,
            messageId = messageId
        )
    }

    fun upsertImagesArtifact(
        context: Context,
        payload: SparkImagesPayload,
        chatId: String = "",
        messageId: String = ""
    ) {
        ensureLoaded(context)
        val serialized = JSONObject().apply {
            put("title", payload.title)
            put("layout", payload.layout.name.lowercase())
            put("query", payload.query)
            put("items", JSONArray().apply {
                payload.items.forEach { q ->
                    put(JSONObject().apply {
                        put("query", q.query)
                        q.caption?.let { put("caption", it) }
                        put("intent", q.intent)
                    })
                }
            })
        }.toString()
        val stableId = "img_${payload.title.lowercase().replace(Regex("[^a-z0-9]"), "").take(24)}"
        upsertRecord(
            id = stableId,
            kind = SparkArtifactKind.IMAGES,
            title = payload.title.ifBlank { "Gallery" },
            payloadJson = serialized,
            versionNumber = 1,
            chatId = chatId,
            messageId = messageId
        )
    }

    fun renameArtifact(context: Context, id: String, newTitle: String) {
        ensureLoaded(context)
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        val updated = _artifacts.value.map { rec ->
            if (rec.id == id) rec.copy(title = clean, updatedAt = System.currentTimeMillis()) else rec
        }
        _artifacts.value = updated
        persistAsync(updated)
    }

    fun deleteArtifact(context: Context, id: String) {
        ensureLoaded(context)
        val updated = _artifacts.value.filterNot { it.id == id }
        _artifacts.value = updated
        persistAsync(updated)
    }

    fun duplicateArtifact(context: Context, id: String): SparkArtifactRecord? {
        ensureLoaded(context)
        val original = _artifacts.value.firstOrNull { it.id == id } ?: return null
        val now = System.currentTimeMillis()
        val copy = original.copy(
            id = "${original.kind.wireName}_${UUID.randomUUID().toString().take(8)}",
            title = "${original.title} (Copy)",
            createdAt = now,
            updatedAt = now
        )
        val updated = (listOf(copy) + _artifacts.value).take(MAX_RECORDS)
        _artifacts.value = updated
        persistAsync(updated)
        return copy
    }

    fun findById(id: String): SparkArtifactRecord? = _artifacts.value.firstOrNull { it.id == id }

    fun search(query: String, kindFilter: SparkArtifactKind? = null): List<SparkArtifactRecord> {
        val q = query.trim().lowercase()
        return _artifacts.value.filter { rec ->
            (kindFilter == null || rec.kind == kindFilter) &&
                (q.isEmpty() || rec.title.lowercase().contains(q) || rec.kind.label.lowercase().contains(q))
        }
    }

    private fun upsertRecord(
        id: String,
        kind: SparkArtifactKind,
        title: String,
        payloadJson: String,
        versionNumber: Int,
        chatId: String,
        messageId: String,
        note: String = ""
    ) {
        val now = System.currentTimeMillis()
        val current = _artifacts.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == id }
        if (existingIdx >= 0) {
            val existing = current[existingIdx]
            val alreadyHasPayload = existing.versions.any { it.payloadJson == payloadJson }
            val nextVersions = if (alreadyHasPayload) {
                existing.versions
            } else {
                val nextVer = maxOf(versionNumber, existing.latestVersionNumber + 1)
                (existing.versions + SparkArtifactVersion(nextVer, payloadJson, now, note)).takeLast(12)
            }
            val updatedRec = existing.copy(
                title = title.ifBlank { existing.title },
                payloadJson = payloadJson,
                versions = nextVersions,
                updatedAt = now
            )
            current.removeAt(existingIdx)
            current.add(0, updatedRec)
        } else {
            val rec = SparkArtifactRecord(
                id = id,
                kind = kind,
                title = title,
                payloadJson = payloadJson,
                versions = listOf(SparkArtifactVersion(versionNumber, payloadJson, now, note)),
                chatId = chatId,
                messageId = messageId,
                createdAt = now,
                updatedAt = now
            )
            current.add(0, rec)
        }
        val trimmed = current.take(MAX_RECORDS)
        _artifacts.value = trimmed
        persistAsync(trimmed)
    }

    private fun persistAsync(records: List<SparkArtifactRecord>) {
        val file = storageFile ?: return
        Thread {
            try {
                writeToDisk(file, records)
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun writeToDisk(file: File, records: List<SparkArtifactRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(JSONObject().apply {
                put("id", rec.id)
                put("kind", rec.kind.wireName)
                put("title", rec.title)
                put("payloadJson", rec.payloadJson)
                put("chatId", rec.chatId)
                put("messageId", rec.messageId)
                put("createdAt", rec.createdAt)
                put("updatedAt", rec.updatedAt)
                put("versions", JSONArray().apply {
                    rec.versions.forEach { v ->
                        put(JSONObject().apply {
                            put("version", v.version)
                            put("payloadJson", v.payloadJson)
                            put("createdAt", v.createdAt)
                            put("note", v.note)
                        })
                    }
                })
            })
        }
        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString())
            tmp.delete()
        }
    }

    private fun readFromDisk(file: File): List<SparkArtifactRecord> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            val list = mutableListOf<SparkArtifactRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim()
                val payloadJson = obj.optString("payloadJson")
                if (id.isEmpty() || payloadJson.isEmpty()) continue
                val versArr = obj.optJSONArray("versions")
                val versions = mutableListOf<SparkArtifactVersion>()
                if (versArr != null) {
                    for (j in 0 until versArr.length()) {
                        val vo = versArr.optJSONObject(j) ?: continue
                        val vp = vo.optString("payloadJson")
                        if (vp.isNotEmpty()) {
                            versions.add(
                                SparkArtifactVersion(
                                    version = vo.optInt("version", j + 1),
                                    payloadJson = vp,
                                    createdAt = vo.optLong("createdAt", 0L),
                                    note = vo.optString("note", "")
                                )
                            )
                        }
                    }
                }
                if (versions.isEmpty()) {
                    versions.add(SparkArtifactVersion(1, payloadJson, obj.optLong("createdAt", 0L)))
                }
                list.add(
                    SparkArtifactRecord(
                        id = id,
                        kind = SparkArtifactKind.fromWire(obj.optString("kind")),
                        title = title.ifBlank { "Untitled Artifact" },
                        payloadJson = payloadJson,
                        versions = versions,
                        chatId = obj.optString("chatId", ""),
                        messageId = obj.optString("messageId", ""),
                        createdAt = obj.optLong("createdAt", 0L),
                        updatedAt = obj.optLong("updatedAt", 0L)
                    )
                )
            }
            list.sortedByDescending { it.updatedAt }
        }.getOrElse { emptyList() }
    }
}
