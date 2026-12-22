package com.example.data.memory

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.gemini.GeminiRestClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

data class MemorySummarySection(
    val title: String,
    val bullets: List<String>
)

data class CachedMemorySummary(
    val userId: String,
    val overview: String,
    val sections: List<MemorySummarySection>,
    val dominantLanguage: String = "English",
    val memoryCountAtGeneration: Int = 0,
    val generatedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class MemorySummaryUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val summary: CachedMemorySummary? = null,
    val errorMessage: String? = null
)

/**
 * Generates and caches distilled Overview + Topic Sections from real saved user memories.
 * Cached locally per UID and synced to Firestore `users/{uid}/memory_summary/current`.
 * Automatically regenerates only after several new memories (`>= REGENERATE_DELTA_THRESHOLD`)
 * or when the user explicitly taps Refresh summary.
 */
object MemorySummaryManager {
    private const val TAG = "MemorySummaryManager"
    private const val PREFS_PREFIX = "spark_memory_summary_v1"
    private const val DOC_ID_CURRENT = "current"
    const val REGENERATE_DELTA_THRESHOLD = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()

    private val _uiState = MutableStateFlow(MemorySummaryUiState())
    val uiState: StateFlow<MemorySummaryUiState> = _uiState.asStateFlow()

    private var summaryListener: ListenerRegistration? = null
    private var activeUid: String? = null

    private fun currentUid(): String? {
        return try {
            val u = Firebase.auth.currentUser
            if (u != null && !u.isAnonymous) u.uid else null
        } catch (_: Exception) {
            null
        }
    }

    private fun getFirestore(context: Context): FirebaseFirestore? {
        return try {
            val appCtx = context.applicationContext ?: context
            val dbId = appCtx.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (e: Exception) {
            Log.w(TAG, "Firestore unavailable: ${e.message}")
            null
        }
    }

    fun startObserving(context: Context) {
        val appCtx = context.applicationContext ?: context
        val uid = currentUid()
        if (uid == null) {
            stopObserving()
            _uiState.value = MemorySummaryUiState()
            return
        }
        if (activeUid != uid) {
            stopObserving()
            activeUid = uid
            loadFromLocalPrefs(appCtx, uid)
            val db = getFirestore(appCtx) ?: return
            summaryListener = db.collection("users").document(uid)
                .collection("memory_summary").document(DOC_ID_CURRENT)
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
                    val parsed = parseSnapshot(uid, snap) ?: return@addSnapshotListener
                    val current = _uiState.value.summary
                    if (current == null || parsed.updatedAt >= current.updatedAt) {
                        saveToLocalPrefs(appCtx, uid, parsed)
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            summary = parsed,
                            errorMessage = null
                        )
                    }
                }
        }
    }

    fun stopObserving() {
        try {
            summaryListener?.remove()
        } catch (_: Exception) {
        }
        summaryListener = null
        activeUid = null
    }

    fun ensureSummaryUpToDate(
        context: Context,
        memories: List<SparkMemory>,
        forceRefresh: Boolean = false
    ) {
        val appCtx = context.applicationContext ?: context
        startObserving(appCtx)
        val uid = currentUid() ?: return
        val activeMemories = memories.filter { it.isActive && it.content.isNotBlank() }

        if (activeMemories.isEmpty()) {
            if (_uiState.value.summary != null) {
                clearSummaryCache(appCtx, uid)
            }
            return
        }

        val currentSummary = _uiState.value.summary
        val needsRegeneration = forceRefresh ||
            currentSummary == null ||
            currentSummary.overview.isBlank() ||
            abs(activeMemories.size - currentSummary.memoryCountAtGeneration) >= REGENERATE_DELTA_THRESHOLD

        if (!needsRegeneration) return

        scope.launch {
            regenerateSummaryInternal(
                context = appCtx,
                uid = uid,
                activeMemories = activeMemories,
                userTriggered = forceRefresh
            )
        }
    }

    suspend fun regenerateSummaryNow(
        context: Context,
        memories: List<SparkMemory>
    ): Boolean {
        val appCtx = context.applicationContext ?: context
        val uid = currentUid() ?: return false
        val activeMemories = memories.filter { it.isActive && it.content.isNotBlank() }
        if (activeMemories.isEmpty()) {
            clearSummaryCache(appCtx, uid)
            return true
        }
        return regenerateSummaryInternal(
            context = appCtx,
            uid = uid,
            activeMemories = activeMemories,
            userTriggered = true
        )
    }

    fun clearAllSummaries(context: Context) {
        val appCtx = context.applicationContext ?: context
        val uid = currentUid()
        _uiState.value = MemorySummaryUiState()
        if (uid != null) {
            clearSummaryCache(appCtx, uid)
        }
    }

    private fun clearSummaryCache(context: Context, uid: String) {
        try {
            context.getSharedPreferences("${PREFS_PREFIX}_$uid", Context.MODE_PRIVATE)
                .edit().clear().apply()
        } catch (_: Exception) {
        }
        _uiState.value = MemorySummaryUiState()
        val db = getFirestore(context) ?: return
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("memory_summary").document(DOC_ID_CURRENT)
                    .delete()
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete remote memory summary: ${e.message}")
            }
        }
    }

    private suspend fun regenerateSummaryInternal(
        context: Context,
        uid: String,
        activeMemories: List<SparkMemory>,
        userTriggered: Boolean
    ): Boolean {
        return refreshMutex.withLock {
            val previous = _uiState.value.summary
            _uiState.value = _uiState.value.copy(
                isLoading = previous == null,
                isRefreshing = true,
                errorMessage = null
            )

            val generated = try {
                generateWithGemini(context, uid, activeMemories)
            } catch (e: Exception) {
                Log.w(TAG, "Gemini summary generation failed, falling back locally: ${e.message}")
                null
            }

            val finalSummary = generated ?: buildDeterministicFallbackSummary(uid, activeMemories)
            saveToLocalPrefs(context, uid, finalSummary)
            saveToFirestore(context, uid, finalSummary)

            _uiState.value = MemorySummaryUiState(
                isLoading = false,
                isRefreshing = false,
                summary = finalSummary,
                errorMessage = if (generated == null && userTriggered) {
                    "Generated offline summary from your saved memories."
                } else null
            )
            true
        }
    }

    private suspend fun generateWithGemini(
        context: Context,
        uid: String,
        memories: List<SparkMemory>
    ): CachedMemorySummary? {
        val sample = memories.take(60)
        val memoriesBlock = sample.joinToString("\n") { m ->
            "- [${m.category}] ${m.content}"
        }

        val systemInstruction = """
            You are organizing a user's personal Spark AI memory profile into a concise, warm, accurate summary.
            Strict rules:
            1. Use ONLY the provided saved memory facts. Never invent or infer unstated facts.
            2. Detect the primary language or script style the user mostly uses across those facts (e.g. English, Hindi, Hinglish, Spanish) and write the ENTIRE summary (overview, section titles, and bullets) in that dominant language.
            3. Output valid JSON strictly matching:
               {
                 "dominantLanguage": "string",
                 "overview": "2-3 concise sentences summarizing who the user is, how they like to communicate, and key themes.",
                 "sections": [
                   {
                     "title": "Short topic heading (2-4 words)",
                     "bullets": ["short concise point", "short concise point"]
                   }
                 ]
               }
            4. Keep between 1 and 5 sections, max 5 bullets per section. Omit passwords, card numbers, or sensitive secrets even if somehow present.
        """.trimIndent()

        val userPrompt = "Saved memories (${memories.size} total):\n$memoriesBlock"

        val raw = GeminiRestClient(context).generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 900,
            temperature = 0.2f
        ).getOrNull() ?: return null

        return parseGeneratedSummaryJson(
            uid = uid,
            rawJson = raw,
            memoryCount = memories.size
        )
    }

    internal fun parseGeneratedSummaryJson(
        uid: String,
        rawJson: String,
        memoryCount: Int
    ): CachedMemorySummary? {
        return try {
            val clean = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = clean.indexOf('{')
            val endIdx = clean.lastIndexOf('}')
            if (startIdx < 0 || endIdx <= startIdx) return null
            val obj = JSONObject(clean.substring(startIdx, endIdx + 1))
            val overview = obj.optString("overview").trim().take(2000)
            val dominantLanguage = obj.optString("dominantLanguage", "English").trim().ifBlank { "English" }.take(60)
            val sectionsArr = obj.optJSONArray("sections") ?: JSONArray()
            val sections = mutableListOf<MemorySummarySection>()
            for (i in 0 until sectionsArr.length()) {
                val secObj = sectionsArr.optJSONObject(i) ?: continue
                val title = secObj.optString("title").trim().take(80)
                val bulletsArr = secObj.optJSONArray("bullets") ?: JSONArray()
                val bullets = mutableListOf<String>()
                for (j in 0 until bulletsArr.length()) {
                    val b = bulletsArr.optString(j).trim()
                    if (b.isNotBlank() && !SparkMemoryEngine.isSensitiveMemoryTopic(b)) {
                        bullets.add(b.take(260))
                    }
                }
                if (title.isNotBlank() && bullets.isNotEmpty()) {
                    sections.add(MemorySummarySection(title = title, bullets = bullets.take(6)))
                }
            }
            if (overview.isBlank() && sections.isEmpty()) return null
            val now = System.currentTimeMillis()
            CachedMemorySummary(
                userId = uid,
                overview = overview.ifBlank { "Spark remembers ${memoryCount} helpful details to personalize responses for you." },
                sections = sections.take(6),
                dominantLanguage = dominantLanguage,
                memoryCountAtGeneration = memoryCount,
                generatedAt = now,
                updatedAt = now
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse summary JSON: ${e.message}")
            null
        }
    }

    private fun buildDeterministicFallbackSummary(
        uid: String,
        memories: List<SparkMemory>
    ): CachedMemorySummary {
        val grouped = memories.groupBy { it.category.ifBlank { "Preferences" } }
        val sections = grouped.entries.take(5).map { (category, items) ->
            MemorySummarySection(
                title = category,
                bullets = items.take(5).map { it.content }
            )
        }
        val now = System.currentTimeMillis()
        val overview = "Spark currently remembers ${memories.size} saved detail${if (memories.size == 1) "" else "s"} across ${sections.size} topic${if (sections.size == 1) "" else "s"} to personalize your conversations."
        return CachedMemorySummary(
            userId = uid,
            overview = overview,
            sections = sections,
            dominantLanguage = "English",
            memoryCountAtGeneration = memories.size,
            generatedAt = now,
            updatedAt = now
        )
    }

    private fun sectionsToJson(sections: List<MemorySummarySection>): String {
        val arr = JSONArray()
        sections.forEach { sec ->
            arr.put(
                JSONObject().apply {
                    put("title", sec.title)
                    put("bullets", JSONArray(sec.bullets))
                }
            )
        }
        return arr.toString()
    }

    private fun parseSectionsJson(raw: String): List<MemorySummarySection> {
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<MemorySummarySection>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val bulletsArr = obj.optJSONArray("bullets") ?: JSONArray()
                val bullets = mutableListOf<String>()
                for (j in 0 until bulletsArr.length()) {
                    val b = bulletsArr.optString(j).trim()
                    if (b.isNotBlank()) bullets.add(b)
                }
                if (title.isNotBlank() && bullets.isNotEmpty()) {
                    result.add(MemorySummarySection(title, bullets))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseSnapshot(
        uid: String,
        doc: com.google.firebase.firestore.DocumentSnapshot
    ): CachedMemorySummary? {
        val overview = doc.getString("overview")?.trim() ?: return null
        val sectionsJson = doc.getString("sectionsJson") ?: "[]"
        val dominantLanguage = doc.getString("dominantLanguage") ?: "English"
        val memoryCount = (doc.getLong("memoryCountAtGeneration") ?: 0L).toInt().coerceAtLeast(0)
        val generatedAt = doc.getLong("generatedAt") ?: System.currentTimeMillis()
        val updatedAt = doc.getLong("updatedAt") ?: generatedAt
        return CachedMemorySummary(
            userId = uid,
            overview = overview,
            sections = parseSectionsJson(sectionsJson),
            dominantLanguage = dominantLanguage,
            memoryCountAtGeneration = memoryCount,
            generatedAt = generatedAt,
            updatedAt = updatedAt
        )
    }

    private fun loadFromLocalPrefs(context: Context, uid: String) {
        try {
            val prefs = context.getSharedPreferences("${PREFS_PREFIX}_$uid", Context.MODE_PRIVATE)
            val overview = prefs.getString("overview", null) ?: return
            val sectionsJson = prefs.getString("sections_json", "[]") ?: "[]"
            val dominantLanguage = prefs.getString("dominant_language", "English") ?: "English"
            val memoryCount = prefs.getInt("memory_count", 0)
            val generatedAt = prefs.getLong("generated_at", 0L)
            val updatedAt = prefs.getLong("updated_at", generatedAt)
            if (overview.isNotBlank()) {
                _uiState.value = _uiState.value.copy(
                    summary = CachedMemorySummary(
                        userId = uid,
                        overview = overview,
                        sections = parseSectionsJson(sectionsJson),
                        dominantLanguage = dominantLanguage,
                        memoryCountAtGeneration = memoryCount,
                        generatedAt = generatedAt,
                        updatedAt = updatedAt
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveToLocalPrefs(context: Context, uid: String, summary: CachedMemorySummary) {
        try {
            context.getSharedPreferences("${PREFS_PREFIX}_$uid", Context.MODE_PRIVATE)
                .edit()
                .putString("overview", summary.overview)
                .putString("sections_json", sectionsToJson(summary.sections))
                .putString("dominant_language", summary.dominantLanguage)
                .putInt("memory_count", summary.memoryCountAtGeneration)
                .putLong("generated_at", summary.generatedAt)
                .putLong("updated_at", summary.updatedAt)
                .apply()
        } catch (_: Exception) {
        }
    }

    private suspend fun saveToFirestore(context: Context, uid: String, summary: CachedMemorySummary) {
        val db = getFirestore(context) ?: return
        try {
            val payload = mapOf(
                "userId" to uid,
                "overview" to summary.overview.take(2000),
                "sectionsJson" to sectionsToJson(summary.sections).take(15000),
                "dominantLanguage" to summary.dominantLanguage.take(60),
                "memoryCountAtGeneration" to summary.memoryCountAtGeneration,
                "generatedAt" to summary.generatedAt,
                "updatedAt" to summary.updatedAt
            )
            db.collection("users").document(uid)
                .collection("memory_summary").document(DOC_ID_CURRENT)
                .set(payload, SetOptions.merge())
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save memory summary to Firestore: ${e.message}")
        }
    }

    fun formatRelativeUpdatedLabel(timestampMillis: Long?): String {
        if (timestampMillis == null || timestampMillis <= 0L) return "Not generated yet"
        val diffMs = (System.currentTimeMillis() - timestampMillis).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = diffMs / 3_600_000L
        val days = diffMs / 86_400_000L
        return when {
            minutes < 2L -> "Updated just now"
            minutes < 60L -> "Updated ${minutes}m ago"
            hours < 24L -> "Updated ${hours}h ago"
            days < 7L -> "Updated ${days}d ago"
            else -> {
                val df = java.text.SimpleDateFormat("MMM d", Locale.getDefault())
                "Updated ${df.format(java.util.Date(timestampMillis))}"
            }
        }
    }
}
