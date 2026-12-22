package com.example.data.projects

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.local.ProjectChatLinkEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.SparkDatabase
import com.example.data.memory.SparkMemory
import com.example.data.memory.SparkMemoryEngine
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

data class ProjectChatSummary(
    val chatId: String,
    val projectId: String,
    val title: String,
    val previewSnippet: String,
    val messageCount: Int,
    val isArchived: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

sealed class ProjectFileUploadResult {
    data class Success(val file: ProjectFileEntity) : ProjectFileUploadResult()
    data class Error(val message: String) : ProjectFileUploadResult()
}

object ProjectsWorkspaceEngine :
    ProjectChatRepository,
    ProjectKnowledgeRepository,
    ProjectInstructionRepository,
    ProjectMemoryRepository {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val MAX_FILE_SIZE_BYTES = 20L * 1024L * 1024L // 20 MB

    /**
     * Test-only hook for deterministic multi-user isolation tests in JVM/Robolectric.
     * Production builds keep this null and always resolve FirebaseAuth UID.
     */
    @Volatile
    internal var testUserIdOverride: String? = null

    private val SUPPORTED_EXTENSIONS = setOf(
        "pdf", "txt", "md", "markdown", "csv", "tsv", "docx",
        "json", "xml", "yaml", "yml", "html", "kt", "java", "py", "js", "ts",
        "png", "jpg", "jpeg", "webp"
    )

    fun currentUserId(): String {
        testUserIdOverride?.takeIf { it.isNotBlank() }?.let { return it }
        return try {
            FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() } ?: "local_spark_user"
        } catch (_: Exception) {
            "local_spark_user"
        }
    }

    fun observeActiveProjects(context: Context): Flow<List<ProjectEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeActiveProjectsForUser(currentUserId())
    }

    fun observeArchivedProjects(context: Context): Flow<List<ProjectEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeArchivedProjectsForUser(currentUserId())
    }

    fun observeProjects(
        context: Context,
        archived: Boolean,
        sortOrder: SparkProjectSortOrder = SparkProjectSortOrder.RECENTLY_UPDATED
    ): Flow<List<ProjectEntity>> {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val uid = currentUserId()
        return when {
            !archived && sortOrder == SparkProjectSortOrder.RECENTLY_UPDATED -> dao.observeActiveProjectsForUser(uid)
            !archived && sortOrder == SparkProjectSortOrder.NAME_ASC -> dao.observeActiveProjectsByNameForUser(uid)
            archived && sortOrder == SparkProjectSortOrder.RECENTLY_UPDATED -> dao.observeArchivedProjectsForUser(uid)
            else -> dao.observeArchivedProjectsByNameForUser(uid)
        }
    }

    fun observePinnedHomeProjects(context: Context): Flow<List<ProjectEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observePinnedHomeProjectsForUser(currentUserId())
    }

    suspend fun getPinnedHomeProjectsOnce(context: Context): List<ProjectEntity> = withContext(Dispatchers.IO) {
        SparkDatabase.getInstance(context).projectsDao().getPinnedHomeProjectsForUserOnce(currentUserId())
    }

    suspend fun searchProjects(
        context: Context,
        query: String,
        archived: Boolean,
        sortOrder: SparkProjectSortOrder = SparkProjectSortOrder.RECENTLY_UPDATED
    ): List<ProjectEntity> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val uid = currentUserId()
        if (cleanQuery.isEmpty()) {
            val all = dao.getAllProjectsForUserOnce(uid).filter { it.isArchived == archived }
            return@withContext when (sortOrder) {
                SparkProjectSortOrder.RECENTLY_UPDATED -> all.sortedWith(
                    compareByDescending<ProjectEntity> { it.lastActivityAt }.thenByDescending { it.updatedAt }
                )
                SparkProjectSortOrder.NAME_ASC -> all.sortedBy { it.name.lowercase(Locale.ROOT) }
            }
        }
        when (sortOrder) {
            SparkProjectSortOrder.RECENTLY_UPDATED -> dao.searchProjectsByRecent(uid, archived, cleanQuery)
            SparkProjectSortOrder.NAME_ASC -> dao.searchProjectsByName(uid, archived, cleanQuery)
        }
    }

    fun observeAllProjects(context: Context): Flow<List<ProjectEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeAllProjectsForUser(currentUserId())
    }

    fun observeProjectById(context: Context, projectId: String): Flow<ProjectEntity?> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeProjectByIdForUser(projectId, currentUserId())
    }

    fun observeProjectFiles(context: Context, projectId: String): Flow<List<ProjectFileEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeFilesForProject(projectId, currentUserId())
    }

    fun observeProjectMemories(context: Context, projectId: String): Flow<List<ProjectMemoryEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeMemoryForProject(projectId, currentUserId())
    }

    // Extensible interface implementations for Phase 3.2+
    override fun observeChats(context: Context, projectId: String): Flow<List<ProjectChatSummary>> =
        observeProjectChats(context, projectId)

    override suspend fun linkChat(
        context: Context,
        projectId: String,
        chatId: String,
        titleSnapshot: String,
        lastMessagePreview: String
    ) = linkChatToProject(context, projectId, chatId, titleSnapshot, lastMessagePreview)

    override suspend fun archiveChat(context: Context, projectId: String, chatId: String) =
        archiveProjectChat(context, projectId, chatId)

    override suspend fun deleteChat(context: Context, projectId: String, chatId: String) =
        deleteProjectChat(context, projectId, chatId)

    override fun observeFiles(context: Context, projectId: String): Flow<List<ProjectFileEntity>> =
        observeProjectFiles(context, projectId)

    override suspend fun deleteFile(context: Context, projectId: String, fileId: String) =
        deleteProjectFile(context, projectId, fileId)

    override suspend fun getInstructions(context: Context, projectId: String): String =
        getProjectByIdOnce(context, projectId)?.instructions.orEmpty()

    override suspend fun saveInstructions(
        context: Context,
        projectId: String,
        instructions: String
    ): Result<Unit> {
        val updated = updateProjectInstructions(context, projectId, instructions)
        return if (updated) Result.success(Unit) else Result.failure(IllegalStateException("Project not found or access denied"))
    }

    override fun observeMemories(context: Context, projectId: String): Flow<List<ProjectMemoryEntity>> =
        observeProjectMemories(context, projectId)

    override suspend fun clearProjectMemory(context: Context, projectId: String): Result<Unit> =
        runCatching {
            val uid = currentUserId()
            val dao = SparkDatabase.getInstance(context).projectsDao()
            dao.getProjectByIdForUser(projectId, uid)
                ?: throw SecurityException("Project not found or owned by another user")
            clearAllProjectMemory(context, projectId)
        }

    fun observeProjectChatLinks(context: Context): Flow<List<ProjectChatLinkEntity>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeAllProjectChatLinksForUser(currentUserId())
    }

    fun observeProjectChats(context: Context, projectId: String): Flow<List<ProjectChatSummary>> {
        val db = SparkDatabase.getInstance(context)
        return db.projectsDao().observeActiveChatsForProject(projectId, currentUserId()).map { links ->
            links.filter { !it.isArchived }.map { link ->
                ProjectChatSummary(
                    chatId = link.id,
                    projectId = link.projectId,
                    title = link.title.ifBlank { "Project Conversation" },
                    previewSnippet = link.preview.ifBlank { "Tap to continue conversation" },
                    messageCount = link.messageCount,
                    isArchived = link.isArchived,
                    createdAt = link.createdAt,
                    updatedAt = link.updatedAt
                )
            }.sortedByDescending { it.updatedAt }
        }
    }

    suspend fun getProjectByIdOnce(context: Context, projectId: String): ProjectEntity? = withContext(Dispatchers.IO) {
        SparkDatabase.getInstance(context).projectsDao().getProjectByIdForUser(projectId, currentUserId())
    }

    suspend fun getProjectForChatOnce(context: Context, chatId: String): ProjectEntity? = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val link = dao.getProjectChatLinkByChatId(chatId) ?: return@withContext null
        if (link.userId != uid) return@withContext null
        dao.getProjectByIdForUser(link.projectId, uid)
    }

    suspend fun createProject(
        context: Context,
        name: String,
        description: String,
        instructions: String = "",
        iconName: String = "folder"
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        val nameErr = SparkProjectValidation.validateName(name)
        if (nameErr != null) {
            return@withContext Result.failure(IllegalArgumentException(nameErr))
        }
        val descErr = SparkProjectValidation.validateDescription(description)
        if (descErr != null) {
            return@withContext Result.failure(IllegalArgumentException(descErr))
        }
        val cleanName = name.trim()
        val cleanDesc = description.trim()
        val cleanIcon = SparkProjectIconCatalog.sanitizeId(iconName)
        val uid = currentUserId()
        val now = System.currentTimeMillis()
        val project = ProjectEntity(
            id = "proj_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            userId = uid,
            name = cleanName,
            description = cleanDesc,
            iconName = cleanIcon,
            instructions = instructions.trim(),
            useAccountMemory = true,
            isPrivate = true,
            isArchived = false,
            archivedAt = 0L,
            createdAt = now,
            updatedAt = now,
            lastActivityAt = now,
            chatCount = 0,
            syncState = "pending",
            isPinnedToHome = false,
            pinnedAt = 0L,
            projectStatus = SparkProjectStatus.ACTIVE.storageKey,
            preferencesJson = "{}",
            schemaVersion = SparkProjectValidation.CURRENT_SCHEMA_VERSION
        )
        return@withContext runCatching {
            val dao = SparkDatabase.getInstance(context).projectsDao()
            dao.upsertProject(project)
            syncProjectToCloudAsync(context.applicationContext, project)
            project
        }
    }

    suspend fun updateProjectDetails(
        context: Context,
        projectId: String,
        name: String,
        description: String,
        iconName: String,
        status: SparkProjectStatus? = null
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        val nameErr = SparkProjectValidation.validateName(name)
        if (nameErr != null) {
            return@withContext Result.failure(IllegalArgumentException(nameErr))
        }
        val descErr = SparkProjectValidation.validateDescription(description)
        if (descErr != null) {
            return@withContext Result.failure(IllegalArgumentException(descErr))
        }
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid)
            ?: return@withContext Result.failure(SecurityException("Project not found or you do not have access."))
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            name = name.trim(),
            description = description.trim(),
            iconName = SparkProjectIconCatalog.sanitizeId(iconName),
            projectStatus = status?.storageKey ?: existing.projectStatus,
            updatedAt = now,
            lastActivityAt = now,
            syncState = "pending"
        )
        return@withContext runCatching {
            dao.upsertProject(updated)
            syncProjectToCloudAsync(context.applicationContext, updated)
            updated
        }
    }

    suspend fun updateProjectStatus(
        context: Context,
        projectId: String,
        status: SparkProjectStatus
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid)
            ?: return@withContext Result.failure(SecurityException("Project not found or access denied."))
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            projectStatus = status.storageKey,
            updatedAt = now,
            lastActivityAt = now,
            syncState = "pending"
        )
        return@withContext runCatching {
            dao.upsertProject(updated)
            syncProjectToCloudAsync(context.applicationContext, updated)
            updated
        }
    }

    suspend fun setProjectPinnedToHome(
        context: Context,
        projectId: String,
        pinned: Boolean
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid)
            ?: return@withContext Result.failure(SecurityException("Project not found or access denied."))
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            isPinnedToHome = pinned,
            pinnedAt = if (pinned) now else 0L,
            updatedAt = now,
            syncState = "pending"
        )
        return@withContext runCatching {
            dao.upsertProject(updated)
            syncProjectToCloudAsync(context.applicationContext, updated)
            updated
        }
    }

    suspend fun renameProject(context: Context, projectId: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        if (SparkProjectValidation.validateName(newName) != null) return@withContext false
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false
        val now = System.currentTimeMillis()
        val updated = existing.copy(name = newName.trim(), updatedAt = now, lastActivityAt = now, syncState = "pending")
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
        true
    }

    suspend fun updateProjectDescription(context: Context, projectId: String, newDescription: String): Boolean = withContext(Dispatchers.IO) {
        if (SparkProjectValidation.validateDescription(newDescription) != null) return@withContext false
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false
        val now = System.currentTimeMillis()
        val updated = existing.copy(description = newDescription.trim(), updatedAt = now, lastActivityAt = now, syncState = "pending")
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
        true
    }

    suspend fun updateProjectInstructions(context: Context, projectId: String, instructions: String): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false
        val now = System.currentTimeMillis()
        val updated = existing.copy(instructions = instructions.trim(), updatedAt = now, lastActivityAt = now, syncState = "pending")
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
        true
    }

    suspend fun updateProjectUseAccountMemory(context: Context, projectId: String, useAccountMemory: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false
        val now = System.currentTimeMillis()
        val updated = existing.copy(useAccountMemory = useAccountMemory, updatedAt = now, syncState = "pending")
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
        true
    }

    suspend fun setProjectArchived(context: Context, projectId: String, archived: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            isArchived = archived,
            archivedAt = if (archived) now else 0L,
            updatedAt = now,
            syncState = "pending"
        )
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
        true
    }

    suspend fun deleteProjectCompletely(context: Context, projectId: String): Boolean = withContext(Dispatchers.IO) {
        val db = SparkDatabase.getInstance(context)
        val dao = db.projectsDao()
        val uid = currentUserId()
        // Strict ownership validation before touching any project or linked data
        dao.getProjectByIdForUser(projectId, uid) ?: return@withContext false

        val files = dao.getFilesForProjectOnce(projectId, uid)
        files.forEach { fileEntity ->
            runCatching {
                if (fileEntity.storagePath.isNotBlank()) {
                    File(fileEntity.storagePath).delete()
                }
            }
        }
        runCatching {
            File(context.filesDir, "project_files/$projectId").deleteRecursively()
        }
        // Only deletes chats explicitly linked to THIS project — unrelated normal chats are untouched
        val chatLinks = dao.getChatsForProjectOnce(projectId, uid)
        chatLinks.forEach { link ->
            runCatching {
                db.chatDao().deleteMessagesForChat(link.id)
                db.chatDao().deleteChatPermanently(link.id)
            }
        }
        dao.deleteAllFilesForProject(projectId)
        dao.clearAllMemoryForProject(projectId, uid)
        dao.deleteAllChatLinksForProject(projectId)
        dao.deleteProjectById(projectId, uid)
        deleteProjectFromCloudAsync(context.applicationContext, projectId)
        true
    }

    suspend fun linkChatToProject(
        context: Context,
        projectId: String,
        chatId: String,
        titleSnapshot: String = "New Conversation",
        lastMessagePreview: String = ""
    ) = withContext(Dispatchers.IO) {
        val db = SparkDatabase.getInstance(context)
        val dao = db.projectsDao()
        val now = System.currentTimeMillis()
        val existingLink = dao.getProjectChatLinkByChatId(chatId)
        val link = if (existingLink != null) {
            existingLink.copy(
                projectId = projectId,
                title = titleSnapshot.ifBlank { existingLink.title },
                preview = lastMessagePreview.ifBlank { existingLink.preview },
                updatedAt = now
            )
        } else {
            ProjectChatLinkEntity(
                id = chatId,
                projectId = projectId,
                userId = currentUserId(),
                title = titleSnapshot,
                preview = lastMessagePreview,
                messageCount = 0,
                isArchived = false,
                archivedAt = 0L,
                createdAt = now,
                updatedAt = now
            )
        }
        dao.upsertProjectChatLink(link)
        refreshProjectCounters(context, projectId)
    }

    suspend fun recordProjectChatActivity(
        context: Context,
        projectId: String,
        chatId: String,
        titleSnapshot: String,
        lastMessagePreview: String,
        incrementMessagesBy: Int = 1
    ) = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val now = System.currentTimeMillis()
        val existing = dao.getProjectChatLinkByChatId(chatId)
        val updatedLink = if (existing != null) {
            existing.copy(
                projectId = projectId,
                title = titleSnapshot.ifBlank { existing.title },
                preview = lastMessagePreview.take(180),
                messageCount = (existing.messageCount + incrementMessagesBy).coerceAtLeast(1),
                updatedAt = now
            )
        } else {
            ProjectChatLinkEntity(
                id = chatId,
                projectId = projectId,
                userId = currentUserId(),
                title = titleSnapshot.ifBlank { "Project Conversation" },
                preview = lastMessagePreview.take(180),
                messageCount = incrementMessagesBy.coerceAtLeast(1),
                isArchived = false,
                archivedAt = 0L,
                createdAt = now,
                updatedAt = now
            )
        }
        dao.upsertProjectChatLink(updatedLink)
        refreshProjectCounters(context, projectId)
    }

    suspend fun archiveProjectChat(context: Context, projectId: String, chatId: String) = withContext(Dispatchers.IO) {
        val db = SparkDatabase.getInstance(context)
        val dao = db.projectsDao()
        val existing = dao.getProjectChatLinkByChatId(chatId)
        val now = System.currentTimeMillis()
        if (existing != null) {
            dao.upsertProjectChatLink(existing.copy(isArchived = true, archivedAt = now, updatedAt = now))
        }
        refreshProjectCounters(context, projectId)
    }

    suspend fun deleteProjectChat(context: Context, projectId: String, chatId: String) = withContext(Dispatchers.IO) {
        val db = SparkDatabase.getInstance(context)
        db.projectsDao().deleteProjectChatLink(chatId)
        db.chatDao().deleteMessagesForChat(chatId)
        db.chatDao().deleteChatPermanently(chatId)
        refreshProjectCounters(context, projectId)
    }

    private suspend fun refreshProjectCounters(context: Context, projectId: String) {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val uid = currentUserId()
        val project = dao.getProjectByIdForUser(projectId, uid) ?: return
        val links = dao.getChatsForProjectOnce(projectId, uid).filter { !it.isArchived }
        val now = System.currentTimeMillis()
        val updated = project.copy(
            chatCount = links.size,
            lastActivityAt = now,
            updatedAt = now
        )
        dao.upsertProject(updated)
        syncProjectToCloudAsync(context.applicationContext, updated)
    }

    // =========================================================================
    // PROJECT FILES — UPLOAD, VALIDATION, REAL EXTRACTION, PREVIEW, DELETE
    // =========================================================================

    suspend fun uploadAndExtractProjectFile(
        context: Context,
        projectId: String,
        uri: Uri
    ): ProjectFileUploadResult = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        var incomplete: File? = null
        try {
            if (uri.scheme != "content" || dao.getProjectByIdForUser(projectId, uid)?.isArchived != false)
                return@withContext ProjectFileUploadResult.Error("Select an active project in your account.")
            val resolver = context.contentResolver
            var displayName = "document.txt"
            var fileSize = 0L

            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) {
                        displayName = cursor.getString(nameIndex) ?: displayName
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        fileSize = cursor.getLong(sizeIndex)
                    }
                }
            }

            if (fileSize > MAX_FILE_SIZE_BYTES) {
                return@withContext ProjectFileUploadResult.Error(
                    "File '$displayName' exceeds the 20 MB limit."
                )
            }

            val mimeType = resolver.getType(uri) ?: guessMimeType(displayName)
            val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val isSupported = extension in SUPPORTED_EXTENSIONS ||
                mimeType.startsWith("text/") ||
                mimeType.startsWith("image/") ||
                mimeType.contains("pdf") ||
                mimeType.contains("word") ||
                mimeType.contains("csv") ||
                mimeType.contains("json")

            if (!isSupported) {
                return@withContext ProjectFileUploadResult.Error(
                    "Unsupported file format (.$extension). Supported: PDF, TXT, DOCX, MD, CSV, JSON, Images."
                )
            }

            val fileId = "pfile_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val safeFileName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val root = File(context.filesDir, "project_files").canonicalFile
            val destDir = File(root, projectId).canonicalFile
            require(destDir.parentFile == root)
            destDir.mkdirs()
            val destFile = File(destDir, "${fileId}_${safeFileName.takeLast(128)}")
            incomplete = destFile

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(32768)
                    var copied = 0L
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        copied += size
                        if (copied > MAX_FILE_SIZE_BYTES)
                            return@withContext ProjectFileUploadResult.Error("File exceeds the 20 MB limit.")
                        output.write(buffer, 0, size)
                    }
                }
            } ?: return@withContext ProjectFileUploadResult.Error("Unable to read selected file.")

            val actualSize = destFile.length()
            if (actualSize <= 0L) {
                destFile.delete()
                return@withContext ProjectFileUploadResult.Error("Selected file is empty.")
            }
            if (actualSize > MAX_FILE_SIZE_BYTES) {
                destFile.delete()
                return@withContext ProjectFileUploadResult.Error("File exceeds the 20 MB limit.")
            }

            val (extractedText, pageOrWordCount, status) = extractContentFromFile(
                file = destFile,
                fileName = displayName,
                extension = extension,
                mimeType = mimeType
            )

            val now = System.currentTimeMillis()
            val entity = ProjectFileEntity(
                id = fileId,
                projectId = projectId,
                userId = uid,
                fileName = displayName,
                storagePath = destFile.absolutePath,
                mimeType = mimeType,
                fileSize = actualSize,
                pageCount = pageOrWordCount.coerceAtLeast(1),
                extractionStatus = status,
                extractedText = extractedText,
                createdAt = now
            )

            if (currentUserId() != uid || dao.getProjectByIdForUser(projectId, uid)?.isArchived != false)
                return@withContext ProjectFileUploadResult.Error("Project or account changed. Choose the file again.")
            dao.upsertProjectFile(entity)
            incomplete = null
            runCatching {
            com.example.data.space.SpaceSearchEngine.indexProjectFileAsync(
                context = context,
                uid = entity.userId,
                fileId = entity.id,
                projectId = entity.projectId,
                fileName = entity.fileName,
                extractedText = entity.extractedText,
                updatedAt = entity.createdAt
            )
            refreshProjectCounters(context, projectId)
            com.example.data.notifications.SparkNotificationCenter.dispatch(
                context = context,
                category = com.example.data.notifications.SparkNotificationCategory.PROJECTS,
                eventKey = "project_file_$fileId",
                title = "Project file ready",
                body = "$displayName was saved on this device.",
                deepLinkUri = "spark://projects/open?id=${android.net.Uri.encode(projectId)}",
                extraActionLabel = "Open project"
            )
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            ProjectFileUploadResult.Success(entity)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) {
            ProjectFileUploadResult.Error("Could not import this document. Check file access and retry.")
        } finally { incomplete?.delete() }
    }

    suspend fun deleteProjectFile(context: Context, projectId: String, fileId: String) = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val uid = currentUserId()
        val existing = dao.getProjectFileById(fileId) ?: return@withContext
        if (existing.userId != uid || existing.projectId != projectId ||
            dao.getProjectByIdForUser(projectId, uid) == null) return@withContext
        val root = File(context.filesDir, "project_files").canonicalFile
        val folder = File(root, projectId).canonicalFile
        val path = File(existing.storagePath).canonicalFile
        if (folder.parentFile == root && path.parentFile == folder && path.name.startsWith("${fileId}_")) {
            check(!path.exists() || path.delete())
        }
        dao.deleteProjectFileById(fileId, uid)
        com.example.data.space.SpaceSearchEngine.removeByKeyAsync(context, uid, "file:$fileId")
        refreshProjectCounters(context, projectId)
    }

    private fun extractContentFromFile(
        file: File,
        fileName: String,
        extension: String,
        mimeType: String
    ): Triple<String, Int, String> {
        return try {
            when {
                extension == "pdf" || mimeType.contains("pdf") -> extractPdfInfoAndText(file, fileName)
                extension == "docx" || mimeType.contains("officedocument.wordprocessingml") -> extractDocxText(file)
                extension in setOf("png", "jpg", "jpeg", "webp") || mimeType.startsWith("image/") -> extractImageMetadata(file, fileName)
                else -> {
                    val raw = file.bufferedReader(Charsets.UTF_8).use { reader ->
                        val chars = CharArray(80_000)
                        var end = 0
                        while (end < chars.size) {
                            val n = reader.read(chars, end, chars.size - end)
                            if (n < 1) break
                            end += n
                        }
                        String(chars, 0, end)
                    }
                    val cleaned = raw.trim().take(80_000)
                    val words = cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
                    Triple(
                        cleaned.ifBlank { "File '$fileName' uploaded (no text characters found)." },
                        words,
                        "EXTRACTED"
                    )
                }
            }
        } catch (e: Exception) {
            Triple(
                "", 1, "FAILED"
            )
        }
    }

    private fun extractPdfInfoAndText(file: File, fileName: String): Triple<String, Int, String> {
        var pageCount = 0
        var pageDimensionsSummary = ""
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount
                    if (pageCount > 0) {
                        renderer.openPage(0).use { firstPage ->
                            pageDimensionsSummary = "${firstPage.width}x${firstPage.height} pt"
                        }
                    }
                }
            }
        }

        val rawBytes = file.readBytes()
        val latinContent = String(rawBytes, Charsets.ISO_8859_1)
        val extractedLiterals = StringBuilder()

        val btEtRegex = Regex("BT([\\s\\S]*?)ET")
        val parenRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")
        btEtRegex.findAll(latinContent).take(500).forEach { block ->
            val segment = block.groupValues[1]
            parenRegex.findAll(segment).forEach { match ->
                val rawToken = match.groupValues[1]
                    .replace("\\n", "\n")
                    .replace("\\r", " ")
                    .replace("\\t", " ")
                    .replace("\\(", "(")
                    .replace("\\)", ")")
                    .replace("\\\\", "\\")
                val printable = rawToken.filter { it.code in 32..126 || it == '\n' }
                if (printable.length >= 2) {
                    extractedLiterals.append(printable).append(' ')
                }
            }
        }

        val cleanedText = extractedLiterals.toString()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(65_000)

        return if (cleanedText.length >= 24) {
            val words = cleanedText.split(Regex("\\s+")).count { it.isNotBlank() }
            Triple(
                "PDF Document: $fileName ($pageCount pages, $pageDimensionsSummary)\n\n$cleanedText",
                if (pageCount > 0) pageCount else words,
                "EXTRACTED"
            )
        } else {
            Triple(
                "PDF Document: $fileName ($pageCount pages${if (pageDimensionsSummary.isNotBlank()) ", $pageDimensionsSummary" else ""}, ${formatFileSize(file.length())}). Indexed in project workspace.",
                pageCount.coerceAtLeast(1),
                "EXTRACTED"
            )
        }
    }

    private fun extractDocxText(file: File): Triple<String, Int, String> {
        val sb = StringBuilder()
        java.util.zip.ZipFile(file).use { zip ->
            val document = requireNotNull(zip.getEntry("word/document.xml"))
            require(document.size in 1..4_194_304)
            zip.getInputStream(document).use { sb.append(parseDocxXmlStream(it)) }
        }
        val text = sb.toString().trim().take(80_000)
        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
        return Triple(
            text.ifBlank { "DOCX Document: ${file.name} (${formatFileSize(file.length())})" },
            wordCount.coerceAtLeast(1),
            "EXTRACTED"
        )
    }

    private fun parseDocxXmlStream(inputStream: InputStream): String {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(inputStream, "UTF-8")
        val sb = StringBuilder()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && sb.length < 80_000) {
            if (eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "t" -> {
                        val content = parser.nextText()
                        if (content.isNotEmpty()) sb.append(content)
                    }
                    "p" -> if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                    "tab" -> sb.append("\t")
                    "br" -> sb.append("\n")
                }
            }
            eventType = parser.next()
        }
        return sb.toString()
    }

    private fun extractImageMetadata(file: File, fileName: String): Triple<String, Int, String> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        val width = options.outWidth.coerceAtLeast(0)
        val height = options.outHeight.coerceAtLeast(0)
        val mime = options.outMimeType ?: "image/*"
        val desc = "Image Asset: $fileName (${width}x${height}px, $mime, ${formatFileSize(file.length())}) attached to Project Context."
        return Triple(desc, 1, "IMAGE_READY")
    }

    private fun guessMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "text/plain"
        }
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    // =========================================================================
    // PROJECT MEMORY — CRUD + AUTOMATIC EXTRACTION FROM PROJECT CHATS
    // =========================================================================

    suspend fun addProjectMemory(
        context: Context,
        projectId: String,
        title: String,
        content: String,
        category: String = "Decision",
        sourceChatId: String? = null,
        isAutoExtracted: Boolean = false
    ): ProjectMemoryEntity? = withContext(Dispatchers.IO) {
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) return@withContext null
        val cleanTitle = title.trim()
        val combinedContent = if (cleanTitle.isNotBlank() && !cleanContent.startsWith(cleanTitle, ignoreCase = true)) {
            "$cleanTitle: $cleanContent"
        } else {
            cleanContent
        }
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getMemoryForProjectOnce(projectId, uid)
        val normalizedNew = combinedContent.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val duplicate = existing.firstOrNull {
            it.memoryContent.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") == normalizedNew
        }
        val now = System.currentTimeMillis()
        if (duplicate != null) {
            val updated = duplicate.copy(
                memoryCategory = category,
                updatedAt = now
            )
            dao.upsertProjectMemory(updated)
            return@withContext updated
        }

        val entity = ProjectMemoryEntity(
            id = "pmem_${UUID.randomUUID().toString().replace("-", "").take(14)}",
            projectId = projectId,
            userId = uid,
            memoryContent = combinedContent,
            memoryCategory = category,
            sourceReference = if (isAutoExtracted) "Auto (${sourceChatId ?: "Chat"})" else "Manual",
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProjectMemory(entity)
        refreshProjectCounters(context, projectId)
        entity
    }

    suspend fun updateProjectMemoryItem(
        context: Context,
        projectId: String,
        memoryId: String,
        newTitle: String,
        newContent: String,
        newCategory: String
    ) = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val existing = dao.getMemoryForProjectOnce(projectId, uid).firstOrNull { it.id == memoryId } ?: return@withContext
        val cleanTitle = newTitle.trim()
        val cleanContent = newContent.trim().ifBlank { existing.memoryContent }
        val combined = if (cleanTitle.isNotBlank() && !cleanContent.startsWith(cleanTitle, ignoreCase = true)) {
            "$cleanTitle: $cleanContent"
        } else {
            cleanContent
        }
        val updated = existing.copy(
            memoryContent = combined,
            memoryCategory = newCategory.ifBlank { existing.memoryCategory },
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertProjectMemory(updated)
        refreshProjectCounters(context, projectId)
    }

    suspend fun deleteProjectMemoryItem(context: Context, projectId: String, memoryId: String) = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        dao.deleteProjectMemoryById(memoryId, currentUserId())
        refreshProjectCounters(context, projectId)
    }

    suspend fun clearAllProjectMemory(context: Context, projectId: String) = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).projectsDao()
        dao.clearAllMemoryForProject(projectId, currentUserId())
        refreshProjectCounters(context, projectId)
    }

    suspend fun getPermittedAccountMemories(context: Context): List<SparkMemory> = withContext(Dispatchers.IO) {
        SparkMemoryEngine.memories.value.filter { it.isActive }
    }

    /**
     * Automatically extracts project-scoped decisions, goals, constraints, and technical specs
     * from a meaningful project conversation turn without polluting global account memory.
     */
    suspend fun extractAndSaveProjectMemoryFromTurn(
        context: Context,
        projectId: String,
        chatId: String,
        userPrompt: String,
        aiResponse: String
    ) = withContext(Dispatchers.IO) {
        val cleanPrompt = userPrompt.trim()
        if (cleanPrompt.length < 18) return@withContext

        val lower = cleanPrompt.lowercase(Locale.ROOT)
        val candidateInsights = mutableListOf<Triple<String, String, String>>() // title, content, category

        val goalIndicators = listOf(
            "our goal is", "project goal", "we are building", "we're building",
            "we want to build", "target audience is", "the objective is", "milestone:",
            "remember for this project", "in this project we"
        )
        val decisionIndicators = listOf(
            "we decided", "let's use", "we will use", "tech stack is",
            "architecture is", "deadline is", "requirement:", "must use",
            "always use", "never use", "prefer using"
        )

        val sentences = cleanPrompt.split(Regex("[.\\n!?]+")).map { it.trim() }.filter { it.length in 15..260 }
        for (sentence in sentences) {
            val sLower = sentence.lowercase(Locale.ROOT)
            when {
                goalIndicators.any { sLower.contains(it) } -> {
                    candidateInsights.add(
                        Triple(
                            "Project Goal",
                            sentence,
                            "Goal"
                        )
                    )
                }
                decisionIndicators.any { sLower.contains(it) } -> {
                    candidateInsights.add(
                        Triple(
                            "Project Decision",
                            sentence,
                            "Decision"
                        )
                    )
                }
            }
        }

        if (candidateInsights.isEmpty() && (lower.startsWith("remember that") || lower.startsWith("note that"))) {
            val fact = cleanPrompt.removePrefix("remember that").removePrefix("Remember that")
                .removePrefix("note that").removePrefix("Note that").trim()
            if (fact.length >= 12) {
                candidateInsights.add(Triple("Project Note", fact, "Technical"))
            }
        }

        candidateInsights.take(2).forEach { (title, content, category) ->
            addProjectMemory(
                context = context,
                projectId = projectId,
                title = title,
                content = content,
                category = category,
                sourceChatId = chatId,
                isAutoExtracted = true
            )
        }
    }

    // =========================================================================
    // PROJECT-AWARE AI CONTEXT ENGINE (PRIORITY ORDER ASSEMBLY)
    // =========================================================================

    suspend fun buildProjectContextBlock(
        context: Context,
        project: ProjectEntity,
        userQuery: String
    ): String = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val memories = dao.getMemoryForProjectOnce(project.id, uid)
        val files = dao.getFilesForProjectOnce(project.id, uid)

        val queryTokens = userQuery.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()

        val sb = StringBuilder()
        sb.appendLine("\n\n[SPARK AI DEDICATED PROJECT WORKSPACE]")
        sb.appendLine("Active Project Name: ${project.name}")
        if (project.description.isNotBlank()) {
            sb.appendLine("Project Objective / Description: ${project.description}")
        }
        sb.appendLine("Account Memory Sharing: ${if (project.useAccountMemory) "ENABLED" else "DISABLED (Strictly isolated to this project)"}")

        // Priority 3: Custom Instructions
        if (project.instructions.isNotBlank()) {
            sb.appendLine("\n[PROJECT CUSTOM INSTRUCTIONS — FOLLOW STRICTLY]")
            sb.appendLine(project.instructions.trim())
        }

        // Priority 4: Relevant Project Memory
        if (memories.isNotEmpty()) {
            val rankedMemories = memories.sortedByDescending { mem ->
                val text = mem.memoryContent.lowercase(Locale.ROOT)
                val overlap = queryTokens.count { token -> text.contains(token) }
                overlap * 1000L + (mem.updatedAt / 100000L)
            }.take(15)

            sb.appendLine("\n[PROJECT MEMORY (${rankedMemories.size} SAVED ITEMS)]")
            rankedMemories.forEach { mem ->
                sb.appendLine("- [${mem.memoryCategory}] ${mem.memoryContent}")
            }
        }

        // Priority 5: Relevant Uploaded Project Files
        if (files.isNotEmpty()) {
            sb.appendLine("\n[PROJECT CONTEXT FILES (${files.size} UPLOADED)]")
            files.forEach { file ->
                val ext = file.fileName.substringAfterLast('.', "txt").uppercase(Locale.ROOT)
                sb.appendLine("• File: ${file.fileName} ($ext, ${formatFileSize(file.fileSize)})")
                if (file.extractedText.isNotBlank()) {
                    val relevantExcerpt = selectRelevantFileExcerpt(file.extractedText, queryTokens, maxChars = 4200)
                    sb.appendLine("  Extracted Content:")
                    sb.appendLine("  \"\"\"")
                    sb.appendLine(relevantExcerpt)
                    sb.appendLine("  \"\"\"")
                }
            }
        }

        sb.appendLine("[END OF PROJECT WORKSPACE CONTEXT]\n")
        sb.toString()
    }

    private fun selectRelevantFileExcerpt(
        fullText: String,
        queryTokens: Set<String>,
        maxChars: Int
    ): String {
        if (fullText.length <= maxChars || queryTokens.isEmpty()) {
            return fullText.take(maxChars)
        }
        val paragraphs = fullText.split(Regex("\\n\\s*\\n|\\n"))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (paragraphs.size <= 3) {
            return fullText.take(maxChars)
        }

        val scored = paragraphs.mapIndexed { idx, para ->
            val lower = para.lowercase(Locale.ROOT)
            val hits = queryTokens.count { lower.contains(it) }
            Triple(idx, hits, para)
        }.sortedWith(compareByDescending<Triple<Int, Int, String>> { it.second }.thenBy { it.first })

        val builder = StringBuilder()
        for ((_, _, para) in scored) {
            if (builder.length + para.length + 2 > maxChars) break
            if (builder.isNotEmpty()) builder.append("\n")
            builder.append(para)
        }
        return if (builder.isNotEmpty()) builder.toString() else fullText.take(maxChars)
    }

    // =========================================================================
    // PROJECT EXPORT (MARKDOWN REPORT)
    // =========================================================================

    suspend fun exportProjectWorkspaceMarkdown(context: Context, projectId: String): String = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val dao = SparkDatabase.getInstance(context).projectsDao()
        val project = dao.getProjectByIdForUser(projectId, uid) ?: return@withContext ""
        val files = dao.getFilesForProjectOnce(projectId, uid)
        val memories = dao.getMemoryForProjectOnce(projectId, uid)
        val links = dao.getChatsForProjectOnce(projectId, uid)
        val sdf = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US)

        buildString {
            appendLine("# ${project.name}")
            appendLine()
            if (project.description.isNotBlank()) {
                appendLine("> ${project.description}")
                appendLine()
            }
            appendLine("- **Created:** ${sdf.format(Date(project.createdAt))}")
            appendLine("- **Last Activity:** ${sdf.format(Date(project.lastActivityAt))}")
            appendLine("- **Account Memory Enabled:** ${if (project.useAccountMemory) "Yes" else "No"}")
            appendLine()
            appendLine("## Custom Instructions")
            appendLine(project.instructions.ifBlank { "_No custom instructions configured._" })
            appendLine()
            appendLine("## Project Context Files (${files.size})")
            if (files.isEmpty()) {
                appendLine("_No context files uploaded._")
            } else {
                files.forEach { f ->
                    appendLine("- **${f.fileName}** (${formatFileSize(f.fileSize)})")
                }
            }
            appendLine()
            appendLine("## Project Memory (${memories.size})")
            if (memories.isEmpty()) {
                appendLine("_No project memory items saved._")
            } else {
                memories.forEach { m ->
                    appendLine("- **[${m.memoryCategory}]** ${m.memoryContent}")
                }
            }
            appendLine()
            appendLine("## Project Conversations (${links.size})")
            if (links.isEmpty()) {
                appendLine("_No conversations yet._")
            } else {
                links.forEach { l ->
                    appendLine("- **${l.title}** (${l.messageCount} messages) — ${l.preview}")
                }
            }
        }
    }

    // =========================================================================
    // OPTIONAL CLOUD FIRESTORE SYNC FOR SIGNED-IN USERS
    // =========================================================================

    private fun resolveNamedFirestore(context: Context): FirebaseFirestore? {
        return runCatching {
            val dbId = context.getString(com.example.R.string.firestore_database_id)
            if (dbId.isNotBlank()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                null
            }
        }.getOrNull()
    }

    private fun syncProjectToCloudAsync(context: Context, project: ProjectEntity) {
        ioScope.launch {
            runCatching {
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@launch
                if (project.userId != uid) return@launch
                val firestore = resolveNamedFirestore(context) ?: return@launch
                val data = mapOf(
                    "id" to project.id,
                    "userId" to uid,
                    "name" to project.name,
                    "description" to project.description,
                    "iconName" to project.iconName,
                    "instructions" to project.instructions,
                    "useAccountMemory" to project.useAccountMemory,
                    "isPrivate" to project.isPrivate,
                    "isArchived" to project.isArchived,
                    "archivedAt" to project.archivedAt,
                    "isPinnedToHome" to project.isPinnedToHome,
                    "pinnedAt" to project.pinnedAt,
                    "projectStatus" to project.projectStatus,
                    "preferencesJson" to project.preferencesJson,
                    "schemaVersion" to project.schemaVersion,
                    "chatCount" to project.chatCount,
                    "lastActivityAt" to project.lastActivityAt,
                    "createdAt" to project.createdAt,
                    "updatedAt" to project.updatedAt
                )
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("projects")
                    .document(project.id)
                    .set(data, SetOptions.merge())
            }
        }
    }

    private fun deleteProjectFromCloudAsync(context: Context, projectId: String) {
        ioScope.launch {
            runCatching {
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@launch
                val firestore = resolveNamedFirestore(context) ?: return@launch
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("projects")
                    .document(projectId)
                    .delete()
            }
        }
    }
}
