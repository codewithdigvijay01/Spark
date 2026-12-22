package com.example.data.space

import android.content.Context
import com.example.data.local.SparkDatabase
import com.example.data.local.SpaceSearchIndexEntity
import com.example.data.memory.SparkMemoryEngine
import com.example.util.UiPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Step 12: Unified local full-text search index over the user's own Spark Space:
 * chats, memories, saved project files, generated images/prompts, and scheduled tasks.
 *
 * Security & privacy invariants:
 * - Strictly isolated per user [uid] (never returns items from any other account).
 * - Incrementally updated on create/edit/delete; deleting content deletes it from the index.
 * - Switching "Space search" OFF completely disables the AI `search_space(query)` tool.
 * - Sends at most [MAX_MODEL_SNIPPETS] (5) concise snippets to the Gemini model.
 */
enum class SpaceContentKind(val storageKey: String, val label: String, val hindiLabel: String) {
    CHAT("chat", "Chat", "चैट"),
    MEMORY("memory", "Memory", "मेमोरी"),
    FILE("file", "Saved file", "सहेजी फ़ाइल"),
    IMAGE("image", "Generated image", "बनी छवि"),
    SCHEDULE("schedule", "Schedule", "शेड्यूल");

    companion object {
        fun fromKey(raw: String?): SpaceContentKind =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: CHAT
    }
}

data class SpaceSearchHit(
    val itemKey: String,
    val uid: String,
    val kind: SpaceContentKind,
    val sourceId: String,
    val title: String,
    val snippet: String,
    val updatedAt: Long
)

object SpaceSearchEngine {
    const val MAX_MODEL_SNIPPETS = 5
    private const val MAX_SNIPPET_CHARS = 240
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun indexChatMessageAsync(
        context: Context,
        uid: String?,
        chatId: String,
        chatTitle: String,
        messageId: String,
        messageText: String,
        isGeneratedImagePrompt: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val cleanText = messageText.trim()
        if (cleanText.isBlank()) return
        val appCtx = context.applicationContext ?: context
        val kind = if (isGeneratedImagePrompt) SpaceContentKind.IMAGE else SpaceContentKind.CHAT
        ioScope.launch {
            runCatching {
                val dao = SparkDatabase.getInstance(appCtx).spaceSearchDao()
                dao.upsertItem(
                    SpaceSearchIndexEntity(
                        itemKey = "${kind.storageKey}:$messageId",
                        uid = cleanUid,
                        kind = kind.storageKey,
                        sourceId = chatId,
                        title = chatTitle.trim().ifBlank { if (isGeneratedImagePrompt) "Generated image" else "Chat" },
                        content = cleanText.take(2_400),
                        updatedAt = updatedAt
                    )
                )
            }
        }
    }

    fun indexMemoryAsync(
        context: Context,
        uid: String?,
        memoryId: String,
        category: String,
        text: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val cleanText = text.trim()
        if (cleanText.isBlank()) return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().upsertItem(
                    SpaceSearchIndexEntity(
                        itemKey = "memory:$memoryId",
                        uid = cleanUid,
                        kind = SpaceContentKind.MEMORY.storageKey,
                        sourceId = memoryId,
                        title = "Memory • ${category.ifBlank { "General" }}",
                        content = cleanText.take(1_200),
                        updatedAt = updatedAt
                    )
                )
            }
        }
    }

    fun indexProjectFileAsync(
        context: Context,
        uid: String?,
        fileId: String,
        projectId: String,
        fileName: String,
        extractedText: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().upsertItem(
                    SpaceSearchIndexEntity(
                        itemKey = "file:$fileId",
                        uid = cleanUid,
                        kind = SpaceContentKind.FILE.storageKey,
                        sourceId = projectId,
                        title = fileName.trim().ifBlank { "Saved file" },
                        content = extractedText.trim().ifBlank { fileName }.take(4_000),
                        updatedAt = updatedAt
                    )
                )
            }
        }
    }

    fun indexScheduleAsync(
        context: Context,
        uid: String?,
        taskId: String,
        title: String,
        description: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().upsertItem(
                    SpaceSearchIndexEntity(
                        itemKey = "schedule:$taskId",
                        uid = cleanUid,
                        kind = SpaceContentKind.SCHEDULE.storageKey,
                        sourceId = taskId,
                        title = title.trim().ifBlank { "Scheduled task" },
                        content = buildString {
                            append(title.trim())
                            if (description.isNotBlank()) {
                                append(" — ")
                                append(description.trim())
                            }
                        }.take(1_200),
                        updatedAt = updatedAt
                    )
                )
            }
        }
    }

    fun removeByKeyAsync(context: Context, uid: String?, itemKey: String) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().deleteByKey(cleanUid, itemKey)
            }
        }
    }

    fun removeBySourceIdAsync(context: Context, uid: String?, sourceId: String) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().deleteBySourceId(cleanUid, sourceId)
            }
        }
    }

    fun clearAllForUserAsync(context: Context, uid: String?) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runCatching {
                SparkDatabase.getInstance(appCtx).spaceSearchDao().deleteAllForUser(cleanUid)
            }
        }
    }

    /**
     * Populates the FTS index from existing local Room chats/messages/files/schedules & memories
     * when the user's index is empty or needs incremental backfill.
     */
    suspend fun syncIncrementalForUser(context: Context, uid: String) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        val appCtx = context.applicationContext ?: context
        val db = SparkDatabase.getInstance(appCtx)
        val dao = db.spaceSearchDao()
        val batch = mutableListOf<SpaceSearchIndexEntity>()

        // 1. Chats & recent messages (plus generated image prompts)
        runCatching {
            val chats = db.chatDao().getAllChatsForUserOnce(uid)
            for (chat in chats.take(80)) {
                val msgs = db.chatDao().getMessagesForChatOnce(chat.id)
                for (msg in msgs.takeLast(12)) {
                    val trimmed = msg.text.trim()
                    if (trimmed.isBlank()) continue
                    val isImg = msg.attachmentsMeta.contains("image", ignoreCase = true) &&
                        msg.role.equals("model", ignoreCase = true)
                    val kind = if (isImg) SpaceContentKind.IMAGE else SpaceContentKind.CHAT
                    batch.add(
                        SpaceSearchIndexEntity(
                            itemKey = "${kind.storageKey}:${msg.id}",
                            uid = uid,
                            kind = kind.storageKey,
                            sourceId = chat.id,
                            title = chat.title.ifBlank { "Chat" },
                            content = trimmed.take(2_400),
                            updatedAt = msg.createdAtClient
                        )
                    )
                }
            }
        }

        // 2. Memories (only if Spark Memory is enabled)
        if (UiPrefs.stateFlow.value.memoryEnabled) {
            runCatching {
                SparkMemoryEngine.memories.value.forEach { mem ->
                    if (mem.content.isNotBlank() && mem.isActive) {
                        batch.add(
                            SpaceSearchIndexEntity(
                                itemKey = "memory:${mem.id}",
                                uid = uid,
                                kind = SpaceContentKind.MEMORY.storageKey,
                                sourceId = mem.id,
                                title = "Memory • ${mem.category.ifBlank { "General" }}",
                                content = mem.content.take(1_200),
                                updatedAt = mem.createdAt
                            )
                        )
                    }
                }
            }
        }

        // 3. Saved project files
        runCatching {
            db.projectsDao().getAllFilesForUserOnce(uid).forEach { file ->
                batch.add(
                    SpaceSearchIndexEntity(
                        itemKey = "file:${file.id}",
                        uid = uid,
                        kind = SpaceContentKind.FILE.storageKey,
                        sourceId = file.projectId,
                        title = file.fileName.ifBlank { "Saved file" },
                        content = file.extractedText.ifBlank { file.fileName }.take(4_000),
                        updatedAt = file.createdAt
                    )
                )
            }
        }

        // 4. Schedules
        runCatching {
            db.scheduleDao().getTasksForOwnerOnce(uid).forEach { task ->
                batch.add(
                    SpaceSearchIndexEntity(
                        itemKey = "schedule:${task.taskId}",
                        uid = uid,
                        kind = SpaceContentKind.SCHEDULE.storageKey,
                        sourceId = task.taskId,
                        title = task.title.ifBlank { "Schedule" },
                        content = buildString {
                            append(task.title)
                            if (task.description.isNotBlank()) {
                                append(" — ")
                                append(task.description)
                            }
                        }.take(1_200),
                        updatedAt = task.updatedAt
                    )
                )
            }
        }

        if (batch.isNotEmpty()) {
            runCatching { dao.upsertItems(batch) }
        }
    }

    /**
     * Unified per-user Space Search (`search_space(query)`).
     * Returns empty immediately when Space Search is disabled or query is blank.
     */
    suspend fun searchSpace(
        context: Context,
        uid: String?,
        query: String,
        limit: Int = MAX_MODEL_SNIPPETS,
        ignoreToggleForUi: Boolean = false
    ): List<SpaceSearchHit> = withContext(Dispatchers.IO) {
        val cleanUid = uid?.takeIf { it.isNotBlank() } ?: return@withContext emptyList()
        if (!ignoreToggleForUi && !UiPrefs.stateFlow.value.spaceSearchEnabled) {
            return@withContext emptyList()
        }
        val cleanedQuery = query.trim()
        if (cleanedQuery.isBlank()) return@withContext emptyList()

        val appCtx = context.applicationContext ?: context
        val dao = SparkDatabase.getInstance(appCtx).spaceSearchDao()
        val safeLimit = limit.coerceIn(1, 20)

        // Lazy initial backfill if user's FTS table is empty
        val existingCount = runCatching { dao.countForUser(cleanUid) }.getOrDefault(0)
        if (existingCount == 0) {
            syncIncrementalForUser(appCtx, cleanUid)
        }

        val ftsMatch = buildFtsMatchQuery(cleanedQuery)
        val rawResults = if (ftsMatch.isNotBlank()) {
            runCatching { dao.searchFts(cleanUid, ftsMatch, safeLimit) }
                .getOrElse { emptyList() }
        } else {
            emptyList()
        }.ifEmpty {
            runCatching { dao.searchLikeFallback(cleanUid, cleanedQuery, safeLimit) }
                .getOrElse { emptyList() }
        }

        rawResults
            .filter { it.uid == cleanUid }
            .take(safeLimit)
            .map { entity ->
                SpaceSearchHit(
                    itemKey = entity.itemKey,
                    uid = entity.uid,
                    kind = SpaceContentKind.fromKey(entity.kind),
                    sourceId = entity.sourceId,
                    title = entity.title,
                    snippet = buildSnippet(entity.content, cleanedQuery),
                    updatedAt = entity.updatedAt
                )
            }
    }

    /**
     * Builds a sanitized FTS4 MATCH expression using prefix matching on alphanumeric/Devanagari tokens.
     */
    fun buildFtsMatchQuery(rawQuery: String): String {
        val stopWords = setOf(
            "what", "did", "we", "discuss", "about", "remember", "find", "search",
            "my", "the", "a", "an", "in", "on", "of", "for", "to", "from", "with", "that", "this"
        )
        val tokens = rawQuery
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
        val filtered = tokens.filterNot { it.lowercase() in stopWords }.ifEmpty { tokens }
        return filtered.take(6).joinToString(" OR ") { "$it*" }
    }

    /**
     * Formats at most [MAX_MODEL_SNIPPETS] (5) concise snippets for Gemini tool context.
     */
    fun buildToolPromptSnippetBlock(hits: List<SpaceSearchHit>): String {
        if (hits.isEmpty()) return ""
        val capped = hits.take(MAX_MODEL_SNIPPETS)
        return buildString {
            appendLine("[SPACE SEARCH TOOL RESULTS — search_space (top ${capped.size} snippets from user's own Spark Space)]")
            capped.forEachIndexed { idx, hit ->
                appendLine("${idx + 1}. [${hit.kind.label}] ${hit.title}: ${hit.snippet.take(MAX_SNIPPET_CHARS)}")
            }
            appendLine("Use these snippets directly to answer what the user discussed, saved, scheduled, or generated. Cite the chat/memory/file title naturally.")
            append("[/SPACE SEARCH TOOL RESULTS]")
        }
    }

    /**
     * Heuristic trigger for the AI `search_space(query)` tool on personal-history questions.
     */
    fun shouldInvokeSpaceSearchTool(prompt: String): Boolean {
        val lower = prompt.trim().lowercase()
        if (lower.length < 6) return false
        val triggers = listOf(
            "what did we discuss",
            "what did we talk about",
            "did we discuss",
            "did we talk about",
            "in my space",
            "my spark space",
            "search my space",
            "my saved files",
            "my notes",
            "my memories",
            "my schedule",
            "my schedules",
            "earlier chat",
            "previous chat",
            "last time we talked",
            "remember when we",
            "find in my chats",
            "images i generated",
            "हमने क्या चर्चा",
            "हमने किस बारे में बात",
            "मेरी पिछली चैट",
            "मेरी मेमोरी में",
            "मेरे शेड्यूल"
        )
        return triggers.any { lower.contains(it) } ||
            (lower.contains("हमने") && lower.contains("के बारे में") &&
                (lower.contains("बात की थी") || lower.contains("चर्चा की थी")))
    }

    private fun buildSnippet(content: String, query: String): String {
        val singleLine = content.replace(Regex("\\s+"), " ").trim()
        if (singleLine.length <= MAX_SNIPPET_CHARS) return singleLine
        val idx = singleLine.indexOf(query.trim(), ignoreCase = true)
        if (idx < 0) return singleLine.take(MAX_SNIPPET_CHARS - 1) + "…"
        val start = (idx - 60).coerceAtLeast(0)
        val end = (start + MAX_SNIPPET_CHARS - 2).coerceAtMost(singleLine.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < singleLine.length) "…" else ""
        return prefix + singleLine.substring(start, end).trim() + suffix
    }
}
