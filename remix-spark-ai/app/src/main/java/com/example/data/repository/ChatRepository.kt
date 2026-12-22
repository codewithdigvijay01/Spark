package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.sync.SyncEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

@IgnoreExtraProperties
data class FirestoreChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val lastMessagePreview: String = "",
    val messageCount: Int = 0,
    val selectedToolId: String? = null,
    val selectedToolLabel: String? = null,
    val source: String = "chat",
    val usedWeb: Boolean = false,
    val category: String = "general",
    val pinned: Boolean = false,
    val personaId: String = "default",
    val dontUseMemory: Boolean = false,
    val examMode: Boolean = false,
    val syncState: String = "synced",
    val deleted: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FirestoreChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val role: String = "user",
    val text: String = "",
    val usedWebSearch: Boolean = false,
    val webSearchQueries: List<String> = emptyList(),
    val rating: String? = null,
    val dislikeReason: String? = null,
    val messageType: String = "normal",
    val linkedChatId: String? = null,
    val linkedMessageId: String? = null,
    val linkedChatTitle: String? = null,
    val createdAtClient: Long = 0L,
    val status: String = "done",
    val attachmentsMeta: String = "[]",
    val variants: String = "[]",
    val usedMemoryIdsJson: String = "[]",
    val syncState: String = "synced",
    val createdAt: Timestamp? = null
)

fun ChatEntity.toFirestoreChatSession(): FirestoreChatSession {
    return FirestoreChatSession(
        id = id,
        userId = uid,
        title = title,
        lastMessagePreview = preview,
        messageCount = messageCount,
        selectedToolId = selectedToolId,
        selectedToolLabel = selectedToolLabel,
        source = source,
        usedWeb = usedWeb,
        category = category,
        pinned = pinned,
        personaId = personaId.ifBlank { "default" },
        dontUseMemory = dontUseMemory,
        examMode = examMode,
        syncState = syncState,
        deleted = deleted,
        createdAt = Timestamp(Date(createdAt)),
        updatedAt = Timestamp(Date(updatedAt))
    )
}

fun MessageEntity.toFirestoreChatMessage(uid: String = ""): FirestoreChatMessage {
    val parsedQueries = mutableListOf<String>()
    try {
        val arr = JSONArray(webSearchQueriesJson)
        for (i in 0 until arr.length()) {
            val q = arr.optString(i)
            if (q.isNotBlank()) parsedQueries.add(q)
        }
    } catch (_: Exception) {
    }
    return FirestoreChatMessage(
        id = id,
        userId = uid,
        sessionId = chatId,
        role = role,
        text = text,
        usedWebSearch = usedWebSearch,
        webSearchQueries = parsedQueries,
        rating = rating,
        dislikeReason = dislikeReason,
        messageType = messageType,
        linkedChatId = linkedChatId,
        linkedMessageId = linkedMessageId,
        linkedChatTitle = linkedChatTitle,
        createdAtClient = createdAtClient,
        status = status,
        attachmentsMeta = attachmentsMeta,
        variants = variants,
        usedMemoryIdsJson = usedMemoryIdsJson,
        syncState = syncState,
        createdAt = Timestamp(Date(createdAtClient))
    )
}

class ChatRepository(
    private val db: FirebaseFirestore?,
    private val appContext: Context? = null
) {

    constructor(context: Context) : this(
        db = try {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        } catch (_: Exception) {
            null
        },
        appContext = context.applicationContext
    )

    private val auth get() = try {
        db?.let { com.google.firebase.auth.FirebaseAuth.getInstance(it.app) } ?: Firebase.auth
    } catch (_: Exception) { null }

    private val _hasPendingWrites = MutableStateFlow(false)
    val hasPendingWrites: StateFlow<Boolean> = _hasPendingWrites.asStateFlow()

    /**
     * Single source of truth: when appContext is available, streams directly from Room.
     * SyncEngine keeps Room synchronized with Firestore in real time.
     */
    fun observeChatSessions(
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Flow<List<FirestoreChatSession>> {
        val ctx = appContext
        if (ctx != null && targetUserId.isNotBlank()) {
            val dao = SparkDatabase.getInstance(ctx).chatDao()
            return dao.observeChatsForUser(targetUserId).map { entities ->
                _hasPendingWrites.value = entities.any { it.syncState == "pending" }
                entities.map { it.toFirestoreChatSession() }
            }
        }

        return callbackFlow {
            val currentUser = auth?.currentUser
            val firestore = db
            if (firestore == null || currentUser == null || currentUser.isAnonymous || targetUserId.isBlank()) {
                _hasPendingWrites.value = false
                trySend(emptyList())
                close()
                return@callbackFlow
            }
            val path = "users/$targetUserId/sessions"
            val registration = firestore.collection("users")
                .document(targetUserId)
                .collection("sessions")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        val errMsg = handleFirestoreError(error, OperationType.LIST, path)
                        close(Exception(errMsg, error))
                        return@addSnapshotListener
                    }
                    _hasPendingWrites.value = snapshot?.metadata?.hasPendingWrites() == true
                    val sessions = snapshot?.documents?.mapNotNull { doc ->
                        if (doc.getBoolean("deleted") == true) return@mapNotNull null
                        val parsed = doc.toObject(FirestoreChatSession::class.java) ?: return@mapNotNull null
                        val rawSource = (doc.getString("source"))?.takeIf {
                            it == "chat" || it == "quick" || it == "tool" || it == "live"
                        } ?: "chat"
                        val rawUsedWeb = doc.getBoolean("usedWeb") ?: false
                        val rawCategory = (doc.getString("category"))?.trim()?.lowercase()
                            ?.takeIf { it.isNotEmpty() } ?: "general"
                        parsed.copy(
                            id = doc.id,
                            source = rawSource,
                            usedWeb = rawUsedWeb,
                            category = rawCategory,
                            pinned = doc.getBoolean("pinned") ?: false,
                            examMode = doc.getBoolean("examMode") ?: false
                        )
                    }.orEmpty()
                    trySend(sessions)
                }
            awaitClose { registration.remove() }
        }
    }

    /**
     * Real-time stream of messages inside a specific session ordered chronologically by createdAtClient.
     */
    fun observeSessionMessages(
        sessionId: String,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Flow<List<FirestoreChatMessage>> {
        val ctx = appContext
        if (ctx != null && sessionId.isNotBlank()) {
            val dao = SparkDatabase.getInstance(ctx).chatDao()
            return dao.observeMessagesForChat(sessionId).map { list ->
                list.map { it.toFirestoreChatMessage(targetUserId) }
            }
        }

        return callbackFlow {
            val currentUser = auth?.currentUser
            val firestore = db
            if (firestore == null || currentUser == null || currentUser.isAnonymous || targetUserId.isBlank() || sessionId.isBlank()) {
                trySend(emptyList())
                close()
                return@callbackFlow
            }
            val path = "users/$targetUserId/sessions/$sessionId/messages"
            val registration = firestore.collection("users")
                .document(targetUserId)
                .collection("sessions")
                .document(sessionId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        val errMsg = handleFirestoreError(error, OperationType.LIST, path)
                        close(Exception(errMsg, error))
                        return@addSnapshotListener
                    }
                    val items = snapshot?.documents?.mapNotNull { doc ->
                        doc.toObject(FirestoreChatMessage::class.java)?.copy(id = doc.id)
                    }.orEmpty()
                    trySend(items)
                }
            awaitClose { registration.remove() }
        }
    }

    /**
     * Creates a new chat session in Room first (offline-first single source of truth),
     * then schedules SyncEngine push to Firestore.
     */
    suspend fun createSession(
        title: String,
        lastMessagePreview: String,
        messageCount: Int = 1,
        selectedToolId: String? = null,
        selectedToolLabel: String? = null,
        source: String = "chat",
        usedWeb: Boolean = false,
        category: String = "general",
        pinned: Boolean = false,
        personaId: String = "default",
        dontUseMemory: Boolean = false,
        examMode: Boolean = false,
        sessionId: String = UUID.randomUUID().toString(),
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<String> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        val path = "users/$uid/sessions/$sessionId"
        return try {
            require(uid.isNotBlank()) { "User must be signed in to create a session." }
            val cleanTitle = title.trim().ifEmpty { "New Conversation" }.take(200)
            val cleanPreview = lastMessagePreview.trim().take(500)
            val safeCount = messageCount.coerceIn(0, 10000)
            val safeSource = source.takeIf {
                it == "chat" || it == "quick" || it == "tool" || it == "live"
            } ?: "chat"
            val safeCategory = category.trim().lowercase().ifBlank { "general" }.take(40)
            val safePersonaId = personaId.trim().ifBlank { "default" }.take(100)
            val nowMs = System.currentTimeMillis()

            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                val existing = dao.getChatById(sessionId)
                val entity = ChatEntity(
                    id = sessionId,
                    uid = uid,
                    title = cleanTitle,
                    category = safeCategory,
                    preview = cleanPreview,
                    pinned = existing?.pinned ?: pinned,
                    source = safeSource,
                    usedWeb = usedWeb || (existing?.usedWeb == true),
                    createdAt = existing?.createdAt ?: nowMs,
                    updatedAt = nowMs,
                    syncState = "pending",
                    deleted = false,
                    messageCount = safeCount,
                    selectedToolId = selectedToolId ?: existing?.selectedToolId,
                    selectedToolLabel = selectedToolLabel ?: existing?.selectedToolLabel,
                    personaId = safePersonaId.takeIf { it != "default" } ?: existing?.personaId ?: "default",
                    dontUseMemory = dontUseMemory || (existing?.dontUseMemory == true),
                    examMode = examMode || (existing?.examMode == true)
                )
                dao.upsertChat(entity)
                _hasPendingWrites.value = true
                SyncEngine.schedulePushPending(ctx, uid)
                return Result.success(sessionId)
            }

            // Fallback if no Context was provided (direct Firestore test)
            val firestore = db ?: return Result.success(sessionId)
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "title" to cleanTitle,
                "lastMessagePreview" to cleanPreview,
                "messageCount" to safeCount,
                "source" to safeSource,
                "usedWeb" to usedWeb,
                "category" to safeCategory,
                "pinned" to pinned,
                "personaId" to safePersonaId,
                "dontUseMemory" to dontUseMemory,
                "examMode" to examMode,
                "deleted" to false,
                "createdAt" to Timestamp(Date(nowMs)),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!selectedToolId.isNullOrBlank()) {
                payload["selectedToolId"] = selectedToolId.take(100)
            }
            if (!selectedToolLabel.isNullOrBlank()) {
                payload["selectedToolLabel"] = selectedToolLabel.take(100)
            }

            firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)
                .set(payload)
                .await()

            _hasPendingWrites.value = false
            Result.success(sessionId)
        } catch (e: Exception) {
            _hasPendingWrites.value = false
            val errMsg = handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(errMsg, e))
        }
    }

    /**
     * Updates an existing chat session in Room first (preserving createdAt),
     * then schedules SyncEngine push to Firestore.
     */
    suspend fun updateSessionSummary(
        sessionId: String,
        title: String,
        lastMessagePreview: String,
        messageCount: Int,
        selectedToolId: String? = null,
        selectedToolLabel: String? = null,
        source: String? = null,
        usedWeb: Boolean? = null,
        category: String? = null,
        pinned: Boolean? = null,
        personaId: String? = null,
        dontUseMemory: Boolean? = null,
        examMode: Boolean? = null,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        val path = "users/$uid/sessions/$sessionId"
        return try {
            require(uid.isNotBlank()) { "User must be signed in to update a session." }
            val cleanPreview = lastMessagePreview.trim().take(500)
            val safeCount = messageCount.coerceIn(0, 10000)
            val nowMs = System.currentTimeMillis()

            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                val existing = dao.getChatById(sessionId)
                val cleanTitle = title.trim().ifEmpty {
                    existing?.title ?: "New Conversation"
                }.take(200)
                val resolvedSource = source?.takeIf {
                    it == "chat" || it == "quick" || it == "tool" || it == "live"
                }
                    ?: existing?.source
                    ?: "chat"
                val resolvedUsedWeb = (usedWeb ?: false) || (existing?.usedWeb == true)
                val resolvedCategory = category?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.take(40)
                    ?: existing?.category
                    ?: "general"
                val resolvedPinned = pinned ?: existing?.pinned ?: false
                val resolvedPersonaId = personaId?.trim()?.takeIf { it.isNotEmpty() }?.take(100)
                    ?: existing?.personaId
                    ?: "default"
                val resolvedDontUseMemory = dontUseMemory ?: existing?.dontUseMemory ?: false
                val resolvedExamMode = examMode ?: existing?.examMode ?: false

                val updatedEntity = ChatEntity(
                    id = sessionId,
                    uid = uid,
                    title = cleanTitle,
                    category = resolvedCategory,
                    preview = cleanPreview.ifEmpty { existing?.preview.orEmpty() },
                    pinned = resolvedPinned,
                    source = resolvedSource,
                    usedWeb = resolvedUsedWeb,
                    createdAt = existing?.createdAt ?: nowMs,
                    updatedAt = nowMs,
                    syncState = "pending",
                    deleted = false,
                    messageCount = safeCount,
                    selectedToolId = selectedToolId ?: existing?.selectedToolId,
                    selectedToolLabel = selectedToolLabel ?: existing?.selectedToolLabel,
                    personaId = resolvedPersonaId,
                    dontUseMemory = resolvedDontUseMemory,
                    examMode = resolvedExamMode
                )
                dao.upsertChat(updatedEntity)
                _hasPendingWrites.value = true
                SyncEngine.schedulePushPending(ctx, uid)
                return Result.success(Unit)
            }

            // Fallback when no Context is provided
            val firestore = db ?: return Result.success(Unit)
            val docRef = firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)

            val snapshot = docRef.get().await()
            val cleanTitle = title.trim().ifEmpty {
                snapshot.getString("title") ?: "New Conversation"
            }.take(200)

            if (snapshot.exists()) {
                val createdAtValue = snapshot.getTimestamp("createdAt") ?: Timestamp(Date(nowMs))
                val existingSource = (snapshot.getString("source"))?.takeIf {
                    it == "chat" || it == "quick" || it == "tool" || it == "live"
                } ?: "chat"
                val existingUsedWeb = snapshot.getBoolean("usedWeb") ?: false
                val existingCategory = snapshot.getString("category")?.trim()?.lowercase()
                    ?.takeIf { it.isNotEmpty() } ?: "general"

                val resolvedSource = source?.takeIf {
                    it == "chat" || it == "quick" || it == "tool" || it == "live"
                } ?: existingSource
                val resolvedUsedWeb = (usedWeb ?: false) || existingUsedWeb
                val resolvedCategory = category?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.take(40) ?: existingCategory
                val resolvedPinned = pinned ?: snapshot.getBoolean("pinned") ?: false
                val resolvedPersonaId = personaId?.trim()?.takeIf { it.isNotEmpty() }?.take(100)
                    ?: snapshot.getString("personaId")
                    ?: "default"
                val resolvedDontUseMemory = dontUseMemory ?: snapshot.getBoolean("dontUseMemory") ?: false
                val resolvedExamMode = examMode ?: snapshot.getBoolean("examMode") ?: false

                val updatePayload = mutableMapOf<String, Any>(
                    "userId" to (snapshot.getString("userId") ?: uid),
                    "title" to cleanTitle,
                    "lastMessagePreview" to cleanPreview,
                    "messageCount" to safeCount,
                    "source" to resolvedSource,
                    "usedWeb" to resolvedUsedWeb,
                    "category" to resolvedCategory,
                    "pinned" to resolvedPinned,
                    "personaId" to resolvedPersonaId,
                    "dontUseMemory" to resolvedDontUseMemory,
                    "examMode" to resolvedExamMode,
                    "deleted" to false,
                    "createdAt" to createdAtValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val finalToolId = selectedToolId ?: snapshot.getString("selectedToolId")
                val finalToolLabel = selectedToolLabel ?: snapshot.getString("selectedToolLabel")
                if (!finalToolId.isNullOrBlank()) {
                    updatePayload["selectedToolId"] = finalToolId.take(100)
                }
                if (!finalToolLabel.isNullOrBlank()) {
                    updatePayload["selectedToolLabel"] = finalToolLabel.take(100)
                }
                docRef.set(updatePayload).await()
            } else {
                createSession(
                    title = cleanTitle,
                    lastMessagePreview = cleanPreview,
                    messageCount = safeCount,
                    selectedToolId = selectedToolId,
                    selectedToolLabel = selectedToolLabel,
                    source = source ?: "chat",
                    usedWeb = usedWeb ?: false,
                    category = category ?: "general",
                    pinned = pinned ?: false,
                    personaId = personaId ?: "default",
                    dontUseMemory = dontUseMemory ?: false,
                    examMode = examMode ?: false,
                    sessionId = sessionId,
                    targetUserId = uid
                ).getOrThrow()
            }
            _hasPendingWrites.value = false
            Result.success(Unit)
        } catch (e: Exception) {
            _hasPendingWrites.value = false
            val errMsg = handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(errMsg, e))
        }
    }

    suspend fun updateSessionPersona(
        sessionId: String,
        personaId: String,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        return try {
            val ctx = appContext
            if (ctx != null && sessionId.isNotBlank()) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                dao.updateChatPersona(
                    chatId = sessionId,
                    personaId = personaId.trim().ifBlank { "default" }.take(100),
                    updatedAt = System.currentTimeMillis()
                )
                _hasPendingWrites.value = true
                if (uid.isNotBlank()) {
                    SyncEngine.schedulePushPending(ctx, uid)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSessionDontUseMemory(
        sessionId: String,
        dontUseMemory: Boolean,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        return try {
            val ctx = appContext
            if (ctx != null && sessionId.isNotBlank()) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                dao.updateChatDontUseMemory(
                    chatId = sessionId,
                    dontUseMemory = dontUseMemory,
                    updatedAt = System.currentTimeMillis()
                )
                _hasPendingWrites.value = true
                if (uid.isNotBlank()) {
                    SyncEngine.schedulePushPending(ctx, uid)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSessionExamMode(
        sessionId: String,
        examMode: Boolean,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        return try {
            val ctx = appContext
            if (ctx != null && sessionId.isNotBlank()) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                dao.updateChatExamMode(
                    chatId = sessionId,
                    examMode = examMode,
                    updatedAt = System.currentTimeMillis()
                )
                _hasPendingWrites.value = true
                if (uid.isNotBlank()) {
                    SyncEngine.schedulePushPending(ctx, uid)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Saves a single chat message ('user' or 'model') into Room first (ordered by createdAtClient),
     * then schedules SyncEngine push to Firestore.
     */
    suspend fun saveMessage(
        sessionId: String,
        role: String,
        text: String,
        usedWebSearch: Boolean = false,
        webSearchQueries: List<String> = emptyList(),
        messageId: String = UUID.randomUUID().toString(),
        rating: String? = null,
        dislikeReason: String? = null,
        messageType: String = "normal",
        linkedChatId: String? = null,
        linkedMessageId: String? = null,
        linkedChatTitle: String? = null,
        createdAtClient: Long = System.currentTimeMillis(),
        status: String = "done",
        attachmentsMeta: String = "[]",
        variants: String = "[]",
        usedMemoryIdsJson: String = "[]",
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<String> {
        val resolvedAuthUid = auth?.currentUser?.takeIf { !it.isAnonymous }?.uid.orEmpty()
        val uid = targetUserId.ifBlank { resolvedAuthUid }.ifBlank {
            if (appContext != null) "local_user" else ""
        }
        val path = "users/$uid/sessions/$sessionId/messages/$messageId"
        return try {
            require(uid.isNotBlank()) { "User must be signed in to save a message." }
            val normalizedRole = if (role == "model") "model" else "user"
            val queriesJson = JSONArray(webSearchQueries.take(20)).toString()

            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                val existing = dao.getMessageById(messageId)
                val finalCreatedAt = existing?.createdAtClient ?: createdAtClient
                val syncState = if (status == "streaming") "local_streaming" else "pending"
                val resolvedUsedMemJson = if (usedMemoryIdsJson != "[]" || existing == null) {
                    usedMemoryIdsJson
                } else {
                    existing.usedMemoryIdsJson
                }
                val entity = MessageEntity(
                    id = messageId,
                    chatId = sessionId,
                    role = normalizedRole,
                    text = text.take(100000),
                    createdAtClient = finalCreatedAt,
                    attachmentsMeta = attachmentsMeta,
                    variants = variants,
                    status = status,
                    syncState = syncState,
                    usedWebSearch = usedWebSearch,
                    webSearchQueriesJson = queriesJson,
                    rating = rating ?: existing?.rating,
                    dislikeReason = dislikeReason ?: existing?.dislikeReason,
                    messageType = messageType,
                    linkedChatId = linkedChatId,
                    linkedMessageId = linkedMessageId,
                    linkedChatTitle = linkedChatTitle,
                    usedMemoryIdsJson = resolvedUsedMemJson
                )
                dao.upsertMessage(entity)
                if (syncState == "pending") {
                    _hasPendingWrites.value = true
                    SyncEngine.schedulePushPending(ctx, uid)
                }
                return Result.success(messageId)
            }

            val firestore = db ?: return Result.success(messageId)
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "sessionId" to sessionId,
                "role" to normalizedRole,
                "text" to text.take(100000),
                "usedWebSearch" to usedWebSearch,
                "messageType" to messageType,
                "createdAtClient" to createdAtClient,
                "status" to status,
                "attachmentsMeta" to attachmentsMeta,
                "variants" to variants,
                "usedMemoryIdsJson" to usedMemoryIdsJson,
                "createdAt" to Timestamp(Date(createdAtClient))
            )
            if (webSearchQueries.isNotEmpty()) {
                payload["webSearchQueries"] = webSearchQueries.take(20)
            }
            if (!rating.isNullOrBlank()) {
                payload["rating"] = rating
            }
            if (!dislikeReason.isNullOrBlank()) {
                payload["dislikeReason"] = dislikeReason
            }
            if (!linkedChatId.isNullOrBlank()) {
                payload["linkedChatId"] = linkedChatId
            }
            if (!linkedMessageId.isNullOrBlank()) {
                payload["linkedMessageId"] = linkedMessageId
            }
            if (!linkedChatTitle.isNullOrBlank()) {
                payload["linkedChatTitle"] = linkedChatTitle
            }

            firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("messages")
                .document(messageId)
                .set(payload)
                .await()

            Result.success(messageId)
        } catch (e: Exception) {
            val errMsg = handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(errMsg, e))
        }
    }

    /**
     * Updates rating and optional dislike reason for a message in Room and schedules sync.
     */
    suspend fun updateMessageRating(
        sessionId: String,
        messageId: String,
        rating: String?,
        dislikeReason: String? = null,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val uid = targetUserId.ifBlank { auth?.currentUser?.uid.orEmpty() }
        val path = "users/$uid/sessions/$sessionId/messages/$messageId"
        return try {
            require(uid.isNotBlank()) { "User must be signed in to update a rating." }
            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                dao.updateMessageRating(
                    messageId = messageId,
                    rating = rating,
                    dislikeReason = dislikeReason,
                    syncState = "pending"
                )
                SyncEngine.schedulePushPending(ctx, uid)
                return Result.success(Unit)
            }

            val firestore = db ?: return Result.success(Unit)
            val updates = mutableMapOf<String, Any>()
            if (rating != null) {
                updates["rating"] = rating
            } else {
                updates["rating"] = FieldValue.delete()
            }
            if (dislikeReason != null) {
                updates["dislikeReason"] = dislikeReason
            } else {
                updates["dislikeReason"] = FieldValue.delete()
            }

            firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("messages")
                .document(messageId)
                .update(updates)
                .await()

            Result.success(Unit)
        } catch (e: Exception) {
            val errMsg = handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(errMsg, e))
        }
    }

    /**
     * Loads all messages in a session from Room first (instant offline-first read),
     * falling back to Firestore if Room has no messages yet for that session.
     */
    suspend fun getSessionMessages(
        sessionId: String,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<List<FirestoreChatMessage>> {
        val uid = targetUserId.ifBlank { auth?.currentUser?.uid.orEmpty() }
        val path = "users/$uid/sessions/$sessionId/messages"
        return try {
            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                val localRows = dao.getMessagesForChatOnce(sessionId)
                if (localRows.isNotEmpty()) {
                    return Result.success(localRows.map { it.toFirestoreChatMessage(uid) })
                }
            }

            require(uid.isNotBlank()) { "User must be signed in to load session messages." }
            val firestore = db ?: return Result.success(emptyList())
            val querySnapshot = firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()

            val messages = querySnapshot.documents.mapNotNull { doc ->
                val parsed = doc.toObject(FirestoreChatMessage::class.java)?.copy(id = doc.id) ?: return@mapNotNull null
                val createdAtClientMs = doc.getLong("createdAtClient")
                    ?: parsed.createdAt?.toDate()?.time
                    ?: System.currentTimeMillis()
                parsed.copy(
                    createdAtClient = createdAtClientMs,
                    status = doc.getString("status") ?: "done",
                    attachmentsMeta = doc.getString("attachmentsMeta") ?: "[]",
                    variants = doc.getString("variants") ?: "[]",
                    usedMemoryIdsJson = doc.getString("usedMemoryIdsJson") ?: "[]"
                )
            }.sortedBy { it.createdAtClient }

            if (ctx != null && messages.isNotEmpty()) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                val entities = messages.map { msg ->
                    MessageEntity(
                        id = msg.id,
                        chatId = sessionId,
                        role = msg.role,
                        text = msg.text,
                        createdAtClient = msg.createdAtClient,
                        attachmentsMeta = msg.attachmentsMeta,
                        variants = msg.variants,
                        status = msg.status,
                        syncState = "synced",
                        usedWebSearch = msg.usedWebSearch,
                        webSearchQueriesJson = JSONArray(msg.webSearchQueries).toString(),
                        rating = msg.rating,
                        dislikeReason = msg.dislikeReason,
                        messageType = msg.messageType,
                        linkedChatId = msg.linkedChatId,
                        linkedMessageId = msg.linkedMessageId,
                        linkedChatTitle = msg.linkedChatTitle,
                        usedMemoryIdsJson = msg.usedMemoryIdsJson
                    )
                }
                dao.upsertMessages(entities)
            }
            Result.success(messages)
        } catch (e: Exception) {
            val errMsg = handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(Exception(errMsg, e))
        }
    }

    /**
     * Marks a session as deleted (tombstone) in Room and schedules remote deletion via SyncEngine.
     */
    suspend fun deleteSession(
        sessionId: String,
        targetUserId: String = auth?.currentUser?.uid.orEmpty()
    ): Result<Unit> {
        val uid = targetUserId.ifBlank { auth?.currentUser?.uid.orEmpty() }
        val path = "users/$uid/sessions/$sessionId"
        return try {
            require(uid.isNotBlank()) { "User must be signed in to delete a session." }
            val ctx = appContext
            if (ctx != null) {
                val dao = SparkDatabase.getInstance(ctx).chatDao()
                dao.markChatDeletedTombstone(sessionId, System.currentTimeMillis())
                dao.deleteMessagesForChat(sessionId)
                SyncEngine.schedulePushPending(ctx, uid)
                return Result.success(Unit)
            }

            val firestore = db ?: return Result.success(Unit)
            val sessionRef = firestore.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId)

            com.example.data.sync.removeSessionTree(sessionRef)
            Result.success(Unit)
        } catch (e: Exception) {
            val errMsg = handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(errMsg, e))
        }
    }
}
