package com.example.data.aera

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Account-isolated local persistence for Aera CP4.
 * Separates Aera conversations, profile, customizations, tasks, reminders, and memory
 * from general Spark Chat and other signed-in accounts.
 *
 * Truthfulness rules:
 * - Zero new cloud spend: syncStatus explicitly reports local-only storage when no remote host exists.
 * - No fabricated thinking, build status, or summary claims.
 */
class AeraRepository(private val context: Context) {

    fun currentAccountId(): String =
        runCatching { FirebaseAuth.getInstance().currentUser?.uid }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "guest"

    private fun prefs(accountId: String = currentAccountId()): SharedPreferences {
        val safe = accountId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
        return context.getSharedPreferences("spark_aera_cp4_$safe", Context.MODE_PRIVATE)
    }

    fun loadProfile(accountId: String = currentAccountId()): AeraProfile {
        val p = prefs(accountId)
        val raw = p.getString(KEY_PROFILE, null) ?: return AeraProfile(accountId = accountId)
        return runCatching {
            val o = JSONObject(raw)
            val c = o.optJSONObject("character")
            val character = if (c != null) {
                AeraCharacterSpec(
                    shape = AeraCharacterShape.fromId(c.optString("shape")),
                    bodyColorHex = c.optLong("bodyColorHex", 0xFFE8EDFA),
                    eyes = AeraEyeStyle.fromId(c.optString("eyes")),
                    glasses = AeraGlassesStyle.fromId(c.optString("glasses")),
                    extras = AeraExtraStyle.fromId(c.optString("extras")),
                    texture = AeraTextureStyle.fromId(c.optString("texture")),
                    presetId = c.optString("presetId", "preset_cloud")
                )
            } else {
                AeraDefaultPresets.first().spec
            }
            AeraProfile(
                accountId = accountId,
                displayName = o.optString("displayName", "Aera").ifBlank { "Aera" },
                character = character,
                voiceMode = AeraVoiceMode.fromId(o.optString("voiceMode")),
                cloudVoiceId = o.optString("cloudVoiceId", ""),
                googleVoiceId = o.optString("googleVoiceId", ""),
                startScreen = o.optString("startScreen", "chat"),
                onboardingComplete = o.optBoolean("onboardingComplete", false),
                onboardingDeclined = o.optBoolean("onboardingDeclined", false),
                transcriptRetentionEnabled = o.optBoolean("transcriptRetentionEnabled", true),
                memoryEnabled = o.optBoolean("memoryEnabled", true),
                askAboutScreenOptIn = o.optBoolean("askAboutScreenOptIn", false),
                syncStatus = "Saved locally on device (account-isolated · cloud sync pending authorized host)"
            )
        }.getOrDefault(AeraProfile(accountId = accountId))
    }

    fun saveProfile(profile: AeraProfile) {
        val c = JSONObject().apply {
            put("shape", profile.character.shape.id)
            put("bodyColorHex", profile.character.bodyColorHex)
            put("eyes", profile.character.eyes.id)
            put("glasses", profile.character.glasses.id)
            put("extras", profile.character.extras.id)
            put("texture", profile.character.texture.id)
            put("presetId", profile.character.presetId)
        }
        val o = JSONObject().apply {
            put("displayName", profile.displayName.trim().ifBlank { "Aera" }.take(24))
            put("character", c)
            put("voiceMode", profile.voiceMode.id)
            put("cloudVoiceId", profile.cloudVoiceId)
            put("googleVoiceId", profile.googleVoiceId)
            put("startScreen", profile.startScreen)
            put("onboardingComplete", profile.onboardingComplete)
            put("onboardingDeclined", profile.onboardingDeclined)
            put("transcriptRetentionEnabled", profile.transcriptRetentionEnabled)
            put("memoryEnabled", profile.memoryEnabled)
            put("askAboutScreenOptIn", profile.askAboutScreenOptIn)
        }
        prefs(profile.accountId).edit().putString(KEY_PROFILE, o.toString()).apply()
    }

    fun loadDraft(accountId: String = currentAccountId()): String =
        prefs(accountId).getString(KEY_DRAFT, "") ?: ""

    fun saveDraft(draft: String, accountId: String = currentAccountId()) {
        prefs(accountId).edit().putString(KEY_DRAFT, draft).apply()
    }

    fun loadMessages(accountId: String = currentAccountId()): List<AeraMessage> {
        val raw = prefs(accountId).getString(KEY_MESSAGES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val summaryObj = o.optJSONObject("summary")
                    val summary = summaryObj?.let { s ->
                        AeraCallSummary(
                            sessionId = s.optString("sessionId"),
                            durationSeconds = s.optInt("durationSeconds"),
                            keyPoints = s.optJSONArray("keyPoints").toStringList(),
                            decisions = s.optJSONArray("decisions").toStringList(),
                            nextSteps = s.optJSONArray("nextSteps").toStringList(),
                            actionOutcomes = s.optJSONArray("actionOutcomes").toStringList(),
                            transcriptStatus = runCatching {
                                AeraTranscriptStatus.valueOf(s.optString("transcriptStatus", "UNAVAILABLE"))
                            }.getOrDefault(AeraTranscriptStatus.UNAVAILABLE),
                            summaryState = runCatching {
                                AeraSummaryState.valueOf(s.optString("summaryState", "READY"))
                            }.getOrDefault(AeraSummaryState.READY),
                            errorNote = s.optString("errorNote").takeIf { it.isNotBlank() }
                        )
                    }
                    add(
                        AeraMessage(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            isUser = o.optBoolean("isUser", false),
                            text = o.optString("text", ""),
                            timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
                            status = runCatching {
                                AeraMessageStatus.valueOf(o.optString("status", "SENT"))
                            }.getOrDefault(AeraMessageStatus.SENT),
                            summaryCard = summary,
                            isLocalOnly = o.optBoolean("isLocalOnly", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveMessages(messages: List<AeraMessage>, accountId: String = currentAccountId()) {
        val arr = JSONArray()
        messages.takeLast(120).forEach { msg ->
            val o = JSONObject().apply {
                put("id", msg.id)
                put("isUser", msg.isUser)
                put("text", msg.text)
                put("timestampMs", msg.timestampMs)
                put("status", msg.status.name)
                put("isLocalOnly", msg.isLocalOnly)
                msg.summaryCard?.let { s ->
                    put("summary", JSONObject().apply {
                        put("sessionId", s.sessionId)
                        put("durationSeconds", s.durationSeconds)
                        put("keyPoints", JSONArray(s.keyPoints))
                        put("decisions", JSONArray(s.decisions))
                        put("nextSteps", JSONArray(s.nextSteps))
                        put("actionOutcomes", JSONArray(s.actionOutcomes))
                        put("transcriptStatus", s.transcriptStatus.name)
                        put("summaryState", s.summaryState.name)
                        put("errorNote", s.errorNote ?: "")
                    })
                }
            }
            arr.put(o)
        }
        prefs(accountId).edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    fun loadCustomPresets(accountId: String = currentAccountId()): List<AeraCharacterPreset> {
        val raw = prefs(accountId).getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AeraCharacterPreset(
                            id = o.optString("id"),
                            label = o.optString("label", "Custom"),
                            isCustom = true,
                            spec = AeraCharacterSpec(
                                shape = AeraCharacterShape.fromId(o.optString("shape")),
                                bodyColorHex = o.optLong("bodyColorHex", 0xFF3E6CF0),
                                eyes = AeraEyeStyle.fromId(o.optString("eyes")),
                                glasses = AeraGlassesStyle.fromId(o.optString("glasses")),
                                extras = AeraExtraStyle.fromId(o.optString("extras")),
                                texture = AeraTextureStyle.fromId(o.optString("texture")),
                                presetId = o.optString("id")
                            )
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPreset(preset: AeraCharacterPreset, accountId: String = currentAccountId()) {
        val existing = loadCustomPresets(accountId).filterNot { it.id == preset.id } + preset
        val arr = JSONArray()
        existing.takeLast(12).forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("label", p.label)
                    put("shape", p.spec.shape.id)
                    put("bodyColorHex", p.spec.bodyColorHex)
                    put("eyes", p.spec.eyes.id)
                    put("glasses", p.spec.glasses.id)
                    put("extras", p.spec.extras.id)
                    put("texture", p.spec.texture.id)
                }
            )
        }
        prefs(accountId).edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply()
    }

    fun loadMemories(accountId: String = currentAccountId()): List<AeraMemoryItem> {
        val raw = prefs(accountId).getString(KEY_MEMORIES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AeraMemoryItem(
                            id = o.optString("id"),
                            text = o.optString("text"),
                            createdAtMs = o.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveMemories(items: List<AeraMemoryItem>, accountId: String = currentAccountId()) {
        val arr = JSONArray()
        items.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("text", m.text)
                put("createdAtMs", m.createdAtMs)
            })
        }
        prefs(accountId).edit().putString(KEY_MEMORIES, arr.toString()).apply()
    }

    fun loadReminders(accountId: String = currentAccountId()): List<AeraReminder> {
        val raw = prefs(accountId).getString(KEY_REMINDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AeraReminder(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            triggerAtMs = o.optLong("triggerAtMs"),
                            repeatRule = o.optString("repeatRule", "Once"),
                            timezoneId = o.optString("timezoneId", TimeZone.getDefault().id),
                            enabled = o.optBoolean("enabled", true),
                            lastDeliveryLabel = o.optString("lastDeliveryLabel", "Local only")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveReminders(items: List<AeraReminder>, accountId: String = currentAccountId()) {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("triggerAtMs", r.triggerAtMs)
                put("repeatRule", r.repeatRule)
                put("timezoneId", r.timezoneId)
                put("enabled", r.enabled)
                put("lastDeliveryLabel", r.lastDeliveryLabel)
            })
        }
        prefs(accountId).edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    fun loadTasks(accountId: String = currentAccountId()): List<AeraTaskItem> {
        val raw = prefs(accountId).getString(KEY_TASKS, null)
        if (raw.isNullOrBlank()) return defaultLocalTasks()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val stepArr = o.optJSONArray("steps") ?: JSONArray()
                    val steps = buildList {
                        for (j in 0 until stepArr.length()) {
                            val s = stepArr.getJSONObject(j)
                            add(
                                AeraTaskStep(
                                    id = s.optString("id"),
                                    title = s.optString("title"),
                                    detail = s.optString("detail"),
                                    status = runCatching {
                                        AeraTaskStatus.valueOf(s.optString("status", "QUEUED"))
                                    }.getOrDefault(AeraTaskStatus.QUEUED),
                                    timestampLabel = s.optString("timestampLabel")
                                )
                            )
                        }
                    }
                    add(
                        AeraTaskItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            status = runCatching {
                                AeraTaskStatus.valueOf(o.optString("status", "BLOCKED"))
                            }.getOrDefault(AeraTaskStatus.BLOCKED),
                            summary = o.optString("summary"),
                            lastCheckedLabel = o.optString("lastCheckedLabel"),
                            source = o.optString("source", "Local"),
                            artifactLink = o.optString("artifactLink").takeIf { it.isNotBlank() },
                            steps = steps,
                            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(defaultLocalTasks())
    }

    private fun defaultLocalTasks(): List<AeraTaskItem> {
        val now = formatShortTime(System.currentTimeMillis())
        return listOf(
            AeraTaskItem(
                id = "task_spark_cp4",
                title = "Spark AI Android project",
                status = AeraTaskStatus.BLOCKED,
                summary = "Checked $now: Checkpoint 4 UI & local voice layers added. Gradle APK verification and live Cloud Live host remain gated on local Android Studio build & authorized provider.",
                lastCheckedLabel = "Checked $now · Local project state",
                source = "Spark CP4 workspace",
                artifactLink = null,
                steps = listOf(
                    AeraTaskStep(
                        id = "s1",
                        title = "Task started",
                        detail = "Loaded CP3 baseline and verified existing Spark navigation & shared composer.",
                        status = AeraTaskStatus.COMPLETED,
                        timestampLabel = now
                    ),
                    AeraTaskStep(
                        id = "s2",
                        title = "CP3 tab shell preserved",
                        detail = "Chat, Projects, Spark Code, Hub and pinned tab preferences preserved.",
                        status = AeraTaskStatus.COMPLETED,
                        timestampLabel = now
                    ),
                    AeraTaskStep(
                        id = "s3",
                        title = "Aera character & call UI implemented",
                        detail = "Full call, compact card, top pill, profile sheet, and custom builder added.",
                        status = AeraTaskStatus.WORKING,
                        timestampLabel = now
                    ),
                    AeraTaskStep(
                        id = "s4",
                        title = "Verify signed APK & Cloud Live provider",
                        detail = "Run ./gradlew assembleDebug in Android Studio; no paid host enabled (₹0 spend).",
                        status = AeraTaskStatus.BLOCKED,
                        timestampLabel = now
                    )
                )
            )
        )
    }

    /** Honest project status snapshot for voice & chat queries ("abhi kya kaam ho raha hai?"). */
    fun readActiveProjectStatus(accountId: String = currentAccountId()): AeraProjectStatus {
        val task = loadTasks(accountId).firstOrNull()
        return AeraProjectStatus(
            projectId = task?.id ?: "spark_cp4",
            name = task?.title ?: "Spark AI Android project",
            branchOrCommit = "CP4 (local source snapshot)",
            sourcesCount = 1,
            buildStatus = task?.status?.label ?: "Not verified",
            currentStep = task?.steps?.lastOrNull()?.title ?: "Awaiting Android Studio build",
            latestTestEvidence = "No device/Gradle APK build executed in this environment",
            apkLink = task?.artifactLink,
            lastCheckedMs = task?.updatedAtMs ?: System.currentTimeMillis(),
            isOfflineCached = true
        )
    }

    fun getAssetManifest(): AeraAssetManifest = AeraAssetManifest(
        version = 1,
        hostAuthorized = false,
        statusLabel = "Local development vector assets active · Cloud gallery blocked (no authorized ₹0 HTTPS host)",
        assets = emptyList()
    )

    fun defaultPlugins(): List<AeraPluginState> = listOf(
        AeraPluginState(
            id = "plugin_github",
            name = "Spark Code / GitHub",
            provider = "Existing Spark integration",
            connected = false,
            scopes = listOf("read:repo", "read:status"),
            statusLabel = "Not connected · opt-in scope required"
        ),
        AeraPluginState(
            id = "plugin_clock",
            name = "Android Clock & Timers",
            provider = "System intent",
            connected = true,
            scopes = listOf("SET_ALARM"),
            statusLabel = "Ready via official Android intent"
        ),
        AeraPluginState(
            id = "plugin_whatsapp",
            name = "WhatsApp Draft Handoff",
            provider = "Official wa.me link",
            connected = true,
            scopes = listOf("Draft only · user taps Send"),
            statusLabel = "Ready (confirmation required)"
        )
    )

    /** Verify SHA-256 integrity before storing any future authorized downloadable asset. */
    fun verifyAssetIntegrity(file: File, expectedSha256: String): Boolean = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        actual.equals(expectedSha256.trim(), ignoreCase = true)
    }.getOrDefault(false)

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val item = optString(i)
                if (item.isNotBlank()) add(item)
            }
        }
    }

    /**
     * External Aera API key stored privately per account on device.
     * Never hardcoded in source code or APKs.
     */
    fun loadApiKey(accountId: String = currentAccountId()): String =
        prefs(accountId).getString(KEY_API_KEY, "") ?: ""

    fun saveApiKey(apiKey: String, accountId: String = currentAccountId()) {
        prefs(accountId).edit().putString(KEY_API_KEY, apiKey.trim()).apply()
    }

    fun clearApiKey(accountId: String = currentAccountId()) {
        prefs(accountId).edit().remove(KEY_API_KEY).apply()
    }

    fun loadAiModel(accountId: String = currentAccountId()): String =
        prefs(accountId).getString(KEY_AI_MODEL, AeraAiClient.DEFAULT_FAST_MODEL)
            ?.takeIf { it.isNotBlank() }
            ?: AeraAiClient.DEFAULT_FAST_MODEL

    fun saveAiModel(model: String, accountId: String = currentAccountId()) {
        prefs(accountId).edit().putString(KEY_AI_MODEL, model.trim().ifBlank { AeraAiClient.DEFAULT_FAST_MODEL }).apply()
    }

    companion object {
        private const val KEY_PROFILE = "profile_json"
        private const val KEY_DRAFT = "draft_text"
        private const val KEY_MESSAGES = "messages_json"
        private const val KEY_CUSTOM_PRESETS = "custom_presets_json"
        private const val KEY_MEMORIES = "memories_json"
        private const val KEY_REMINDERS = "reminders_json"
        private const val KEY_TASKS = "tasks_json"
        private const val KEY_API_KEY = "aera_external_api_key"
        private const val KEY_AI_MODEL = "aera_ai_model"

        fun formatShortTime(timeMs: Long): String {
            val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
            return fmt.format(Date(timeMs))
        }

        fun formatClockTime(timeMs: Long): String {
            val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
            return fmt.format(Date(timeMs))
        }

        fun formatDuration(seconds: Int): String {
            val m = seconds / 60
            val s = seconds % 60
            return "%d:%02d".format(m, s)
        }
    }
}
