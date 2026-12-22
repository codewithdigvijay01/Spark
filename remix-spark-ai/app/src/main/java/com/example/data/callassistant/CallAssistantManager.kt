package com.example.data.callassistant

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.speech.SpeechRecognizer
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.example.data.gemini.GeminiRestClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Part 13 — Optional Transparent AI Call Assistant.
 *
 * Disabled by default. Never silently answers calls, never impersonates the user,
 * never secretly records audio, and honestly reports Android OS & offline capabilities.
 */
enum class EligibleContactsPolicy(val storageKey: String, val label: String, val description: String) {
    NONE("none", "No contacts (Paused)", "All contacts ring normally with no AI screening."),
    SELECTED_CONTACTS("selected", "Selected contacts only", "Apply Call Assistant only to numbers you explicitly choose."),
    ALL_CONTACTS("all", "Saved contacts", "Apply Call Assistant when an unanswered call is from a saved contact.");

    companion object {
        fun fromKey(key: String?): EligibleContactsPolicy =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: SELECTED_CONTACTS
    }
}

enum class UnknownCallerPolicy(val storageKey: String, val label: String, val description: String) {
    ALLOW_NORMAL_RING("allow", "Ring normally", "Do not screen unknown callers; keep default phone behavior."),
    SCREEN_AND_NOTIFY("screen_notify", "Screen & notify", "Flag unknown callers via Android CallScreeningService and notify you."),
    SILENCE_UNKNOWN("silence", "Silence unknown callers", "Silence ring for unknown callers while logging the call safely.");

    companion object {
        fun fromKey(key: String?): UnknownCallerPolicy =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: ALLOW_NORMAL_RING
    }
}

enum class CallAssistantLanguage(val storageKey: String, val label: String) {
    ENGLISH("en", "English"),
    HINDI("hi", "Hindi"),
    HINGLISH("hinglish", "Hinglish");

    companion object {
        fun fromKey(key: String?): CallAssistantLanguage =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: ENGLISH
    }
}

data class CallAssistantConfig(
    val enabled: Boolean = false, // Strictly disabled by default
    val consentAccepted: Boolean = false,
    val ownerDisplayName: String = "the user",
    val eligibleContactsPolicy: EligibleContactsPolicy = EligibleContactsPolicy.SELECTED_CONTACTS,
    val eligibleContactNumbers: Set<String> = emptySet(),
    val unknownCallerPolicy: UnknownCallerPolicy = UnknownCallerPolicy.ALLOW_NORMAL_RING,
    val unansweredTimeoutSeconds: Int = 20, // 10..30s
    val maxConversationDurationSeconds: Int = 60, // 30..120s
    val notifyOnSummary: Boolean = true,
    val notifyImmediatelyOnUrgent: Boolean = true,
    val retainAudioRecordings: Boolean = false, // Strictly false by default
    val language: CallAssistantLanguage = CallAssistantLanguage.ENGLISH
) {
    /**
     * Mandatory transparent AI greeting — never impersonates the user.
     */
    fun buildTransparentDisclosureScript(): String {
        val name = ownerDisplayName.trim().ifBlank { "the user" }
        return when (language) {
            CallAssistantLanguage.HINDI ->
                "नमस्ते, मैं Spark हूँ, एक AI assistant। $name अभी कॉल उठाने के लिए उपलब्ध नहीं हैं। क्या आप बता सकते हैं कि आपका कॉल किस बारे में है?"
            CallAssistantLanguage.HINGLISH ->
                "Hello, main Spark hoon, ek AI assistant. $name abhi call uthane ke liye available nahi hain. Kya aap bata sakte hain aapka call kis baare mein hai?"
            CallAssistantLanguage.ENGLISH ->
                "Hello, I'm Spark, an AI assistant. $name isn't available to answer right now. May I ask what your call is regarding?"
        }
    }
}

data class CallAssistantCapabilities(
    val supportsCallScreeningRole: Boolean,
    val holdsCallScreeningRole: Boolean,
    val supportsLocalSpeechRecognition: Boolean,
    val supportsTextToSpeech: Boolean,
    val supportsOfflineConversationalModel: Boolean, // Honestly false unless verified local LLM + call audio routing exist
    val supportsTwoWayCallAudioRouting: Boolean,     // Honestly false under CallScreeningService alone
    val isNetworkOnline: Boolean
) {
    val canRunScreeningService: Boolean
        get() = supportsCallScreeningRole && holdsCallScreeningRole

    val canAutoAnswerTwoWayVoice: Boolean
        get() = false // CallScreeningService cannot perform full two-way telephony voice conversation without system dialer/carrier routing

    val canOperateOfflineConversation: Boolean
        get() = supportsLocalSpeechRecognition && supportsTextToSpeech && supportsOfflineConversationalModel && supportsTwoWayCallAudioRouting

    val capabilitySummary: String
        get() = when {
            !supportsCallScreeningRole ->
                "Android 10+ Call Screening role is not available on this device. Normal system calling remains active."
            !holdsCallScreeningRole ->
                "Android Call Screening role not granted yet. Grant the Call Screening role to enable transparent screening; declining keeps normal phone behavior."
            else ->
                "Call Screening role active. Note: Android CallScreeningService screens and notifies without secretly answering or recording call audio. Offline two-way AI voice answering is unavailable (no local conversational call-audio model installed)."
        }
}

enum class ScreenedCallDecision(val label: String) {
    ALLOW_NORMAL_RING("Allowed (Normal Ring)"),
    SCREENED_AND_NOTIFIED("Screened & Notified"),
    SILENCED_UNKNOWN("Silenced Unknown Caller"),
    BYPASSED_DISABLED("Disabled / Normal Phone"),
    BYPASSED_OFFLINE_UNAVAILABLE("Offline — Kept Normal Phone")
}

data class CallAssistantMessageRecord(
    val id: String = UUID.randomUUID().toString(),
    val callerDisplay: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val decision: ScreenedCallDecision,
    val summary: String,
    val isUrgent: Boolean = false,
    val callbackRequested: Boolean = false
)

/**
 * Pure policy engine for incoming call evaluation (Part 13.2, 13.3, 13.6).
 * Easily testable in Robolectric JVM unit tests for every edge case.
 */
object CallAssistantPolicyEngine {

    private val urgentKeywords = listOf(
        "urgent", "emergency", "hospital", "accident", "asap", "immediately",
        "doctor", "police", "fire", "critical", "ambulance", "help right now"
    )

    fun isUrgentMessage(transcriptOrNote: String): Boolean {
        val lower = transcriptOrNote.lowercase()
        return urgentKeywords.any { lower.contains(it) }
    }

    fun evaluateIncomingCall(
        config: CallAssistantConfig,
        capabilities: CallAssistantCapabilities,
        callerNumberNormalized: String?,
        isKnownContact: Boolean,
        userAnsweredManually: Boolean = false
    ): ScreenedCallDecision {
        // Never interfere when disabled, unconsented, role denied, or user answered manually
        if (!config.enabled || !config.consentAccepted || !capabilities.canRunScreeningService || userAnsweredManually) {
            return ScreenedCallDecision.BYPASSED_DISABLED
        }
        // Never pretend offline AI voice works when network and offline stack are unavailable
        if (!capabilities.isNetworkOnline && !capabilities.canOperateOfflineConversation) {
            return ScreenedCallDecision.BYPASSED_OFFLINE_UNAVAILABLE
        }

        return if (isKnownContact) {
            when (config.eligibleContactsPolicy) {
                EligibleContactsPolicy.NONE -> ScreenedCallDecision.ALLOW_NORMAL_RING
                EligibleContactsPolicy.ALL_CONTACTS -> ScreenedCallDecision.SCREENED_AND_NOTIFIED
                EligibleContactsPolicy.SELECTED_CONTACTS -> {
                    val clean = normalizeNumber(callerNumberNormalized.orEmpty())
                    val matched = clean.isNotBlank() && config.eligibleContactNumbers.any { normalizeNumber(it) == clean }
                    if (matched) ScreenedCallDecision.SCREENED_AND_NOTIFIED else ScreenedCallDecision.ALLOW_NORMAL_RING
                }
            }
        } else {
            when (config.unknownCallerPolicy) {
                UnknownCallerPolicy.ALLOW_NORMAL_RING -> ScreenedCallDecision.ALLOW_NORMAL_RING
                UnknownCallerPolicy.SCREEN_AND_NOTIFY -> ScreenedCallDecision.SCREENED_AND_NOTIFIED
                UnknownCallerPolicy.SILENCE_UNKNOWN -> ScreenedCallDecision.SILENCED_UNKNOWN
            }
        }
    }

    fun normalizeNumber(raw: String): String =
        raw.filter { it.isDigit() || it == '+' }.takeLast(10)
}

object CallAssistantCapabilityChecker {
    fun inspect(context: Context): CallAssistantCapabilities {
        val appCtx = context.applicationContext
        val supportsRole = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        var holdsRole = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = appCtx.getSystemService(RoleManager::class.java)
                holdsRole = rm != null &&
                    rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                    rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            } catch (_: Exception) {
                holdsRole = false
            }
        }
        val speechAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(appCtx)
        } catch (_: Exception) {
            false
        }
        val isOnline = GeminiRestClient.isNetworkAvailable(appCtx)
        return CallAssistantCapabilities(
            supportsCallScreeningRole = supportsRole,
            holdsCallScreeningRole = holdsRole,
            supportsLocalSpeechRecognition = speechAvailable,
            supportsTextToSpeech = true,
            supportsOfflineConversationalModel = false, // Honest: no offline telephony LLM bundled
            supportsTwoWayCallAudioRouting = false,     // Honest: Android CallScreeningService cannot inject call audio
            isNetworkOnline = isOnline
        )
    }

    fun buildRequestCallScreeningRoleIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}

object CallAssistantStore {
    private const val PREFS_NAME = "spark_call_assistant_v1"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_CONSENT = "consent_accepted"
    private const val KEY_OWNER_NAME = "owner_name"
    private const val KEY_ELIGIBLE_POLICY = "eligible_policy"
    private const val KEY_ELIGIBLE_NUMBERS = "eligible_numbers"
    private const val KEY_UNKNOWN_POLICY = "unknown_policy"
    private const val KEY_TIMEOUT_SEC = "timeout_sec"
    private const val KEY_MAX_DURATION_SEC = "max_duration_sec"
    private const val KEY_NOTIFY_SUMMARY = "notify_summary"
    private const val KEY_NOTIFY_URGENT = "notify_urgent"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_RECORDS_JSON = "records_json"

    @Volatile
    private var initialized = false

    private val _config = MutableStateFlow(CallAssistantConfig())
    val config: StateFlow<CallAssistantConfig> = _config.asStateFlow()

    private val _records = MutableStateFlow<List<CallAssistantMessageRecord>>(emptyList())
    val records: StateFlow<List<CallAssistantMessageRecord>> = _records.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = prefs(context)
            val nums = p.getStringSet(KEY_ELIGIBLE_NUMBERS, emptySet())?.toSet() ?: emptySet()
            _config.value = CallAssistantConfig(
                enabled = p.getBoolean(KEY_ENABLED, false),
                consentAccepted = p.getBoolean(KEY_CONSENT, false),
                ownerDisplayName = p.getString(KEY_OWNER_NAME, "the user").orEmpty().ifBlank { "the user" },
                eligibleContactsPolicy = EligibleContactsPolicy.fromKey(p.getString(KEY_ELIGIBLE_POLICY, null)),
                eligibleContactNumbers = nums,
                unknownCallerPolicy = UnknownCallerPolicy.fromKey(p.getString(KEY_UNKNOWN_POLICY, null)),
                unansweredTimeoutSeconds = p.getInt(KEY_TIMEOUT_SEC, 20).coerceIn(10, 30),
                maxConversationDurationSeconds = p.getInt(KEY_MAX_DURATION_SEC, 60).coerceIn(30, 120),
                notifyOnSummary = p.getBoolean(KEY_NOTIFY_SUMMARY, true),
                notifyImmediatelyOnUrgent = p.getBoolean(KEY_NOTIFY_URGENT, true),
                retainAudioRecordings = false,
                language = CallAssistantLanguage.fromKey(p.getString(KEY_LANGUAGE, null))
            )
            _records.value = readRecords(p)
            initialized = true
        }
    }

    fun updateConfig(context: Context, transform: (CallAssistantConfig) -> CallAssistantConfig) {
        init(context)
        val rawNext = transform(_config.value)
        // Guardrail: cannot enable without explicit consent acceptance, and never secretly retain audio
        val safeNext = rawNext.copy(
            enabled = rawNext.enabled && rawNext.consentAccepted,
            unansweredTimeoutSeconds = rawNext.unansweredTimeoutSeconds.coerceIn(10, 30),
            maxConversationDurationSeconds = rawNext.maxConversationDurationSeconds.coerceIn(30, 120),
            retainAudioRecordings = false
        )
        _config.value = safeNext
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, safeNext.enabled)
            .putBoolean(KEY_CONSENT, safeNext.consentAccepted)
            .putString(KEY_OWNER_NAME, safeNext.ownerDisplayName)
            .putString(KEY_ELIGIBLE_POLICY, safeNext.eligibleContactsPolicy.storageKey)
            .putStringSet(KEY_ELIGIBLE_NUMBERS, safeNext.eligibleContactNumbers)
            .putString(KEY_UNKNOWN_POLICY, safeNext.unknownCallerPolicy.storageKey)
            .putInt(KEY_TIMEOUT_SEC, safeNext.unansweredTimeoutSeconds)
            .putInt(KEY_MAX_DURATION_SEC, safeNext.maxConversationDurationSeconds)
            .putBoolean(KEY_NOTIFY_SUMMARY, safeNext.notifyOnSummary)
            .putBoolean(KEY_NOTIFY_URGENT, safeNext.notifyImmediatelyOnUrgent)
            .putString(KEY_LANGUAGE, safeNext.language.storageKey)
            .apply()
    }

    fun appendRecord(context: Context, record: CallAssistantMessageRecord) {
        init(context)
        val next = (listOf(record) + _records.value).take(50)
        _records.value = next
        persistRecords(prefs(context), next)
    }

    fun deleteAllRecords(context: Context) {
        init(context)
        _records.value = emptyList()
        prefs(context).edit().remove(KEY_RECORDS_JSON).apply()
    }

    fun revokeAndDisable(context: Context) {
        init(context)
        updateConfig(context) {
            it.copy(enabled = false, eligibleContactNumbers = emptySet())
        }
    }

    fun clearAllForTest(context: Context) {
        synchronized(this) {
            initialized = false
            prefs(context).edit().clear().commit()
            _config.value = CallAssistantConfig()
            _records.value = emptyList()
        }
    }

    private fun persistRecords(p: SharedPreferences, items: List<CallAssistantMessageRecord>) {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("callerDisplay", r.callerDisplay)
                put("timestampMillis", r.timestampMillis)
                put("decision", r.decision.name)
                put("summary", r.summary)
                put("isUrgent", r.isUrgent)
                put("callbackRequested", r.callbackRequested)
            })
        }
        p.edit().putString(KEY_RECORDS_JSON, arr.toString()).apply()
    }

    private fun readRecords(p: SharedPreferences): List<CallAssistantMessageRecord> {
        val raw = p.getString(KEY_RECORDS_JSON, "[]") ?: "[]"
        val out = mutableListOf<CallAssistantMessageRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val dec = ScreenedCallDecision.entries.firstOrNull { it.name == obj.optString("decision") }
                    ?: ScreenedCallDecision.ALLOW_NORMAL_RING
                out += CallAssistantMessageRecord(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    callerDisplay = obj.optString("callerDisplay", "Unknown"),
                    timestampMillis = obj.optLong("timestampMillis", 0L),
                    decision = dec,
                    summary = obj.optString("summary", ""),
                    isUrgent = obj.optBoolean("isUrgent", false),
                    callbackRequested = obj.optBoolean("callbackRequested", false)
                )
            }
        } catch (_: Exception) {
        }
        return out
    }
}

/**
 * Play-policy compliant Android CallScreeningService (API 29+).
 * Evaluates incoming calls strictly according to user-approved [CallAssistantConfig].
 * Never secretly records calls or impersonates the user.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class SparkCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        CallAssistantStore.init(applicationContext)
        val cfg = CallAssistantStore.config.value
        val caps = CallAssistantCapabilityChecker.inspect(applicationContext)
        val handleNumber = callDetails.handle?.schemeSpecificPart
        val isKnownContact = !callDetails.callerDisplayName.isNullOrBlank()

        val decision = CallAssistantPolicyEngine.evaluateIncomingCall(
            config = cfg,
            capabilities = caps,
            callerNumberNormalized = handleNumber,
            isKnownContact = isKnownContact
        )

        val responseBuilder = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)

        if (decision == ScreenedCallDecision.SILENCED_UNKNOWN) {
            responseBuilder.setSilenceCall(true)
        }

        if (decision == ScreenedCallDecision.SCREENED_AND_NOTIFIED || decision == ScreenedCallDecision.SILENCED_UNKNOWN) {
            val callerLabel = callDetails.callerDisplayName?.takeIf { it.isNotBlank() }
                ?: handleNumber?.takeIf { it.isNotBlank() }
                ?: "Unknown caller"
            CallAssistantStore.appendRecord(
                applicationContext,
                CallAssistantMessageRecord(
                    callerDisplay = callerLabel,
                    decision = decision,
                    summary = if (decision == ScreenedCallDecision.SILENCED_UNKNOWN) {
                        "Unknown caller silenced per Call Assistant policy."
                    } else {
                        "Incoming call screened transparently. Normal phone handoff remains available."
                    },
                    isUrgent = false
                )
            )
        }

        respondToCall(callDetails, responseBuilder.build())
    }
}
