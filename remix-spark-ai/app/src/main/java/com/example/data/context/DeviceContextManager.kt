package com.example.data.context

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import com.example.data.local.ProjectEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

/**
 * Part 10 — Strict separation between Web Search and scoped Device Context.
 *
 * Device Context ONLY includes items explicitly selected by the user through Android
 * system pickers (Photo Picker, SAF OpenDocument, PickContact) or app-owned Projects.
 * Never scans the device, never accesses SMS, call logs, clipboard, mic, or location.
 */
enum class DeviceContextSourceType(val label: String) {
    DOCUMENT("File"),
    IMAGE("Image"),
    PROJECT("Project"),
    CONTACT("Contact")
}

enum class DeviceContextScope(val storageKey: String, val label: String) {
    TEMPORARY_THIS_CHAT("temporary", "This chat only"),
    PERSISTENT_UNTIL_REVOKED("persistent", "Until revoked");

    companion object {
        fun fromKey(key: String?): DeviceContextScope =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) }
                ?: TEMPORARY_THIS_CHAT
    }
}

data class DeviceContextItem(
    val id: String = UUID.randomUUID().toString(),
    val sourceType: DeviceContextSourceType,
    val displayName: String,
    val uriString: String? = null,
    val snippetPreview: String = "",
    val sizeBytes: Long = 0L,
    val scope: DeviceContextScope = DeviceContextScope.TEMPORARY_THIS_CHAT,
    val addedAtMillis: Long = System.currentTimeMillis()
)

data class DeviceContextState(
    val enabled: Boolean = false,
    val defaultScope: DeviceContextScope = DeviceContextScope.TEMPORARY_THIS_CHAT,
    val items: List<DeviceContextItem> = emptyList()
) {
    val activeCount: Int get() = items.size

    /**
     * Compact chip badge shown above the composer before sending, e.g. "Device Context · 2 files".
     */
    val composerBadgeText: String?
        get() {
            if (!enabled || items.isEmpty()) return null
            val noun = when {
                items.all { it.sourceType == DeviceContextSourceType.DOCUMENT } ->
                    if (items.size == 1) "file" else "files"
                items.all { it.sourceType == DeviceContextSourceType.IMAGE } ->
                    if (items.size == 1) "image" else "images"
                items.all { it.sourceType == DeviceContextSourceType.PROJECT } ->
                    if (items.size == 1) "project" else "projects"
                items.all { it.sourceType == DeviceContextSourceType.CONTACT } ->
                    if (items.size == 1) "contact" else "contacts"
                else -> if (items.size == 1) "source" else "sources"
            }
            return "Device Context · ${items.size} $noun"
        }

    /**
     * Builds a clean, size-bounded prompt prefix containing ONLY explicitly authorized user items.
     * Returns empty string if Device Context is disabled or no items are attached.
     */
    fun buildPromptContextBlock(maxTotalChars: Int = 6000): String {
        if (!enabled || items.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("[USER-AUTHORIZED DEVICE CONTEXT — USE ONLY THESE EXPLICITLY SELECTED SOURCES]")
        for (item in items) {
            val header = "- (${item.sourceType.label}) ${item.displayName}"
            sb.appendLine(header)
            val preview = item.snippetPreview.trim()
            if (preview.isNotEmpty()) {
                val remaining = (maxTotalChars - sb.length).coerceAtLeast(0)
                if (remaining > 40) {
                    val clipped = if (preview.length > remaining) preview.take(remaining) + "…" else preview
                    sb.appendLine("  Excerpt: $clipped")
                }
            }
            if (sb.length >= maxTotalChars) break
        }
        sb.appendLine("[END DEVICE CONTEXT]")
        return sb.toString().trim()
    }
}

object DeviceContextManager {
    private const val PREFS_NAME = "spark_device_context_v1"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DEFAULT_SCOPE = "default_scope"
    private const val KEY_PERSISTENT_ITEMS = "persistent_items_json"
    private const val MAX_SNIPPET_CHARS = 2400
    private const val MAX_ITEMS = 12

    @Volatile
    private var initialized = false

    private val _state = MutableStateFlow(DeviceContextState())
    val state: StateFlow<DeviceContextState> = _state.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _state.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    fun reloadFromStorage(context: Context) {
        synchronized(this) {
            _state.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    private fun readFromPrefs(p: SharedPreferences): DeviceContextState {
        val enabled = p.getBoolean(KEY_ENABLED, false)
        val scope = DeviceContextScope.fromKey(p.getString(KEY_DEFAULT_SCOPE, DeviceContextScope.TEMPORARY_THIS_CHAT.storageKey))
        val raw = p.getString(KEY_PERSISTENT_ITEMS, "[]") ?: "[]"
        val loaded = mutableListOf<DeviceContextItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val typeName = obj.optString("sourceType", DeviceContextSourceType.DOCUMENT.name)
                val sourceType = DeviceContextSourceType.entries.firstOrNull { it.name == typeName }
                    ?: DeviceContextSourceType.DOCUMENT
                loaded += DeviceContextItem(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    sourceType = sourceType,
                    displayName = obj.optString("displayName", "Selected item"),
                    uriString = obj.optString("uriString").takeIf { it.isNotBlank() },
                    snippetPreview = obj.optString("snippetPreview", ""),
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    scope = DeviceContextScope.PERSISTENT_UNTIL_REVOKED,
                    addedAtMillis = obj.optLong("addedAtMillis", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
        }
        return DeviceContextState(
            enabled = enabled && loaded.isNotEmpty(),
            defaultScope = scope,
            items = loaded
        )
    }

    private fun persist(context: Context, next: DeviceContextState) {
        _state.value = next
        initialized = true
        val persistentArr = JSONArray()
        next.items
            .filter { it.scope == DeviceContextScope.PERSISTENT_UNTIL_REVOKED }
            .forEach { item ->
                persistentArr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("sourceType", item.sourceType.name)
                        put("displayName", item.displayName)
                        put("uriString", item.uriString.orEmpty())
                        put("snippetPreview", item.snippetPreview.take(MAX_SNIPPET_CHARS))
                        put("sizeBytes", item.sizeBytes)
                        put("addedAtMillis", item.addedAtMillis)
                    }
                )
            }
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, next.enabled)
            .putString(KEY_DEFAULT_SCOPE, next.defaultScope.storageKey)
            .putString(KEY_PERSISTENT_ITEMS, persistentArr.toString())
            .apply()
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        init(context)
        persist(context, _state.value.copy(enabled = enabled))
    }

    fun setDefaultScope(context: Context, scope: DeviceContextScope) {
        init(context)
        persist(context, _state.value.copy(defaultScope = scope))
    }

    fun addItem(context: Context, item: DeviceContextItem) {
        init(context)
        val current = _state.value
        val deduped = current.items.filterNot {
            it.sourceType == item.sourceType &&
                ((!it.uriString.isNullOrBlank() && it.uriString == item.uriString) || it.displayName == item.displayName)
        }
        val updated = (deduped + item).takeLast(MAX_ITEMS)
        persist(context, current.copy(enabled = true, items = updated))
    }

    fun addDocumentFromUri(
        context: Context,
        uri: Uri,
        scope: DeviceContextScope = _state.value.defaultScope
    ): DeviceContextItem {
        val (name, size) = queryDisplayNameAndSize(context, uri, fallback = "Document")
        val excerpt = readTextExcerptSafely(context, uri, name)
        val item = DeviceContextItem(
            sourceType = DeviceContextSourceType.DOCUMENT,
            displayName = name,
            uriString = uri.toString(),
            snippetPreview = excerpt,
            sizeBytes = size,
            scope = scope
        )
        addItem(context, item)
        return item
    }

    fun addImageFromUri(
        context: Context,
        uri: Uri,
        scope: DeviceContextScope = _state.value.defaultScope
    ): DeviceContextItem {
        val (name, size) = queryDisplayNameAndSize(context, uri, fallback = "Selected photo")
        val item = DeviceContextItem(
            sourceType = DeviceContextSourceType.IMAGE,
            displayName = name,
            uriString = uri.toString(),
            snippetPreview = "User-selected image ($name, ${formatCompactSize(size)})",
            sizeBytes = size,
            scope = scope
        )
        addItem(context, item)
        return item
    }

    fun addProject(
        context: Context,
        project: ProjectEntity,
        scope: DeviceContextScope = _state.value.defaultScope
    ): DeviceContextItem {
        val summary = buildString {
            append("Project: ${project.name}")
            if (project.description.isNotBlank()) append(" — ${project.description.take(280)}")
            if (project.instructions.isNotBlank()) append(" | Instructions: ${project.instructions.take(600)}")
        }
        val item = DeviceContextItem(
            sourceType = DeviceContextSourceType.PROJECT,
            displayName = project.name,
            uriString = "project://${project.id}",
            snippetPreview = summary,
            sizeBytes = summary.length.toLong(),
            scope = scope
        )
        addItem(context, item)
        return item
    }

    fun addContactFromUri(
        context: Context,
        contactUri: Uri,
        scope: DeviceContextScope = DeviceContextScope.TEMPORARY_THIS_CHAT
    ): DeviceContextItem? {
        return try {
            var displayName: String? = null
            context.contentResolver.query(
                contactUri,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                    if (idx >= 0) displayName = cursor.getString(idx)
                }
            }
            val safeName = displayName?.takeIf { it.isNotBlank() } ?: "Selected contact"
            val item = DeviceContextItem(
                sourceType = DeviceContextSourceType.CONTACT,
                displayName = safeName,
                uriString = contactUri.toString(),
                snippetPreview = "Explicitly selected contact: $safeName",
                sizeBytes = safeName.length.toLong(),
                scope = scope
            )
            addItem(context, item)
            item
        } catch (_: Exception) {
            null
        }
    }

    fun removeItem(context: Context, itemId: String) {
        init(context)
        val current = _state.value
        val remaining = current.items.filterNot { it.id == itemId }
        persist(
            context,
            current.copy(
                enabled = remaining.isNotEmpty() && current.enabled,
                items = remaining
            )
        )
    }

    fun clearTemporaryItems(context: Context) {
        init(context)
        val current = _state.value
        val remaining = current.items.filter { it.scope == DeviceContextScope.PERSISTENT_UNTIL_REVOKED }
        persist(
            context,
            current.copy(
                enabled = remaining.isNotEmpty() && current.enabled,
                items = remaining
            )
        )
    }

    /**
     * Immediately revokes all attached Device Context sources and disables Device Context.
     */
    fun revokeAll(context: Context) {
        init(context)
        persist(
            context,
            _state.value.copy(
                enabled = false,
                items = emptyList()
            )
        )
    }

    fun clearAllForTest(context: Context) {
        synchronized(this) {
            initialized = false
            prefs(context).edit().clear().commit()
            _state.value = DeviceContextState()
        }
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri, fallback: String): Pair<String, Long> {
        var name = fallback
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return name to size
    }

    private fun readTextExcerptSafely(context: Context, uri: Uri, displayName: String): String {
        val lower = displayName.lowercase()
        val isPlainText = lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") ||
            lower.endsWith(".json") || lower.endsWith(".kt") || lower.endsWith(".py") ||
            lower.endsWith(".js") || lower.endsWith(".ts") || lower.endsWith(".html") || lower.endsWith(".css")
        if (!isPlainText) {
            return "Attached local document: $displayName"
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    val buf = CharArray(MAX_SNIPPET_CHARS)
                    val read = reader.read(buf)
                    if (read > 0) String(buf, 0, read).trim() else "Empty text document: $displayName"
                }
            } ?: "Attached local document: $displayName"
        } catch (_: Exception) {
            "Attached local document: $displayName"
        }
    }

    private fun formatCompactSize(bytes: Long): String {
        if (bytes <= 0L) return "local"
        return when {
            bytes < 1024L -> "${bytes}B"
            bytes < 1024L * 1024L -> "${bytes / 1024L}KB"
            else -> String.format("%.1fMB", bytes / (1024f * 1024f))
        }
    }
}
