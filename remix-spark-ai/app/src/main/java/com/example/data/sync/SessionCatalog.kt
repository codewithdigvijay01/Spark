package com.example.data.sync

import androidx.room.withTransaction
import com.example.data.local.ChatEntity
import com.example.data.local.SparkDatabase
import com.google.firebase.firestore.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean

internal data class HistoryPageState(
    val more: Boolean = false,
    val loading: Boolean = false,
    val issue: String? = null
)

/**
 * Listen to the recent window and page older *titles* only on demand. A REMOVED event
 * on a limited query can mean eviction, loss of connectivity or real deletion.
 * Only a confirmed server deletion can remove synced data for this owner.
 */
internal class SessionCatalog(
    private val uid: String,
    db: FirebaseFirestore,
    private val room: SparkDatabase,
    private val active: () -> Boolean,
    private val onState: (HistoryPageState) -> Unit,
    private val onPending: (Boolean) -> Unit = {}
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recent = db.collection("users").document(uid).collection("sessions")
        .orderBy("updatedAt", Query.Direction.DESCENDING).limit(50)
    private val serial = Mutex()
    private val requestPending = AtomicBoolean()
    private var cursor: DocumentSnapshot? = null
    @Volatile private var registration: ListenerRegistration? = null
    private var hasPage = false
    private var state = HistoryPageState()
    private fun publish(value: HistoryPageState) {
        if (scope.isActive && active()) {
            state = value
            onState(value)
        }
    }

    fun start() {
        if (registration != null || !scope.isActive) return
        registration = recent.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            if (!scope.isActive || !active()) return@addSnapshotListener
            // Acquire the mutex in callback order. Move all reads and merges off the UI thread.
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                serial.withLock {
                    if (snapshot == null || failure != null) {
                        registration?.remove()
                        registration = null
                        publish(state.copy(loading = false, issue = "Couldn't refresh chats. Retry"))
                        return@withLock
                    }
                    onPending(snapshot.metadata.hasPendingWrites())
                    runCatchingChecked {
                        val changes = snapshot.getDocumentChanges(MetadataChanges.INCLUDE)
                        val changed = changes.filter { it.type != DocumentChange.Type.REMOVED }.map { it.document }
                        val server = !snapshot.metadata.isFromCache
                        merge(changed, server)
                        // Always retain an existing row when a removal cannot be confirmed.
                        if (server) {
                            for (change in changes) {
                                if (change.type != DocumentChange.Type.REMOVED || !active()) continue
                                val fresh = withTimeout(10_000) { change.document.reference.get(Source.SERVER).await() }
                                merge(listOf(fresh), true)
                            }
                        }
                        if (!hasPage && server) {
                            cursor = snapshot.documents.lastOrNull()
                            publish(HistoryPageState(more = snapshot.size() == 50))
                        } else if (!server && snapshot.size() == 50 && !hasPage) {
                            publish(HistoryPageState(more = true))
                        }
                    }
                }
            }
        }
    }

    /** One tap loads at most 50 more sessions. Never fetches all conversation bodies. */
    fun more() {
        if (!scope.isActive || !active()) return
        if (registration == null) { start(); return }
        if (!requestPending.compareAndSet(false, true)) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                serial.withLock {
                    if (!state.more && state.issue == null) return@withLock
                    publish(state.copy(loading = true, issue = null))
                    runCatchingChecked {
                        val query = cursor?.let { recent.startAfter(it) } ?: recent
                        val snapshot = withTimeout(12_000) { query.get(Source.SERVER).await() }
                        merge(snapshot.documents, true)
                        cursor = snapshot.documents.lastOrNull() ?: cursor
                        hasPage = true
                        publish(HistoryPageState(more = snapshot.size() == 50))
                    }
                }
            } finally { requestPending.set(false) }
        }
    }

    private suspend fun runCatchingChecked(block: suspend () -> Unit) {
        try {
            withContext(Dispatchers.IO) { if (active()) block() }
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            publish(state.copy(loading = false, issue = "Loading chats timed out. Retry"))
        } catch (_: Exception) {
            publish(state.copy(loading = false, issue = "Couldn't load chats. Check your connection and retry."))
        }
    }

    private suspend fun merge(changed: List<DocumentSnapshot>, server: Boolean) {
        if (changed.isEmpty() || !active()) return
        room.withTransaction {
            for (doc in changed) {
                currentCoroutineContext().ensureActive()
                if (!active()) throw CancellationException()
                mergeOne(doc, server)
            }
        }
    }

    private suspend fun mergeOne(doc: DocumentSnapshot, server: Boolean) {
        val dao = room.chatDao()
        val sessionId = doc.id
        val local = dao.getChatById(sessionId)
        if (local != null && local.uid != uid) return
        if (doc.metadata.hasPendingWrites()) return
        if (!doc.exists() || doc.getBoolean("deleted") == true) {
            if (server && local != null && local.syncState != "pending" &&
                !dao.hasUnsentRows(uid, sessionId)) {
                dao.deleteSyncedRows(uid, sessionId)
                dao.deleteChatPermanently(sessionId)
            }
            return
        }
        if (doc.getString("userId")?.let { it != uid } == true) return
        val remoteUpdatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time
            ?: doc.getTimestamp("createdAt")?.toDate()?.time ?: return
        val remoteCreatedAt = doc.getTimestamp("createdAt")?.toDate()?.time ?: remoteUpdatedAt
        if (local != null && (local.deleted || local.syncState == "pending" || local.updatedAt > remoteUpdatedAt)) return
        val rawSource = doc.getString("source")?.takeIf {
            it == "chat" || it == "quick" || it == "tool" || it == "live"
        } ?: local?.source ?: "chat"
        val rawCategory = doc.getString("category")?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() } ?: local?.category ?: "general"

        val merged = ChatEntity(
            id = sessionId,
            uid = uid,
            title = doc.getString("title")?.ifBlank { local?.title ?: "Conversation" }
                ?: local?.title ?: "Conversation",
            category = rawCategory,
            preview = doc.getString("lastMessagePreview") ?: local?.preview.orEmpty(),
            pinned = doc.getBoolean("pinned") ?: local?.pinned ?: false,
            source = rawSource,
            usedWeb = (doc.getBoolean("usedWeb") ?: false) || (local?.usedWeb == true),
            createdAt = local?.createdAt ?: remoteCreatedAt,
            updatedAt = maxOf(remoteUpdatedAt, local?.updatedAt ?: 0L),
            syncState = "synced",
            deleted = false,
            messageCount = (doc.getLong("messageCount")?.toInt() ?: local?.messageCount ?: 0),
            selectedToolId = doc.getString("selectedToolId") ?: local?.selectedToolId,
            selectedToolLabel = doc.getString("selectedToolLabel") ?: local?.selectedToolLabel,
            personaId = doc.getString("personaId")?.takeIf { it.isNotBlank() } ?: local?.personaId ?: "default",
            dontUseMemory = doc.getBoolean("dontUseMemory") ?: local?.dontUseMemory ?: false,
            examMode = doc.getBoolean("examMode") ?: local?.examMode ?: false
        )
        if (local != merged) dao.upsertChat(merged)
    }

    override fun close() {
        scope.cancel()
        registration?.remove()
        registration = null
    }
}
