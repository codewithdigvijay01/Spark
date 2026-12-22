package com.example.data.customize

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.util.Log
import com.example.R
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.TaskActionPlan
import com.example.device.DeviceCapabilityRegistry
import com.example.device.DeviceControlExecutor
import com.example.voice.VoiceCatalog
import com.example.voice.VoicePreferences
import com.example.voice.VoiceToneOption
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SparkMode(
    val id: String = "mode_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val userId: String = "",
    val name: String,
    val subtitle: String,
    val iconName: String = "bolt",
    val colorHex: String = "#2563EB",
    val isStarter: Boolean = false,
    // Personality preset
    val styleTone: String = PersonalityStyle.DEFAULT.id,
    val warmth: Int = 1,
    val enthusiasm: Int = 1,
    val headersAndLists: Int = 1,
    val emoji: Int = 1,
    val customInstructions: String = "",
    // Voice preset
    val voiceId: String = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
    val voiceTone: String = VoiceToneOption.FRIENDLY.id,
    // Device actions (null means "don't change")
    val dndEnabled: Boolean? = null,
    val volumePercent: Int? = null,
    val brightnessPercent: Int? = null,
    val torchEnabled: Boolean? = null,
    val openAppName: String = "",
    val timerMinutes: Int? = null,
    val openAlarm: Boolean = false,
    val workspaceContextEnabled: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun normalized(uid: String = userId): SparkMode {
        return copy(
            id = id.trim().ifBlank { "mode_" + UUID.randomUUID().toString().replace("-", "").take(12) },
            userId = uid,
            name = name.trim().ifBlank { "Custom Mode" }.take(60),
            subtitle = subtitle.trim().ifBlank { buildSummaryBadges().joinToString(" · ") }.take(140),
            iconName = iconName.trim().ifBlank { "bolt" }.take(40),
            colorHex = colorHex.trim().ifBlank { "#2563EB" }.take(16),
            styleTone = PersonalityStyle.fromId(styleTone).id,
            warmth = warmth.coerceIn(0, 2),
            enthusiasm = enthusiasm.coerceIn(0, 2),
            headersAndLists = headersAndLists.coerceIn(0, 2),
            emoji = emoji.coerceIn(0, 2),
            customInstructions = customInstructions.take(PersonalitySettings.MAX_CUSTOM_INSTRUCTIONS_LENGTH),
            voiceId = VoiceCatalog.findVoice(voiceId).id,
            voiceTone = VoiceToneOption.fromId(voiceTone).id,
            volumePercent = volumePercent?.coerceIn(0, 100),
            brightnessPercent = brightnessPercent?.coerceIn(1, 100),
            openAppName = openAppName.trim().take(80),
            timerMinutes = timerMinutes?.takeIf { it > 0 }?.coerceIn(1, 720)
        )
    }

    fun buildSummaryBadges(): List<String> {
        val list = mutableListOf<String>()
        list.add("${PersonalityStyle.fromId(styleTone).label} tone")
        val voiceLabel = VoiceCatalog.findVoice(voiceId).displayName
        val voiceToneLabel = VoiceToneOption.fromId(voiceTone).label
        list.add("$voiceLabel ($voiceToneLabel)")
        if (dndEnabled == true) list.add("DND On")
        if (dndEnabled == false) list.add("DND Off")
        if (brightnessPercent != null) list.add("Brightness $brightnessPercent%")
        if (volumePercent != null) list.add("Volume $volumePercent%")
        if (torchEnabled == true) list.add("Torch On")
        if (timerMinutes != null && timerMinutes > 0) list.add("${timerMinutes}m timer")
        if (openAlarm) list.add("Alarm")
        if (openAppName.isNotBlank()) list.add("Open $openAppName")
        if (workspaceContextEnabled) list.add("Gmail & Calendar context")
        return list
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("userId", userId)
        put("name", name)
        put("subtitle", subtitle)
        put("iconName", iconName)
        put("colorHex", colorHex)
        put("isStarter", isStarter)
        put("styleTone", styleTone)
        put("warmth", warmth)
        put("enthusiasm", enthusiasm)
        put("headersAndLists", headersAndLists)
        put("emoji", emoji)
        put("customInstructions", customInstructions)
        put("voiceId", voiceId)
        put("voiceTone", voiceTone)
        if (dndEnabled != null) put("dndEnabled", dndEnabled) else put("dndEnabled", JSONObject.NULL)
        if (volumePercent != null) put("volumePercent", volumePercent) else put("volumePercent", JSONObject.NULL)
        if (brightnessPercent != null) put("brightnessPercent", brightnessPercent) else put("brightnessPercent", JSONObject.NULL)
        if (torchEnabled != null) put("torchEnabled", torchEnabled) else put("torchEnabled", JSONObject.NULL)
        put("openAppName", openAppName)
        if (timerMinutes != null) put("timerMinutes", timerMinutes) else put("timerMinutes", JSONObject.NULL)
        put("openAlarm", openAlarm)
        put("workspaceContextEnabled", workspaceContextEnabled)
        put("updatedAt", updatedAt)
    }

    fun toFirestoreMap(uid: String): Map<String, Any?> {
        val clean = normalized(uid)
        return hashMapOf(
            "id" to clean.id,
            "userId" to uid,
            "name" to clean.name,
            "subtitle" to clean.subtitle,
            "iconName" to clean.iconName,
            "colorHex" to clean.colorHex,
            "isStarter" to clean.isStarter,
            "styleTone" to clean.styleTone,
            "warmth" to clean.warmth,
            "enthusiasm" to clean.enthusiasm,
            "headersAndLists" to clean.headersAndLists,
            "emoji" to clean.emoji,
            "customInstructions" to clean.customInstructions,
            "voiceId" to clean.voiceId,
            "voiceTone" to clean.voiceTone,
            "dndEnabled" to clean.dndEnabled,
            "volumePercent" to clean.volumePercent,
            "brightnessPercent" to clean.brightnessPercent,
            "torchEnabled" to clean.torchEnabled,
            "openAppName" to clean.openAppName,
            "timerMinutes" to clean.timerMinutes,
            "openAlarm" to clean.openAlarm,
            "workspaceContextEnabled" to clean.workspaceContextEnabled,
            "updatedAt" to clean.updatedAt
        )
    }

    companion object {
        fun fromJson(obj: JSONObject): SparkMode? {
            return try {
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isBlank() || name.isBlank()) return null
                SparkMode(
                    id = id,
                    userId = obj.optString("userId", ""),
                    name = name,
                    subtitle = obj.optString("subtitle", ""),
                    iconName = obj.optString("iconName", "bolt"),
                    colorHex = obj.optString("colorHex", "#2563EB"),
                    isStarter = obj.optBoolean("isStarter", false),
                    styleTone = obj.optString("styleTone", PersonalityStyle.DEFAULT.id),
                    warmth = obj.optInt("warmth", 1),
                    enthusiasm = obj.optInt("enthusiasm", 1),
                    headersAndLists = obj.optInt("headersAndLists", 1),
                    emoji = obj.optInt("emoji", 1),
                    customInstructions = obj.optString("customInstructions", ""),
                    voiceId = obj.optString("voiceId", VoiceCatalog.DEFAULT_MALE_VOICE_ID),
                    voiceTone = obj.optString("voiceTone", VoiceToneOption.FRIENDLY.id),
                    dndEnabled = if (obj.isNull("dndEnabled")) null else obj.optBoolean("dndEnabled"),
                    volumePercent = if (obj.isNull("volumePercent")) null else obj.optInt("volumePercent"),
                    brightnessPercent = if (obj.isNull("brightnessPercent")) null else obj.optInt("brightnessPercent"),
                    torchEnabled = if (obj.isNull("torchEnabled")) null else obj.optBoolean("torchEnabled"),
                    openAppName = obj.optString("openAppName", ""),
                    timerMinutes = if (obj.isNull("timerMinutes")) null else obj.optInt("timerMinutes"),
                    openAlarm = obj.optBoolean("openAlarm", false),
                    workspaceContextEnabled = obj.optBoolean("workspaceContextEnabled", false),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                ).normalized()
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class PreModeDeviceSnapshot(
    val personality: PersonalitySettings,
    val voiceId: String,
    val voiceToneId: String,
    val voiceLanguageId: String,
    val dndInterruptionFilter: Int?,
    val mediaVolumeRaw: Int?,
    val brightnessMode: Int?,
    val brightnessLevel255: Int?,
    val torchOn: Boolean?
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("personalityStyle", personality.styleTone)
        put("personalityWarmth", personality.warmth)
        put("personalityEnthusiasm", personality.enthusiasm)
        put("personalityHeaders", personality.headersAndLists)
        put("personalityEmoji", personality.emoji)
        put("personalityCustom", personality.customInstructions)
        put("voiceId", voiceId)
        put("voiceToneId", voiceToneId)
        put("voiceLanguageId", voiceLanguageId)
        if (dndInterruptionFilter != null) put("dndInterruptionFilter", dndInterruptionFilter)
        if (mediaVolumeRaw != null) put("mediaVolumeRaw", mediaVolumeRaw)
        if (brightnessMode != null) put("brightnessMode", brightnessMode)
        if (brightnessLevel255 != null) put("brightnessLevel255", brightnessLevel255)
        if (torchOn != null) put("torchOn", torchOn)
    }

    companion object {
        fun fromJson(obj: JSONObject?): PreModeDeviceSnapshot? {
            if (obj == null) return null
            return try {
                PreModeDeviceSnapshot(
                    personality = PersonalitySettings(
                        styleTone = obj.optString("personalityStyle", PersonalityStyle.DEFAULT.id),
                        warmth = obj.optInt("personalityWarmth", 1),
                        enthusiasm = obj.optInt("personalityEnthusiasm", 1),
                        headersAndLists = obj.optInt("personalityHeaders", 1),
                        emoji = obj.optInt("personalityEmoji", 1),
                        customInstructions = obj.optString("personalityCustom", "")
                    ),
                    voiceId = obj.optString("voiceId", VoiceCatalog.DEFAULT_MALE_VOICE_ID),
                    voiceToneId = obj.optString("voiceToneId", VoiceToneOption.FRIENDLY.id),
                    voiceLanguageId = obj.optString("voiceLanguageId", VoiceCatalog.DEFAULT_LANGUAGE_ID),
                    dndInterruptionFilter = if (obj.has("dndInterruptionFilter")) obj.optInt("dndInterruptionFilter") else null,
                    mediaVolumeRaw = if (obj.has("mediaVolumeRaw")) obj.optInt("mediaVolumeRaw") else null,
                    brightnessMode = if (obj.has("brightnessMode")) obj.optInt("brightnessMode") else null,
                    brightnessLevel255 = if (obj.has("brightnessLevel255")) obj.optInt("brightnessLevel255") else null,
                    torchOn = if (obj.has("torchOn")) obj.optBoolean("torchOn") else null
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class ActiveModeState(
    val activeMode: SparkMode? = null,
    val startedAtMs: Long = 0L,
    val remainingSeconds: Int? = null,
    val appliedActions: List<String> = emptyList(),
    val missingPermissions: List<String> = emptyList(),
    val statusMessage: String = ""
) {
    val isActive: Boolean
        get() = activeMode != null

    fun formattedRemainingTimer(): String? {
        val rem = remainingSeconds ?: return null
        if (rem <= 0) return null
        val mins = rem / 60
        val secs = rem % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

data class ModeActivationResult(
    val success: Boolean,
    val mode: SparkMode?,
    val isEnded: Boolean = false,
    val appliedActions: List<String> = emptyList(),
    val missingPermissions: List<String> = emptyList(),
    val summaryMessage: String
)

data class ModeEndResult(
    val success: Boolean,
    val message: String,
    val verifiedSummary: String
)

/**
 * Manages Spark Modes (Study, Sleep, Work + user-created custom modes).
 *
 * - Syncs with Firestore at `users/{uid}/modes/{modeId}` (no secrets).
 * - Bundles Personality preset + Voice preset + real Device actions through [DeviceControlExecutor].
 * - Captures pre-mode device state before starting and restores it on [endActiveMode] or when the mode timer expires.
 * - Never fabricates permissions: if DND or Modify System Settings is missing, reports it clearly in [ActiveModeState.missingPermissions].
 */
object SparkModesManager {
    private const val TAG = "SparkModesManager"
    private const val PREFS_NAME = "spark_modes_store_v1"
    private const val KEY_MODES_PREFIX = "modes_"
    private const val KEY_DELETED_STARTERS_PREFIX = "deleted_starters_"
    private const val KEY_ACTIVE_SNAPSHOT = "active_mode_pre_snapshot"
    private const val KEY_ACTIVE_MODE_JSON = "active_mode_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var preModeSnapshot: PreModeDeviceSnapshot? = null

    private val _modes = MutableStateFlow<List<SparkMode>>(defaultStarterModes())
    val modes: StateFlow<List<SparkMode>> = _modes.asStateFlow()

    private val _activeState = MutableStateFlow(ActiveModeState())
    val activeState: StateFlow<ActiveModeState> = _activeState.asStateFlow()

    private var activeUid: String? = null
    private var activeListener: ListenerRegistration? = null
    private var authListenerRegistered = false
    private var initialized = false

    fun defaultStarterModes(uid: String = ""): List<SparkMode> = listOf(
        SparkMode(
            id = "starter_study",
            userId = uid,
            name = "Study",
            subtitle = "Concise answers · DND on · 45-min timer",
            iconName = "school",
            colorHex = "#2563EB",
            isStarter = true,
            styleTone = PersonalityStyle.EFFICIENT.id,
            warmth = 1,
            enthusiasm = 0,
            headersAndLists = 2,
            emoji = 0,
            customInstructions = "Focus on clear, concise explanations with structured key points and step-by-step reasoning for studying.",
            voiceId = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
            voiceTone = VoiceToneOption.CALM.id,
            dndEnabled = true,
            timerMinutes = 45,
            workspaceContextEnabled = false,
            updatedAt = 1_700_000_001_000L
        ),
        SparkMode(
            id = "starter_sleep",
            userId = uid,
            name = "Sleep",
            subtitle = "Calm tone · DND on · Low brightness · Alarm",
            iconName = "bedtime",
            colorHex = "#4F46E5",
            isStarter = true,
            styleTone = PersonalityStyle.FRIENDLY.id,
            warmth = 2,
            enthusiasm = 0,
            headersAndLists = 0,
            emoji = 0,
            customInstructions = "Keep responses brief, gentle, soothing, and low-stimulation for winding down before sleep.",
            voiceId = VoiceCatalog.DEFAULT_FEMALE_VOICE_ID,
            voiceTone = VoiceToneOption.CALM.id,
            dndEnabled = true,
            brightnessPercent = 15,
            openAlarm = true,
            workspaceContextEnabled = false,
            updatedAt = 1_700_000_002_000L
        ),
        SparkMode(
            id = "starter_work",
            userId = uid,
            name = "Work",
            subtitle = "Professional tone · Gmail & Calendar context",
            iconName = "work",
            colorHex = "#0D9488",
            isStarter = true,
            styleTone = PersonalityStyle.PROFESSIONAL.id,
            warmth = 1,
            enthusiasm = 1,
            headersAndLists = 2,
            emoji = 0,
            customInstructions = "Prioritize executive clarity, action items, schedule awareness, and email/calendar context.",
            voiceId = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
            voiceTone = VoiceToneOption.FRIENDLY.id,
            dndEnabled = null,
            workspaceContextEnabled = true,
            updatedAt = 1_700_000_003_000L
        )
    )

    @Synchronized
    fun initializeIfNeeded(context: Context) {
        val appCtx = context.applicationContext ?: context
        PersonalityRepository.initializeIfNeeded(appCtx)
        VoiceSettingsRepository.initializeIfNeeded(appCtx)

        if (!initialized) {
            initialized = true
            restorePersistedActiveModeIfAny(appCtx)
        }

        val authInstance: FirebaseAuth? = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }

        if (!authListenerRegistered && authInstance != null) {
            authListenerRegistered = true
            authInstance.addAuthStateListener { firebaseAuth ->
                val user = firebaseAuth.currentUser
                val uid = user?.uid?.takeIf { it.isNotBlank() && !user.isAnonymous }
                attachForUid(appCtx, uid)
            }
        }

        val currentUid = authInstance?.currentUser
            ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }
            ?.uid
        attachForUid(appCtx, currentUid)
    }

    private fun currentSignedInUid(): String? {
        return try {
            val u = Firebase.auth.currentUser
            u?.uid?.takeIf { it.isNotBlank() && !u.isAnonymous }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun attachForUid(context: Context, uid: String?) {
        val bucketKey = uid ?: "guest"
        if (uid == activeUid && (uid == null || activeListener != null)) {
            if (_modes.value.isEmpty()) {
                _modes.value = loadLocalModes(context, bucketKey)
            }
            return
        }
        activeListener?.remove()
        activeListener = null
        activeUid = uid

        val localList = loadLocalModes(context, bucketKey)
        _modes.value = localList

        if (uid == null) return

        try {
            val db = FirebaseFirestore.getInstance(
                context.getString(R.string.firestore_database_id)
            )
            activeListener = db.collection("users")
                .document(uid)
                .collection("modes")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Modes listener error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot != null) {
                        val deletedStarters = loadDeletedStarterIds(context, uid)
                        val remoteModes = snapshot.documents.mapNotNull { doc ->
                            try {
                                SparkMode(
                                    id = doc.getString("id") ?: doc.id,
                                    userId = uid,
                                    name = doc.getString("name") ?: return@mapNotNull null,
                                    subtitle = doc.getString("subtitle") ?: "",
                                    iconName = doc.getString("iconName") ?: "bolt",
                                    colorHex = doc.getString("colorHex") ?: "#2563EB",
                                    isStarter = doc.getBoolean("isStarter") ?: false,
                                    styleTone = doc.getString("styleTone") ?: PersonalityStyle.DEFAULT.id,
                                    warmth = (doc.getLong("warmth") ?: 1L).toInt(),
                                    enthusiasm = (doc.getLong("enthusiasm") ?: 1L).toInt(),
                                    headersAndLists = (doc.getLong("headersAndLists") ?: 1L).toInt(),
                                    emoji = (doc.getLong("emoji") ?: 1L).toInt(),
                                    customInstructions = doc.getString("customInstructions") ?: "",
                                    voiceId = doc.getString("voiceId") ?: VoiceCatalog.DEFAULT_MALE_VOICE_ID,
                                    voiceTone = doc.getString("voiceTone") ?: VoiceToneOption.FRIENDLY.id,
                                    dndEnabled = doc.getBoolean("dndEnabled"),
                                    volumePercent = doc.getLong("volumePercent")?.toInt(),
                                    brightnessPercent = doc.getLong("brightnessPercent")?.toInt(),
                                    torchEnabled = doc.getBoolean("torchEnabled"),
                                    openAppName = doc.getString("openAppName") ?: "",
                                    timerMinutes = doc.getLong("timerMinutes")?.toInt(),
                                    openAlarm = doc.getBoolean("openAlarm") ?: false,
                                    workspaceContextEnabled = doc.getBoolean("workspaceContextEnabled") ?: false,
                                    updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
                                ).normalized(uid)
                            } catch (_: Exception) {
                                null
                            }
                        }

                        val mergedById = LinkedHashMap<String, SparkMode>()
                        defaultStarterModes(uid).forEach { starter ->
                            if (!deletedStarters.contains(starter.id)) {
                                mergedById[starter.id] = starter
                            }
                        }
                        remoteModes.forEach { remote ->
                            if (!deletedStarters.contains(remote.id)) {
                                mergedById[remote.id] = remote
                            }
                        }
                        val merged = mergedById.values.toList()
                        _modes.value = merged
                        saveLocalModes(context, uid, merged)
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "Failed attaching modes snapshot listener", e)
        }
    }

    suspend fun saveMode(context: Context, mode: SparkMode): Result<SparkMode> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        initializeIfNeeded(appCtx)
        val uid = currentSignedInUid()
        val bucket = uid ?: "guest"
        val clean = mode.copy(updatedAt = System.currentTimeMillis()).normalized(uid.orEmpty())

        val current = _modes.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == clean.id }
        if (existingIdx >= 0) {
            current[existingIdx] = clean
        } else {
            current.add(clean)
        }
        _modes.value = current
        saveLocalModes(appCtx, bucket, current)

        // If active mode was edited, update active state reference
        if (_activeState.value.activeMode?.id == clean.id) {
            _activeState.value = _activeState.value.copy(activeMode = clean)
        }

        if (uid != null) {
            try {
                val db = FirebaseFirestore.getInstance(
                    appCtx.getString(R.string.firestore_database_id)
                )
                db.collection("users")
                    .document(uid)
                    .collection("modes")
                    .document(clean.id)
                    .set(clean.toFirestoreMap(uid), SetOptions.merge())
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Cloud mode save failed, kept locally: ${e.message}")
            }
        }
        Result.success(clean)
    }

    suspend fun deleteMode(context: Context, modeId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        initializeIfNeeded(appCtx)
        val uid = currentSignedInUid()
        val bucket = uid ?: "guest"

        if (_activeState.value.activeMode?.id == modeId) {
            endActiveMode(appCtx)
        }

        if (modeId.startsWith("starter_")) {
            markStarterDeleted(appCtx, bucket, modeId)
        }

        val updated = _modes.value.filterNot { it.id == modeId }
        _modes.value = updated
        saveLocalModes(appCtx, bucket, updated)

        if (uid != null) {
            runCatching {
                val db = FirebaseFirestore.getInstance(
                    appCtx.getString(R.string.firestore_database_id)
                )
                db.collection("users")
                    .document(uid)
                    .collection("modes")
                    .document(modeId)
                    .delete()
                    .await()
            }
        }
        Result.success(Unit)
    }

    suspend fun resetAllModesToStarters(context: Context, deleteCloud: Boolean = false) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val uid = currentSignedInUid()
        val bucket = uid ?: "guest"
        clearDeletedStarterIds(appCtx, bucket)
        val starters = defaultStarterModes(uid.orEmpty())
        _modes.value = starters
        saveLocalModes(appCtx, bucket, starters)
        if (deleteCloud && uid != null) {
            runCatching {
                val db = FirebaseFirestore.getInstance(
                    appCtx.getString(R.string.firestore_database_id)
                )
                val snap = db.collection("users").document(uid).collection("modes").get().await()
                snap.documents.forEach { doc ->
                    runCatching { doc.reference.delete().await() }
                }
            }
        }
    }

    /**
     * Activates a [SparkMode]:
     * 1. Captures current Personality, Voice, and Device state into [PreModeDeviceSnapshot] (if no mode is already active).
     * 2. Applies the Mode's Personality preset & Voice preset.
     * 3. Executes configured device actions through [DeviceControlExecutor], collecting real verified results and any missing permissions honestly.
     * 4. Starts a countdown timer if `mode.timerMinutes` is set; when the timer expires, automatically calls [endActiveMode].
     */
    suspend fun activateMode(
        context: Context,
        mode: SparkMode,
        startCountdownTimer: Boolean = true
    ): ModeActivationResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        initializeIfNeeded(appCtx)
        SparkActivityLogManager.initializeIfNeeded(appCtx)
        DeviceCapabilityRegistry.refreshAll(appCtx)

        // Capture snapshot before first mode starts so switching modes and ending still restores the original pre-mode state
        if (preModeSnapshot == null) {
            val captured = captureDeviceSnapshot(appCtx)
            preModeSnapshot = captured
            persistActiveModeToDisk(appCtx, mode, captured)
        } else {
            persistActiveModeToDisk(appCtx, mode, preModeSnapshot)
        }

        val appliedActions = mutableListOf<String>()
        val missingPermissions = mutableListOf<String>()

        // 1. Apply Personality preset
        val uid = currentSignedInUid()
        val targetPersonality = PersonalitySettings(
            userId = uid.orEmpty(),
            styleTone = mode.styleTone,
            warmth = mode.warmth,
            enthusiasm = mode.enthusiasm,
            headersAndLists = mode.headersAndLists,
            emoji = mode.emoji,
            customInstructions = mode.customInstructions
        ).normalized(uid.orEmpty())

        PersonalityRepository.saveGuestLocalSettings(appCtx, targetPersonality)
        if (uid != null) {
            runCatching { PersonalityRepository.saveFromUi(appCtx, targetPersonality) }
        }
        appliedActions.add("Tone: ${PersonalityStyle.fromId(mode.styleTone).label}")

        // 2. Apply Voice preset
        val currentLang = VoicePreferences.state.value.selectedLanguageId
        runCatching {
            VoiceSettingsRepository(appCtx).saveVoiceSettings(
                voiceId = mode.voiceId,
                toneId = mode.voiceTone,
                languageId = currentLang
            )
        }
        val voiceEntry = VoiceCatalog.findVoice(mode.voiceId)
        val toneEntry = VoiceToneOption.fromId(mode.voiceTone)
        appliedActions.add("Voice: ${voiceEntry.displayName} (${toneEntry.label})")

        // 3. Execute real device actions via DeviceControlExecutor
        if (mode.dndEnabled != null) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "dnd")
                    put("action", if (mode.dndEnabled) "on" else "off")
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: DND"
            )
            if (exec.success) {
                appliedActions.add("DND ${if (mode.dndEnabled) "On" else "Off"}")
            } else if (exec.missingPermission != com.example.device.MissingPermissionType.NONE) {
                missingPermissions.add("Do Not Disturb (${exec.missingPermission.grantLabel})")
            }
        }

        if (mode.brightnessPercent != null) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "brightness")
                    put("action", "set")
                    put("level", mode.brightnessPercent)
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: Brightness ${mode.brightnessPercent}%"
            )
            if (exec.success) {
                appliedActions.add("Brightness ${mode.brightnessPercent}%")
            } else if (exec.missingPermission != com.example.device.MissingPermissionType.NONE) {
                missingPermissions.add("Brightness (${exec.missingPermission.grantLabel})")
            }
        }

        if (mode.volumePercent != null) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "volume")
                    put("action", "set")
                    put("stream", "media")
                    put("level", mode.volumePercent)
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: Volume ${mode.volumePercent}%"
            )
            if (exec.success) {
                appliedActions.add("Volume ${mode.volumePercent}%")
            } else if (exec.missingPermission != com.example.device.MissingPermissionType.NONE) {
                missingPermissions.add("Volume (${exec.missingPermission.grantLabel})")
            }
        }

        if (mode.torchEnabled != null) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "torch")
                    put("action", if (mode.torchEnabled) "on" else "off")
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: Torch"
            )
            if (exec.success) {
                appliedActions.add("Torch ${if (mode.torchEnabled) "On" else "Off"}")
            }
        }

        if (mode.openAppName.isNotBlank()) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "open_app")
                    put("action", "open")
                    put("app_name", mode.openAppName)
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: Open ${mode.openAppName}"
            )
            if (exec.success) {
                appliedActions.add("Opened ${mode.openAppName}")
            }
        }

        if (mode.openAlarm) {
            val exec = DeviceControlExecutor.executeFunctionCall(
                context = appCtx,
                name = "device_action",
                args = JSONObject().apply {
                    put("feature", "alarm_timer")
                    put("action", "open_alarms")
                    put("_skipActivityLog", true)
                },
                originalPrompt = "${mode.name} Mode: Alarm"
            )
            if (exec.success) {
                appliedActions.add("Alarm ready")
            }
        }

        if (mode.workspaceContextEnabled) {
            appliedActions.add("Gmail & Calendar context active")
        }

        val totalSeconds = mode.timerMinutes?.takeIf { it > 0 }?.times(60)
        if (totalSeconds != null) {
            appliedActions.add("${mode.timerMinutes}m session timer")
        }

        val summaryBuilder = StringBuilder()
        summaryBuilder.append("Started ${mode.name} Mode (${appliedActions.joinToString(", ")}).")
        if (missingPermissions.isNotEmpty()) {
            summaryBuilder.append(" Missing permission for: ${missingPermissions.joinToString("; ")}.")
        }
        val summaryMsg = summaryBuilder.toString()

        _activeState.value = ActiveModeState(
            activeMode = mode,
            startedAtMs = System.currentTimeMillis(),
            remainingSeconds = totalSeconds,
            appliedActions = appliedActions,
            missingPermissions = missingPermissions,
            statusMessage = summaryMsg
        )

        startOrCancelCountdown(appCtx, if (startCountdownTimer) totalSeconds else null)

        com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = appCtx,
            category = com.example.data.notifications.SparkNotificationCategory.TASKS,
            eventKey = "mode_start_${mode.id}_${System.currentTimeMillis() / 1000L}",
            title = "${mode.name} Mode active",
            body = summaryMsg.ifBlank { "Spark Mode is now running." },
            deepLinkUri = "spark://modes",
            extraActionLabel = "Open Modes"
        )

        // Log to local Activity & Undo log
        SparkActivityLogManager.recordEntry(
            context = appCtx,
            entry = SparkActivityLogEntry(
                category = ActivityLogCategory.MODE,
                featureId = "spark_mode_${mode.id}",
                title = "Started ${mode.name} Mode",
                summary = appliedActions.joinToString(" · "),
                verifiedResult = if (missingPermissions.isEmpty()) "Active" else "Partial (missing: ${missingPermissions.joinToString()})",
                isSuccess = true,
                reversibility = ActionReversibility.REVERSIBLE,
                undoPayloadJson = JSONObject().apply {
                    put("type", "mode")
                    put("modeId", mode.id)
                    put("modeName", mode.name)
                }.toString()
            )
        )

        ModeActivationResult(
            success = true,
            mode = mode,
            isEnded = false,
            appliedActions = appliedActions,
            missingPermissions = missingPermissions,
            summaryMessage = summaryMsg
        )
    }

    /**
     * Ends the active Spark Mode and restores the previous Personality, Voice, and Device states
     * captured before the mode started.
     */
    suspend fun endActiveMode(context: Context): ModeEndResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        countdownJob?.cancel()
        countdownJob = null

        val prevMode = _activeState.value.activeMode
        val snapshot = preModeSnapshot ?: loadPersistedSnapshot(appCtx)

        val restoredItems = mutableListOf<String>()
        val missingRestorePerms = mutableListOf<String>()

        if (snapshot != null) {
            // 1. Restore Personality
            val uid = currentSignedInUid()
            val restoredPersonality = snapshot.personality.normalized(uid.orEmpty())
            PersonalityRepository.saveGuestLocalSettings(appCtx, restoredPersonality)
            if (uid != null) {
                runCatching { PersonalityRepository.saveFromUi(appCtx, restoredPersonality) }
            }
            restoredItems.add("Personality")

            // 2. Restore Voice
            runCatching {
                VoiceSettingsRepository(appCtx).saveVoiceSettings(
                    voiceId = snapshot.voiceId,
                    toneId = snapshot.voiceToneId,
                    languageId = snapshot.voiceLanguageId
                )
            }
            restoredItems.add("Voice")

            // 3. Restore DND if mode touched DND or snapshot recorded it
            if (prevMode?.dndEnabled != null && snapshot.dndInterruptionFilter != null) {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null && nm.isNotificationPolicyAccessGranted) {
                    runCatching {
                        nm.setInterruptionFilter(snapshot.dndInterruptionFilter)
                        restoredItems.add("DND")
                    }
                } else {
                    missingRestorePerms.add("Do Not Disturb (Notification Policy access)")
                }
            }

            // 4. Restore Media Volume if mode changed volume
            if (prevMode?.volumePercent != null && snapshot.mediaVolumeRaw != null) {
                val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    runCatching {
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        am.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            snapshot.mediaVolumeRaw.coerceIn(0, max),
                            0
                        )
                        restoredItems.add("Volume")
                    }
                }
            }

            // 5. Restore Brightness if mode changed brightness
            if (prevMode?.brightnessPercent != null && snapshot.brightnessLevel255 != null) {
                if (Settings.System.canWrite(appCtx)) {
                    runCatching {
                        Settings.System.putInt(
                            appCtx.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            snapshot.brightnessLevel255.coerceIn(1, 255)
                        )
                        if (snapshot.brightnessMode != null) {
                            Settings.System.putInt(
                                appCtx.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                snapshot.brightnessMode
                            )
                        }
                        restoredItems.add("Brightness")
                    }
                } else {
                    missingRestorePerms.add("Brightness (Modify System Settings)")
                }
            }

            // 6. Restore Torch if mode changed torch
            if (prevMode?.torchEnabled != null && snapshot.torchOn != null) {
                runCatching {
                    DeviceControlExecutor.executeFunctionCall(
                        context = appCtx,
                        name = "device_action",
                        args = JSONObject().apply {
                            put("feature", "torch")
                            put("action", if (snapshot.torchOn) "on" else "off")
                            put("_skipActivityLog", true)
                        },
                        originalPrompt = "Restore torch"
                    )
                    restoredItems.add("Torch")
                }
            }
        }

        preModeSnapshot = null
        clearPersistedActiveMode(appCtx)
        _activeState.value = ActiveModeState()
        DeviceCapabilityRegistry.refreshAll(appCtx)

        val modeTitle = prevMode?.name ?: "Spark"
        val restoredLabel = if (restoredItems.isEmpty()) {
            "Ended $modeTitle Mode."
        } else {
            "Ended $modeTitle Mode and restored ${restoredItems.joinToString(", ")}."
        }
        val fullMsg = if (missingRestorePerms.isNotEmpty()) {
            "$restoredLabel Missing permission to restore: ${missingRestorePerms.joinToString(", ")}."
        } else {
            restoredLabel
        }

        ModeEndResult(
            success = true,
            message = fullMsg,
            verifiedSummary = if (restoredItems.isEmpty()) "Mode ended" else "Restored ${restoredItems.joinToString(", ")}"
        )
    }

    /**
     * Detects natural-language mode commands in chat or voice:
     * - "start study mode", "activate sleep mode", "turn on work mode", "enable <name> mode"
     * - "end mode", "stop mode", "exit mode", "end study mode", "disable mode"
     */
    suspend fun detectAndExecuteModeCommand(
        context: Context,
        rawQuery: String
    ): ModeActivationResult? {
        val text = rawQuery.trim()
        if (text.isBlank()) return null
        val lower = text.lowercase(Locale.US)

        val endRegex = Regex("""^(?:please\s+)?(?:end|stop|exit|turn\s+off|disable|deactivate)\s+(?:([a-z0-9 _-]{1,30})\s+)?mode\b""")
        val endMatch = endRegex.find(lower)
        if (endMatch != null) {
            val active = _activeState.value.activeMode
            val endRes = endActiveMode(context)
            return ModeActivationResult(
                success = endRes.success,
                mode = active,
                isEnded = true,
                appliedActions = emptyList(),
                missingPermissions = emptyList(),
                summaryMessage = endRes.message
            )
        }

        val startRegex = Regex("""^(?:please\s+)?(?:start|activate|enable|turn\s+on|enter|switch\s+to)\s+([a-z0-9 _-]{1,40}?)\s+mode\b""")
        val startMatch = startRegex.find(lower) ?: return null
        val targetName = startMatch.groupValues.getOrNull(1)?.trim().orEmpty()
        if (targetName.isBlank()) return null

        initializeIfNeeded(context)
        val matchedMode = _modes.value.firstOrNull { mode ->
            mode.name.equals(targetName, ignoreCase = true) ||
                mode.name.lowercase(Locale.US).contains(targetName) ||
                targetName.contains(mode.name.lowercase(Locale.US))
        } ?: return null

        return activateMode(context, matchedMode)
    }

    /**
     * Creates a real scheduled task in [ScheduleRepository] to activate [mode] at [scheduledAtMillis].
     */
    suspend fun scheduleModeActivation(
        context: Context,
        mode: SparkMode,
        scheduledAtMillis: Long,
        repeatDaily: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val repo = ScheduleRepository(appCtx)
        val ownerId = repo.resolveCurrentOwnerId()
        val plan = TaskActionPlan(
            objective = "start ${mode.name.lowercase(Locale.US)} mode",
            primaryToolId = "spark_mode",
            preparedContent = mode.id,
            iconKey = "bolt"
        )
        val recurrence = if (repeatDaily) {
            RecurrenceSpec(frequency = RecurrenceFrequency.DAILY)
        } else {
            RecurrenceSpec(frequency = RecurrenceFrequency.NONE)
        }
        val scheduleType = if (repeatDaily) ScheduleType.RECURRING else ScheduleType.ONE_TIME
        val res = repo.createConfirmedTask(
            ownerId = ownerId,
            title = "Start ${mode.name} Mode",
            description = "Automatically activate ${mode.name} Mode (${mode.buildSummaryBadges().joinToString(", ")})",
            actionPlan = plan,
            scheduleType = scheduleType,
            scheduledAt = scheduledAtMillis,
            recurrence = recurrence
        )
        res.map { it.taskId }
    }

    /**
     * Returns an optional prompt block when an active Spark Mode enables workspace context or mode instructions.
     */
    fun buildActiveModeSystemPromptBlock(): String {
        val active = _activeState.value.activeMode ?: return ""
        return buildString {
            appendLine("[ACTIVE SPARK MODE: ${active.name.uppercase(Locale.US)}]")
            appendLine("- Active Mode: ${active.name} (${active.subtitle})")
            if (active.workspaceContextEnabled) {
                appendLine("- Workspace Context: Prioritize checking connected Gmail and Google Calendar context when answering schedule, meeting, or email questions.")
            }
            if (active.customInstructions.isNotBlank()) {
                appendLine("- Mode Guidance: ${active.customInstructions}")
            }
            append("[/ACTIVE SPARK MODE]")
        }
    }

    private fun startOrCancelCountdown(context: Context, durationSeconds: Int?) {
        countdownJob?.cancel()
        countdownJob = null
        if (durationSeconds == null || durationSeconds <= 0) return

        val appCtx = context.applicationContext ?: context
        countdownJob = scope.launch {
            var remaining = durationSeconds
            while (remaining > 0 && _activeState.value.isActive) {
                delay(1_000L)
                remaining -= 1
                _activeState.value = _activeState.value.copy(remainingSeconds = remaining)
            }
            if (remaining <= 0 && _activeState.value.isActive) {
                val finishedModeName = _activeState.value.activeMode?.name ?: "Spark"
                endActiveMode(appCtx)
                com.example.data.notifications.SparkNotificationCenter.dispatch(
                    context = appCtx,
                    category = com.example.data.notifications.SparkNotificationCategory.TASKS,
                    eventKey = "mode_done_${System.currentTimeMillis() / 1000L}",
                    title = "$finishedModeName Mode timer finished",
                    body = "Your $finishedModeName Mode session has ended and previous settings were restored.",
                    deepLinkUri = "spark://modes",
                    extraActionLabel = "Open Modes"
                )
            }
        }
    }

    private fun captureDeviceSnapshot(context: Context): PreModeDeviceSnapshot {
        val currentPersonality = PersonalityRepository.syncState.value.settings
        val currentVoice = VoicePreferences.state.value

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndFilter = try {
            nm?.currentInterruptionFilter
        } catch (_: Exception) {
            null
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mediaVol = try {
            am?.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (_: Exception) {
            null
        }

        val brightnessMode = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        } catch (_: Exception) {
            null
        }

        val brightnessLevel = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) {
            null
        }

        val torchOn = try {
            val status = DeviceCapabilityRegistry.findCapability("torch")?.verify(context)?.summaryText
            status?.equals("On", ignoreCase = true)
        } catch (_: Exception) {
            null
        }

        return PreModeDeviceSnapshot(
            personality = currentPersonality,
            voiceId = currentVoice.selectedVoiceId,
            voiceToneId = currentVoice.selectedToneId,
            voiceLanguageId = currentVoice.selectedLanguageId,
            dndInterruptionFilter = dndFilter,
            mediaVolumeRaw = mediaVol,
            brightnessMode = brightnessMode,
            brightnessLevel255 = brightnessLevel,
            torchOn = torchOn
        )
    }

    private fun loadLocalModes(context: Context, bucket: String): List<SparkMode> {
        val deletedStarters = loadDeletedStarterIds(context, bucket)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("$KEY_MODES_PREFIX$bucket", null)
        val savedList = mutableListOf<SparkMode>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val parsed = SparkMode.fromJson(obj) ?: continue
                    if (!deletedStarters.contains(parsed.id)) {
                        savedList.add(parsed)
                    }
                }
            } catch (_: Exception) {
            }
        }
        val byId = LinkedHashMap<String, SparkMode>()
        defaultStarterModes(if (bucket == "guest") "" else bucket).forEach { starter ->
            if (!deletedStarters.contains(starter.id)) {
                byId[starter.id] = starter
            }
        }
        savedList.forEach { mode ->
            if (!deletedStarters.contains(mode.id)) {
                byId[mode.id] = mode
            }
        }
        return byId.values.toList()
    }

    private fun saveLocalModes(context: Context, bucket: String, list: List<SparkMode>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("$KEY_MODES_PREFIX$bucket", arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun loadDeletedStarterIds(context: Context, bucket: String): Set<String> {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet("$KEY_DELETED_STARTERS_PREFIX$bucket", emptySet())
                ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun markStarterDeleted(context: Context, bucket: String, starterId: String) {
        try {
            val next = loadDeletedStarterIds(context, bucket).toMutableSet().apply { add(starterId) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet("$KEY_DELETED_STARTERS_PREFIX$bucket", next)
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun clearDeletedStarterIds(context: Context, bucket: String) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove("$KEY_DELETED_STARTERS_PREFIX$bucket")
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun persistActiveModeToDisk(
        context: Context,
        mode: SparkMode,
        snapshot: PreModeDeviceSnapshot?
    ) {
        try {
            val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            editor.putString(KEY_ACTIVE_MODE_JSON, mode.toJson().toString())
            if (snapshot != null) {
                editor.putString(KEY_ACTIVE_SNAPSHOT, snapshot.toJson().toString())
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    private fun loadPersistedSnapshot(context: Context): PreModeDeviceSnapshot? {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ACTIVE_SNAPSHOT, null) ?: return null
            PreModeDeviceSnapshot.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    private fun restorePersistedActiveModeIfAny(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val modeRaw = prefs.getString(KEY_ACTIVE_MODE_JSON, null) ?: return
            val mode = SparkMode.fromJson(JSONObject(modeRaw)) ?: return
            preModeSnapshot = loadPersistedSnapshot(context)
            _activeState.value = ActiveModeState(
                activeMode = mode,
                startedAtMs = System.currentTimeMillis(),
                remainingSeconds = null,
                appliedActions = mode.buildSummaryBadges(),
                missingPermissions = emptyList(),
                statusMessage = "${mode.name} Mode active"
            )
        } catch (_: Exception) {
        }
    }

    private fun clearPersistedActiveMode(context: Context) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACTIVE_MODE_JSON)
                .remove(KEY_ACTIVE_SNAPSHOT)
                .apply()
        } catch (_: Exception) {
        }
    }
}
