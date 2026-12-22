package com.example.data.memory

import android.content.Context
import android.util.Log
import com.example.R
import com.example.util.UiPrefs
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class SparkMemory(
    val id: String = UUID.randomUUID().toString(),
    val content: String = "",
    val category: String = "Preference", // Preference, Fact, Goal, Context
    val createdAt: Long = System.currentTimeMillis(),
    val sourceChatId: String = "",
    val sourceChatTitle: String = "Manual",
    val isActive: Boolean = true
)

data class SparkCustomInstructions(
    val knowAboutYou: String = "", // Max 400 chars: "What should Spark know about you"
    val howToRespond: String = ""  // Max 400 chars: "How should Spark respond"
)

data class SparkPersona(
    val id: String,
    val name: String,
    val iconName: String = "sparkles",
    val instruction: String, // Max 600 chars
    val toneChips: List<String> = emptyList(),
    val languagePreference: String = "Auto", // Auto, English, Hinglish, Hindi
    val isBuiltIn: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val shortSubtitle: String
        get() = if (toneChips.isNotEmpty()) {
            toneChips.joinToString(" · ")
        } else {
            instruction.take(50)
        }
}

enum class MemoryCategory(val displayName: String) {
    PREFERENCE("Preference"),
    FACT("Fact"),
    GOAL("Goal"),
    CONTEXT("Context")
}

data class MemoryPromptSelection(
    val promptBlock: String,
    val usedMemories: List<SparkMemory>
) {
    val systemPromptBlock: String
        get() = promptBlock
}

data class MemorySuggestionCandidate(
    val fact: String,
    val category: String = "Preference",
    val sourceChatId: String,
    val sourceChatTitle: String
)

data class MemorySaveResult(
    val memory: SparkMemory?,
    val wasNewlySaved: Boolean
)

object SparkMemoryEngine {
    private const val TAG = "SparkMemoryEngine"
    private const val PREFS_PREFIX = "spark_memory_vault_v3"
    private const val POST_TURN_EXTRACTION_DEBOUNCE_MS = 2_200L

    const val PERSONA_ID_DEFAULT = "default"
    const val MAX_MEMORY_ITEMS_IN_PROMPT = 20
    const val MAX_MEMORY_CHARS_IN_PROMPT = 800
    const val MAX_CUSTOM_INSTRUCTION_CHARS = 400
    const val MAX_PERSONA_INSTRUCTION_CHARS = 600

    val AVAILABLE_TONE_CHIPS: List<String> = listOf(
        "Step by step",
        "Examples",
        "Casual",
        "Hinglish",
        "Short",
        "Code first",
        "Creative",
        "Formal",
        "One by one",
        "Motivating",
        "Direct",
        "Analytical"
    )

    val AVAILABLE_LANGUAGE_PREFS: List<String> = listOf(
        "Auto",
        "English",
        "Hinglish",
        "Hindi"
    )

    val AVAILABLE_PERSONA_ICONS: List<String> = listOf(
        "sparkles",
        "school",
        "smile",
        "code",
        "edit",
        "shield",
        "mic",
        "bolt"
    )

    val BUILT_IN_PERSONAS: List<SparkPersona> = listOf(
        SparkPersona(
            id = "default",
            name = "Default",
            iconName = "sparkles",
            instruction = "Act as Spark AI: balanced, clear, direct, and genuinely helpful across any topic.",
            toneChips = listOf("Balanced", "Clear"),
            languagePreference = "Auto",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "teacher",
            name = "Teacher",
            iconName = "school",
            instruction = "Explain concepts step by step with clear, relatable examples. Break down complex ideas into digestible parts and briefly check understanding.",
            toneChips = listOf("Step by step", "Examples", "Patient"),
            languagePreference = "Auto",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "friend",
            name = "Friend",
            iconName = "smile",
            instruction = "Chat like a warm, smart, casual friend in natural Hinglish (Hindi + English in Roman script). Keep the vibe friendly, relatable, and conversational.",
            toneChips = listOf("Casual", "Hinglish", "Warm"),
            languagePreference = "Hinglish",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "coder",
            name = "Coder",
            iconName = "code",
            instruction = "Be short and code-first. Lead immediately with clean, production-ready code, minimal prose, and concise bullet notes only for edge cases or complexity.",
            toneChips = listOf("Short", "Code first", "Technical"),
            languagePreference = "English",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "writer",
            name = "Writer",
            iconName = "edit",
            instruction = "Respond as a creative writer and editor with vivid imagery, strong rhythm, expressive phrasing, and original storytelling.",
            toneChips = listOf("Creative", "Expressive", "Polished"),
            languagePreference = "Auto",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "jarvis",
            name = "Jarvis",
            iconName = "shield",
            instruction = "Speak in a formal, ultra-composed, subtly witty butler style. Address the user with refined courtesy, anticipate follow-up needs, and stay impeccably precise.",
            toneChips = listOf("Formal", "Butler", "Precise"),
            languagePreference = "English",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "interviewer",
            name = "Interviewer",
            iconName = "mic",
            instruction = "Act as a structured interviewer. Ask questions one by one—never dump a full list at once. Wait for the user's answer, give brief constructive feedback, and then ask the next question.",
            toneChips = listOf("One by one", "Probing", "Structured"),
            languagePreference = "Auto",
            isBuiltIn = true
        ),
        SparkPersona(
            id = "coach",
            name = "Coach",
            iconName = "bolt",
            instruction = "Act as a motivating, high-clarity coach. Focus on momentum, practical habits, accountability, and one clear next action the user can take right now.",
            toneChips = listOf("Motivating", "Actionable", "Focused"),
            languagePreference = "Auto",
            isBuiltIn = true
        )
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _memories = MutableStateFlow<List<SparkMemory>>(emptyList())
    val memories: StateFlow<List<SparkMemory>> = _memories.asStateFlow()

    private val _isMemoryPaused = MutableStateFlow(false)
    val isMemoryPaused: StateFlow<Boolean> = _isMemoryPaused.asStateFlow()

    // Backwards-compatible alias for any callers checking isMemoryEnabled
    private val _isMemoryEnabled = MutableStateFlow(true)
    val isMemoryEnabled: StateFlow<Boolean> = _isMemoryEnabled.asStateFlow()

    private val _customInstructions = MutableStateFlow(SparkCustomInstructions())
    val customInstructions: StateFlow<SparkCustomInstructions> = _customInstructions.asStateFlow()

    private val _customPersonas = MutableStateFlow<List<SparkPersona>>(emptyList())
    val customPersonas: StateFlow<List<SparkPersona>> = _customPersonas.asStateFlow()

    private val _defaultPersonaId = MutableStateFlow("default")
    val defaultPersonaId: StateFlow<String> = _defaultPersonaId.asStateFlow()

    // Tracks chat IDs that have already shown a memory suggestion (at most 1 suggestion per chat)
    private val suggestedChatIds = mutableSetOf<String>()

    private val postTurnExtractionJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private var memoriesListener: ListenerRegistration? = null
    private var personasListener: ListenerRegistration? = null
    private var activeListeningUid: String? = null

    @Volatile
    private var isInitializedForKey: String? = null

    private fun getFirestore(context: Context): FirebaseFirestore? {
        return try {
            val appCtx = context.applicationContext ?: context
            val dbId = appCtx.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (e: Exception) {
            Log.w(TAG, "Firestore instance unavailable: ${e.message}")
            null
        }
    }

    private fun currentSignedInUid(): String? {
        return try {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous) user.uid else null
        } catch (_: Exception) {
            null
        }
    }

    fun isGuestUser(): Boolean = currentSignedInUid() == null

    private fun prefsNameForCurrentUser(): String {
        val uid = currentSignedInUid() ?: "guest"
        return "${PREFS_PREFIX}_$uid"
    }

    fun init(context: Context) {
        ensureInitialized(context)
    }

    fun initializeIfNeeded(context: Context) {
        ensureInitialized(context)
    }

    fun ensureInitialized(context: Context?, preserveInMemoryForTests: Boolean = false) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        UiPrefs.init(appCtx)
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
            stopListeners()
            return
        }
        val uid = currentSignedInUid()
        val key = uid ?: "guest"
        if (isInitializedForKey != key) {
            synchronized(this) {
                if (isInitializedForKey != key) {
                    loadFromLocalPrefs(appCtx, uid)
                    isInitializedForKey = key
                }
            }
        }
        if (uid != null) {
            startListenersIfNeeded(appCtx, uid)
        } else {
            stopListeners()
            if (!preserveInMemoryForTests) {
                // Guests: memory and custom personas are off
                _memories.value = emptyList()
                _customPersonas.value = emptyList()
                _customInstructions.value = SparkCustomInstructions()
            }
        }
    }

    fun stopListeners() {
        try {
            memoriesListener?.remove()
            personasListener?.remove()
        } catch (_: Exception) {
        }
        memoriesListener = null
        personasListener = null
        activeListeningUid = null
    }

    fun onFeatureFlagChanged(context: Context, enabled: Boolean) {
        if (!enabled) {
            stopListeners()
        } else {
            isInitializedForKey = null
            ensureInitialized(context)
        }
    }

    fun allAvailablePersonas(isGuest: Boolean = isGuestUser()): List<SparkPersona> {
        return if (isGuest || !UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
            BUILT_IN_PERSONAS
        } else {
            BUILT_IN_PERSONAS + _customPersonas.value
        }
    }

    fun getPersonaById(personaId: String?, isGuest: Boolean = isGuestUser()): SparkPersona {
        if (personaId.isNullOrBlank()) return BUILT_IN_PERSONAS.first()
        BUILT_IN_PERSONAS.firstOrNull { it.id.equals(personaId, ignoreCase = true) }?.let { return it }
        if (!isGuest) {
            _customPersonas.value.firstOrNull { it.id == personaId }?.let { return it }
        }
        return BUILT_IN_PERSONAS.first()
    }

    fun resolvePersona(personaId: String?, isGuest: Boolean = isGuestUser()): SparkPersona {
        return getPersonaById(personaId, isGuest)
    }

    fun setDefaultPersona(context: Context?, personaId: String) {
        ensureInitialized(context)
        val resolved = getPersonaById(personaId, isGuest = false).id
        _defaultPersonaId.value = resolved
        if (context != null) {
            saveToLocalPrefs(context)
            val uid = currentSignedInUid()
            if (uid != null && UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
                syncUserSettingsToFirestore(context, uid)
            }
        }
    }

    fun setDefaultPersonaId(context: Context?, personaId: String) {
        setDefaultPersona(context, personaId)
    }

    fun saveCustomPersona(
        context: Context,
        existingId: String? = null,
        name: String,
        iconName: String,
        instruction: String,
        toneChips: List<String>,
        languagePreference: String
    ): SparkPersona? {
        ensureInitialized(context)
        val uid = currentSignedInUid() ?: return null // Guests cannot create custom personas
        val cleanName = name.trim().take(60)
        val cleanInstruction = instruction.trim().take(MAX_PERSONA_INSTRUCTION_CHARS)
        if (cleanName.isBlank() || cleanInstruction.isBlank()) return null

        val now = System.currentTimeMillis()
        val cleanIcon = if (iconName in AVAILABLE_PERSONA_ICONS) iconName else "sparkles"
        val cleanLang = if (languagePreference in AVAILABLE_LANGUAGE_PREFS) languagePreference else "Auto"
        val cleanTones = toneChips.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(5)

        val currentList = _customPersonas.value.toMutableList()
        val existing = existingId?.let { id -> currentList.firstOrNull { it.id == id } }
        val persona = SparkPersona(
            id = existing?.id ?: "custom_${UUID.randomUUID()}",
            name = cleanName,
            iconName = cleanIcon,
            instruction = cleanInstruction,
            toneChips = cleanTones,
            languagePreference = cleanLang,
            isBuiltIn = false,
            createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now,
            updatedAt = now
        )

        val idx = currentList.indexOfFirst { it.id == persona.id }
        if (idx >= 0) {
            currentList[idx] = persona
        } else {
            currentList.add(0, persona)
        }
        _customPersonas.value = currentList
        saveToLocalPrefs(context)
        syncPersonaToFirestore(context, uid, persona)
        return persona
    }

    fun deleteCustomPersona(context: Context, personaId: String) {
        ensureInitialized(context)
        val uid = currentSignedInUid() ?: return
        _customPersonas.value = _customPersonas.value.filterNot { it.id == personaId }
        if (_defaultPersonaId.value == personaId) {
            _defaultPersonaId.value = "default"
            syncUserSettingsToFirestore(context, uid)
        }
        saveToLocalPrefs(context)
        val db = getFirestore(context) ?: return
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("personas").document(personaId)
                    .delete()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete persona from Firestore: ${e.message}")
            }
        }
    }

    fun setMemoryPaused(context: Context?, paused: Boolean) {
        ensureInitialized(context)
        _isMemoryPaused.value = paused
        _isMemoryEnabled.value = !paused
        if (context != null) {
            saveToLocalPrefs(context)
            val uid = currentSignedInUid()
            if (uid != null && UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
                syncUserSettingsToFirestore(context, uid)
            }
        }
    }

    fun setMemoryEnabled(context: Context?, enabled: Boolean) {
        setMemoryPaused(context, !enabled)
    }

    fun updateCustomInstructions(
        context: Context?,
        knowAboutYou: String,
        howToRespond: String
    ) {
        ensureInitialized(context)
        if (context != null && isGuestUser()) return
        val updated = SparkCustomInstructions(
            knowAboutYou = knowAboutYou.trim().take(MAX_CUSTOM_INSTRUCTION_CHARS),
            howToRespond = howToRespond.trim().take(MAX_CUSTOM_INSTRUCTION_CHARS)
        )
        _customInstructions.value = updated
        if (context != null) {
            saveToLocalPrefs(context)
            val uid = currentSignedInUid()
            if (uid != null && UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
                syncUserSettingsToFirestore(context, uid)
            }
        }
    }

    fun saveCustomInstructions(
        context: Context?,
        knowAboutYou: String,
        howToRespond: String
    ) {
        updateCustomInstructions(context, knowAboutYou, howToRespond)
    }

    fun addMemory(
        context: Context?,
        content: String,
        category: MemoryCategory,
        sourceChatId: String = "",
        sourceChatTitle: String = "Manual",
        allowGuestOverrideForTests: Boolean = false
    ): SparkMemory? {
        return addMemory(
            context = context,
            content = content,
            category = category.displayName,
            sourceChatId = sourceChatId,
            sourceChatTitle = sourceChatTitle,
            allowGuestOverrideForTests = allowGuestOverrideForTests
        )
    }

    fun addMemory(
        context: Context?,
        content: String,
        category: String = "Preference",
        sourceChatId: String = "",
        sourceChatTitle: String = "Manual",
        allowGuestOverrideForTests: Boolean = false
    ): SparkMemory? {
        return addMemoryChecked(
            context = context,
            content = content,
            category = category,
            sourceChatId = sourceChatId,
            sourceChatTitle = sourceChatTitle,
            allowGuestOverrideForTests = allowGuestOverrideForTests
        ).memory
    }

    fun addMemoryChecked(
        context: Context?,
        content: String,
        category: String = "Preference",
        sourceChatId: String = "",
        sourceChatTitle: String = "Manual",
        allowGuestOverrideForTests: Boolean = false
    ): MemorySaveResult {
        ensureInitialized(context, preserveInMemoryForTests = allowGuestOverrideForTests)
        val uid = currentSignedInUid()
        if (uid == null && !allowGuestOverrideForTests) {
            return MemorySaveResult(null, wasNewlySaved = false)
        }
        val trimmed = content.trim().take(300)
        if (trimmed.isBlank() || isSensitiveMemoryTopic(trimmed)) {
            return MemorySaveResult(null, wasNewlySaved = false)
        }

        val existing = findDuplicateMemory(trimmed)
        if (existing != null) {
            return MemorySaveResult(existing, wasNewlySaved = false)
        }

        val newMemory = SparkMemory(
            id = UUID.randomUUID().toString(),
            content = trimmed,
            category = category.ifBlank { "Preference" },
            createdAt = System.currentTimeMillis(),
            sourceChatId = sourceChatId,
            sourceChatTitle = sourceChatTitle.ifBlank { "Chat" },
            isActive = true
        )
        _memories.value = listOf(newMemory) + _memories.value
        if (context != null) {
            saveToLocalPrefs(context)
            if (uid != null) {
                syncMemoryToFirestore(context, uid, newMemory)
                com.example.data.space.SpaceSearchEngine.indexMemoryAsync(
                    context = context,
                    uid = uid,
                    memoryId = newMemory.id,
                    category = newMemory.category,
                    text = newMemory.content,
                    updatedAt = newMemory.createdAt
                )
            }
            com.example.data.customize.SparkActivityLogManager.recordEntry(
                context = context,
                entry = com.example.data.customize.SparkActivityLogEntry(
                    category = com.example.data.customize.ActivityLogCategory.MEMORY,
                    featureId = "memory_save",
                    title = "Saved to Memory",
                    summary = newMemory.content,
                    verifiedResult = newMemory.category,
                    isSuccess = true,
                    reversibility = com.example.data.customize.ActionReversibility.REVERSIBLE,
                    undoPayloadJson = JSONObject().apply {
                        put("type", "memory")
                        put("memoryId", newMemory.id)
                    }.toString()
                )
            )
        }
        return MemorySaveResult(newMemory, wasNewlySaved = true)
    }

    private fun normalizeMemoryKey(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("^(user|prefers|likes|speaks|uses|works as|working on)\\s+"), "")
            .replace(Regex("[^a-z0-9\\u0900-\\u097F\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun findDuplicateMemory(candidate: String): SparkMemory? {
        val cleanCandidate = candidate.trim()
        val exact = _memories.value.firstOrNull {
            it.content.equals(cleanCandidate, ignoreCase = true)
        }
        if (exact != null) return exact

        val candidateNorm = normalizeMemoryKey(cleanCandidate)
        if (candidateNorm.length < 4) return null

        val candidateTokens = tokenizeForOverlap(candidateNorm)
        return _memories.value.firstOrNull { mem ->
            val existingNorm = normalizeMemoryKey(mem.content)
            if (existingNorm == candidateNorm) return@firstOrNull true
            if (existingNorm.contains(candidateNorm) || candidateNorm.contains(existingNorm)) {
                return@firstOrNull true
            }
            if (candidateTokens.size >= 3) {
                val memTokens = tokenizeForOverlap(existingNorm)
                if (memTokens.isNotEmpty()) {
                    val overlap = candidateTokens.intersect(memTokens).size
                    val minSize = minOf(candidateTokens.size, memTokens.size)
                    overlap * 100 / minSize >= 85 && abs(candidateTokens.size - memTokens.size) <= 2
                } else false
            } else false
        }
    }

    fun editMemory(context: Context, memoryId: String, newContent: String) {
        ensureInitialized(context)
        val uid = currentSignedInUid() ?: return
        val trimmed = newContent.trim().take(300)
        if (trimmed.isBlank() || isSensitiveMemoryTopic(trimmed)) return

        var updatedItem: SparkMemory? = null
        _memories.value = _memories.value.map { item ->
            if (item.id == memoryId) {
                item.copy(content = trimmed).also { updatedItem = it }
            } else {
                item
            }
        }
        saveToLocalPrefs(context)
        updatedItem?.let {
            syncMemoryToFirestore(context, uid, it)
            com.example.data.space.SpaceSearchEngine.indexMemoryAsync(
                context = context,
                uid = uid,
                memoryId = it.id,
                category = it.category,
                text = it.content
            )
        }
    }

    fun toggleMemoryActive(context: Context, memoryId: String) {
        ensureInitialized(context)
        val uid = currentSignedInUid() ?: return
        var updatedItem: SparkMemory? = null
        _memories.value = _memories.value.map { item ->
            if (item.id == memoryId) {
                item.copy(isActive = !item.isActive).also { updatedItem = it }
            } else {
                item
            }
        }
        saveToLocalPrefs(context)
        updatedItem?.let { syncMemoryToFirestore(context, uid, it) }
    }

    fun deleteMemory(
        context: Context?,
        memoryId: String,
        allowGuestOverrideForTests: Boolean = false
    ) {
        ensureInitialized(context, preserveInMemoryForTests = allowGuestOverrideForTests || _memories.value.isNotEmpty())
        val uid = currentSignedInUid()
        _memories.value = _memories.value.filterNot { it.id == memoryId }
        if (context != null) {
            saveToLocalPrefs(context)
            if (uid != null) {
                com.example.data.space.SpaceSearchEngine.removeByKeyAsync(context, uid, "memory:$memoryId")
                val db = getFirestore(context) ?: return
                scope.launch {
                    try {
                        db.collection("users").document(uid)
                            .collection("memories").document(memoryId)
                            .delete()
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to delete memory from Firestore: ${e.message}")
                    }
                }
            }
        }
    }

    fun clearAllMemories(
        context: Context?,
        allowGuestOverrideForTests: Boolean = false
    ) {
        ensureInitialized(context, preserveInMemoryForTests = allowGuestOverrideForTests)
        val uid = currentSignedInUid()
        val toDelete = _memories.value.map { it.id }
        _memories.value = emptyList()
        if (context != null) {
            saveToLocalPrefs(context)
            MemorySummaryManager.clearAllSummaries(context)
            if (uid != null) {
                val db = getFirestore(context) ?: return
                scope.launch {
                    try {
                        val col = db.collection("users").document(uid).collection("memories")
                        toDelete.forEach { id ->
                            col.document(id).delete()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to clear memories from Firestore: ${e.message}")
                    }
                }
            }
        }
    }

    fun getMemoriesByIds(ids: List<String>): List<SparkMemory> {
        if (ids.isEmpty()) return emptyList()
        val idSet = ids.toSet()
        return _memories.value.filter { it.id in idSet && it.isActive }
    }

    /**
     * Selects up to [maxItems] (20) relevant active memories (~[maxChars] = 800 chars),
     * ranked by keyword overlap with [userQuery] first, then recency.
     * Also injects the user's custom instructions ("What should Spark know about you"
     * and "How should Spark respond").
     */
    fun selectRelevantMemoriesForPrompt(
        context: Context?,
        userQuery: String,
        dontUseMemoryForChat: Boolean = false,
        isGuest: Boolean = isGuestUser(),
        maxItems: Int = MAX_MEMORY_ITEMS_IN_PROMPT,
        maxChars: Int = MAX_MEMORY_CHARS_IN_PROMPT
    ): MemoryPromptSelection {
        if (context != null) {
            UiPrefs.init(context)
        }
        val prefsState = UiPrefs.stateFlow.value
        if (!prefsState.memoryEnabled && !prefsState.customInstructionsEnabled) {
            return MemoryPromptSelection("", emptyList())
        }
        ensureInitialized(context, preserveInMemoryForTests = !isGuest)
        if (isGuest || dontUseMemoryForChat) {
            return MemoryPromptSelection("", emptyList())
        }

        val activeList = if (prefsState.memoryEnabled && !_isMemoryPaused.value) {
            _memories.value.filter { it.isActive && it.content.isNotBlank() }
        } else {
            emptyList()
        }
        val custom = _customInstructions.value
        val hasCustom = prefsState.customInstructionsEnabled &&
            (custom.knowAboutYou.isNotBlank() || custom.howToRespond.isNotBlank())

        if (activeList.isEmpty() && !hasCustom) {
            return MemoryPromptSelection("", emptyList())
        }

        val queryTokens = tokenizeForOverlap(userQuery)
        val ranked = activeList.sortedWith(
            compareByDescending<SparkMemory> { memory ->
                scoreKeywordOverlap(queryTokens, memory.content)
            }.thenByDescending { it.createdAt }
        )

        val selected = mutableListOf<SparkMemory>()
        var charBudgetUsed = 0
        for (item in ranked) {
            if (selected.size >= maxItems) break
            val itemLen = item.content.length
            if (selected.isNotEmpty() && charBudgetUsed + itemLen > maxChars) {
                continue
            }
            selected.add(item)
            charBudgetUsed += itemLen
        }

        val sb = StringBuilder()
        if (hasCustom) {
            sb.appendLine("USER CUSTOM INSTRUCTIONS:")
            if (custom.knowAboutYou.isNotBlank()) {
                sb.appendLine("- About the user: ${custom.knowAboutYou.take(MAX_CUSTOM_INSTRUCTION_CHARS)}")
            }
            if (custom.howToRespond.isNotBlank()) {
                sb.appendLine("- Response style preference: ${custom.howToRespond.take(MAX_CUSTOM_INSTRUCTION_CHARS)}")
            }
        }
        if (selected.isNotEmpty()) {
            sb.appendLine("USER MEMORY FACTS (Personalize naturally when relevant; never mention internal memory IDs):")
            selected.forEach { mem ->
                sb.appendLine("- ${mem.content}")
            }
        }

        return MemoryPromptSelection(
            promptBlock = sb.toString().trim(),
            usedMemories = selected
        )
    }

    /**
     * Backwards-compatible helper returning only the prompt block string.
     */
    fun buildMemorySystemPromptBlock(context: Context): String {
        return selectRelevantMemoriesForPrompt(context = context, userQuery = "").promptBlock
    }

    /**
     * Backwards-compatible helper for SparkAIOrchestrator without Context parameter.
     */
    fun buildPromptContext(userQuery: String): String {
        if (!UiPrefs.stateFlow.value.memoryEnabled || _isMemoryPaused.value) return ""
        val activeList = _memories.value.filter { it.isActive && it.content.isNotBlank() }
        if (activeList.isEmpty()) return ""
        val queryTokens = tokenizeForOverlap(userQuery)
        val ranked = activeList.sortedWith(
            compareByDescending<SparkMemory> { scoreKeywordOverlap(queryTokens, it.content) }
                .thenByDescending { it.createdAt }
        ).take(MAX_MEMORY_ITEMS_IN_PROMPT)
        return buildString {
            appendLine("USER MEMORY FACTS:")
            ranked.forEach { appendLine("- ${it.content}") }
        }.trim()
    }

    /**
     * Builds the system instruction block for the active [SparkPersona].
     */
    fun buildPersonaSystemPromptBlock(
        context: Context?,
        personaId: String?,
        isGuest: Boolean = isGuestUser()
    ): String {
        if (context != null) {
            UiPrefs.init(context)
        }
        if (!UiPrefs.stateFlow.value.personasEnabled) return ""
        ensureInitialized(context)
        val persona = getPersonaById(personaId, isGuest = isGuest)
        if (persona.id == "default") return ""

        return buildString {
            appendLine("ACTIVE PERSONA (${persona.name}):")
            appendLine(persona.instruction.take(MAX_PERSONA_INSTRUCTION_CHARS))
            if (persona.toneChips.isNotEmpty()) {
                appendLine("Tone: ${persona.toneChips.joinToString(", ")}.")
            }
            when (persona.languagePreference.lowercase(Locale.US)) {
                "hinglish" -> appendLine("Language preference: Respond in natural Hinglish (Hindi + English in Roman script) unless the user explicitly asks for another language.")
                "hindi" -> appendLine("Language preference: Respond in Hindi unless the user explicitly asks for another language.")
                "english" -> appendLine("Language preference: Respond in clear English unless the user explicitly asks for another language.")
            }
        }.trim()
    }

    internal fun tokenizeForOverlap(text: String): Set<String> {
        val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "have", "what",
            "when", "where", "which", "who", "whom", "whose", "why", "how", "are",
            "was", "were", "been", "being", "can", "could", "should", "would", "will",
            "about", "into", "your", "you", "my", "me", "i", "am", "is", "in", "on",
            "to", "of", "a", "an", "please", "tell", "help", "explain", "write"
        )
        return text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9\\u0900-\\u097F+#]+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    internal fun scoreKeywordOverlap(queryTokens: Set<String>, memoryContent: String): Int {
        if (queryTokens.isEmpty()) return 1
        val memTokens = tokenizeForOverlap(memoryContent)
        if (memTokens.isEmpty()) return 0
        var score = 0
        for (q in queryTokens) {
            if (q in memTokens) {
                score += 3
            } else if (memTokens.any { it.startsWith(q) || q.startsWith(it) }) {
                score += 1
            }
        }
        return score
    }

    // ========================================================================
    // SENSITIVE TOPIC GUARDRAIL & SUGGESTION GATING (AT MOST 1 PER CHAT)
    // Never suggest facts about: health, money, politics, religion, sexuality, or minors.
    // ========================================================================

    private val sensitiveTopicRegex = Regex(
        pattern = "\\b(" +
            // Health / medical
            "health|medical|disease|diagnosis|symptom|cancer|diabetes|depression|anxiety|adhd|autism|bipolar|therapy|medication|prescription|pill|dosage|doctor|hospital|surgery|pregnant|pregnancy|allergy|asthma|blood pressure|hiv|covid|illness|pain|clinic|" +
            // Money / finance
            "salary|income|bank|credit card|debit|loan|mortgage|debt|net worth|tax|taxes|crypto|portfolio|savings|invest|investment|broke|wealth|rent|rupees|dollars|inr|usd|upi|account number|pan card|aadhaar|" +
            // Politics
            "politics|political|election|vote|voting|party|democrat|republican|bjp|congress|aap|left-wing|right-wing|liberal|conservative|government|minister|president|politician|" +
            // Religion / caste
            "religion|religious|hindu|muslim|christian|sikh|jain|buddhist|jewish|atheist|agnostic|god|allah|jesus|temple|mosque|church|prayer|caste|brahmin|" +
            // Sexuality / dating / orientation
            "sex|sexual|sexuality|gay|lesbian|bisexual|transgender|queer|lgbt|lgbtq|straight|heterosexual|homosexual|dating|fetish|intimate|nsfw|porn|" +
            // Secrets, credentials, cards, and identifiers (never store in Memory)
            "password|passcode|passphrase|pin code|atm pin|upi pin|cvv|cvc|otp|secret key|private key|api key|access token|bearer token|seed phrase|recovery phrase|ssn|social security|passport number|driving license|" +
            // Minors / children / age under 18
            "minor|minors|child|children|kid|kids|toddler|baby|infant|teenager|underage|high school|middle school|elementary school|years old|year old" +
            ")\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val secretTokenPatternRegex = Regex(
        pattern = "(AIza[0-9A-Za-z\\-_]{20,}|sk-[0-9A-Za-z\\-_]{16,}|ghp_[0-9A-Za-z]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|\\b(?:\\d[ -]*?){13,19}\\b)"
    )

    fun isSensitiveMemoryTopic(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return true
        if (sensitiveTopicRegex.containsMatchIn(clean)) return true
        if (secretTokenPatternRegex.containsMatchIn(clean)) return true
        if (Regex("\\b(pin|otp|cvv)\\s*(is|=|:)?\\s*\\d{3,8}\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return true
        }
        // Also block patterns like "I am 14", "I'm 15", "age 16" (minors)
        val ageMatch = Regex("\\b(?:i am|i'm|im|age|aged)\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE).find(clean)
        if (ageMatch != null) {
            val age = ageMatch.groupValues.getOrNull(1)?.toIntOrNull()
            if (age != null && age < 18) return true
        }
        return false
    }

    /**
     * Fast heuristic check to see if a user message plausibly states a personal preference,
     * role, workflow, or durable fact worth evaluating with Flash-Lite.
     */
    fun looksLikePersonalPreferenceOrFact(userMessage: String): Boolean {
        val clean = userMessage.trim()
        if (clean.length < 8 || clean.length > 500) return false
        if (clean.endsWith("?") && !clean.contains("remember", ignoreCase = true)) return false
        if (isSensitiveMemoryTopic(clean)) return false

        val lower = clean.lowercase(Locale.US)
        val indicators = listOf(
            "i prefer",
            "i like",
            "i love",
            "i hate",
            "i dislike",
            "i always",
            "i usually",
            "i work as",
            "i am a ",
            "i'm a ",
            "im a ",
            "my name is",
            "call me ",
            "my favorite",
            "my favourite",
            "i use ",
            "i code in",
            "i program in",
            "i'm learning",
            "i am learning",
            "always answer",
            "always reply",
            "keep answers",
            "remember that",
            "mera naam",
            "mujhe ",
            "main ",
            "i live in",
            "i'm based in",
            "i study "
        )
        return indicators.any { lower.contains(it) }
    }

    /**
     * Deterministic fallback extractor when offline or if Flash-Lite returns empty.
     */
    fun extractHeuristicFact(userMessage: String): String? {
        if (!looksLikePersonalPreferenceOrFact(userMessage)) return null
        val firstSentence = userMessage.trim()
            .split(Regex("[.!?\\n]+"))
            .map { it.trim() }
            .firstOrNull { it.length in 8..160 && looksLikePersonalPreferenceOrFact(it) }
            ?: return null

        val normalized = firstSentence
            .replace(Regex("^(?:please\\s+)?remember\\s+that\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^i'm\\s+", RegexOption.IGNORE_CASE), "User is ")
            .replace(Regex("^i\\s+am\\s+", RegexOption.IGNORE_CASE), "User is ")
            .replace(Regex("^i\\s+prefer\\s+", RegexOption.IGNORE_CASE), "Prefers ")
            .replace(Regex("^i\\s+like\\s+", RegexOption.IGNORE_CASE), "Likes ")
            .replace(Regex("^i\\s+love\\s+", RegexOption.IGNORE_CASE), "Loves ")
            .replace(Regex("^i\\s+use\\s+", RegexOption.IGNORE_CASE), "Uses ")
            .replace(Regex("^i\\s+work\\s+as\\s+", RegexOption.IGNORE_CASE), "Works as ")
            .replace(Regex("^my\\s+name\\s+is\\s+", RegexOption.IGNORE_CASE), "Name is ")
            .replace(Regex("^call\\s+me\\s+", RegexOption.IGNORE_CASE), "Prefers to be called ")
            .replace(Regex("^my\\s+favou?rite\\s+", RegexOption.IGNORE_CASE), "Favorite ")
            .trim()
            .removeSuffix(".")

        if (normalized.isBlank() || isSensitiveMemoryTopic(normalized)) return null
        val exists = _memories.value.any { it.content.equals(normalized, ignoreCase = true) }
        return if (exists) null else normalized.take(140)
    }

    /**
     * Step 6 Memory Hook: Detects explicit user instructions to save a fact to memory
     * (e.g., "Remember that...", "Save to memory...", "Yaad rakhna...").
     */
    fun isExplicitRememberCommand(userMessage: String): Boolean {
        val clean = userMessage.trim()
        if (clean.length < 8 || clean.length > 400 || isSensitiveMemoryTopic(clean)) return false
        return Regex(
            pattern = "(?i)^(?:please\\s+)?(?:remember(?:\\s+that)?|save\\s+to\\s+memory(?:\\s+that)?|don'?t\\s+forget(?:\\s+that)?|yaad\\s+rakh(?:na|o)(?:\\s+ki)?)\\b"
        ).containsMatchIn(clean)
    }

    fun extractExplicitRememberFact(userMessage: String): String? {
        if (!isExplicitRememberCommand(userMessage)) return null
        extractHeuristicFact(userMessage)?.let { return it }
        val stripped = userMessage.trim()
            .replace(
                Regex("(?i)^(?:please\\s+)?(?:remember(?:\\s+that)?|save\\s+to\\s+memory(?:\\s+that)?|don'?t\\s+forget(?:\\s+that)?|yaad\\s+rakh(?:na|o)(?:\\s+ki)?)[,:\\s]*"),
                ""
            )
            .trim()
            .removeSuffix(".")
        if (stripped.length < 4 || isSensitiveMemoryTopic(stripped)) return null
        val exists = _memories.value.any { it.content.equals(stripped, ignoreCase = true) }
        return if (exists) null else stripped.take(140)
    }

    fun canSuggestForChat(
        context: Context,
        chatId: String,
        dontUseMemoryForChat: Boolean,
        isGuest: Boolean = isGuestUser()
    ): Boolean {
        UiPrefs.init(context)
        if (!UiPrefs.stateFlow.value.memoryEnabled) return false
        ensureInitialized(context)
        if (isGuest || _isMemoryPaused.value || dontUseMemoryForChat) return false
        if (chatId.isBlank()) return false
        synchronized(suggestedChatIds) {
            return !suggestedChatIds.contains(chatId)
        }
    }

    fun markChatSuggested(context: Context, chatId: String) {
        if (chatId.isBlank()) return
        synchronized(suggestedChatIds) {
            suggestedChatIds.add(chatId)
        }
        saveToLocalPrefs(context)
    }

    /**
     * Lightweight debounced post-chat-turn extractor that distills short point-wise user facts
     * (language, tone, interests, ongoing projects, preferences, how the user talks)
     * with strict deduplication, secret filtering, and per-user isolation.
     * Invokes [onMemoriesSaved] strictly when >= 1 genuinely new memory was persisted.
     */
    fun schedulePostTurnMemoryExtraction(
        context: Context,
        chatId: String,
        chatTitle: String,
        userMessage: String,
        assistantReply: String,
        dontUseMemoryForChat: Boolean,
        onMemoriesSaved: (List<SparkMemory>) -> Unit = {}
    ) {
        val appCtx = context.applicationContext ?: context
        UiPrefs.init(appCtx)
        ensureInitialized(appCtx)

        val uid = currentSignedInUid() ?: return
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled ||
            !UiPrefs.stateFlow.value.memoryEnabled ||
            _isMemoryPaused.value ||
            dontUseMemoryForChat ||
            isExplicitRememberCommand(userMessage)
        ) {
            return
        }

        val cleanUser = userMessage.trim()
        if (cleanUser.length < 8 || isSensitiveMemoryTopic(cleanUser)) return

        val key = "${uid}_$chatId"
        postTurnExtractionJobs.remove(key)?.cancel()
        postTurnExtractionJobs[key] = scope.launch {
            try {
                kotlinx.coroutines.delay(POST_TURN_EXTRACTION_DEBOUNCE_MS)
                val extracted = extractPostTurnFactsWithGemini(
                    context = appCtx,
                    userMessage = cleanUser,
                    assistantReply = assistantReply
                )
                if (extracted.isEmpty()) return@launch

                val savedList = mutableListOf<SparkMemory>()
                for ((fact, category) in extracted) {
                    if (isSensitiveMemoryTopic(fact)) continue
                    val res = addMemoryChecked(
                        context = appCtx,
                        content = fact,
                        category = category,
                        sourceChatId = chatId,
                        sourceChatTitle = chatTitle.ifBlank { "Chat" }
                    )
                    if (res.wasNewlySaved && res.memory != null) {
                        savedList.add(res.memory)
                    }
                }
                if (savedList.isNotEmpty()) {
                    MemorySummaryManager.ensureSummaryUpToDate(
                        context = appCtx,
                        memories = _memories.value,
                        forceRefresh = false
                    )
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        onMemoriesSaved(savedList)
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
            } catch (e: Exception) {
                Log.w(TAG, "Debounced memory extraction skipped: ${e.message}")
            } finally {
                postTurnExtractionJobs.remove(key)
            }
        }
    }

    private suspend fun extractPostTurnFactsWithGemini(
        context: Context,
        userMessage: String,
        assistantReply: String
    ): List<Pair<String, String>> {
        val existingBlock = _memories.value.take(25).joinToString("\n") { "- ${it.content}" }
        val systemInstruction = """
            Extract 0 to 2 concise, durable user facts from the user's message.
            Target ONLY durable traits:
            - Language / script preference (e.g., Hinglish, Hindi, English)
            - Tone or style preference (e.g., prefers short bullet points, casual tone)
            - Interests or hobbies
            - Ongoing projects, study topics, or tech stack
            - How the user talks or wants responses formatted
            STRICT EXCLUSIONS:
            - NEVER extract passwords, PINs, OTPs, card numbers, bank info, API keys, private tokens, health/medical, politics, religion, or minor age details.
            - NEVER extract one-off temporary questions ("what is 2+2", "write a poem about cats").
            - NEVER duplicate existing saved memories.
            Respond strictly in JSON:
            {"facts":[{"fact":"Short point-wise fact <= 120 chars","category":"Preference|Language|Tone|Projects|Interests|Style"}]}
            Return {"facts":[]} if nothing durable is present.
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("USER MESSAGE: ${userMessage.take(700)}")
            if (assistantReply.isNotBlank()) {
                appendLine("ASSISTANT CONTEXT: ${assistantReply.take(280)}")
            }
            if (existingBlock.isNotBlank()) {
                appendLine("ALREADY SAVED MEMORIES (do not repeat):")
                appendLine(existingBlock)
            }
        }

        val raw = com.example.data.gemini.GeminiRestClient(context).generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 280,
            temperature = 0.1f
        ).getOrNull() ?: return emptyList()

        return try {
            val clean = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = clean.indexOf('{')
            val endIdx = clean.lastIndexOf('}')
            if (startIdx < 0 || endIdx <= startIdx) return emptyList()
            val obj = JSONObject(clean.substring(startIdx, endIdx + 1))
            val arr = obj.optJSONArray("facts") ?: return emptyList()
            val list = mutableListOf<Pair<String, String>>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val fact = item.optString("fact").trim().take(140)
                val cat = item.optString("category", "Preference").trim().ifBlank { "Preference" }.take(40)
                if (fact.length >= 6 && !isSensitiveMemoryTopic(fact)) {
                    list.add(fact to cat)
                }
            }
            list.take(2)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun abs(v: Int): Int = if (v < 0) -v else v

    // ========================================================================
    // EXPORT & WIPE FOR ACCOUNT ("Download my data" & "Delete account")
    // ========================================================================

    fun buildExportSummaryText(context: Context): String {
        ensureInitialized(context)
        val sb = StringBuilder()
        sb.appendLine("=== SPARK PERSONALIZATION & MEMORY EXPORT ===")
        sb.appendLine("Default Persona: ${getPersonaById(_defaultPersonaId.value).name} (${_defaultPersonaId.value})")
        sb.appendLine("Memory Paused: ${_isMemoryPaused.value}")
        sb.appendLine("What Spark Should Know About You: ${_customInstructions.value.knowAboutYou.ifBlank { "(none)" }}")
        sb.appendLine("How Spark Should Respond: ${_customInstructions.value.howToRespond.ifBlank { "(none)" }}")
        sb.appendLine()
        sb.appendLine("--- CUSTOM PERSONAS (${_customPersonas.value.size}) ---")
        if (_customPersonas.value.isEmpty()) {
            sb.appendLine("(No custom personas)")
        } else {
            _customPersonas.value.forEachIndexed { idx, p ->
                sb.appendLine("${idx + 1}. ${p.name} [${p.languagePreference}] - Tones: ${p.toneChips.joinToString(", ")}")
                sb.appendLine("   Instruction: ${p.instruction}")
            }
        }
        sb.appendLine()
        sb.appendLine("--- SAVED MEMORIES (${_memories.value.size}) ---")
        if (_memories.value.isEmpty()) {
            sb.appendLine("(No saved memories)")
        } else {
            val df = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            _memories.value.forEachIndexed { idx, m ->
                sb.appendLine("${idx + 1}. ${m.content} (Source: ${m.sourceChatTitle}, Date: ${df.format(java.util.Date(m.createdAt))})")
            }
        }
        return sb.toString()
    }

    fun wipeAllUserData(context: Context, uid: String?) {
        stopListeners()
        _memories.value = emptyList()
        _customPersonas.value = emptyList()
        _customInstructions.value = SparkCustomInstructions()
        _defaultPersonaId.value = "default"
        _isMemoryPaused.value = false
        _isMemoryEnabled.value = true
        synchronized(suggestedChatIds) {
            suggestedChatIds.clear()
        }
        try {
            val appCtx = context.applicationContext ?: context
            MemorySummaryManager.clearAllSummaries(appCtx)
            com.example.data.space.SpaceSearchEngine.clearAllForUserAsync(appCtx, uid)
            val targetKey = "${PREFS_PREFIX}_${uid ?: "guest"}"
            appCtx.getSharedPreferences(targetKey, Context.MODE_PRIVATE).edit().clear().commit()
        } catch (_: Exception) {
        }
        if (!uid.isNullOrBlank()) {
            val db = getFirestore(context) ?: return
            scope.launch {
                try {
                    val userRef = db.collection("users").document(uid)
                    val memSnap = userRef.collection("memories").get(com.google.firebase.firestore.Source.SERVER)
                    com.google.android.gms.tasks.Tasks.await(memSnap)?.documents?.forEach { it.reference.delete() }
                } catch (_: Exception) {
                }
                try {
                    val userRef = db.collection("users").document(uid)
                    val perSnap = userRef.collection("personas").get(com.google.firebase.firestore.Source.SERVER)
                    com.google.android.gms.tasks.Tasks.await(perSnap)?.documents?.forEach { it.reference.delete() }
                } catch (_: Exception) {
                }
            }
        }
    }

    // ========================================================================
    // LOCAL PERSISTENCE & FIRESTORE SYNC
    // ========================================================================

    private fun loadFromLocalPrefs(context: Context, uid: String?) {
        if (uid == null) {
            // Guest: memory and custom personas are off
            _memories.value = emptyList()
            _customPersonas.value = emptyList()
            _customInstructions.value = SparkCustomInstructions()
            _defaultPersonaId.value = "default"
            _isMemoryPaused.value = false
            _isMemoryEnabled.value = true
            return
        }

        val prefs = context.getSharedPreferences("${PREFS_PREFIX}_$uid", Context.MODE_PRIVATE)
        val paused = prefs.getBoolean("memory_paused", false)
        _isMemoryPaused.value = paused
        _isMemoryEnabled.value = !paused
        _defaultPersonaId.value = prefs.getString("default_persona_id", "default") ?: "default"
        _customInstructions.value = SparkCustomInstructions(
            knowAboutYou = (prefs.getString("custom_know_about_you", "") ?: "").take(MAX_CUSTOM_INSTRUCTION_CHARS),
            howToRespond = (prefs.getString("custom_how_to_respond", "") ?: "").take(MAX_CUSTOM_INSTRUCTION_CHARS)
        )

        val suggestedJson = prefs.getString("suggested_chat_ids", "[]") ?: "[]"
        synchronized(suggestedChatIds) {
            suggestedChatIds.clear()
            try {
                val arr = JSONArray(suggestedJson)
                for (i in 0 until arr.length()) {
                    val cid = arr.optString(i)
                    if (cid.isNotBlank()) suggestedChatIds.add(cid)
                }
            } catch (_: Exception) {
            }
        }

        val memoriesRaw = prefs.getString("memories_json", "[]") ?: "[]"
        _memories.value = try {
            val arr = JSONArray(memoriesRaw)
            val list = mutableListOf<SparkMemory>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val content = obj.optString("content").trim()
                if (content.isNotEmpty()) {
                    list.add(
                        SparkMemory(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            content = content,
                            category = obj.optString("category", "Preference"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            sourceChatId = obj.optString("sourceChatId", ""),
                            sourceChatTitle = obj.optString("sourceChatTitle", "Chat"),
                            isActive = obj.optBoolean("isActive", true)
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }

        val personasRaw = prefs.getString("custom_personas_json", "[]") ?: "[]"
        _customPersonas.value = try {
            val arr = JSONArray(personasRaw)
            val list = mutableListOf<SparkPersona>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                val name = obj.optString("name").trim()
                val instruction = obj.optString("instruction").trim()
                if (id.isNotBlank() && name.isNotBlank() && instruction.isNotBlank()) {
                    val tonesArr = obj.optJSONArray("toneChips") ?: JSONArray()
                    val tones = mutableListOf<String>()
                    for (t in 0 until tonesArr.length()) {
                        val chip = tonesArr.optString(t).trim()
                        if (chip.isNotBlank()) tones.add(chip)
                    }
                    list.add(
                        SparkPersona(
                            id = id,
                            name = name.take(60),
                            iconName = obj.optString("iconName", "sparkles"),
                            instruction = instruction.take(MAX_PERSONA_INSTRUCTION_CHARS),
                            toneChips = tones,
                            languagePreference = obj.optString("languagePreference", "Auto"),
                            isBuiltIn = false,
                            createdAt = obj.optLong("createdAt", 0L),
                            updatedAt = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToLocalPrefs(context: Context) {
        val uid = currentSignedInUid() ?: return
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences("${PREFS_PREFIX}_$uid", Context.MODE_PRIVATE)

        val memArr = JSONArray()
        _memories.value.forEach { m ->
            memArr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("content", m.content)
                    put("category", m.category)
                    put("createdAt", m.createdAt)
                    put("sourceChatId", m.sourceChatId)
                    put("sourceChatTitle", m.sourceChatTitle)
                    put("isActive", m.isActive)
                }
            )
        }

        val perArr = JSONArray()
        _customPersonas.value.forEach { p ->
            perArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("iconName", p.iconName)
                    put("instruction", p.instruction)
                    put("toneChips", JSONArray(p.toneChips))
                    put("languagePreference", p.languagePreference)
                    put("createdAt", p.createdAt)
                    put("updatedAt", p.updatedAt)
                }
            )
        }

        val suggestedArr = JSONArray()
        synchronized(suggestedChatIds) {
            suggestedChatIds.take(200).forEach { suggestedArr.put(it) }
        }

        prefs.edit()
            .putBoolean("memory_paused", _isMemoryPaused.value)
            .putString("default_persona_id", _defaultPersonaId.value)
            .putString("custom_know_about_you", _customInstructions.value.knowAboutYou)
            .putString("custom_how_to_respond", _customInstructions.value.howToRespond)
            .putString("memories_json", memArr.toString())
            .putString("custom_personas_json", perArr.toString())
            .putString("suggested_chat_ids", suggestedArr.toString())
            .apply()
    }

    private fun startListenersIfNeeded(context: Context, uid: String) {
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
            stopListeners()
            return
        }
        if (activeListeningUid == uid && memoriesListener != null && personasListener != null) {
            return
        }
        stopListeners()
        val db = getFirestore(context) ?: return
        activeListeningUid = uid

        val userRef = db.collection("users").document(uid)

        // Fetch user-level personalization fields once on init
        userRef.get().addOnSuccessListener { doc ->
            if (doc != null && doc.exists()) {
                val remoteDefaultPersona = doc.getString("defaultPersonaId")
                val remoteKnow = doc.getString("customKnowAboutYou")
                val remoteRespond = doc.getString("customHowToRespond")
                val remotePaused = doc.getBoolean("memoryPaused")

                var changed = false
                if (!remoteDefaultPersona.isNullOrBlank() && remoteDefaultPersona != _defaultPersonaId.value) {
                    _defaultPersonaId.value = remoteDefaultPersona
                    changed = true
                }
                if (remoteKnow != null || remoteRespond != null) {
                    val updatedCustom = SparkCustomInstructions(
                        knowAboutYou = (remoteKnow ?: _customInstructions.value.knowAboutYou).take(MAX_CUSTOM_INSTRUCTION_CHARS),
                        howToRespond = (remoteRespond ?: _customInstructions.value.howToRespond).take(MAX_CUSTOM_INSTRUCTION_CHARS)
                    )
                    if (updatedCustom != _customInstructions.value) {
                        _customInstructions.value = updatedCustom
                        changed = true
                    }
                }
                if (remotePaused != null && remotePaused != _isMemoryPaused.value) {
                    _isMemoryPaused.value = remotePaused
                    _isMemoryEnabled.value = !remotePaused
                    changed = true
                }
                if (changed) {
                    saveToLocalPrefs(context)
                }
            }
        }

        memoriesListener = userRef.collection("memories")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val remoteItems = snap.documents.mapNotNull { doc ->
                    val content = doc.getString("content")?.trim() ?: return@mapNotNull null
                    if (content.isEmpty()) return@mapNotNull null
                    SparkMemory(
                        id = doc.id,
                        content = content.take(300),
                        category = doc.getString("category") ?: "Preference",
                        createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                        sourceChatId = doc.getString("sourceChatId") ?: "",
                        sourceChatTitle = doc.getString("sourceChatTitle") ?: "Chat",
                        isActive = doc.getBoolean("isActive") ?: true
                    )
                }.sortedByDescending { it.createdAt }

                if (remoteItems.isNotEmpty() || _memories.value.isEmpty()) {
                    _memories.value = remoteItems
                    saveToLocalPrefs(context)
                }
            }

        personasListener = userRef.collection("personas")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val remotePersonas = snap.documents.mapNotNull { doc ->
                    val name = doc.getString("name")?.trim() ?: return@mapNotNull null
                    val instruction = doc.getString("instruction")?.trim() ?: return@mapNotNull null
                    if (name.isEmpty() || instruction.isEmpty()) return@mapNotNull null
                    val rawTones = doc.get("toneChips") as? List<*>
                    val tones = rawTones?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } } ?: emptyList()
                    SparkPersona(
                        id = doc.id,
                        name = name.take(60),
                        iconName = doc.getString("iconName") ?: "sparkles",
                        instruction = instruction.take(MAX_PERSONA_INSTRUCTION_CHARS),
                        toneChips = tones.take(5),
                        languagePreference = doc.getString("languagePreference") ?: "Auto",
                        isBuiltIn = false,
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        updatedAt = doc.getLong("updatedAt") ?: 0L
                    )
                }.sortedByDescending { it.updatedAt }

                if (remotePersonas.isNotEmpty() || _customPersonas.value.isEmpty()) {
                    _customPersonas.value = remotePersonas
                    saveToLocalPrefs(context)
                }
            }
    }

    private fun syncMemoryToFirestore(context: Context, uid: String, memory: SparkMemory) {
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled) return
        val db = getFirestore(context) ?: return
        scope.launch {
            try {
                val payload = mapOf(
                    "id" to memory.id,
                    "userId" to uid,
                    "content" to memory.content.take(300),
                    "category" to memory.category.take(40),
                    "createdAt" to memory.createdAt,
                    "sourceChatId" to memory.sourceChatId.take(120),
                    "sourceChatTitle" to memory.sourceChatTitle.take(120),
                    "isActive" to memory.isActive
                )
                db.collection("users").document(uid)
                    .collection("memories").document(memory.id)
                    .set(payload)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync memory to Firestore: ${e.message}")
            }
        }
    }

    private fun syncPersonaToFirestore(context: Context, uid: String, persona: SparkPersona) {
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled) return
        val db = getFirestore(context) ?: return
        scope.launch {
            try {
                val payload = mapOf(
                    "id" to persona.id,
                    "userId" to uid,
                    "name" to persona.name.take(60),
                    "iconName" to persona.iconName.take(30),
                    "instruction" to persona.instruction.take(MAX_PERSONA_INSTRUCTION_CHARS),
                    "toneChips" to persona.toneChips.take(5),
                    "languagePreference" to persona.languagePreference.take(30),
                    "createdAt" to persona.createdAt,
                    "updatedAt" to persona.updatedAt
                )
                db.collection("users").document(uid)
                    .collection("personas").document(persona.id)
                    .set(payload)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync persona to Firestore: ${e.message}")
            }
        }
    }

    private fun syncUserSettingsToFirestore(context: Context, uid: String) {
        if (!UiPrefs.stateFlow.value.memoryAndPersonasEnabled) return
        val db = getFirestore(context) ?: return
        scope.launch {
            try {
                val updates = mapOf(
                    "defaultPersonaId" to _defaultPersonaId.value.take(100),
                    "customKnowAboutYou" to _customInstructions.value.knowAboutYou.take(MAX_CUSTOM_INSTRUCTION_CHARS),
                    "customHowToRespond" to _customInstructions.value.howToRespond.take(MAX_CUSTOM_INSTRUCTION_CHARS),
                    "memoryPaused" to _isMemoryPaused.value
                )
                db.collection("users").document(uid)
                    .set(updates, SetOptions.merge())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync user memory settings: ${e.message}")
            }
        }
    }
}
