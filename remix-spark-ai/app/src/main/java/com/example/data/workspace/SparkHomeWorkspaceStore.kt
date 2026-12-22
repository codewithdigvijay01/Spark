package com.example.data.workspace

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.example.data.repository.FirestoreChatSession
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-first persistent store powering Spark AI's Phase 2 Home Workspace capabilities:
 * - Auto-saved composer drafts (survives navigation, process death, and restarts)
 * - Ordered pinned conversations (pin, unpin, reorder, persist)
 * - Reusable Prompt Library (categories, search, edit, favorites)
 * - Saved Snippets from AI responses (copy, reuse, delete)
 * - Customizable Home Layout & Quick Personalization (reorder, hide, reset to default)
 * - Zero-cost local Context-Aware Suggestions & Universal Search
 */
@Immutable
data class SparkPromptItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val category: String = "General",
    val isFavorite: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class SparkSavedSnippet(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val sourceChatId: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class HomeSectionId(val storageKey: String, val displayLabel: String, val subtitle: String) {
    CONTINUE_CHAT("continue_chat", "Continue conversation", "One-tap resume for your latest chat"),
    PINNED_CHATS("pinned_chats", "Pinned conversations", "Quick row of your pinned threads"),
    QUICK_ACTIONS("quick_actions", "Smart quick actions", "Write, Explain, Code, Research, Create Image"),
    SUGGESTIONS("suggestions", "Contextual suggestions", "Compact adaptive prompt pills above composer");

    companion object {
        val defaultOrder: List<HomeSectionId> = listOf(
            CONTINUE_CHAT,
            PINNED_CHATS,
            QUICK_ACTIONS,
            SUGGESTIONS
        )

        fun fromKey(key: String): HomeSectionId? =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) }
    }
}

@Immutable
data class HomeLayoutConfig(
    val orderedSections: List<HomeSectionId> = HomeSectionId.defaultOrder,
    val hiddenSections: Set<HomeSectionId> = emptySet(),
    val expandComposerByDefault: Boolean = false
) {
    fun isVisible(section: HomeSectionId): Boolean = section !in hiddenSections
}

@Immutable
data class ContextSuggestionChip(
    val id: String,
    val prefix: String,
    val title: String,
    val actionPrompt: String,
    val iconKey: String // "lightbulb", "sparkle", "search", "code", "draft"
)

@Immutable
data class UniversalSearchHit(
    val id: String,
    val kind: SearchHitKind,
    val title: String,
    val subtitle: String,
    val payload: String,
    val isPinned: Boolean = false
)

enum class SearchHitKind(val label: String) {
    PINNED_CHAT("Pinned"),
    CHAT_HISTORY("Chat"),
    PROMPT("Prompt"),
    SNIPPET("Snippet")
}

object SparkHomeWorkspaceStore {
    const val HOME_DRAFT_KEY = "__home_new_chat__"

    private const val PREFS_NAME = "spark_home_workspace_v2"
    private const val KEY_DRAFTS_JSON = "drafts_map_json"
    private const val KEY_PINNED_IDS_JSON = "pinned_ids_json"
    private const val KEY_PROMPTS_JSON = "prompt_library_json"
    private const val KEY_PROMPTS_SEEDED = "prompt_library_seeded"
    private const val KEY_SNIPPETS_JSON = "saved_snippets_json"
    private const val KEY_LAYOUT_ORDER_JSON = "home_layout_order_json"
    private const val KEY_LAYOUT_HIDDEN_JSON = "home_layout_hidden_json"
    private const val KEY_EXPAND_COMPOSER = "home_expand_composer_default"

    val promptCategories: List<String> = listOf("All", "Writing", "Learning", "Coding", "Research", "Creative")

    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    private val _pinnedChatIds = MutableStateFlow<List<String>>(emptyList())
    val pinnedChatIds: StateFlow<List<String>> = _pinnedChatIds.asStateFlow()

    private val _prompts = MutableStateFlow<List<SparkPromptItem>>(emptyList())
    val prompts: StateFlow<List<SparkPromptItem>> = _prompts.asStateFlow()

    private val _snippets = MutableStateFlow<List<SparkSavedSnippet>>(emptyList())
    val snippets: StateFlow<List<SparkSavedSnippet>> = _snippets.asStateFlow()

    private val _layoutConfig = MutableStateFlow(HomeLayoutConfig())
    val layoutConfig: StateFlow<HomeLayoutConfig> = _layoutConfig.asStateFlow()

    @Volatile
    private var initialized = false

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun init(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        val p = prefs(context)

        _drafts.value = parseDrafts(p.getString(KEY_DRAFTS_JSON, null))
        _pinnedChatIds.value = parseStringList(p.getString(KEY_PINNED_IDS_JSON, null))

        val loadedPrompts = parsePrompts(p.getString(KEY_PROMPTS_JSON, null))
        val seeded = p.getBoolean(KEY_PROMPTS_SEEDED, false)
        if (!seeded && loadedPrompts.isEmpty()) {
            val defaults = defaultStarterPrompts()
            _prompts.value = defaults
            p.edit()
                .putString(KEY_PROMPTS_JSON, serializePrompts(defaults))
                .putBoolean(KEY_PROMPTS_SEEDED, true)
                .apply()
        } else {
            _prompts.value = loadedPrompts
        }

        _snippets.value = parseSnippets(p.getString(KEY_SNIPPETS_JSON, null))

        val savedOrder = parseStringList(p.getString(KEY_LAYOUT_ORDER_JSON, null))
            .mapNotNull { HomeSectionId.fromKey(it) }
            .distinct()
        val completeOrder = (savedOrder + HomeSectionId.defaultOrder).distinct()
        val hiddenSet = parseStringList(p.getString(KEY_LAYOUT_HIDDEN_JSON, null))
            .mapNotNull { HomeSectionId.fromKey(it) }
            .toSet()
        val expandComposer = p.getBoolean(KEY_EXPAND_COMPOSER, false)
        _layoutConfig.value = HomeLayoutConfig(
            orderedSections = completeOrder,
            hiddenSections = hiddenSet,
            expandComposerByDefault = expandComposer
        )
        initialized = true
    }

    // ------------------------------------------------------------------------
    // 1. AUTO-SAVED DRAFTS
    // ------------------------------------------------------------------------

    fun draftKeyFor(sessionId: String?): String =
        sessionId?.takeIf { it.isNotBlank() } ?: HOME_DRAFT_KEY

    fun getDraft(context: Context, sessionId: String?): String {
        init(context)
        return _drafts.value[draftKeyFor(sessionId)].orEmpty()
    }

    @Synchronized
    fun saveDraft(context: Context, sessionId: String?, text: String) {
        init(context)
        val key = draftKeyFor(sessionId)
        val next = _drafts.value.toMutableMap()
        if (text.isBlank()) {
            if (next.remove(key) == null) return
        } else {
            if (next[key] == text) return
            next[key] = text.take(8000)
        }
        _drafts.value = next
        prefs(context).edit().putString(KEY_DRAFTS_JSON, serializeDrafts(next)).apply()
    }

    @Synchronized
    fun clearDraft(context: Context, sessionId: String?) {
        saveDraft(context, sessionId, "")
    }

    // ------------------------------------------------------------------------
    // 2. PINNED CONVERSATIONS (PERSISTENT + REORDERABLE)
    // ------------------------------------------------------------------------

    fun isPinned(sessionId: String): Boolean = sessionId in _pinnedChatIds.value

    @Synchronized
    fun togglePin(context: Context, sessionId: String): Boolean {
        init(context)
        val current = _pinnedChatIds.value.toMutableList()
        val nowPinned = if (current.contains(sessionId)) {
            current.remove(sessionId)
            false
        } else {
            current.add(0, sessionId)
            true
        }
        _pinnedChatIds.value = current
        prefs(context).edit().putString(KEY_PINNED_IDS_JSON, serializeStringList(current)).apply()
        return nowPinned
    }

    @Synchronized
    fun setPinned(context: Context, sessionId: String, pinned: Boolean) {
        init(context)
        val current = _pinnedChatIds.value.toMutableList()
        if (pinned) {
            if (!current.contains(sessionId)) current.add(0, sessionId)
        } else {
            current.remove(sessionId)
        }
        _pinnedChatIds.value = current
        prefs(context).edit().putString(KEY_PINNED_IDS_JSON, serializeStringList(current)).apply()
    }

    @Synchronized
    fun reorderPinned(context: Context, sessionId: String, moveEarlier: Boolean) {
        init(context)
        val current = _pinnedChatIds.value.toMutableList()
        val idx = current.indexOf(sessionId)
        if (idx < 0) return
        val target = if (moveEarlier) idx - 1 else idx + 1
        if (target !in current.indices) return
        val item = current.removeAt(idx)
        current.add(target, item)
        _pinnedChatIds.value = current
        prefs(context).edit().putString(KEY_PINNED_IDS_JSON, serializeStringList(current)).apply()
    }

    fun resolveOrderedPinnedSessions(sessions: List<FirestoreChatSession>): List<FirestoreChatSession> {
        val pinnedOrder = _pinnedChatIds.value
        if (pinnedOrder.isEmpty()) return emptyList()
        val byId = sessions.associateBy { it.id }
        return pinnedOrder.mapNotNull { byId[it] }
    }

    // ------------------------------------------------------------------------
    // 3. PROMPT LIBRARY (CATEGORIES, SEARCH, EDIT, FAVORITES)
    // ------------------------------------------------------------------------

    @Synchronized
    fun upsertPrompt(
        context: Context,
        title: String,
        body: String,
        category: String,
        existingId: String? = null,
        isFavorite: Boolean? = null
    ): SparkPromptItem {
        init(context)
        val cleanTitle = title.trim().ifBlank { body.trim().take(36) }
        val cleanBody = body.trim()
        val current = _prompts.value.toMutableList()
        val existingIdx = existingId?.let { id -> current.indexOfFirst { it.id == id } } ?: -1
        val item = if (existingIdx >= 0) {
            val prev = current[existingIdx]
            prev.copy(
                title = cleanTitle,
                body = cleanBody,
                category = category.ifBlank { prev.category },
                isFavorite = isFavorite ?: prev.isFavorite,
                updatedAtMs = System.currentTimeMillis()
            ).also { current[existingIdx] = it }
        } else {
            SparkPromptItem(
                title = cleanTitle,
                body = cleanBody,
                category = category.ifBlank { "General" },
                isFavorite = isFavorite ?: false
            ).also { current.add(0, it) }
        }
        _prompts.value = current
        prefs(context).edit()
            .putString(KEY_PROMPTS_JSON, serializePrompts(current))
            .putBoolean(KEY_PROMPTS_SEEDED, true)
            .apply()
        return item
    }

    @Synchronized
    fun togglePromptFavorite(context: Context, promptId: String) {
        init(context)
        val next = _prompts.value.map {
            if (it.id == promptId) it.copy(isFavorite = !it.isFavorite) else it
        }
        _prompts.value = next
        prefs(context).edit().putString(KEY_PROMPTS_JSON, serializePrompts(next)).apply()
    }

    @Synchronized
    fun deletePrompt(context: Context, promptId: String): SparkPromptItem? {
        init(context)
        val current = _prompts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == promptId }
        if (idx < 0) return null
        val removed = current.removeAt(idx)
        _prompts.value = current
        prefs(context).edit().putString(KEY_PROMPTS_JSON, serializePrompts(current)).apply()
        return removed
    }

    @Synchronized
    fun restorePrompt(context: Context, item: SparkPromptItem) {
        init(context)
        val current = _prompts.value.toMutableList()
        if (current.none { it.id == item.id }) {
            current.add(0, item)
            _prompts.value = current
            prefs(context).edit().putString(KEY_PROMPTS_JSON, serializePrompts(current)).apply()
        }
    }

    // ------------------------------------------------------------------------
    // 4. SAVED SNIPPETS FROM AI RESPONSES
    // ------------------------------------------------------------------------

    @Synchronized
    fun saveSnippet(
        context: Context,
        content: String,
        title: String? = null,
        sourceChatId: String? = null
    ): SparkSavedSnippet {
        init(context)
        val cleanContent = content.trim().take(4000)
        val derivedTitle = title?.trim()?.takeIf { it.isNotBlank() }
            ?: cleanContent.lineSequence().firstOrNull { it.isNotBlank() }
                ?.replace(Regex("[#*`>-]+"), "")
                ?.trim()
                ?.take(48)
                ?.ifBlank { "Saved snippet" }
            ?: "Saved snippet"
        val item = SparkSavedSnippet(
            title = derivedTitle,
            content = cleanContent,
            sourceChatId = sourceChatId
        )
        val next = listOf(item) + _snippets.value.take(79)
        _snippets.value = next
        prefs(context).edit().putString(KEY_SNIPPETS_JSON, serializeSnippets(next)).apply()
        return item
    }

    @Synchronized
    fun deleteSnippet(context: Context, snippetId: String): SparkSavedSnippet? {
        init(context)
        val current = _snippets.value.toMutableList()
        val idx = current.indexOfFirst { it.id == snippetId }
        if (idx < 0) return null
        val removed = current.removeAt(idx)
        _snippets.value = current
        prefs(context).edit().putString(KEY_SNIPPETS_JSON, serializeSnippets(current)).apply()
        return removed
    }

    @Synchronized
    fun restoreSnippet(context: Context, snippet: SparkSavedSnippet) {
        init(context)
        val current = _snippets.value.toMutableList()
        if (current.none { it.id == snippet.id }) {
            current.add(0, snippet)
            _snippets.value = current
            prefs(context).edit().putString(KEY_SNIPPETS_JSON, serializeSnippets(current)).apply()
        }
    }

    // ------------------------------------------------------------------------
    // 5. CUSTOMIZABLE HOME LAYOUT & QUICK PERSONALIZATION
    // ------------------------------------------------------------------------

    @Synchronized
    fun setSectionVisible(context: Context, section: HomeSectionId, visible: Boolean) {
        init(context)
        val cur = _layoutConfig.value
        val nextHidden = cur.hiddenSections.toMutableSet()
        if (visible) nextHidden.remove(section) else nextHidden.add(section)
        val updated = cur.copy(hiddenSections = nextHidden)
        _layoutConfig.value = updated
        persistLayout(context, updated)
    }

    @Synchronized
    fun moveSection(context: Context, section: HomeSectionId, moveUp: Boolean) {
        init(context)
        val cur = _layoutConfig.value
        val list = cur.orderedSections.toMutableList()
        val idx = list.indexOf(section)
        if (idx < 0) return
        val target = if (moveUp) idx - 1 else idx + 1
        if (target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        val updated = cur.copy(orderedSections = list)
        _layoutConfig.value = updated
        persistLayout(context, updated)
    }

    @Synchronized
    fun setExpandComposerByDefault(context: Context, expanded: Boolean) {
        init(context)
        val updated = _layoutConfig.value.copy(expandComposerByDefault = expanded)
        _layoutConfig.value = updated
        persistLayout(context, updated)
    }

    @Synchronized
    fun resetHomeLayoutToDefault(context: Context) {
        init(context)
        val defaultConfig = HomeLayoutConfig()
        _layoutConfig.value = defaultConfig
        persistLayout(context, defaultConfig)
    }

    private fun persistLayout(context: Context, config: HomeLayoutConfig) {
        prefs(context).edit()
            .putString(KEY_LAYOUT_ORDER_JSON, serializeStringList(config.orderedSections.map { it.storageKey }))
            .putString(KEY_LAYOUT_HIDDEN_JSON, serializeStringList(config.hiddenSections.map { it.storageKey }))
            .putBoolean(KEY_EXPAND_COMPOSER, config.expandComposerByDefault)
            .apply()
    }

    // ------------------------------------------------------------------------
    // 6. ZERO-COST LOCAL CONTEXT-AWARE SUGGESTIONS
    // ------------------------------------------------------------------------

    fun computeContextAwareSuggestions(
        hourOfDay: Int,
        activeProjectName: String?,
        selectedModelLabel: String,
        lastSessionTitle: String?,
        hasSavedDraft: Boolean,
        isOffline: Boolean,
        isHindi: Boolean
    ): List<ContextSuggestionChip> {
        val middlePrefix = activeProjectName?.takeIf { it.isNotBlank() }
            ?: selectedModelLabel.ifBlank { "Spark Pro" }

        if (isOffline) {
            return listOf(
                ContextSuggestionChip(
                    id = "offline_prompts",
                    prefix = if (isHindi) "ऑफ़लाइन:" else "Offline:",
                    title = if (isHindi) "सेव किए गए प्रॉम्प्ट खोलें" else "Browse saved prompts",
                    actionPrompt = "__open_prompt_library__",
                    iconKey = "sparkle"
                ),
                ContextSuggestionChip(
                    id = "offline_snippets",
                    prefix = if (isHindi) "लाइब्रेरी:" else "Library:",
                    title = if (isHindi) "सेव किए गए स्निपेट देखें" else "Review saved snippets",
                    actionPrompt = "__open_snippets__",
                    iconKey = "lightbulb"
                ),
                ContextSuggestionChip(
                    id = "offline_draft",
                    prefix = if (isHindi) "ड्राफ़्ट:" else "Draft:",
                    title = if (hasSavedDraft) {
                        if (isHindi) "ड्राफ़्ट लिखना जारी रखें" else "Continue local draft"
                    } else {
                        if (isHindi) "नया ड्राफ़्ट लिखें" else "Draft message for later"
                    },
                    actionPrompt = "__focus_composer__",
                    iconKey = "draft"
                )
            )
        }

        val firstChip = when {
            !activeProjectName.isNullOrBlank() -> ContextSuggestionChip(
                id = "project_plan",
                prefix = if (isHindi) "प्रोजेक्ट:" else "Plan:",
                title = if (isHindi) "अगले कदम बनाएं" else "Next steps for $activeProjectName",
                actionPrompt = "Outline the top 3 concrete next steps for $activeProjectName.",
                iconKey = "lightbulb"
            )
            hourOfDay in 5..11 -> ContextSuggestionChip(
                id = "learn_morning",
                prefix = if (isHindi) "सीखें:" else "Learn:",
                title = if (isHindi) "सरल शब्दों में समझाएं" else "Explain clearly",
                actionPrompt = "Explain clearly",
                iconKey = "lightbulb"
            )
            hourOfDay in 12..17 -> ContextSuggestionChip(
                id = "learn_afternoon",
                prefix = if (isHindi) "सीखें:" else "Learn:",
                title = if (isHindi) "सरल शब्दों में समझाएं" else "Explain clearly",
                actionPrompt = "Explain clearly",
                iconKey = "lightbulb"
            )
            else -> ContextSuggestionChip(
                id = "reflect_evening",
                prefix = if (isHindi) "सीखें:" else "Learn:",
                title = if (isHindi) "आज का त्वरित सारांश" else "Explain clearly",
                actionPrompt = "Explain clearly",
                iconKey = "lightbulb"
            )
        }

        val secondChip = if (!lastSessionTitle.isNullOrBlank() && lastSessionTitle.lowercase().contains("code")) {
            ContextSuggestionChip(
                id = "model_code",
                prefix = "$middlePrefix:",
                title = if (isHindi) "कोड की समीक्षा करें" else "Review & optimize code",
                actionPrompt = "Review and optimize this code for clarity and performance:\n",
                iconKey = "code"
            )
        } else {
            ContextSuggestionChip(
                id = "model_action",
                prefix = "$middlePrefix:",
                title = if (isHindi) "लेख का सारांश बनाएं" else "Summarize article",
                actionPrompt = "Summarize article",
                iconKey = "sparkle"
            )
        }

        val thirdChip = ContextSuggestionChip(
            id = "research",
            prefix = if (isHindi) "रिसर्च:" else "Research:",
            title = if (isHindi) "डीप वेब खोज करें" else "Deep web search",
            actionPrompt = "Deep web search",
            iconKey = "search"
        )

        return listOf(firstChip, secondChip, thirdChip)
    }

    // ------------------------------------------------------------------------
    // 7. UNIVERSAL SEARCH (CHATS + PINNED + PROMPTS + SNIPPETS)
    // ------------------------------------------------------------------------

    fun universalSearch(
        query: String,
        sessions: List<FirestoreChatSession>,
        prompts: List<SparkPromptItem> = _prompts.value,
        snippets: List<SparkSavedSnippet> = _snippets.value,
        pinnedIds: Set<String> = _pinnedChatIds.value.toSet()
    ): List<UniversalSearchHit> {
        val q = query.trim().lowercase()
        val results = mutableListOf<UniversalSearchHit>()

        // 1. Pinned conversations first
        sessions.filter { it.id in pinnedIds }.forEach { s ->
            if (q.isBlank() || s.title.lowercase().contains(q) || s.lastMessagePreview.lowercase().contains(q)) {
                results += UniversalSearchHit(
                    id = "pin_${s.id}",
                    kind = SearchHitKind.PINNED_CHAT,
                    title = s.title.ifBlank { "Untitled chat" },
                    subtitle = s.lastMessagePreview.ifBlank { "Pinned conversation" },
                    payload = s.id,
                    isPinned = true
                )
            }
        }

        // 2. Prompt library
        prompts.forEach { p ->
            if (q.isBlank() ||
                p.title.lowercase().contains(q) ||
                p.body.lowercase().contains(q) ||
                p.category.lowercase().contains(q)
            ) {
                results += UniversalSearchHit(
                    id = "prompt_${p.id}",
                    kind = SearchHitKind.PROMPT,
                    title = p.title,
                    subtitle = "${p.category} · ${p.body.take(80)}",
                    payload = p.body,
                    isPinned = p.isFavorite
                )
            }
        }

        // 3. Saved snippets
        snippets.forEach { sn ->
            if (q.isBlank() || sn.title.lowercase().contains(q) || sn.content.lowercase().contains(q)) {
                results += UniversalSearchHit(
                    id = "snippet_${sn.id}",
                    kind = SearchHitKind.SNIPPET,
                    title = sn.title,
                    subtitle = sn.content.take(90),
                    payload = sn.content
                )
            }
        }

        // 4. Recent non-pinned chats
        sessions.filter { it.id !in pinnedIds }.forEach { s ->
            if (q.isBlank() || s.title.lowercase().contains(q) || s.lastMessagePreview.lowercase().contains(q)) {
                results += UniversalSearchHit(
                    id = "chat_${s.id}",
                    kind = SearchHitKind.CHAT_HISTORY,
                    title = s.title.ifBlank { "Untitled chat" },
                    subtitle = s.lastMessagePreview.ifBlank { "Conversation" },
                    payload = s.id
                )
            }
        }

        return results.take(36)
    }

    // ------------------------------------------------------------------------
    // JSON SERIALIZATION HELPERS
    // ------------------------------------------------------------------------

    private fun defaultStarterPrompts(): List<SparkPromptItem> = listOf(
        SparkPromptItem(
            id = "starter_explain",
            title = "Explain Simply",
            body = "Explain this concept in simple terms with a real-world analogy and 3 key takeaways:\n",
            category = "Learning",
            isFavorite = true
        ),
        SparkPromptItem(
            id = "starter_write_polish",
            title = "Polish & Tighten Copy",
            body = "Rewrite the following text so it is clear, concise, and natural while preserving the original meaning:\n",
            category = "Writing",
            isFavorite = true
        ),
        SparkPromptItem(
            id = "starter_code_review",
            title = "Debug & Optimize Code",
            body = "Find potential bugs, edge cases, and performance improvements in this code:\n",
            category = "Coding",
            isFavorite = false
        ),
        SparkPromptItem(
            id = "starter_research_brief",
            title = "Structured Research Brief",
            body = "Give me a structured comparison with pros, cons, and verified trade-offs on:\n",
            category = "Research",
            isFavorite = false
        )
    )

    private fun serializeDrafts(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun parseDrafts(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                if (v.isNotBlank()) result[k] = v
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun serializeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.optString(i, "") }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun serializePrompts(items: List<SparkPromptItem>): String {
        val arr = JSONArray()
        items.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("body", p.body)
                    put("category", p.category)
                    put("isFavorite", p.isFavorite)
                    put("updatedAtMs", p.updatedAtMs)
                }
            )
        }
        return arr.toString()
    }

    private fun parsePrompts(raw: String?): List<SparkPromptItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val body = o.optString("body", "")
                    if (body.isBlank()) continue
                    add(
                        SparkPromptItem(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", body.take(36)),
                            body = body,
                            category = o.optString("category", "General"),
                            isFavorite = o.optBoolean("isFavorite", false),
                            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeSnippets(items: List<SparkSavedSnippet>): String {
        val arr = JSONArray()
        items.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("content", s.content)
                    put("sourceChatId", s.sourceChatId ?: "")
                    put("createdAtMs", s.createdAtMs)
                }
            )
        }
        return arr.toString()
    }

    private fun parseSnippets(raw: String?): List<SparkSavedSnippet> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val content = o.optString("content", "")
                    if (content.isBlank()) continue
                    add(
                        SparkSavedSnippet(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Saved snippet"),
                            content = content,
                            sourceChatId = o.optString("sourceChatId", "").ifBlank { null },
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
