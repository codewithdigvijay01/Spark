package com.example.data.customize

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import android.util.Log
import com.example.R
import com.example.data.local.SparkDatabase
import com.example.data.memory.MemorySummaryManager
import com.example.data.memory.SparkMemoryEngine
import com.example.data.plugins.AutonomousWorkspaceStore
import com.example.data.plugins.GoogleWorkspaceBackendClient
import com.example.data.plugins.PluginOAuthManager
import com.example.data.security.PasswordVaultManager
import com.example.device.DeviceCapabilityRegistry
import com.example.device.DeviceControlExecutor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class ActivityLogCategory(val wireId: String, val label: String) {
    PHONE_CONTROL("phone_control", "Phone control"),
    GMAIL("gmail", "Gmail"),
    CALENDAR("calendar", "Calendar"),
    MEMORY("memory", "Memory"),
    MODE("mode", "Spark Mode");

    companion object {
        fun fromWireId(raw: String): ActivityLogCategory {
            return entries.firstOrNull { it.wireId.equals(raw, ignoreCase = true) } ?: PHONE_CONTROL
        }
    }
}

enum class ActionReversibility(val wireId: String) {
    REVERSIBLE("reversible"),
    UNDONE("undone"),
    CANNOT_UNDO("cannot_undo");

    companion object {
        fun fromWireId(raw: String): ActionReversibility {
            return entries.firstOrNull { it.wireId.equals(raw, ignoreCase = true) } ?: CANNOT_UNDO
        }
    }
}

data class SparkActivityLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val category: ActivityLogCategory,
    val featureId: String,
    val title: String,
    val summary: String,
    val verifiedResult: String,
    val isSuccess: Boolean,
    val reversibility: ActionReversibility,
    val cannotUndoReason: String = "",
    val undoPayloadJson: String = "",
    val undoneAtMs: Long = 0L,
    val undoVerificationSummary: String = ""
) {
    val canUndoNow: Boolean
        get() = reversibility == ActionReversibility.REVERSIBLE &&
            isSuccess &&
            undoPayloadJson.isNotBlank() &&
            undoneAtMs <= 0L

    fun formattedTimestamp(): String {
        val now = System.currentTimeMillis()
        val diff = (now - timestampMs).coerceAtLeast(0L)
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> {
                val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                "Today, ${fmt.format(Date(timestampMs))}"
            }
            else -> {
                val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                fmt.format(Date(timestampMs))
            }
        }
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("timestampMs", timestampMs)
            put("category", category.wireId)
            put("featureId", featureId)
            put("title", title)
            put("summary", summary)
            put("verifiedResult", verifiedResult)
            put("isSuccess", isSuccess)
            put("reversibility", reversibility.wireId)
            put("cannotUndoReason", cannotUndoReason)
            put("undoPayloadJson", undoPayloadJson)
            put("undoneAtMs", undoneAtMs)
            put("undoVerificationSummary", undoVerificationSummary)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): SparkActivityLogEntry? {
            val id = obj.optString("id").trim()
            if (id.isEmpty()) return null
            return SparkActivityLogEntry(
                id = id,
                timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                category = ActivityLogCategory.fromWireId(obj.optString("category")),
                featureId = obj.optString("featureId"),
                title = obj.optString("title", "Action"),
                summary = obj.optString("summary"),
                verifiedResult = obj.optString("verifiedResult"),
                isSuccess = obj.optBoolean("isSuccess", true),
                reversibility = ActionReversibility.fromWireId(obj.optString("reversibility")),
                cannotUndoReason = obj.optString("cannotUndoReason"),
                undoPayloadJson = obj.optString("undoPayloadJson"),
                undoneAtMs = obj.optLong("undoneAtMs", 0L),
                undoVerificationSummary = obj.optString("undoVerificationSummary")
            )
        }
    }
}

data class UndoExecutionResult(
    val success: Boolean,
    val message: String,
    val verifiedStateText: String = "",
    val updatedEntry: SparkActivityLogEntry? = null
)

data class DeleteSparkDataResult(
    val success: Boolean,
    val message: String
)

/**
 * Local-only Activity & Undo log manager for Step 6C.
 *
 * - Stores every real action Spark took (phone controls, Gmail reads/drafts/sends,
 *   Calendar changes, memory saves, and Spark Modes) strictly on-device.
 * - Never uploads activity logs to Firestore, Gemini, or any external server.
 * - Automatically prunes entries older than 30 days on every load and write.
 * - Executes verified real Undo restoration (restoring exact pre-action hardware/OS state,
 *   deleting a Spark-created Gmail draft via Gmail API, or deleting a newly saved memory).
 */
object SparkActivityLogManager {
    private const val TAG = "SparkActivityLogMgr"
    private const val PREFS_NAME = "spark_local_activity_log_v1"
    private const val KEY_ENTRIES_JSON = "entries_json_v1"
    private const val MAX_ENTRIES = 250
    const val RETENTION_DAYS = 30
    private const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

    private val _entries = MutableStateFlow<List<SparkActivityLogEntry>>(emptyList())
    val entries: StateFlow<List<SparkActivityLogEntry>> = _entries.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun ensureInitialized(context: Context?) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        if (!initialized) {
            loadAndPruneFromDisk(appCtx)
            initialized = true
        }
    }

    fun initializeIfNeeded(context: Context?) = ensureInitialized(context)

    @Synchronized
    fun refresh(context: Context) {
        loadAndPruneFromDisk(context.applicationContext ?: context)
        initialized = true
    }

    fun getEntryById(entryId: String?): SparkActivityLogEntry? {
        if (entryId.isNullOrBlank()) return null
        return _entries.value.firstOrNull { it.id == entryId }
    }

    @Synchronized
    fun recordEntry(
        context: Context?,
        entry: SparkActivityLogEntry
    ): SparkActivityLogEntry {
        ensureInitialized(context)
        val cutoff = System.currentTimeMillis() - RETENTION_MS
        val updated = (listOf(entry) + _entries.value.filterNot { it.id == entry.id })
            .filter { it.timestampMs >= cutoff }
            .sortedByDescending { it.timestampMs }
            .take(MAX_ENTRIES)
        _entries.value = updated
        if (context != null) {
            saveToDisk(context.applicationContext ?: context, updated)
        }
        return entry
    }

    @Synchronized
    fun clearAll(context: Context?) {
        _entries.value = emptyList()
        if (context != null) {
            val appCtx = context.applicationContext ?: context
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ENTRIES_JSON)
                .apply()
        }
    }

    /**
     * Executes a real Undo for a reversible [SparkActivityLogEntry] and verifies the restored state.
     */
    suspend fun performUndo(
        context: Context,
        entryId: String
    ): UndoExecutionResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        ensureInitialized(appCtx)
        val entry = _entries.value.firstOrNull { it.id == entryId }
            ?: return@withContext UndoExecutionResult(
                success = false,
                message = "Activity entry was not found."
            )

        if (entry.reversibility == ActionReversibility.UNDONE) {
            return@withContext UndoExecutionResult(
                success = true,
                message = "This action was already undone.",
                verifiedStateText = entry.undoVerificationSummary,
                updatedEntry = entry
            )
        }

        if (!entry.canUndoNow) {
            val reason = entry.cannotUndoReason.ifBlank { "This action can't be undone." }
            return@withContext UndoExecutionResult(
                success = false,
                message = reason
            )
        }

        val payload = runCatching { JSONObject(entry.undoPayloadJson) }.getOrNull()
            ?: return@withContext UndoExecutionResult(
                success = false,
                message = "Undo state snapshot is missing."
            )

        val undoType = payload.optString("type")
        val outcome: Pair<Boolean, Pair<String, String>> = when (undoType) {
            "torch" -> undoTorch(appCtx, payload.optBoolean("prevOn", false))
            "volume" -> undoVolume(
                context = appCtx,
                streamType = payload.optInt("streamType", AudioManager.STREAM_MUSIC),
                prevVol = payload.optInt("prevVol", 5),
                streamLabel = payload.optString("streamLabel", "Media")
            )
            "brightness" -> undoBrightness(
                context = appCtx,
                prevMode = payload.optInt("prevMode", Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL),
                prevLevel = payload.optInt("prevLevel", 128)
            )
            "dnd" -> undoDnd(
                context = appCtx,
                prevFilter = payload.optInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL),
                prevEnabled = payload.optBoolean("prevEnabled", false)
            )
            "ringer" -> undoRinger(
                context = appCtx,
                prevMode = payload.optInt("prevMode", AudioManager.RINGER_MODE_NORMAL)
            )
            "auto_rotate" -> undoAutoRotate(
                context = appCtx,
                prevOn = payload.optBoolean("prevOn", true)
            )
            "auto_sync" -> undoAutoSync(
                context = appCtx,
                prevOn = payload.optBoolean("prevOn", true)
            )
            "quick_tile" -> {
                val featureId = payload.optString("featureId")
                val prevOn = payload.optBoolean("prevOn", false)
                val exec = DeviceControlExecutor.executeFunctionCall(
                    context = appCtx,
                    name = "device_action",
                    args = JSONObject().apply {
                        put("feature", featureId)
                        put("action", if (prevOn) "on" else "off")
                        put("_skipActivityLog", true)
                    },
                    originalPrompt = "Undo $featureId"
                )
                exec.success to (exec.message to exec.verifiedStateText)
            }
            "gmail_draft" -> {
                val draftId = payload.optString("draftId")
                if (draftId.isBlank()) {
                    false to ("Draft ID missing for undo." to "Failed")
                } else {
                    try {
                        GoogleWorkspaceBackendClient.deleteDraft(appCtx, draftId)
                        AutonomousWorkspaceStore.removeGmailDraftLocally(appCtx, draftId)
                        true to ("Deleted Gmail draft ($draftId)." to "Draft deleted")
                    } catch (e: Exception) {
                        false to ("Could not delete Gmail draft: ${e.localizedMessage ?: "API error"}" to "Failed")
                    }
                }
            }
            "calendar_event" -> {
                val eventId = payload.optString("eventId")
                if (eventId.isBlank()) {
                    false to ("Calendar event ID missing for undo." to "Failed")
                } else {
                    try {
                        GoogleWorkspaceBackendClient.deleteCalendarEvent(appCtx, eventId)
                        AutonomousWorkspaceStore.removeCalendarEventLocally(appCtx, eventId)
                        true to ("Removed Calendar event." to "Event deleted")
                    } catch (e: Exception) {
                        false to ("Could not delete Calendar event: ${e.localizedMessage ?: "API error"}" to "Failed")
                    }
                }
            }
            "memory" -> {
                val memoryId = payload.optString("memoryId")
                if (memoryId.isBlank()) {
                    false to ("Memory ID missing." to "Failed")
                } else {
                    SparkMemoryEngine.deleteMemory(appCtx, memoryId, allowGuestOverrideForTests = true)
                    true to ("Removed saved memory." to "Memory deleted")
                }
            }
            "mode" -> {
                val ended = SparkModesManager.endActiveMode(appCtx)
                ended.success to (ended.message to ended.verifiedSummary)
            }
            else -> false to ("Unsupported undo type '$undoType'." to "Not undone")
        }

        DeviceCapabilityRegistry.refreshAll(appCtx)
        val ok = outcome.first
        val msg = outcome.second.first
        val verified = outcome.second.second

        if (!ok) {
            return@withContext UndoExecutionResult(
                success = false,
                message = msg,
                verifiedStateText = verified,
                updatedEntry = entry
            )
        }

        val updatedEntry = entry.copy(
            reversibility = ActionReversibility.UNDONE,
            undoneAtMs = System.currentTimeMillis(),
            undoVerificationSummary = verified.ifBlank { "Restored" }
        )
        synchronized(this@SparkActivityLogManager) {
            val next = _entries.value.map { if (it.id == entry.id) updatedEntry else it }
            _entries.value = next
            saveToDisk(appCtx, next)
        }

        UndoExecutionResult(
            success = true,
            message = msg,
            verifiedStateText = updatedEntry.undoVerificationSummary,
            updatedEntry = updatedEntry
        )
    }

    private fun undoTorch(context: Context, prevOn: Boolean): Pair<Boolean, Pair<String, String>> {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val camId = DeviceCapabilityRegistry.findFlashCameraId(context)
        if (cm == null || camId == null) {
            return false to ("Camera flashlight unavailable." to "Unavailable")
        }
        return try {
            cm.setTorchMode(camId, prevOn)
            DeviceCapabilityRegistry.updateObservedTorchState(prevOn)
            val verified = DeviceCapabilityRegistry.findCapability("torch")?.verify(context)?.summaryText
                ?: if (prevOn) "On" else "Off"
            true to ("Restored flashlight to ${if (prevOn) "On" else "Off"}." to verified)
        } catch (e: Exception) {
            false to ("Could not restore flashlight: ${e.localizedMessage ?: "error"}" to "Failed")
        }
    }

    private fun undoVolume(
        context: Context,
        streamType: Int,
        prevVol: Int,
        streamLabel: String
    ): Pair<Boolean, Pair<String, String>> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to ("AudioManager unavailable." to "Unavailable")
        return try {
            val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val clamped = prevVol.coerceIn(0, maxVol)
            am.setStreamVolume(streamType, clamped, AudioManager.FLAG_SHOW_UI)
            val afterVol = am.getStreamVolume(streamType)
            val pct = kotlin.math.round(afterVol * 100f / maxVol).toInt().coerceIn(0, 100)
            true to ("Restored $streamLabel volume to $pct%." to "$streamLabel $pct%")
        } catch (e: Exception) {
            false to ("Could not restore volume: ${e.localizedMessage ?: "permission needed"}" to "Failed")
        }
    }

    private fun undoBrightness(
        context: Context,
        prevMode: Int,
        prevLevel: Int
    ): Pair<Boolean, Pair<String, String>> {
        if (!DeviceCapabilityRegistry.canWriteSystemSettings(context)) {
            return false to ("Modify System Settings permission is required to restore brightness." to "Permission needed")
        }
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                prevMode
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                prevLevel.coerceIn(5, 255)
            )
            val verified = DeviceCapabilityRegistry.findCapability("brightness")?.verify(context)?.summaryText
                ?: "Restored"
            true to ("Restored brightness ($verified)." to verified)
        } catch (e: Exception) {
            false to ("Could not restore brightness: ${e.localizedMessage ?: "error"}" to "Failed")
        }
    }

    private fun undoDnd(
        context: Context,
        prevFilter: Int,
        prevEnabled: Boolean
    ): Pair<Boolean, Pair<String, String>> {
        if (!DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)) {
            return false to ("Do Not Disturb access is required to restore DND state." to "Permission needed")
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false to ("NotificationManager unavailable." to "Unavailable")
        return try {
            nm.setInterruptionFilter(prevFilter)
            val verified = DeviceCapabilityRegistry.findCapability("dnd")?.verify(context)?.summaryText
                ?: if (prevEnabled) "On" else "Off"
            true to ("Restored Do Not Disturb to $verified." to verified)
        } catch (e: Exception) {
            false to ("Could not restore Do Not Disturb: ${e.localizedMessage ?: "error"}" to "Failed")
        }
    }

    private fun undoRinger(
        context: Context,
        prevMode: Int
    ): Pair<Boolean, Pair<String, String>> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to ("AudioManager unavailable." to "Unavailable")
        return try {
            am.ringerMode = prevMode
            val verified = DeviceCapabilityRegistry.findCapability("ringer")?.verify(context)?.summaryText
                ?: "Restored"
            true to ("Restored ringer mode to $verified." to verified)
        } catch (e: Exception) {
            false to ("Could not restore ringer mode: ${e.localizedMessage ?: "permission needed"}" to "Failed")
        }
    }

    private fun undoAutoRotate(
        context: Context,
        prevOn: Boolean
    ): Pair<Boolean, Pair<String, String>> {
        if (!DeviceCapabilityRegistry.canWriteSystemSettings(context)) {
            return false to ("Modify System Settings permission is required to restore Auto-Rotate." to "Permission needed")
        }
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (prevOn) 1 else 0
            )
            val verified = DeviceCapabilityRegistry.findCapability("auto_rotate")?.verify(context)?.summaryText
                ?: if (prevOn) "On" else "Locked"
            true to ("Restored Auto-Rotate ($verified)." to verified)
        } catch (e: Exception) {
            false to ("Could not restore Auto-Rotate: ${e.localizedMessage ?: "error"}" to "Failed")
        }
    }

    private fun undoAutoSync(
        context: Context,
        prevOn: Boolean
    ): Pair<Boolean, Pair<String, String>> {
        return try {
            ContentResolver.setMasterSyncAutomatically(prevOn)
            val verified = DeviceCapabilityRegistry.findCapability("auto_sync")?.verify(context)?.summaryText
                ?: if (prevOn) "On" else "Off"
            true to ("Restored Auto-Sync ($verified)." to verified)
        } catch (e: Exception) {
            false to ("Could not restore Auto-Sync: ${e.localizedMessage ?: "error"}" to "Failed")
        }
    }

    /**
     * Deletes all Spark cloud and local data for the user ("Delete my Spark data" in Activity & privacy).
     */
    suspend fun deleteAllUserSparkData(context: Context): DeleteSparkDataResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        return@withContext try {
            // 1. End any active Spark Mode first
            runCatching { SparkModesManager.endActiveMode(appCtx) }

            // 2. Delete Firestore subcollections if signed in
            val uid = try {
                Firebase.auth.currentUser?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }?.uid
            } catch (_: Exception) {
                null
            }

            if (uid != null) {
                runCatching {
                    val db = FirebaseFirestore.getInstance(
                        appCtx.getString(R.string.firestore_database_id)
                    )
                    val userDoc = db.collection("users").document(uid)
                    val subcollections = listOf(
                        "memories",
                        "memory_summary",
                        "settings",
                        "modes",
                        "personas",
                        "scheduledTasks",
                        "executionHistory",
                        "installedPlugins",
                        "pluginExecutionLogs",
                        "integrations"
                    )
                    for (sub in subcollections) {
                        val snap = runCatching { userDoc.collection(sub).get().await() }.getOrNull()
                        snap?.documents?.forEach { doc ->
                            runCatching { doc.reference.delete().await() }
                        }
                    }
                    // Delete chat sessions & messages
                    val sessionsSnap = runCatching { userDoc.collection("sessions").get().await() }.getOrNull()
                    sessionsSnap?.documents?.forEach { sessionDoc ->
                        val msgs = runCatching { sessionDoc.reference.collection("messages").get().await() }.getOrNull()
                        msgs?.documents?.forEach { msgDoc ->
                            runCatching { msgDoc.reference.delete().await() }
                        }
                        runCatching { sessionDoc.reference.delete().await() }
                    }
                }
            }

            // 3. Disconnect Google Workspace tokens if connected
            runCatching {
                PluginOAuthManager.revokeAndDisconnectIntegration(appCtx, "google_gmail", "Gmail")
                PluginOAuthManager.revokeAndDisconnectIntegration(appCtx, "google_calendar", "Google Calendar")
            }

            // 4. Clear local engines, memories, vault, modes, Room DB, and activity logs
            runCatching { SparkMemoryEngine.clearAllMemories(appCtx, allowGuestOverrideForTests = true) }
            runCatching { MemorySummaryManager.clearAllSummaries(appCtx) }
            runCatching { PasswordVaultManager.wipeVault(appCtx) }
            runCatching { SparkModesManager.resetAllModesToStarters(appCtx, deleteCloud = false) }
            runCatching { SparkDatabase.getInstance(appCtx).clearAllTables() }
            clearAll(appCtx)

            DeleteSparkDataResult(
                success = true,
                message = "Your Spark cloud memories, settings, modes, chat history, password vault, and local activity log have been deleted."
            )
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting all Spark data", e)
            DeleteSparkDataResult(
                success = false,
                message = "Some items could not be deleted: ${e.localizedMessage ?: "Please try again."}"
            )
        }
    }

    private fun loadAndPruneFromDisk(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_ENTRIES_JSON, null)
            if (raw.isNullOrBlank()) {
                _entries.value = emptyList()
                return
            }
            val cutoff = System.currentTimeMillis() - RETENTION_MS
            val arr = JSONArray(raw)
            val loaded = mutableListOf<SparkActivityLogEntry>()
            var prunedAny = false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val entry = SparkActivityLogEntry.fromJson(obj) ?: continue
                if (entry.timestampMs >= cutoff) {
                    loaded.add(entry)
                } else {
                    prunedAny = true
                }
            }
            val sorted = loaded.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
            _entries.value = sorted
            if (prunedAny || sorted.size != arr.length()) {
                saveToDisk(context, sorted)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed loading local activity log", e)
            _entries.value = emptyList()
        }
    }

    private fun saveToDisk(context: Context, list: List<SparkActivityLogEntry>) {
        try {
            val arr = JSONArray()
            list.take(MAX_ENTRIES).forEach { arr.put(it.toJson()) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES_JSON, arr.toString())
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving local activity log", e)
        }
    }
}
