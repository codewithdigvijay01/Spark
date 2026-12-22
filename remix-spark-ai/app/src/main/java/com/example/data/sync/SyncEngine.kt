package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.example.R
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Capture one account when a conversation opens. Never merge a page after account changes. */
internal class SessionHistory(val uid: String?, val refresh: suspend (String) -> String?)

/**
 * Bidirectional Offline-First SyncEngine between Room (single source of truth) and Firestore.
 * - Pushes pending local ChatEntity / MessageEntity rows to Firestore (idempotent set by id, with exponential backoff).
 * - Listens to Firestore remote sessions & messages and merges into Room (last write wins by updatedAt; deletes as tombstones).
 * - Tracks live connectivity and triggers `networkRestoredTick` so queued offline messages auto-send when back online.
 */
object SyncEngine {
    private const val TAG = "ChatTrace"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pushMutex = Mutex()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _hasFirestorePendingWrites = MutableStateFlow(false)
    val hasFirestorePendingWrites: StateFlow<Boolean> = _hasFirestorePendingWrites.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _networkRestoredTick = MutableStateFlow(0L)
    val networkRestoredTick: StateFlow<Long> = _networkRestoredTick.asStateFlow()

    @Volatile private var activeUid: String? = null
    private var sessionsRegistration: SessionCatalog? = null
    private val _historyPage = MutableStateFlow(HistoryPageState())
    internal val historyPage = _historyPage.asStateFlow()
    internal fun loadOlderChats() { sessionsRegistration?.more() }
    private var pushJob: Job? = null
    private var networkCallbackRegistered = false
    private var wasOffline = false

    private fun getFirestore(context: Context): FirebaseFirestore? {
        return try {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    fun checkConnectivity(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerNetworkCallbackIfNeeded(context: Context) {
        if (networkCallbackRegistered) return
        val appContext = context.applicationContext
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            wasOffline = !checkConnectivity(appContext)
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (wasOffline) {
                        wasOffline = false
                        _networkRestoredTick.value = System.currentTimeMillis()
                        Log.d(TAG, "SyncEngine: Network restored, triggering pending sync & queued message auto-send")
                    }
                    val uid = activeUid ?: try { Firebase.auth.currentUser?.uid } catch (_: Exception) { null }
                    if (!uid.isNullOrBlank()) {
                        schedulePushPending(appContext, uid)
                    }
                }

                override fun onLost(network: Network) {
                    wasOffline = true
                }
            })
            networkCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    fun startSync(context: Context, uid: String) {
        if (uid.isBlank() || uid == "local_user") return
        val appContext = context.applicationContext
        registerNetworkCallbackIfNeeded(appContext)

        if (activeUid == uid && sessionsRegistration != null) {
            schedulePushPending(appContext, uid)
            return
        }

        stopSync()
        activeUid = uid
        Log.d(TAG, "SyncEngine.startSync for uid=$uid")

        val firestore = getFirestore(appContext) ?: return
        sessionsRegistration = SessionCatalog(uid, firestore, SparkDatabase.getInstance(appContext),
            active = { activeUid == uid && runCatching { Firebase.auth.currentUser?.uid == uid }.getOrDefault(false) },
            onState = { state -> _historyPage.value = state },
            onPending = { pending -> _hasFirestorePendingWrites.value = pending }
        ).also { it.start() }

        schedulePushPending(appContext, uid)
    }

    fun stopSync() {
        sessionsRegistration?.close()
        _historyPage.value = HistoryPageState()
        sessionsRegistration = null
        pushJob?.cancel()
        pushJob = null
        activeUid = null
        _isSyncing.value = false
        _hasFirestorePendingWrites.value = false
    }

    fun onUserSignOut(context: Context, previousUid: String?) {
        val appContext = context.applicationContext
        val uidToClear = previousUid ?: activeUid
        stopSync()
        if (!uidToClear.isNullOrBlank()) {
            scope.launch {
                try {
                    val dao = SparkDatabase.getInstance(appContext).chatDao()
                    dao.deleteAllMessagesForUser(uidToClear)
                    dao.deleteAllChatsForUser(uidToClear)
                    Log.d(TAG, "SyncEngine.onUserSignOut: deleted local Room rows for uid=$uidToClear")
                } catch (e: Exception) {
                    Log.e(TAG, "SyncEngine.onUserSignOut error clearing local Room rows", e)
                }
            }
        }
    }

    fun forceSync(context: Context, uid: String? = null) {
        val resolvedUid = uid ?: activeUid ?: try { Firebase.auth.currentUser?.uid } catch (_: Exception) { null }
        if (resolvedUid.isNullOrBlank()) return
        val appContext = context.applicationContext
        startSync(appContext, resolvedUid)
        schedulePushPending(appContext, resolvedUid)
    }

    fun schedulePushPending(context: Context, uid: String) {
        if (uid.isBlank() || uid == "local_user") return
        val appContext = context.applicationContext
        registerNetworkCallbackIfNeeded(appContext)
        pushJob?.cancel()
        pushJob = scope.launch {
            pushPendingWithRetry(appContext, uid)
        }
    }

    private suspend fun pushPendingWithRetry(appContext: Context, uid: String) {
        val firestore = getFirestore(appContext) ?: return
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        if (currentUser == null || currentUser.isAnonymous || currentUser.uid != uid) {
            return
        }
        if (!checkConnectivity(appContext)) {
            return
        }

        pushMutex.withLock {
            val dao = SparkDatabase.getInstance(appContext).chatDao()
            var attempt = 0
            var backoffMs = 800L

            while (attempt < 3) {
                val pendingChats = dao.getPendingChatsForUser(uid)
                val pendingMessages = dao.getPendingMessagesForUser(uid)
                if (pendingChats.isEmpty() && pendingMessages.isEmpty()) {
                    _isSyncing.value = false
                    return
                }

                _isSyncing.value = true
                var hadError = false

                for (chat in pendingChats) {
                    try {
                        val sessionRef = firestore.collection("users")
                            .document(uid)
                            .collection("sessions")
                            .document(chat.id)

                        if (chat.deleted) {
                            withTimeout(60_000L) { removeSessionTree(sessionRef) }
                            dao.deleteMessagesForChat(chat.id)
                            dao.deleteChatPermanently(chat.id)
                            Log.d(TAG, "SyncEngine pushed tombstone delete for chat=${chat.id}")
                        } else {
                            val payload = mutableMapOf<String, Any>(
                                "userId" to uid,
                                "title" to chat.title.ifBlank { "New Conversation" }.take(200),
                                "lastMessagePreview" to chat.preview.take(500),
                                "messageCount" to chat.messageCount.coerceIn(0, 10000),
                                "source" to (chat.source.takeIf { it == "chat" || it == "quick" || it == "tool" || it == "live" } ?: "chat"),
                                "usedWeb" to chat.usedWeb,
                                "category" to chat.category.ifBlank { "general" }.take(40),
                                "pinned" to chat.pinned,
                                "personaId" to chat.personaId.ifBlank { "default" }.take(100),
                                "dontUseMemory" to chat.dontUseMemory,
                                "examMode" to chat.examMode,
                                "deleted" to false,
                                "createdAt" to Timestamp(Date(chat.createdAt)),
                                "updatedAt" to Timestamp(Date(chat.updatedAt))
                            )
                            if (!chat.selectedToolId.isNullOrBlank()) {
                                payload["selectedToolId"] = chat.selectedToolId.take(100)
                            }
                            if (!chat.selectedToolLabel.isNullOrBlank()) {
                                payload["selectedToolLabel"] = chat.selectedToolLabel.take(100)
                            }
                            withTimeout(10_000L) {
                                sessionRef.set(payload).await()
                            }
                            dao.updateChatSyncState(chat.id, "synced")
                            Log.d(TAG, "SyncEngine synced chat=${chat.id} to Firestore")
                        }
                    } catch (e: Exception) {
                        hadError = true
                        _lastSyncError.value = e.message ?: "Chat sync failed"
                        Log.e(TAG, "SyncEngine failed to push chat=${chat.id}", e)
                    }
                }

                // The pending snapshot predates the tombstone writes above.
                // Do not recreate a child in a deleted or partially deleted chat.
                val deletedChatIds = pendingChats.filter { it.deleted }.mapTo(hashSetOf()) { it.id }
                for (msg in pendingMessages) {
                    if (msg.chatId in deletedChatIds) continue
                    try {
                        val msgRef = firestore.collection("users")
                            .document(uid)
                            .collection("sessions")
                            .document(msg.chatId)
                            .collection("messages")
                            .document(msg.id)

                        val queriesList = mutableListOf<String>()
                        try {
                            val arr = JSONArray(msg.webSearchQueriesJson)
                            for (i in 0 until arr.length()) {
                                val q = arr.optString(i)
                                if (q.isNotBlank()) queriesList.add(q)
                            }
                        } catch (_: Exception) {
                        }

                        val payload = mutableMapOf<String, Any>(
                            "userId" to uid,
                            "sessionId" to msg.chatId,
                            "role" to if (msg.role == "model") "model" else "user",
                            "text" to msg.text.take(100000),
                            "usedWebSearch" to msg.usedWebSearch,
                            "messageType" to msg.messageType,
                            "createdAtClient" to msg.createdAtClient,
                            "status" to msg.status,
                            "attachmentsMeta" to msg.attachmentsMeta,
                            "variants" to msg.variants,
                            "usedMemoryIdsJson" to msg.usedMemoryIdsJson,
                            "createdAt" to Timestamp(Date(msg.createdAtClient))
                        )
                        if (queriesList.isNotEmpty()) {
                            payload["webSearchQueries"] = queriesList.take(20)
                        }
                        if (!msg.rating.isNullOrBlank()) {
                            payload["rating"] = msg.rating
                        }
                        if (!msg.dislikeReason.isNullOrBlank()) {
                            payload["dislikeReason"] = msg.dislikeReason
                        }
                        if (!msg.linkedChatId.isNullOrBlank()) {
                            payload["linkedChatId"] = msg.linkedChatId
                        }
                        if (!msg.linkedMessageId.isNullOrBlank()) {
                            payload["linkedMessageId"] = msg.linkedMessageId
                        }
                        if (!msg.linkedChatTitle.isNullOrBlank()) {
                            payload["linkedChatTitle"] = msg.linkedChatTitle
                        }

                        withTimeout(10_000L) {
                            msgRef.set(payload).await()
                        }
                        dao.updateMessageSyncState(msg.id, "synced")
                        Log.d(TAG, "SyncEngine synced message=${msg.id} (chat=${msg.chatId}) to Firestore")
                    } catch (e: Exception) {
                        hadError = true
                        _lastSyncError.value = e.message ?: "Message sync failed"
                        Log.e(TAG, "SyncEngine failed to push message=${msg.id}", e)
                    }
                }

                if (!hadError) {
                    _lastSyncError.value = null
                    _isSyncing.value = false
                    return
                }

                attempt++
                if (attempt < 3) {
                    delay(backoffMs)
                    backoffMs *= 2
                }
            }
            _isSyncing.value = false
        }
    }

    internal fun historySource(
        context: Context,
        auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
        database: () -> FirebaseFirestore? = { getFirestore(context.applicationContext) }
    ): SessionHistory {
        val appContext = context.applicationContext
        fun active() = auth?.currentUser?.takeUnless { it.isAnonymous }?.uid
        val uid = active()
        return SessionHistory(uid) { sessionId ->
            if (uid == null) null
            else if (active() != uid) "Sign in again to open this conversation."
            else withContext(Dispatchers.IO) {
                val db = database() ?: return@withContext "Cloud history is unavailable. Try again later."
                refreshMessagesFromRemote(appContext, uid, sessionId, db) { active() == uid }
            }
        }
    }

    /** Page from newest to oldest. Pending and streaming rows remain owned by Room. */
    private suspend fun refreshMessagesFromRemote(
        appContext: Context,
        uid: String,
        sessionId: String,
        firestore: FirebaseFirestore,
        stillSignedIn: () -> Boolean
    ): String? {
        if (uid.isBlank() || sessionId.isBlank()) return "This conversation isn’t available."
        return try {
            val dao = SparkDatabase.getInstance(appContext).chatDao()
            val history = firestore.collection("users").document(uid)
                .collection("sessions").document(sessionId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
            var cursor: com.google.firebase.firestore.DocumentSnapshot? = null
            do {
                val page = cursor?.let { history.endBefore(it) } ?: history
                val snapshot = withTimeout(10_000L) { page.limitToLast(100).get().await() }
                if (!stillSignedIn()) return "Sign in again to open this conversation."
                if (snapshot.isEmpty && snapshot.metadata.isFromCache)
                    return "This conversation isn’t downloaded. Reconnect and try again."
                val rows = snapshot.documents.map { doc ->
                    val msgId = doc.id
                    val createdAtClientMs = doc.getLong("createdAtClient")
                        ?: doc.getTimestamp("createdAt")?.toDate()?.time
                        ?: System.currentTimeMillis()
                    val rawQueries = (doc.get("webSearchQueries") as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty()
    
                    MessageEntity(
                        id = msgId,
                        chatId = sessionId,
                        uid = uid,
                        role = if (doc.getString("role") == "model") "model" else "user",
                        text = doc.getString("text").orEmpty(),
                        createdAtClient = createdAtClientMs,
                        attachmentsMeta = doc.getString("attachmentsMeta") ?: "[]",
                        variants = doc.getString("variants") ?: "[]",
                        status = doc.getString("status") ?: "done",
                        syncState = "synced",
                        usedWebSearch = doc.getBoolean("usedWebSearch") ?: false,
                        webSearchQueriesJson = JSONArray(rawQueries).toString(),
                        rating = doc.getString("rating"),
                        dislikeReason = doc.getString("dislikeReason"),
                        messageType = doc.getString("messageType") ?: "normal",
                        linkedChatId = doc.getString("linkedChatId"),
                        linkedMessageId = doc.getString("linkedMessageId"),
                        linkedChatTitle = doc.getString("linkedChatTitle"),
                        usedMemoryIdsJson = doc.getString("usedMemoryIdsJson") ?: "[]"
                    )
                }
                if (rows.isNotEmpty()) dao.mergePage(uid, sessionId, rows)
                cursor = snapshot.documents.firstOrNull()?.takeIf { rows.size == 100 && !snapshot.metadata.isFromCache }
            } while (cursor != null)
            null
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            "The server took too long. Check your connection and retry."
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: com.google.firebase.firestore.FirebaseFirestoreException) {
            when (error.code) {
                com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "This account can’t access that conversation."
                com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Sign in again to refresh your chat history."
                else -> "Couldn’t load cloud history. Check your connection and retry."
            }
        } catch (_: Exception) {
            "Couldn’t refresh this conversation. Try again."
        }
    }
}
