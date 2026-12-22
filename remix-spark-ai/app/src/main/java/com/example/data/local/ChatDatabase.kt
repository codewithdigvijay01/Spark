package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val title: String,
    val category: String = "general",
    val preview: String = "",
    val pinned: Boolean = false,
    val source: String = "chat",
    val usedWeb: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncState: String = "pending",
    val deleted: Boolean = false,
    val messageCount: Int = 0,
    val selectedToolId: String? = null,
    val selectedToolLabel: String? = null,
    val personaId: String = "default",
    val dontUseMemory: Boolean = false,
    val examMode: Boolean = false
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val uid: String = "",
    val role: String,
    val text: String,
    val createdAtClient: Long = System.currentTimeMillis(),
    val attachmentsMeta: String = "[]",
    val variants: String = "[]",
    val status: String = "done",
    val syncState: String = "pending",
    val usedWebSearch: Boolean = false,
    val webSearchQueriesJson: String = "[]",
    val rating: String? = null,
    val dislikeReason: String? = null,
    val messageType: String = "normal",
    val linkedChatId: String? = null,
    val linkedMessageId: String? = null,
    val linkedChatTitle: String? = null,
    val usedMemoryIdsJson: String = "[]"
)

@Entity(tableName = "study_decks")
data class StudyDeckEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val title: String,
    val deckType: String = "flashcards", // "flashcards" or "quiz"
    val difficulty: String = "Medium",
    val language: String = "English",
    val itemsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastStudiedAt: Long = 0L
)

@Entity(tableName = "study_notes")
data class StudyNoteEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val title: String,
    val subject: String = "General",
    val markdownContent: String = "",
    val structuredJson: String = "{}",
    val sourceChatId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_tools")
data class CustomToolEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val name: String,
    val iconName: String = "sparkles",
    val colorHex: String = "#2563EB",
    val description: String = "",
    val instruction: String = "",
    val fieldsJson: String = "[]",
    val outputFormat: String = "markdown",
    val sampleInput: String = "",
    val isImported: Boolean = false,
    val isTrusted: Boolean = true,
    val allowMemoryAccess: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats WHERE uid = :uid AND deleted = 0 ORDER BY updatedAt DESC")
    fun observeChatsForUser(uid: String): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE uid = :uid AND deleted = 0 ORDER BY updatedAt DESC")
    suspend fun getAllChatsForUserOnce(uid: String): List<ChatEntity>

    @Query("SELECT * FROM chats WHERE id = :chatId LIMIT 1")
    suspend fun getChatById(chatId: String): ChatEntity?

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAtClient ASC")
    fun observeMessagesForChat(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAtClient ASC")
    suspend fun getMessagesForChatOnce(chatId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): MessageEntity?

    @Query(
        """
        SELECT m.* FROM messages m
        LEFT JOIN chats c ON c.id = m.chatId
        WHERE (m.uid = :uid OR (m.uid = '' AND c.uid = :uid))
          AND (c.deleted IS NULL OR c.deleted = 0)
          AND m.text LIKE '%' || :query || '%'
        ORDER BY m.createdAtClient DESC
        LIMIT 80
        """
    )
    suspend fun searchMessagesByTextForUser(uid: String, query: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChat(chat: ChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChats(chats: List<ChatEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<MessageEntity>)

    @Query("""
        SELECT m.* FROM messages m LEFT JOIN chats c ON c.id = m.chatId
        WHERE m.chatId = :chatId AND (m.uid = :uid OR (m.uid = '' AND c.uid = :uid))
        AND (c.deleted IS NULL OR c.deleted = 0)
        ORDER BY m.createdAtClient ASC, m.id ASC
    """)
    fun observeOwnedMessages(chatId: String, uid: String): Flow<List<MessageEntity>>

    // A merge may finish before Room emits its invalidation and decoding finishes.
    // Only resolve an empty history when there really are no rows for the current account.
    @Query("""
        SELECT EXISTS(SELECT 1 FROM messages m LEFT JOIN chats c ON c.id = m.chatId
        WHERE m.chatId = :chatId AND (m.uid = :uid OR (m.uid = '' AND c.uid = :uid))
        AND (c.deleted IS NULL OR c.deleted = 0))
    """)
    suspend fun hasOwnedMessages(chatId: String, uid: String): Boolean

    @androidx.room.Transaction
    suspend fun mergePage(uid: String, chatId: String, page: List<MessageEntity>) {
        val parent = getChatById(chatId)
        if (parent != null && (parent.uid != uid || parent.deleted)) return
        val safe = page.filter { incoming ->
            val local = getMessageById(incoming.id)
            incoming.uid == uid && incoming.chatId == chatId &&
                (local == null || (local.chatId == chatId &&
                    (local.uid == uid || local.uid.isEmpty() && parent?.uid == uid) &&
                    local.syncState != "pending" && local.status != "streaming" && local != incoming))
        }
        if (safe.isNotEmpty()) upsertMessages(safe)
    }

    @Query(
        "UPDATE messages SET text = :text, status = :status, syncState = :syncState WHERE id = :messageId"
    )
    suspend fun updateMessageStreamingState(
        messageId: String,
        text: String,
        status: String,
        syncState: String
    )

    @Query(
        "UPDATE messages SET rating = :rating, dislikeReason = :dislikeReason, syncState = :syncState WHERE id = :messageId"
    )
    suspend fun updateMessageRating(
        messageId: String,
        rating: String?,
        dislikeReason: String?,
        syncState: String
    )

    @Query(
        "UPDATE chats SET personaId = :personaId, updatedAt = :updatedAt, syncState = 'pending' WHERE id = :chatId"
    )
    suspend fun updateChatPersona(chatId: String, personaId: String, updatedAt: Long)

    @Query(
        "UPDATE chats SET dontUseMemory = :dontUseMemory, updatedAt = :updatedAt, syncState = 'pending' WHERE id = :chatId"
    )
    suspend fun updateChatDontUseMemory(chatId: String, dontUseMemory: Boolean, updatedAt: Long)

    @Query(
        "UPDATE chats SET examMode = :examMode, updatedAt = :updatedAt, syncState = 'pending' WHERE id = :chatId"
    )
    suspend fun updateChatExamMode(chatId: String, examMode: Boolean, updatedAt: Long)

    @Query(
        "UPDATE messages SET status = 'interrupted', syncState = 'pending' WHERE role = 'model' AND (status = 'streaming' OR status = 'sending') AND chatId IN (SELECT id FROM chats WHERE uid = :uid)"
    )
    suspend fun markUnfinishedAiMessagesInterrupted(uid: String): Int

    @Query(
        "UPDATE messages SET status = 'interrupted', syncState = 'pending' WHERE role = 'model' AND (status = 'streaming' OR status = 'sending')"
    )
    suspend fun markAllUnfinishedAiMessagesInterrupted(): Int

    @Query("SELECT * FROM chats WHERE uid = :uid AND syncState = 'pending'")
    suspend fun getPendingChatsForUser(uid: String): List<ChatEntity>

    @Query(
        "SELECT * FROM messages WHERE syncState = 'pending' AND chatId IN (SELECT id FROM chats WHERE uid = :uid AND deleted = 0)"
    )
    suspend fun getPendingMessagesForUser(uid: String): List<MessageEntity>

    @Query("UPDATE chats SET syncState = :syncState WHERE id = :chatId")
    suspend fun updateChatSyncState(chatId: String, syncState: String)

    @Query("UPDATE messages SET syncState = :syncState WHERE id = :messageId")
    suspend fun updateMessageSyncState(messageId: String, syncState: String)

    @Query("UPDATE chats SET deleted = 1, syncState = 'pending', updatedAt = :updatedAt WHERE id = :chatId")
    suspend fun markChatDeletedTombstone(chatId: String, updatedAt: Long)

    @Query("DELETE FROM chats WHERE id = :chatId")
    suspend fun deleteChatPermanently(chatId: String)

    @Query("""SELECT EXISTS(SELECT 1 FROM messages WHERE chatId = :chatId AND (uid = :uid OR uid = '')
        AND (syncState = 'pending' OR status IN ('streaming','sending')))""")
    suspend fun hasUnsentRows(uid: String, chatId: String): Boolean

    @Query("DELETE FROM messages WHERE chatId = :chatId AND (uid = :uid OR uid = '') AND syncState != 'pending'")
    suspend fun deleteSyncedRows(uid: String, chatId: String)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    @Query("DELETE FROM messages WHERE chatId IN (SELECT id FROM chats WHERE uid = :uid)")
    suspend fun deleteAllMessagesForUser(uid: String)

    @Query("DELETE FROM chats WHERE uid = :uid")
    suspend fun deleteAllChatsForUser(uid: String)

    @Query("SELECT COUNT(*) FROM chats WHERE uid = :uid AND deleted = 0")
    fun observeChatCount(uid: String): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM messages WHERE chatId IN (SELECT id FROM chats WHERE uid = :uid AND deleted = 0)"
    )
    fun observeMessageCount(uid: String): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM messages WHERE role = 'user' AND createdAtClient >= :sinceMillis AND chatId IN (SELECT id FROM chats WHERE uid = :uid AND deleted = 0)"
    )
    suspend fun getUserMessageCountSince(uid: String, sinceMillis: Long): Int

    @Query(
        "SELECT (SELECT COUNT(*) FROM chats WHERE uid = :uid AND syncState = 'pending') + (SELECT COUNT(*) FROM messages WHERE syncState = 'pending' AND chatId IN (SELECT id FROM chats WHERE uid = :uid AND deleted = 0))"
    )
    fun observePendingSyncCount(uid: String): Flow<Int>

    // Study Decks
    @Query("SELECT * FROM study_decks WHERE uid = :uid ORDER BY updatedAt DESC")
    fun observeStudyDecksForUser(uid: String): Flow<List<StudyDeckEntity>>

    @Query("SELECT * FROM study_decks WHERE uid = :uid ORDER BY updatedAt DESC")
    suspend fun getStudyDecksForUserOnce(uid: String): List<StudyDeckEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyDeck(deck: StudyDeckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyDecks(decks: List<StudyDeckEntity>)

    @Query("DELETE FROM study_decks WHERE id = :deckId")
    suspend fun deleteStudyDeck(deckId: String)

    // Study Notes
    @Query("SELECT * FROM study_notes WHERE uid = :uid ORDER BY updatedAt DESC")
    fun observeStudyNotesForUser(uid: String): Flow<List<StudyNoteEntity>>

    @Query("SELECT * FROM study_notes WHERE uid = :uid ORDER BY updatedAt DESC")
    suspend fun getStudyNotesForUserOnce(uid: String): List<StudyNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyNote(note: StudyNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyNotes(notes: List<StudyNoteEntity>)

    @Query("DELETE FROM study_notes WHERE id = :noteId")
    suspend fun deleteStudyNote(noteId: String)

    // Custom Tools ("My Tools")
    @Query("SELECT * FROM custom_tools WHERE uid = :uid ORDER BY updatedAt DESC")
    fun observeCustomToolsForUser(uid: String): Flow<List<CustomToolEntity>>

    @Query("SELECT * FROM custom_tools WHERE uid = :uid ORDER BY updatedAt DESC")
    suspend fun getCustomToolsForUserOnce(uid: String): List<CustomToolEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomTool(tool: CustomToolEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomTools(tools: List<CustomToolEntity>)

    @Query("DELETE FROM custom_tools WHERE id = :toolId")
    suspend fun deleteCustomTool(toolId: String)

    @Query("DELETE FROM study_decks WHERE uid = :uid")
    suspend fun deleteAllStudyDecksForUser(uid: String)

    @Query("DELETE FROM study_notes WHERE uid = :uid")
    suspend fun deleteAllStudyNotesForUser(uid: String)

    @Query("DELETE FROM custom_tools WHERE uid = :uid")
    suspend fun deleteAllCustomToolsForUser(uid: String)
}

@Entity(tableName = "scheduled_tasks")
data class ScheduledTaskEntity(
    @PrimaryKey val taskId: String,
    val ownerId: String,
    val title: String,
    val description: String = "",
    val actionPlan: String = "{}",
    val scheduleType: String = "ONE_TIME",
    val scheduledAt: Long = 0L,
    val timezone: String = "UTC",
    val recurrence: String = "NONE",
    val executionStatus: String = "SCHEDULED",
    val requiredIntegrationsJson: String = "[]",
    val approvalStatus: String = "APPROVED",
    val notificationPreferences: String = "{}",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastExecutedAt: Long = 0L,
    val nextExecutionAt: Long = 0L,
    val idempotencyKey: String = "",
    val lastResultSummary: String = "",
    val lastErrorReason: String = "",
    val retryCount: Int = 0,
    val syncState: String = "pending"
)

@Entity(tableName = "task_execution_history")
data class TaskExecutionHistoryEntity(
    @PrimaryKey val executionId: String,
    val taskId: String,
    val ownerId: String,
    val taskTitle: String,
    val status: String,
    val idempotencyKey: String,
    val timelineJson: String = "[]",
    val resultSummary: String = "",
    val errorMessage: String = "",
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long = System.currentTimeMillis(),
    val syncState: String = "pending"
)

@Entity(tableName = "integration_connections")
data class IntegrationConnectionEntity(
    @PrimaryKey val id: String, // "${ownerId}_${integrationId}"
    val integrationId: String,
    val ownerId: String,
    val serviceName: String,
    val category: String,
    val connectionStatus: String,
    val grantedScopesJson: String = "[]",
    val accountLabel: String = "",
    val credentialReferenceId: String = "",
    val connectedAt: Long = 0L,
    val expiresAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val syncState: String = "pending"
)

@Entity(tableName = "task_permission_records")
data class TaskPermissionRecordEntity(
    @PrimaryKey val id: String, // "${ownerId}_${permissionId}"
    val permissionId: String,
    val ownerId: String,
    val permissionType: String,
    val status: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM scheduled_tasks WHERE ownerId = :ownerId ORDER BY nextExecutionAt ASC, updatedAt DESC")
    fun observeTasksForOwner(ownerId: String): Flow<List<ScheduledTaskEntity>>

    @Query("SELECT * FROM scheduled_tasks WHERE ownerId = :ownerId ORDER BY nextExecutionAt ASC, updatedAt DESC")
    suspend fun getTasksForOwnerOnce(ownerId: String): List<ScheduledTaskEntity>

    @Query("SELECT * FROM scheduled_tasks WHERE executionStatus IN ('SCHEDULED', 'QUEUED', 'RETRYING') ORDER BY nextExecutionAt ASC")
    suspend fun getAllEligibleScheduledTasksOnce(): List<ScheduledTaskEntity>

    @Query("SELECT * FROM scheduled_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): ScheduledTaskEntity?

    @Query("SELECT * FROM scheduled_tasks WHERE taskId = :taskId LIMIT 1")
    fun observeTaskById(taskId: String): Flow<ScheduledTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: ScheduledTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTasks(tasks: List<ScheduledTaskEntity>)

    @Query("DELETE FROM scheduled_tasks WHERE taskId = :taskId")
    suspend fun deleteTaskById(taskId: String)

    @Query("SELECT * FROM task_execution_history WHERE ownerId = :ownerId ORDER BY startedAt DESC")
    fun observeExecutionHistoryForOwner(ownerId: String): Flow<List<TaskExecutionHistoryEntity>>

    @Query("SELECT * FROM task_execution_history WHERE taskId = :taskId ORDER BY startedAt DESC")
    fun observeExecutionHistoryForTask(taskId: String): Flow<List<TaskExecutionHistoryEntity>>

    @Query("SELECT * FROM task_execution_history WHERE taskId = :taskId ORDER BY startedAt DESC")
    suspend fun getExecutionHistoryForTaskOnce(taskId: String): List<TaskExecutionHistoryEntity>

    @Query("SELECT * FROM task_execution_history WHERE idempotencyKey = :idempotencyKey AND status = 'COMPLETED' LIMIT 1")
    suspend fun findCompletedExecutionByIdempotencyKey(idempotencyKey: String): TaskExecutionHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExecutionHistory(record: TaskExecutionHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExecutionHistoryList(records: List<TaskExecutionHistoryEntity>)

    @Query("DELETE FROM task_execution_history WHERE taskId = :taskId")
    suspend fun deleteExecutionHistoryForTask(taskId: String)

    @Query("SELECT * FROM integration_connections WHERE ownerId = :ownerId ORDER BY serviceName ASC")
    fun observeIntegrationsForOwner(ownerId: String): Flow<List<IntegrationConnectionEntity>>

    @Query("SELECT * FROM integration_connections WHERE ownerId = :ownerId ORDER BY serviceName ASC")
    suspend fun getIntegrationsForOwnerOnce(ownerId: String): List<IntegrationConnectionEntity>

    @Query("SELECT * FROM integration_connections WHERE ownerId = :ownerId AND integrationId = :integrationId LIMIT 1")
    suspend fun getIntegrationById(ownerId: String, integrationId: String): IntegrationConnectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIntegration(connection: IntegrationConnectionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIntegrations(connections: List<IntegrationConnectionEntity>)

    @Query("DELETE FROM integration_connections WHERE ownerId = :ownerId AND integrationId = :integrationId")
    suspend fun deleteIntegration(ownerId: String, integrationId: String)

    @Query("SELECT * FROM task_permission_records WHERE ownerId = :ownerId")
    fun observePermissionsForOwner(ownerId: String): Flow<List<TaskPermissionRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPermissionRecord(record: TaskPermissionRecordEntity)

    @Query("DELETE FROM scheduled_tasks WHERE ownerId = :ownerId")
    suspend fun deleteAllTasksForOwner(ownerId: String)

    @Query("DELETE FROM task_execution_history WHERE ownerId = :ownerId")
    suspend fun deleteAllHistoryForOwner(ownerId: String)

    @Query("DELETE FROM integration_connections WHERE ownerId = :ownerId")
    suspend fun deleteAllIntegrationsForOwner(ownerId: String)

    @Query("DELETE FROM task_permission_records WHERE ownerId = :ownerId")
    suspend fun deleteAllPermissionsForOwner(ownerId: String)
}

@Entity(tableName = "installed_plugins")
data class InstalledPluginEntity(
    @PrimaryKey val id: String, // "${ownerId}_${pluginId}"
    val pluginId: String,
    val ownerId: String,
    val name: String,
    val installedVersion: String,
    val manifestVersion: String,
    val installationStatus: String,
    val isEnabled: Boolean = true,
    val registeredToolIdsJson: String = "[]",
    val grantedPermissionsJson: String = "[]",
    val packageSignatureHash: String = "",
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncState: String = "pending"
)

@Entity(tableName = "plugin_execution_logs")
data class PluginExecutionLogEntity(
    @PrimaryKey val logId: String,
    val ownerId: String,
    val pluginId: String,
    val pluginName: String,
    val toolId: String,
    val toolName: String,
    val inputSummary: String = "",
    val outputSummary: String = "",
    val status: String = "COMPLETED",
    val wasConfirmedByUser: Boolean = false,
    val executedAt: Long = System.currentTimeMillis(),
    val syncState: String = "pending"
)

@Dao
interface PluginDao {
    @Query("SELECT * FROM installed_plugins WHERE ownerId = :ownerId ORDER BY name ASC")
    fun observeInstalledPluginsForOwner(ownerId: String): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins WHERE ownerId = :ownerId ORDER BY name ASC")
    suspend fun getInstalledPluginsForOwnerOnce(ownerId: String): List<InstalledPluginEntity>

    @Query("SELECT * FROM installed_plugins WHERE ownerId = :ownerId AND pluginId = :pluginId LIMIT 1")
    suspend fun getInstalledPluginById(ownerId: String, pluginId: String): InstalledPluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstalledPlugin(entity: InstalledPluginEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstalledPlugins(entities: List<InstalledPluginEntity>)

    @Query("DELETE FROM installed_plugins WHERE ownerId = :ownerId AND pluginId = :pluginId")
    suspend fun deleteInstalledPlugin(ownerId: String, pluginId: String)

    @Query("SELECT * FROM plugin_execution_logs WHERE ownerId = :ownerId ORDER BY executedAt DESC")
    fun observePluginExecutionLogsForOwner(ownerId: String): Flow<List<PluginExecutionLogEntity>>

    @Query("SELECT * FROM plugin_execution_logs WHERE ownerId = :ownerId AND pluginId = :pluginId ORDER BY executedAt DESC")
    fun observePluginExecutionLogsForPlugin(ownerId: String, pluginId: String): Flow<List<PluginExecutionLogEntity>>

    @Query("SELECT * FROM plugin_execution_logs WHERE ownerId = :ownerId ORDER BY executedAt DESC")
    suspend fun getPluginExecutionLogsForOwnerOnce(ownerId: String): List<PluginExecutionLogEntity>

    @Query("SELECT COUNT(*) FROM plugin_execution_logs WHERE ownerId = :ownerId AND executedAt >= :sinceMillis")
    suspend fun getPluginExecutionCountSince(ownerId: String, sinceMillis: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPluginExecutionLog(log: PluginExecutionLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPluginExecutionLogs(logs: List<PluginExecutionLogEntity>)

    @Query("DELETE FROM installed_plugins WHERE ownerId = :ownerId")
    suspend fun deleteAllInstalledPluginsForOwner(ownerId: String)

    @Query("DELETE FROM plugin_execution_logs WHERE ownerId = :ownerId")
    suspend fun deleteAllPluginLogsForOwner(ownerId: String)
}

@Entity(
    tableName = "projects",
    indices = [
        Index(value = ["userId", "isArchived", "lastActivityAt"]),
        Index(value = ["userId", "isPinnedToHome", "pinnedAt"])
    ]
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val description: String = "",
    val iconName: String = "folder",
    val instructions: String = "",
    val useAccountMemory: Boolean = true,
    val isPrivate: Boolean = true,
    val isArchived: Boolean = false,
    val archivedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastActivityAt: Long = System.currentTimeMillis(),
    val chatCount: Int = 0,
    val syncState: String = "pending",
    val isPinnedToHome: Boolean = false,
    val pinnedAt: Long = 0L,
    val projectStatus: String = "ACTIVE",
    val preferencesJson: String = "{}",
    val schemaVersion: Int = 2
)

@Entity(tableName = "project_chats")
data class ProjectChatLinkEntity(
    @PrimaryKey val id: String, // matches chatId in chats table
    val projectId: String,
    val userId: String,
    val title: String,
    val preview: String = "",
    val messageCount: Int = 0,
    val isArchived: Boolean = false,
    val archivedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "project_files")
data class ProjectFileEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val fileName: String,
    val storagePath: String,
    val mimeType: String,
    val fileSize: Long,
    val pageCount: Int = 1,
    val extractionStatus: String = "EXTRACTED", // EXTRACTING, EXTRACTED, IMAGE_READY, FAILED
    val extractedText: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "project_memory")
data class ProjectMemoryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val memoryContent: String,
    val memoryCategory: String = "Decision", // Decision, Goal, Preference, Technical, Task
    val sourceReference: String = "Chat",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ProjectsDao {
    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 0 ORDER BY lastActivityAt DESC, updatedAt DESC")
    fun observeActiveProjectsForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 0 ORDER BY LOWER(name) ASC, updatedAt DESC")
    fun observeActiveProjectsByNameForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 1 ORDER BY archivedAt DESC, updatedAt DESC")
    fun observeArchivedProjectsForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 1 ORDER BY LOWER(name) ASC, updatedAt DESC")
    fun observeArchivedProjectsByNameForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 0 AND isPinnedToHome = 1 ORDER BY pinnedAt DESC, lastActivityAt DESC")
    fun observePinnedHomeProjectsForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId AND isArchived = 0 AND isPinnedToHome = 1 ORDER BY pinnedAt DESC, lastActivityAt DESC")
    suspend fun getPinnedHomeProjectsForUserOnce(userId: String): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE userId = :userId ORDER BY lastActivityAt DESC, updatedAt DESC")
    fun observeAllProjectsForUser(userId: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE userId = :userId ORDER BY lastActivityAt DESC, updatedAt DESC")
    suspend fun getAllProjectsForUserOnce(userId: String): List<ProjectEntity>

    @Query(
        """
        SELECT * FROM projects
        WHERE userId = :userId
          AND isArchived = :isArchived
          AND (name LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%')
        ORDER BY lastActivityAt DESC, updatedAt DESC
        """
    )
    suspend fun searchProjectsByRecent(userId: String, isArchived: Boolean, query: String): List<ProjectEntity>

    @Query(
        """
        SELECT * FROM projects
        WHERE userId = :userId
          AND isArchived = :isArchived
          AND (name LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%')
        ORDER BY LOWER(name) ASC, updatedAt DESC
        """
    )
    suspend fun searchProjectsByName(userId: String, isArchived: Boolean, query: String): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectById(projectId: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :projectId AND userId = :userId LIMIT 1")
    suspend fun getProjectByIdForUser(projectId: String, userId: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProjectById(projectId: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId AND userId = :userId LIMIT 1")
    fun observeProjectByIdForUser(projectId: String, userId: String): Flow<ProjectEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjects(projects: List<ProjectEntity>)

    @Query("DELETE FROM projects WHERE id = :projectId AND userId = :userId")
    suspend fun deleteProjectById(projectId: String, userId: String)

    // Project Chats
    @Query("SELECT * FROM project_chats WHERE projectId = :projectId AND userId = :userId AND isArchived = 0 ORDER BY updatedAt DESC")
    fun observeActiveChatsForProject(projectId: String, userId: String): Flow<List<ProjectChatLinkEntity>>

    @Query("SELECT * FROM project_chats WHERE projectId = :projectId AND userId = :userId ORDER BY updatedAt DESC")
    suspend fun getChatsForProjectOnce(projectId: String, userId: String): List<ProjectChatLinkEntity>

    @Query("SELECT * FROM project_chats WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeAllProjectChatLinksForUser(userId: String): Flow<List<ProjectChatLinkEntity>>

    @Query("SELECT * FROM project_chats WHERE id = :chatId LIMIT 1")
    suspend fun getProjectChatLinkByChatId(chatId: String): ProjectChatLinkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjectChatLink(link: ProjectChatLinkEntity)

    @Query("DELETE FROM project_chats WHERE id = :chatId")
    suspend fun deleteProjectChatLink(chatId: String)

    @Query("DELETE FROM project_chats WHERE projectId = :projectId")
    suspend fun deleteAllChatLinksForProject(projectId: String)

    // Project Files
    @Query("SELECT * FROM project_files WHERE projectId = :projectId AND userId = :userId ORDER BY createdAt DESC")
    fun observeFilesForProject(projectId: String, userId: String): Flow<List<ProjectFileEntity>>

    @Query("SELECT * FROM project_files WHERE projectId = :projectId AND userId = :userId ORDER BY createdAt DESC")
    suspend fun getFilesForProjectOnce(projectId: String, userId: String): List<ProjectFileEntity>

    @Query("SELECT * FROM project_files WHERE id = :fileId LIMIT 1")
    suspend fun getProjectFileById(fileId: String): ProjectFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjectFile(file: ProjectFileEntity)

    @Query("DELETE FROM project_files WHERE id = :fileId AND userId = :userId")
    suspend fun deleteProjectFileById(fileId: String, userId: String)

    @Query("DELETE FROM project_files WHERE projectId = :projectId")
    suspend fun deleteAllFilesForProject(projectId: String)

    // Project Memory
    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND userId = :userId ORDER BY updatedAt DESC")
    fun observeMemoryForProject(projectId: String, userId: String): Flow<List<ProjectMemoryEntity>>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND userId = :userId ORDER BY updatedAt DESC")
    suspend fun getMemoryForProjectOnce(projectId: String, userId: String): List<ProjectMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjectMemory(memory: ProjectMemoryEntity)

    @Query("DELETE FROM project_memory WHERE id = :memoryId AND userId = :userId")
    suspend fun deleteProjectMemoryById(memoryId: String, userId: String)

    @Query("DELETE FROM project_memory WHERE projectId = :projectId AND userId = :userId")
    suspend fun clearAllMemoryForProject(projectId: String, userId: String)

    @Query("SELECT * FROM project_files WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAllFilesForUserOnce(userId: String): List<ProjectFileEntity>

    @Query("DELETE FROM project_memory WHERE userId = :userId")
    suspend fun deleteAllProjectMemoryForUser(userId: String)

    @Query("DELETE FROM project_files WHERE userId = :userId")
    suspend fun deleteAllProjectFilesForUser(userId: String)

    @Query("DELETE FROM project_chats WHERE userId = :userId")
    suspend fun deleteAllProjectChatsForUser(userId: String)

    @Query("DELETE FROM projects WHERE userId = :userId")
    suspend fun deleteAllProjectsForUser(userId: String)
}

/**
 * Step 12: Local full-text index over a user's own Spark Space content
 * (chats, memories, saved files, generated images/prompts, schedules).
 * Strictly isolated per [uid].
 */
@Entity(
    tableName = "space_search_items",
    indices = [
        Index(value = ["uid", "itemKey"], unique = true),
        Index(value = ["uid", "kind"]),
        Index(value = ["uid", "sourceId"])
    ]
)
data class SpaceSearchIndexEntity(
    @PrimaryKey(autoGenerate = true) val rowid: Long = 0L,
    val itemKey: String,
    val uid: String,
    val kind: String, // "chat", "memory", "file", "image", "schedule"
    val sourceId: String,
    val title: String,
    val content: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Fts4(contentEntity = SpaceSearchIndexEntity::class)
@Entity(tableName = "space_search_fts")
data class SpaceSearchFtsEntity(
    val title: String,
    val content: String
)

@Dao
interface SpaceSearchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: SpaceSearchIndexEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<SpaceSearchIndexEntity>)

    @Query("DELETE FROM space_search_items WHERE uid = :uid AND itemKey = :itemKey")
    suspend fun deleteByKey(uid: String, itemKey: String)

    @Query("DELETE FROM space_search_items WHERE uid = :uid AND sourceId = :sourceId")
    suspend fun deleteBySourceId(uid: String, sourceId: String)

    @Query("DELETE FROM space_search_items WHERE uid = :uid AND kind = :kind")
    suspend fun deleteByKind(uid: String, kind: String)

    @Query("DELETE FROM space_search_items WHERE uid = :uid")
    suspend fun deleteAllForUser(uid: String)

    @Query(
        """
        SELECT space_search_items.* FROM space_search_items
        JOIN space_search_fts ON space_search_items.rowid = space_search_fts.rowid
        WHERE space_search_items.uid = :uid
          AND space_search_fts MATCH :matchQuery
        ORDER BY space_search_items.updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun searchFts(uid: String, matchQuery: String, limit: Int): List<SpaceSearchIndexEntity>

    @Query(
        """
        SELECT * FROM space_search_items
        WHERE uid = :uid
          AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%')
        ORDER BY updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun searchLikeFallback(uid: String, query: String, limit: Int): List<SpaceSearchIndexEntity>

    @Query("SELECT COUNT(*) FROM space_search_items WHERE uid = :uid")
    suspend fun countForUser(uid: String): Int
}

@Entity(
    tableName = "ultra_pro_records",
    indices = [
        Index(value = ["moduleKind", "updatedAt"]),
        Index(value = ["taskId"]),
        Index(value = ["uid", "moduleKind", "updatedAt"]),
        Index(value = ["uid", "taskId"])
    ]
)
data class UltraProRecordEntity(
    @PrimaryKey val recordId: String,
    val uid: String = "",
    val moduleKind: String, // POLICY_AUDIT | TIME_MACHINE | SKILL | CONNECTOR | EVALUATION
    val taskId: String = "",
    val title: String,
    val status: String,
    val payloadJson: String,
    val sha256Checksum: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface UltraProDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecord(record: UltraProRecordEntity)

    @Query("SELECT * FROM ultra_pro_records WHERE uid = :uid AND moduleKind = :moduleKind ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getByModuleForUser(uid: String, moduleKind: String, limit: Int = 50): List<UltraProRecordEntity>

    @Query("SELECT * FROM ultra_pro_records WHERE uid = :uid AND taskId = :taskId ORDER BY createdAt ASC")
    suspend fun getByTaskForUser(uid: String, taskId: String): List<UltraProRecordEntity>

    @Query("DELETE FROM ultra_pro_records WHERE uid = :uid AND recordId = :recordId")
    suspend fun deleteByIdForUser(uid: String, recordId: String)

    @Query("DELETE FROM ultra_pro_records WHERE uid = :uid")
    suspend fun deleteAllForUser(uid: String)

    @Deprecated("Use getByModuleForUser(uid, moduleKind, limit) to preserve multi-user isolation")
    @Query("SELECT * FROM ultra_pro_records WHERE moduleKind = :moduleKind ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getByModule(moduleKind: String, limit: Int = 50): List<UltraProRecordEntity>

    @Deprecated("Use getByTaskForUser(uid, taskId) to preserve multi-user isolation")
    @Query("SELECT * FROM ultra_pro_records WHERE taskId = :taskId ORDER BY createdAt ASC")
    suspend fun getByTask(taskId: String): List<UltraProRecordEntity>

    @Deprecated("Use deleteByIdForUser(uid, recordId) to preserve multi-user isolation")
    @Query("DELETE FROM ultra_pro_records WHERE recordId = :recordId")
    suspend fun deleteById(recordId: String)
}

@Entity(
    tableName = "vibe_projects",
    indices = [
        Index(value = ["updatedAtMs"])
    ]
)
data class VibeProjectEntity(
    @PrimaryKey val projectId: String,
    val name: String,
    val description: String = "",
    val stack: String = "STATIC_WEB",
    val runtimeTier: String = "TIER1_LOCAL",
    val version: Int = 1,
    val activePlanJson: String = "[]",
    val timelineJson: String = "[]",
    val buildSummaryJson: String = "{}",
    val activeTaskId: String? = null,
    val isCompleted: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vibe_file_versions",
    indices = [
        Index(value = ["projectId", "relativePath", "versionNumber"]),
        Index(value = ["projectId", "createdAtMs"])
    ]
)
data class VibeFileVersionEntity(
    @PrimaryKey val versionId: String,
    val projectId: String,
    val relativePath: String,
    val versionNumber: Int,
    val sha256: String,
    val content: String,
    val authorKind: String = "AGENT",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vibe_checkpoints",
    indices = [
        Index(value = ["projectId", "createdAtMs"])
    ]
)
data class VibeCheckpointEntity(
    @PrimaryKey val checkpointId: String,
    val projectId: String,
    val label: String,
    val version: Int,
    val filesChangedCount: Int = 0,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val summary: String = "",
    val filesSnapshotJson: String = "{}",
    val createdAtMs: Long = System.currentTimeMillis()
)

/** The project switcher must not load source files or checkpoint JSON. */
data class VibeProjectRef(val projectId: String, val name: String, val updatedAtMs: Long)

@Dao
interface VibeBuildDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: VibeProjectEntity)

    @Query("SELECT projectId, name, updatedAtMs FROM vibe_projects ORDER BY updatedAtMs DESC")
    suspend fun listProjectRefs(): List<VibeProjectRef>

    @Query("SELECT * FROM vibe_projects ORDER BY updatedAtMs DESC")
    suspend fun listProjects(): List<VibeProjectEntity>

    @Query("SELECT * FROM vibe_projects WHERE projectId = :projectId LIMIT 1")
    suspend fun getProject(projectId: String): VibeProjectEntity?

    @Query("DELETE FROM vibe_projects WHERE projectId = :projectId")
    suspend fun deleteProject(projectId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFileVersion(version: VibeFileVersionEntity)

    @Query("SELECT COALESCE(MAX(versionNumber), 0) FROM vibe_file_versions WHERE projectId = :projectId AND relativePath = :relativePath")
    suspend fun getLatestFileVersionNumber(projectId: String, relativePath: String): Int

    @Query("SELECT * FROM vibe_file_versions WHERE projectId = :projectId AND relativePath = :relativePath ORDER BY versionNumber DESC LIMIT :limit")
    suspend fun getFileVersions(projectId: String, relativePath: String, limit: Int = 20): List<VibeFileVersionEntity>

    @Query("DELETE FROM vibe_file_versions WHERE projectId = :projectId")
    suspend fun deleteFileVersionsForProject(projectId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCheckpoint(checkpoint: VibeCheckpointEntity)

    // Checkpoint JSON can exceed Android's CursorWindow even for a small repository.
    // Always fetch titles separately, then read one requested payload in bounded byte chunks.
    @Query("""SELECT checkpointId, projectId, label, version, filesChangedCount, addedLines,
        removedLines, summary, '{}' AS filesSnapshotJson, createdAtMs
        FROM vibe_checkpoints WHERE projectId = :projectId
        ORDER BY createdAtMs DESC, rowid DESC LIMIT :limit""")
    suspend fun checkpointHeaders(projectId: String, limit: Int = 30): List<VibeCheckpointEntity>

    @Query("""SELECT substr(CAST(filesSnapshotJson AS BLOB), :offset, :count)
        FROM vibe_checkpoints WHERE projectId = :projectId AND checkpointId = :checkpointId""")
    suspend fun checkpointSlice(projectId: String, checkpointId: String, offset: Int, count: Int): ByteArray?

    @Query("DELETE FROM vibe_checkpoints WHERE projectId = :projectId")
    suspend fun deleteCheckpointsForProject(projectId: String)
}

@Database(
    entities = [
        ChatEntity::class,
        MessageEntity::class,
        StudyDeckEntity::class,
        StudyNoteEntity::class,
        CustomToolEntity::class,
        ScheduledTaskEntity::class,
        TaskExecutionHistoryEntity::class,
        IntegrationConnectionEntity::class,
        TaskPermissionRecordEntity::class,
        InstalledPluginEntity::class,
        PluginExecutionLogEntity::class,
        ProjectEntity::class,
        ProjectChatLinkEntity::class,
        ProjectFileEntity::class,
        ProjectMemoryEntity::class,
        SpaceSearchIndexEntity::class,
        SpaceSearchFtsEntity::class,
        UltraProRecordEntity::class,
        SparkTaskEntity::class,
        SparkTaskEventEntity::class,
        SparkTaskArtifactEntity::class,
        VibeProjectEntity::class,
        VibeFileVersionEntity::class,
        VibeCheckpointEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class SparkDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun pluginDao(): PluginDao
    abstract fun projectsDao(): ProjectsDao
    abstract fun spaceSearchDao(): SpaceSearchDao
    abstract fun ultraProDao(): UltraProDao
    abstract fun taskSpineDao(): SparkTaskSpineDao
    abstract fun vibeBuildDao(): VibeBuildDao

    companion object {
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ultra_pro_records` (
                        `recordId` TEXT NOT NULL,
                        `moduleKind` TEXT NOT NULL,
                        `taskId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `sha256Checksum` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`recordId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ultra_pro_records_moduleKind_updatedAt` ON `ultra_pro_records` (`moduleKind`, `updatedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ultra_pro_records_taskId` ON `ultra_pro_records` (`taskId`)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `isPinnedToHome` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `pinnedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `projectStatus` TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `preferencesJson` TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `schemaVersion` INTEGER NOT NULL DEFAULT 2")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_projects_userId_isArchived_lastActivityAt` ON `projects` (`userId`, `isArchived`, `lastActivityAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_projects_userId_isPinnedToHome_pinnedAt` ON `projects` (`userId`, `isPinnedToHome`, `pinnedAt`)"
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ultra_pro_records` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ultra_pro_records_uid_moduleKind_updatedAt` ON `ultra_pro_records` (`uid`, `moduleKind`, `updatedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ultra_pro_records_uid_taskId` ON `ultra_pro_records` (`uid`, `taskId`)"
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `spark_tasks` (
                        `taskId` TEXT NOT NULL,
                        `uid` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `messageId` TEXT,
                        `projectId` TEXT,
                        `type` TEXT NOT NULL,
                        `state` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `activeStageLabel` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `backendTaskId` TEXT,
                        `modelId` TEXT NOT NULL,
                        `reasoningLevel` TEXT NOT NULL,
                        `latestSequence` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `canRetry` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `completedAtMs` INTEGER,
                        PRIMARY KEY(`taskId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_tasks_uid_updatedAtMs` ON `spark_tasks` (`uid`, `updatedAtMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_tasks_uid_conversationId_updatedAtMs` ON `spark_tasks` (`uid`, `conversationId`, `updatedAtMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_tasks_uid_idempotencyKey` ON `spark_tasks` (`uid`, `idempotencyKey`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_tasks_uid_state` ON `spark_tasks` (`uid`, `state`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `spark_task_events` (
                        `eventId` TEXT NOT NULL,
                        `uid` TEXT NOT NULL,
                        `taskId` TEXT NOT NULL,
                        `sequence` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `stageLabel` TEXT NOT NULL,
                        `actor` TEXT NOT NULL,
                        `toolName` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`eventId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_spark_task_events_taskId_sequence` ON `spark_task_events` (`taskId`, `sequence`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_task_events_uid_taskId_sequence` ON `spark_task_events` (`uid`, `taskId`, `sequence`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `spark_task_artifacts` (
                        `artifactId` TEXT NOT NULL,
                        `uid` TEXT NOT NULL,
                        `taskId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `pathOrUrl` TEXT NOT NULL,
                        `sha256Checksum` TEXT NOT NULL,
                        `byteSize` INTEGER NOT NULL,
                        `metadataJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`artifactId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_task_artifacts_uid_taskId_createdAtMs` ON `spark_task_artifacts` (`uid`, `taskId`, `createdAtMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spark_task_artifacts_uid_kind` ON `spark_task_artifacts` (`uid`, `kind`)"
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vibe_projects` (
                        `projectId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `stack` TEXT NOT NULL,
                        `runtimeTier` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `activePlanJson` TEXT NOT NULL,
                        `timelineJson` TEXT NOT NULL,
                        `buildSummaryJson` TEXT NOT NULL,
                        `activeTaskId` TEXT,
                        `isCompleted` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`projectId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vibe_projects_updatedAtMs` ON `vibe_projects` (`updatedAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vibe_file_versions` (
                        `versionId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `versionNumber` INTEGER NOT NULL,
                        `sha256` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `authorKind` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`versionId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vibe_file_versions_projectId_relativePath_versionNumber` ON `vibe_file_versions` (`projectId`, `relativePath`, `versionNumber`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vibe_file_versions_projectId_createdAtMs` ON `vibe_file_versions` (`projectId`, `createdAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vibe_checkpoints` (
                        `checkpointId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `filesChangedCount` INTEGER NOT NULL,
                        `addedLines` INTEGER NOT NULL,
                        `removedLines` INTEGER NOT NULL,
                        `summary` TEXT NOT NULL,
                        `filesSnapshotJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`checkpointId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vibe_checkpoints_projectId_createdAtMs` ON `vibe_checkpoints` (`projectId`, `createdAtMs`)"
                )
            }
        }

        @Volatile
        private var INSTANCE: SparkDatabase? = null

        @Volatile
        private var TEST_INSTANCE: SparkDatabase? = null

        fun setTestInstance(db: SparkDatabase?) {
            TEST_INSTANCE = db
        }

        fun getInstance(context: Context): SparkDatabase {
            TEST_INSTANCE?.let { return it }
            return INSTANCE ?: synchronized(this) {
                TEST_INSTANCE ?: INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SparkDatabase::class.java,
                    "spark_offline_chats.db"
                )
                    .addMigrations(MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
