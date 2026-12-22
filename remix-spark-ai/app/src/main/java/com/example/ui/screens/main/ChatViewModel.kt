package com.example.ui.screens.main

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ActivityEventEngine
import com.example.data.engine.ActivityHumanizer
import com.example.data.engine.ChatOrchestrator
import com.example.data.engine.CompactRunActivitySummary
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.SourceDomainChip
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.OrchestratorStreamEvent
import com.example.data.engine.SearchDecisionEngine
import com.example.data.engine.StructuredResponsePayload
import com.example.data.gemini.AllKeysExhaustedException
import com.example.data.gemini.AttachmentTooLargeException
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.gemini.NoInternetException
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.data.navigation.SparkAccess
import com.example.data.navigation.SparkPlace
import com.example.data.gemini.UnsupportedAttachmentException
import com.example.data.gemini.WebSourceChip
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.memory.MemoryCategory
import com.example.data.memory.SparkMemoryEngine
import com.example.data.repository.ChatRepository
import com.example.data.repository.FirestoreChatSession
import com.example.data.repository.toFirestoreChatSession
import com.example.data.sync.SyncEngine
import com.example.data.sync.SessionHistory
import com.example.util.ExportManager
import com.example.util.ExportResult
import com.example.util.TtsVoiceManager
import com.example.util.UiPrefs
import com.example.util.VoicePlayerState
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import java.util.Date
import java.util.UUID
import com.example.data.customize.PersonalityRepository
import com.example.data.customize.SparkContactsResolver
import com.example.data.customize.SparkLocationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

sealed interface ChatUiState {
    data object Idle : ChatUiState
    data object Loading : ChatUiState
    data class Streaming(val partialText: String) : ChatUiState
    data class Success(val text: String) : ChatUiState
    data class Error(val message: String) : ChatUiState
}

data class DialActionRequest(
    val contactName: String,
    val phoneNumber: String,
    val nonce: Long = System.nanoTime()
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachments: List<HomeAttachment> = emptyList(),
    val inlineAttachments: List<ResolvedInlineAttachment> = emptyList(),
    val selectedTool: SelectedTool? = null,
    val usedWebSearch: Boolean = false,
    val isSearchingWeb: Boolean = false,
    val isStreaming: Boolean = false,
    val thinkingStageText: String? = null,
    val webSearchQueries: List<String> = emptyList(),
    val groundingSources: List<WebSourceChip> = emptyList(),
    val errorText: String? = null,
    val isBusyError: Boolean = false,
    val rating: String? = null,
    val dislikeReason: String? = null,
    val messageType: String = "normal",
    val linkedChatId: String? = null,
    val linkedMessageId: String? = null,
    val linkedChatTitle: String? = null,
    val linkedFullText: String? = null,
    val followUpQuestions: List<String> = emptyList(),
    val researchTaskId: String? = null,
    val detectedIntent: String? = null,
    val activityEvents: List<ActivityEvent> = emptyList(),
    val activitySummaryTitle: String? = null,
    val persistedActivitySummary: CompactRunActivitySummary? = null,
    val structuredPayload: StructuredResponsePayload? = null,
    val usedMemoryIds: List<String> = emptyList(),
    val attachmentsMetaJson: String = "[]",
    val variantsJson: String = "[]",
    val status: String = "done",
    val createdAtClient: Long = System.currentTimeMillis(),
    val isFastAnswer: Boolean = false,
    val workStartedAtMs: Long? = null,
    val workCompletedAtMs: Long? = null,
    val inlineAgentTaskId: String? = null,
    val visualEvidence: List<com.example.data.engine.ResearchVisualEvidence> = emptyList(),
    val visualCapabilityNotice: String? = null
)

class ChatViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    companion object {
        private const val TAG = "ChatTrace"
        const val KEY_ACTIVE_CHAT_ID = "active_chat_id"
        private const val MAX_LOCAL_CACHED_SESSIONS = 4
    }

    private val _uiState = MutableStateFlow<ChatUiState>(ChatUiState.Idle)
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _selectedTool = MutableStateFlow<SelectedTool?>(null)
    val selectedTool: StateFlow<SelectedTool?> = _selectedTool.asStateFlow()

    private val _selectedModel = MutableStateFlow(SparkAiModel.SPARK_PRO)
    val selectedModel: StateFlow<SparkAiModel> = _selectedModel.asStateFlow()

    private val _reasoningIntensity = MutableStateFlow(ReasoningIntensity.MEDIUM)
    val reasoningIntensity: StateFlow<ReasoningIntensity> = _reasoningIntensity.asStateFlow()

    private val _isWebSearchEnabled = MutableStateFlow(false)
    val isWebSearchEnabled: StateFlow<Boolean> = _isWebSearchEnabled.asStateFlow()

    private val _perMessageWebOverride = MutableStateFlow(com.example.data.engine.PerMessageWebOverride.AUTO)
    val perMessageWebOverride: StateFlow<com.example.data.engine.PerMessageWebOverride> = _perMessageWebOverride.asStateFlow()

    private val _selectedResearchDepth = MutableStateFlow<com.example.data.engine.ResearchDepthTier?>(null)
    val selectedResearchDepth: StateFlow<com.example.data.engine.ResearchDepthTier?> = _selectedResearchDepth.asStateFlow()

    private val _attachments = MutableStateFlow<List<HomeAttachment>>(emptyList())
    val attachments: StateFlow<List<HomeAttachment>> = _attachments.asStateFlow()

    private val _showAttachPopup = MutableStateFlow(false)
    val showAttachPopup: StateFlow<Boolean> = _showAttachPopup.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _pendingDialRequest = MutableSharedFlow<DialActionRequest>(extraBufferCapacity = 4)
    val pendingDialRequest: SharedFlow<DialActionRequest> = _pendingDialRequest.asSharedFlow()

    private val _pendingGoogleAuthResolution = MutableStateFlow<com.example.data.plugins.GoogleAuthLaunchOutcome.NeedsResolution?>(null)
    val pendingGoogleAuthResolution: StateFlow<com.example.data.plugins.GoogleAuthLaunchOutcome.NeedsResolution?> = _pendingGoogleAuthResolution.asStateFlow()

    // Room & Firestore session state for the persistent sidebar drawer
    private val _sessions = MutableStateFlow<List<FirestoreChatSession>>(emptyList())
    val sessions: StateFlow<List<FirestoreChatSession>> = _sessions.asStateFlow()

    private val _pinnedSessionIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedSessionIds: StateFlow<Set<String>> = _pinnedSessionIds.asStateFlow()

    private val _pendingUndoSession = MutableStateFlow<FirestoreChatSession?>(null)
    val pendingUndoSession: StateFlow<FirestoreChatSession?> = _pendingUndoSession.asStateFlow()

    private val initialRestoredChatId: String? =
        savedStateHandle.get<String>(KEY_ACTIVE_CHAT_ID) ?: ChatSessionManager.activeChatId.value

    private val _currentSessionId = MutableStateFlow<String?>(initialRestoredChatId)
    val currentSessionId: StateFlow<String?> = _currentSessionId.asStateFlow()

    private val _currentSessionTitle = MutableStateFlow("New Chat")
    val currentSessionTitle: StateFlow<String> = _currentSessionTitle.asStateFlow()

    internal val scrollAnchors = ScrollAnchors(savedStateHandle)
    private val _sessionIssue = MutableStateFlow<String?>(null)
    val sessionIssue = _sessionIssue.asStateFlow()
    private val _isLoadingSession = MutableStateFlow(false)
    val isLoadingSession: StateFlow<Boolean> = _isLoadingSession.asStateFlow()

    private val _hasPendingWrites = MutableStateFlow(false)
    val hasPendingWrites: StateFlow<Boolean> = _hasPendingWrites.asStateFlow()

    // Debug Storage Inspector states (Step 4)
    private val _inspectorChatCount = MutableStateFlow(0)
    val inspectorChatCount: StateFlow<Int> = _inspectorChatCount.asStateFlow()

    private val _inspectorMessageCount = MutableStateFlow(0)
    val inspectorMessageCount: StateFlow<Int> = _inspectorMessageCount.asStateFlow()

    private val _inspectorPendingCount = MutableStateFlow(0)
    val inspectorPendingCount: StateFlow<Int> = _inspectorPendingCount.asStateFlow()

    val inspectorLastSyncError: StateFlow<String?> = SyncEngine.lastSyncError

    private val _inspectorFirestorePath = MutableStateFlow("users/<guest>/sessions")
    val inspectorFirestorePath: StateFlow<String> = _inspectorFirestorePath.asStateFlow()

    // Advanced Message Actions & Voice Player states
    val voicePlayerState: StateFlow<VoicePlayerState> = TtsVoiceManager.playerState

    private val _linkedConversationContext = MutableStateFlow<String?>(null)
    val linkedConversationContext: StateFlow<String?> = _linkedConversationContext.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResult?>(null)
    val exportResult: StateFlow<ExportResult?> = _exportResult.asStateFlow()

    private val _highlightedMessageId = MutableStateFlow<String?>(null)
    val highlightedMessageId: StateFlow<String?> = _highlightedMessageId.asStateFlow()

    private val _messageSearchMatches = MutableStateFlow<Map<String, MessageSearchMatch>>(emptyMap())
    val messageSearchMatches: StateFlow<Map<String, MessageSearchMatch>> = _messageSearchMatches.asStateFlow()
    private var messageSearchJob: Job? = null

    // Spark Memory & Personas states
    private val _activePersonaId = MutableStateFlow(SparkMemoryEngine.defaultPersonaId.value)
    val activePersonaId: StateFlow<String> = _activePersonaId.asStateFlow()

    private val _dontUseMemoryForCurrentChat = MutableStateFlow(false)
    val dontUseMemoryForCurrentChat: StateFlow<Boolean> = _dontUseMemoryForCurrentChat.asStateFlow()

    private val _examModeForCurrentChat = MutableStateFlow(false)
    val examModeForCurrentChat: StateFlow<Boolean> = _examModeForCurrentChat.asStateFlow()

    private val _memorySuggestionsByMessageId = MutableStateFlow<Map<String, String>>(emptyMap())
    val memorySuggestionsByMessageId: StateFlow<Map<String, String>> = _memorySuggestionsByMessageId.asStateFlow()

    // Dedicated Project Workspace states
    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _activeProjectName = MutableStateFlow<String?>(null)
    val activeProjectName: StateFlow<String?> = _activeProjectName.asStateFlow()

    // Session-scoped UI animation registries (survive LazyColumn recycling and bottom-tab switches)
    val markdownRevealState = SparkMarkdownRevealState()
    val richBlockUiStateStore = com.example.ui.screens.main.output.SparkRichBlockUiStateStore()
    val seenMessageIds = mutableSetOf<String>()
    private val _responsePlansByMessageId = MutableStateFlow<Map<String, com.example.data.engine.SparkResponsePlan>>(emptyMap())
    val responsePlansByMessageId: StateFlow<Map<String, com.example.data.engine.SparkResponsePlan>> = _responsePlansByMessageId.asStateFlow()
    private val _hasPlayedHomeEntrance = MutableStateFlow(false)
    val hasPlayedHomeEntrance: StateFlow<Boolean> = _hasPlayedHomeEntrance.asStateFlow()

    fun markHomeEntrancePlayed() {
        _hasPlayedHomeEntrance.value = true
    }

    // Bounded LRU cache (max 4 sessions) of session messages for instant switching and Guest mode
    private val localSessionMessages: MutableMap<String, List<ChatMessage>> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, List<ChatMessage>>(8, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, List<ChatMessage>>?
                ): Boolean = size > MAX_LOCAL_CACHED_SESSIONS
            }
        )
    private val localGuestSessions = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, FirestoreChatSession>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, FirestoreChatSession>?
            ): Boolean = size > 24
        }
    )
    private val geminiTitledSessionIds = mutableSetOf<String>()
    private val lazyTitleSemaphore = Semaphore(5)
    private var stagedUndoMessages: List<ChatMessage> = emptyList()
    private var stagedUndoWasCurrent: Boolean = false
    private var stagedDeleteCommitJob: Job? = null

    // Tracks consumed PendingMessage IDs so rotation or recomposition never double-sends
    private val consumedPendingIds = mutableSetOf<String>()
    private var activeGenerationJob: Job? = null
    private val activeGenerationSequence = java.util.concurrent.atomic.AtomicLong(0L)
    private var activeResearchTaskId: String? = null
    private var sessionsObserverJob: Job? = null
    private var activeMessagesObserverJob: Job? = null
    private var sessionLoadJob: Job? = null
    private var networkRestoreObserverJob: Job? = null
    private var pluginOAuthObserverJob: Job? = null
    private var observedUid: String? = null
    private var memoryOwner: String? = null

    /** A direct account switch can arrive without a separate sign-out callback. */
    private fun bindChatOwner(owner: String) {
        val before = memoryOwner
        memoryOwner = owner
        if (before == null || before == owner) return
        activeGenerationSequence.incrementAndGet()
        sessionsObserverJob?.cancel()
        stagedDeleteCommitJob?.cancel()
        stagedUndoMessages = emptyList()
        stagedUndoWasCurrent = false
        _pendingUndoSession.value = null
        _sessions.value = emptyList()
        _pinnedSessionIds.value = emptySet()
        localSessionMessages.clear()
        localGuestSessions.clear()
        geminiTitledSessionIds.clear()
        scrollAnchors.clear()
        resetChat()
    }

    private fun readSessionPins(appContext: Context, uid: String, rows: List<com.example.data.local.ChatEntity>) {
        val prefs = appContext.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE)
        val legacy = prefs.getStringSet("pinned_session_ids", emptySet()).orEmpty()
        val key = "pinned_session_ids:$uid"
        val validIds = rows.mapTo(hashSetOf()) { it.id }
        val old = legacy.intersect(validIds)
        val extra = if (uid == "local_user") localGuestSessions.keys.toSet() else emptySet()
        val stored = prefs.getStringSet(key, emptySet()).orEmpty()
        if (old.isNotEmpty()) {
            prefs.edit().putStringSet(key, stored + old)
                .putStringSet("pinned_session_ids", legacy - old).apply()
        }
        _pinnedSessionIds.value = (stored + old).intersect(validIds + extra) +
            rows.filter { it.pinned }.map { it.id }
    }

    private var observedMessageSessionId: String? = null
    private var authStateListener: FirebaseAuth.AuthStateListener? = null
    private var lastSendSignature: String = ""
    private var lastSendTimestampMs: Long = 0L
    private var cachedAppContext: Context? = null

    init {
        Log.d(
            TAG,
            "ChatViewModel created: initialSavedChatId=${savedStateHandle.get<String>(KEY_ACTIVE_CHAT_ID)} " +
                "processActiveChatId=${ChatSessionManager.activeChatId.value}"
        )
        if (initialRestoredChatId != null) {
            ChatSessionManager.setActiveChat(initialRestoredChatId)
        }
    }

    private fun setActiveSessionId(sessionId: String?) {
        sessionLoadJob?.cancel()
        sessionLoadJob = null
        _sessionIssue.value = null
        _isLoadingSession.value = false
        if (_currentSessionId.value != sessionId) {
            activeMessagesObserverJob?.cancel()
            activeMessagesObserverJob = null
            observedMessageSessionId = null
        }
        _currentSessionId.value = sessionId
        savedStateHandle[KEY_ACTIVE_CHAT_ID] = sessionId
        ChatSessionManager.setActiveChat(sessionId)
        Log.d(TAG, "setActiveSessionId: activeChatId=$sessionId")
    }

    /**
     * Initializes the offline-first Room observers + SyncEngine when a signed-in user is present.
     * Safe to call multiple times from Composable LaunchedEffect.
     */
    fun initializeSessionSync(context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val prefs = appContext.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE)

        val savedModelId = prefs.getString("selected_model_id", SparkAiModel.SPARK_PRO.id)
        _selectedModel.value = SparkAiModel.fromId(savedModelId)

        val savedReasoningId = prefs.getString("reasoning_intensity_id", ReasoningIntensity.MEDIUM.id)
        _reasoningIntensity.value = ReasoningIntensity.fromId(savedReasoningId)
        com.example.data.context.SparkThinkHarderStore.init(appContext)

        if (UiPrefs.stateFlow.value.memoryAndPersonasEnabled) {
            SparkMemoryEngine.initializeIfNeeded(appContext)
            if (_currentSessionId.value == null) {
                _activePersonaId.value = SparkMemoryEngine.defaultPersonaId.value
            }
        }
        if (UiPrefs.stateFlow.value.studyToolsEnabled) {
            com.example.data.study.StudyToolsEngine.initializeIfNeeded(appContext)
        }
        if (UiPrefs.stateFlow.value.customToolsEnabled) {
            com.example.data.tools.CustomToolsEngine.initializeIfNeeded(appContext)
        }

        PersonalityRepository.initializeIfNeeded(appContext)
        SparkLocationManager.refreshState(appContext)
        SparkContactsResolver.refreshState(appContext)
        com.example.data.customize.VoiceSettingsRepository.initializeIfNeeded(appContext)
        com.example.device.DeviceCapabilityRegistry.ensureInitialized(appContext)

        startNetworkRestoreObserverIfNeeded(appContext)
        startPluginOAuthCompletionObserverIfNeeded(appContext)

        val authInstance = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }

        if (authStateListener == null && authInstance != null) {
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                val user = firebaseAuth.currentUser
                if (user != null && !user.isAnonymous) {
                    startObservingRoomAndSync(appContext, user.uid)
                } else {
                    val prevUid = observedUid
                    sessionsObserverJob?.cancel()
                    activeMessagesObserverJob?.cancel()
                    observedUid = null
                    observedMessageSessionId = null
                    _inspectorFirestorePath.value = "users/<guest>/sessions"
                    _inspectorChatCount.value = localGuestSessions.size
                    _inspectorMessageCount.value = localSessionMessages.values.sumOf { it.size }
                    _inspectorPendingCount.value = 0
                    _hasPendingWrites.value = false
                    if (prevUid != null) {
                        SyncEngine.stopSync()
                    }
                    startObservingGuestRoomSessions(appContext)
                }
            }
            authStateListener = listener
            authInstance.addAuthStateListener(listener)
        }

        val currentUser = authInstance?.currentUser
        if (currentUser != null && !currentUser.isAnonymous) {
            startObservingRoomAndSync(appContext, currentUser.uid)
        } else {
            _inspectorFirestorePath.value = "users/<guest>/sessions"
            _inspectorChatCount.value = localGuestSessions.size
            _inspectorMessageCount.value = localSessionMessages.values.sumOf { it.size }
            _inspectorPendingCount.value = 0
            startObservingGuestRoomSessions(appContext)
            val restoredId = _currentSessionId.value
            if (restoredId != null && _messages.value.isEmpty()) {
                val cached = localSessionMessages[restoredId]
                if (!cached.isNullOrEmpty()) {
                    _messages.value = cached
                    _uiState.value = ChatUiState.Success(cached.lastOrNull()?.text.orEmpty())
                } else {
                    observeRoomMessagesForSession(appContext, restoredId)
                }
            }
        }
    }

    private fun startObservingGuestRoomSessions(appContext: Context) {
        bindChatOwner("local_user")
        val dao = SparkDatabase.getInstance(appContext).chatDao()
        sessionsObserverJob?.cancel()
        sessionsObserverJob = viewModelScope.launch {
            dao.observeChatsForUser("local_user")
                .catch { e ->
                    Log.e(TAG, "Error observing local_user Room chats", e)
                }
                .collect { chatEntities ->
                    val pendingUndoId = _pendingUndoSession.value?.id
                    readSessionPins(appContext, "local_user", chatEntities)
                    val roomMapped = chatEntities
                        .filterNot { it.id == pendingUndoId }
                        .map { it.toFirestoreChatSession() }
                    val mergedById = LinkedHashMap<String, FirestoreChatSession>()
                    for (s in roomMapped) {
                        mergedById[s.id] = s
                    }
                    for ((id, s) in localGuestSessions) {
                        if (id != pendingUndoId && !mergedById.containsKey(id)) {
                            mergedById[id] = s
                        }
                    }
                    _sessions.value = mergedById.values.sortedByDescending {
                        it.updatedAt?.toDate()?.time ?: 0L
                    }
                }
        }
    }

    /**
     * Step 2: Observes network restoration to auto-send any offline-queued user messages ("sending")
     * while the chat screen is open.
     */
    private fun startNetworkRestoreObserverIfNeeded(appContext: Context) {
        if (networkRestoreObserverJob?.isActive == true) return
        networkRestoreObserverJob = viewModelScope.launch {
            var lastSeenTick = SyncEngine.networkRestoredTick.value
            SyncEngine.networkRestoredTick.collect { tick ->
                if (tick > lastSeenTick) {
                    lastSeenTick = tick
                    val activeId = _currentSessionId.value
                    val queuedUserMsg = _messages.value.lastOrNull { it.isUser && it.status == "sending" }
                    if (activeId != null && queuedUserMsg != null && !_isGenerating.value) {
                        Log.d(TAG, "Network restored while chat open: auto-sending queued message ${queuedUserMsg.id}")
                        retryQueuedUserMessage(queuedUserMsg.id, appContext)
                    }
                }
            }
        }
    }

    private fun startObservingRoomAndSync(appContext: Context, uid: String) {
        bindChatOwner(uid)
        val dbId = try {
            appContext.getString(R.string.firestore_database_id)
        } catch (_: Exception) {
            "(default)"
        }
        _inspectorFirestorePath.value = "db:$dbId / users/$uid/sessions"

        val dao = SparkDatabase.getInstance(appContext).chatDao()

        if (observedUid != uid || sessionsObserverJob?.isActive != true) {
            observedUid = uid
            sessionsObserverJob?.cancel()

            // Start bidirectional SyncEngine
            SyncEngine.startSync(appContext, uid)

            sessionsObserverJob = viewModelScope.launch {
                // Step 2: After a process death, mark any unfinished streaming/sending AI messages as "interrupted"
                if (ChatSessionManager.shouldRunProcessDeathRecovery(uid)) {
                    try {
                        val interruptedCount = dao.markUnfinishedAiMessagesInterrupted(uid)
                        if (interruptedCount > 0) {
                            Log.d(TAG, "Process-death recovery marked $interruptedCount AI messages as interrupted")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error marking unfinished AI messages interrupted", e)
                    }
                }

                // Observe pending count + SyncEngine state for sidebar sync line
                launch {
                    combine(
                        dao.observePendingSyncCount(uid),
                        SyncEngine.isSyncing,
                        SyncEngine.hasFirestorePendingWrites
                    ) { pendingCount, syncing, firestorePending ->
                        _inspectorPendingCount.value = pendingCount
                        pendingCount > 0 || syncing || firestorePending
                    }.collect { hasPending ->
                        _hasPendingWrites.value = hasPending
                    }
                }

                // Observe Storage Inspector counts
                launch {
                    dao.observeChatCount(uid).collect { count ->
                        _inspectorChatCount.value = count
                    }
                }
                launch {
                    dao.observeMessageCount(uid).collect { count ->
                        _inspectorMessageCount.value = count
                    }
                }

                // UI reads Room Flow only for the sidebar chat list
                dao.observeChatsForUser(uid)
                    .catch { e ->
                        Log.e(TAG, "Error observing Room chats for $uid", e)
                    }
                    .collect { chatEntities ->
                        val pendingUndoId = _pendingUndoSession.value?.id
                        val mapped = chatEntities
                            .filterNot { it.id == pendingUndoId }
                            .map { it.toFirestoreChatSession() }
                        _sessions.value = mapped

                        // Sync pinned IDs from Room + SharedPreferences
                        readSessionPins(appContext, uid, chatEntities)

                        val activeId = _currentSessionId.value
                        if (activeId != null) {
                            val matching = mapped.find { it.id == activeId }
                            if (matching != null && matching.title.isNotBlank()) {
                                _currentSessionTitle.value = matching.title
                            }
                        }
                    }
            }
        }

        // If we have an active session ID (e.g. restored from SavedStateHandle / ChatSessionManager), ensure Room message observer is attached
        val activeId = _currentSessionId.value
        if (!activeId.isNullOrBlank() && (observedMessageSessionId != activeId || activeMessagesObserverJob?.isActive != true)) {
            observeRoomMessagesForSession(appContext, activeId)
        }
    }

    /**
     * Attaches a live Room Flow observer for `sessionId` so the message list UI reads from Room,
     * while preserving in-memory streaming tokens and attachments during active generation.
     */
    private fun observeRoomMessagesForSession(
        appContext: Context,
        sessionId: String,
        owner: String = runCatching { Firebase.auth.currentUser?.takeUnless { it.isAnonymous }?.uid }
            .getOrNull() ?: "local_user"
    ) {
        observedMessageSessionId = sessionId
        activeMessagesObserverJob?.cancel()
        val dao = SparkDatabase.getInstance(appContext).chatDao()
        activeMessagesObserverJob = viewModelScope.launch {
            dao.observeOwnedMessages(sessionId, owner)
                // Room invalidates this query even when a different conversation changes.
                .distinctUntilChanged()
                .map { entities -> entities.map { it.decodeRoomMessage() } }
                .flowOn(Dispatchers.Default)
                .conflate()
                .catch { e ->
                    if (_currentSessionId.value == sessionId) {
                        _sessionIssue.value = "Couldn’t read this conversation on your device."
                        _isLoadingSession.value = false
                    }
                }
                .collect { rows ->
                    if (_currentSessionId.value != sessionId) return@collect
                    if (rows.isEmpty()) {
                        if (!_isGenerating.value && localSessionMessages[sessionId].isNullOrEmpty()) {
                            _messages.value = emptyList()
                            _uiState.value = ChatUiState.Idle
                        }
                        return@collect
                    }
                    // Merge with live state only after background decoding. The user message and
                    // streaming placeholder are saved separately, so Room can briefly lack the latter.
                    val current = _messages.value
                    if (_isGenerating.value) {
                        val streaming = current.lastOrNull { it.isStreaming }
                        if (streaming != null && rows.none { it.entity.id == streaming.id }) return@collect
                    }
                    _sessionIssue.value = null
                    val currentInMemoryById = current.associateBy { it.id }
                    val mapped = rows.map { row ->
                        val entity = row.entity
                        val inMemory = currentInMemoryById[entity.id]
                        if (inMemory != null && (
                                (inMemory.isStreaming && _isGenerating.value) ||
                                    (!inMemory.errorText.isNullOrBlank() && (entity.status == "failed" || entity.status == "interrupted"))
                                )
                        ) {
                            // Keep live streaming tokens and truthful error metadata in UI without Room overwrites
                            inMemory
                        } else {
                            row.toUiChatMessage(inMemory)
                        }
                    }
                    localSessionMessages[sessionId] = mapped
                    _messages.value = mapped
                    _isLoadingSession.value = false
                    if (!_isGenerating.value) {
                        val latestMsg = mapped.lastOrNull()
                        val latestErr = latestMsg?.errorText
                        if (!latestErr.isNullOrBlank()) {
                            _uiState.value = ChatUiState.Error(latestErr)
                        } else {
                            _uiState.value = ChatUiState.Success(latestMsg?.text.orEmpty())
                        }
                    }
                }
        }
    }

    private data class DecodedRoomMessage(
        val entity: MessageEntity,
        val queries: List<String>,
        val memoryIds: List<String>,
        val attachments: List<HomeAttachment>,
        val activitySummary: CompactRunActivitySummary?
    )

    private fun decodeStringList(json: String): List<String> {
        if (json.isBlank() || json == "[]") return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun MessageEntity.decodeRoomMessage(): DecodedRoomMessage {
        val attachments = buildList<HomeAttachment> {
            if (attachmentsMeta.isBlank() || attachmentsMeta == "[]") return@buildList
            try {
                val arr = JSONArray(attachmentsMeta)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri")
                    if (uri.isNotBlank()) {
                        add(
                            HomeAttachment(
                                uri = Uri.parse(uri),
                                name = obj.optString("name", "Attachment"),
                                isImage = obj.optBoolean("isImage", false),
                                mimeType = obj.optString("mimeType", "application/octet-stream")
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Keep readable messages even when older attachment metadata is malformed.
            }
        }
        return DecodedRoomMessage(
            entity = this,
            queries = decodeStringList(webSearchQueriesJson),
            memoryIds = decodeStringList(usedMemoryIdsJson),
            attachments = attachments,
            activitySummary = if (messageType == "homework_stepper") {
                null
            } else {
                ActivityHumanizer.parseCompactSummaryFromJson(variants)
            }
        )
    }

    private fun DecodedRoomMessage.toUiChatMessage(existingInMemory: ChatMessage?): ChatMessage = with(entity) {
        val effectiveUsedMemoryIds = memoryIds.ifEmpty { existingInMemory?.usedMemoryIds.orEmpty() }
        val parsedAttachments = existingInMemory?.attachments?.takeIf { it.isNotEmpty() } ?: attachments
        val effectiveErrorText = when {
            existingInMemory?.errorText != null -> existingInMemory.errorText
            status == "failed" -> "Failed to generate response"
            else -> null
        }

        val effectiveVariantsJson = if (variants.isNotBlank() && variants != "[]") {
            variants
        } else {
            existingInMemory?.variantsJson ?: "[]"
        }
        val effectiveActivitySummary = existingInMemory?.persistedActivitySummary ?: activitySummary
            ?: if (messageType != "homework_stepper" && variants != effectiveVariantsJson) {
                ActivityHumanizer.parseCompactSummaryFromJson(effectiveVariantsJson)
            } else null
        val effectiveActivityTitle = existingInMemory?.activitySummaryTitle ?: effectiveActivitySummary?.title

        ChatMessage(
            id = id,
            isUser = role == "user",
            text = text,
            attachments = parsedAttachments,
            inlineAttachments = existingInMemory?.inlineAttachments.orEmpty(),
            selectedTool = existingInMemory?.selectedTool,
            usedWebSearch = usedWebSearch || (effectiveActivitySummary?.sources?.size ?: 0) > 0,
            isSearchingWeb = false,
            isStreaming = status == "streaming" && _isGenerating.value,
            thinkingStageText = if (status == "streaming" && _isGenerating.value) existingInMemory?.thinkingStageText else null,
            webSearchQueries = queries,
            groundingSources = existingInMemory?.groundingSources?.takeIf { it.isNotEmpty() }
                ?: effectiveActivitySummary?.sources?.map { chip ->
                    WebSourceChip(chip.title, chip.url, chip.domain, chip.snippet, chip.pageRead)
                }.orEmpty(),
            errorText = effectiveErrorText,
            isBusyError = existingInMemory?.isBusyError ?: false,
            rating = rating,
            dislikeReason = dislikeReason,
            messageType = messageType,
            linkedChatId = linkedChatId,
            linkedMessageId = linkedMessageId,
            linkedChatTitle = linkedChatTitle,
            linkedFullText = existingInMemory?.linkedFullText,
            followUpQuestions = existingInMemory?.followUpQuestions.orEmpty(),
            activityEvents = existingInMemory?.activityEvents.orEmpty(),
            activitySummaryTitle = effectiveActivityTitle,
            workStartedAtMs = existingInMemory?.workStartedAtMs,
            workCompletedAtMs = existingInMemory?.workCompletedAtMs,
            persistedActivitySummary = effectiveActivitySummary,
            usedMemoryIds = effectiveUsedMemoryIds,
            attachmentsMetaJson = if (attachmentsMeta.isNotBlank() && attachmentsMeta != "[]") attachmentsMeta else existingInMemory?.attachmentsMetaJson ?: "[]",
            variantsJson = effectiveVariantsJson,
            status = status,
            createdAtClient = createdAtClient
        )
    }

    private fun serializeAttachmentsMeta(attachments: List<HomeAttachment>): String {
        return com.example.data.smartinput.SmartInputEngine.serializeAttachmentsMetadataOnly(attachments)
    }

    /**
     * Step 2: Sign-out stops sync and deletes that uid's local rows in Room (cloud copy stays).
     */
    fun onUserSignedOut(context: Context, previousUid: String?) {
        val uidToClear = previousUid ?: observedUid
        Log.d(TAG, "onUserSignedOut: clearing local Room rows for uid=$uidToClear")
        sessionsObserverJob?.cancel()
        activeMessagesObserverJob?.cancel()
        observedUid = null
        observedMessageSessionId = null
        localSessionMessages.clear()
        scrollAnchors.clear()
        localGuestSessions.clear()
        resetChat()
        SyncEngine.onUserSignOut(context.applicationContext, uidToClear)
        _sessions.value = emptyList()
        _inspectorChatCount.value = 0
        _inspectorMessageCount.value = 0
        _inspectorPendingCount.value = 0
        _inspectorFirestorePath.value = "users/<guest>/sessions"
    }

    /**
     * Step 4: Force sync button in Account Storage Inspector.
     */
    fun forceSync(context: Context) {
        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        Log.d(TAG, "Storage Inspector Force Sync triggered for uid=$uid")
        SyncEngine.forceSync(context.applicationContext, uid)
    }

    fun clearTransientUiCaches() {
        markdownRevealState.clearAll()
        richBlockUiStateStore.clearAll()
        clearSparkMarkdownCaches()
        com.example.data.chat.output.SparkImageServiceClient.clearCaches()
        com.example.data.chat.output.SparkPageMediaCache.clearAll()
        com.example.ui.screens.main.output.SparkWebViewPool.clearAll()
        com.example.ui.screens.main.output.SparkUiSnapshotCache.clear()
    }

    override fun onCleared() {
        super.onCleared()
        clearTransientUiCaches()
        localSessionMessages.clear()
        scrollAnchors.clear()
        _responsePlansByMessageId.value = emptyMap()
        authStateListener?.let { listener ->
            try {
                Firebase.auth.removeAuthStateListener(listener)
            } catch (_: Exception) {
            }
        }
    }


    @Volatile private var sparkAccess = SparkAccess()

    internal fun applyAccess(next: SparkAccess) {
        if (sparkAccess == next) return
        sparkAccess = next
        if (!toolAllowed(_selectedTool.value)) clearSelectedTool()
        if (!next.allows(SparkPlace.RESEARCH)) {
            _isWebSearchEnabled.value = false
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.AUTO
            _selectedResearchDepth.value = null
        }
        if (!next.allows(SparkPlace.PROJECTS)) clearActiveProjectContext()
    }

    private fun toolAllowed(tool: SelectedTool?): Boolean = when (val id = tool?.id) {
        null -> true
        "deep_research", "web_search", GeminiConstants.TOOL_ID_TRUTH_CHECK -> sparkAccess.allows(SparkPlace.RESEARCH)
        "image_generator", "create_image" -> sparkAccess.allows(SparkPlace.IMAGES)
        else -> !id.startsWith(com.example.data.plugins.PluginAgentBridge.TOOL_PREFIX_PLUGIN) || sparkAccess.allows(SparkPlace.PLUGINS)
    }

    private fun requireAllowed(tool: SelectedTool?): Boolean {
        if (toolAllowed(tool)) return true
        showStatusMessage("This tool is unavailable for your account.")
        return false
    }

    fun selectTool(tool: SelectedTool?) {
        if (!requireAllowed(tool)) return
        val normalizedTool = when (tool?.id) {
            GeminiConstants.TOOL_ID_LANGUAGE_MORPH -> {
                if (tool.subOption.isNullOrBlank()) tool.copy(subOption = GeminiConstants.LANGUAGE_MORPH_OPTIONS.first()) else tool
            }
            GeminiConstants.TOOL_ID_EXPLAIN_LEVEL -> {
                if (tool.subOption.isNullOrBlank()) tool.copy(subOption = "Student") else tool
            }
            else -> tool
        }
        _selectedTool.value = normalizedTool
        if (normalizedTool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK) {
            _isWebSearchEnabled.value = true
        }
    }

    fun startToolMode(tool: SelectedTool) {
        if (!requireAllowed(tool)) return
        resetChat()
        selectTool(tool)
    }

    fun updateToolSubOption(subOption: String) {
        _selectedTool.update { current ->
            current?.copy(subOption = subOption)
        }
    }

    fun clearSelectedTool() {
        _selectedTool.value = null
    }

    fun toggleWebSearch() {
        if (!(sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null))) {
            _isWebSearchEnabled.value = false
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.FORCE_OFF
            showStatusMessage(com.example.data.family.ParentalControlsManager.WEB_SEARCH_RESTRICTED_MESSAGE)
            return
        }
        if (_selectedTool.value?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK) {
            _isWebSearchEnabled.value = true
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.FORCE_ON
            return
        }
        val next = !_isWebSearchEnabled.value
        _isWebSearchEnabled.value = next
        _perMessageWebOverride.value = if (next) {
            com.example.data.engine.PerMessageWebOverride.FORCE_ON
        } else {
            com.example.data.engine.PerMessageWebOverride.FORCE_OFF
        }
    }

    fun setWebSearchEnabled(enabled: Boolean) {
        if (enabled && !(sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null))) {
            _isWebSearchEnabled.value = false
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.FORCE_OFF
            showStatusMessage(com.example.data.family.ParentalControlsManager.WEB_SEARCH_RESTRICTED_MESSAGE)
            return
        }
        if (_selectedTool.value?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK) {
            _isWebSearchEnabled.value = true
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.FORCE_ON
            return
        }
        _isWebSearchEnabled.value = enabled
        _perMessageWebOverride.value = if (enabled) {
            com.example.data.engine.PerMessageWebOverride.FORCE_ON
        } else {
            com.example.data.engine.PerMessageWebOverride.FORCE_OFF
        }
    }

    fun setPerMessageWebOverride(override: com.example.data.engine.PerMessageWebOverride) {
        if (override == com.example.data.engine.PerMessageWebOverride.FORCE_ON &&
            !(sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null))
        ) {
            _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.FORCE_OFF
            _isWebSearchEnabled.value = false
            showStatusMessage(com.example.data.family.ParentalControlsManager.WEB_SEARCH_RESTRICTED_MESSAGE)
            return
        }
        _perMessageWebOverride.value = override
        _isWebSearchEnabled.value = when (override) {
            com.example.data.engine.PerMessageWebOverride.FORCE_ON -> true
            com.example.data.engine.PerMessageWebOverride.FORCE_OFF -> false
            com.example.data.engine.PerMessageWebOverride.AUTO -> false
        }
    }

    fun setResearchDepthTier(tier: com.example.data.engine.ResearchDepthTier?) {
        _selectedResearchDepth.value = tier.takeIf { sparkAccess.allows(SparkPlace.RESEARCH) }
    }

    fun addAttachments(newItems: List<HomeAttachment>) {
        if (newItems.isEmpty()) return
        _attachments.update { current -> (current + newItems).take(6) }
    }

    fun setAttachments(newItems: List<HomeAttachment>) {
        _attachments.value = newItems.take(6)
    }

    fun clearAttachments() {
        val ids = _attachments.value.map { it.id }
        _attachments.value = emptyList()
        ids.forEach { com.example.data.workspace.SparkAttachmentQueueManager.remove(it) }
    }

    fun removeAttachment(id: String) {
        _attachments.update { current -> current.filterNot { it.id == id } }
        com.example.data.workspace.SparkAttachmentQueueManager.remove(id)
    }

    fun setShowAttachPopup(show: Boolean) {
        _showAttachPopup.value = show
    }

    fun setListening(listening: Boolean) {
        _isListening.value = listening
        if (!listening) {
            _voiceAmplitude.value = 0f
        }
    }

    fun updateVoiceAmplitude(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
        _voiceAmplitude.value = normalized
    }

    fun showStatusMessage(message: String?) {
        _statusMessage.value = message
    }

    /**
     * Step 3: Alias for selectSession so callers using loadChat(chatId, context) work identically.
     */
    fun loadChat(chatId: String, context: Context) {
        selectSession(chatId, context)
    }

    /**
     * Loads a past chat session from Room (instantly) and refreshes from Firestore in background.
     * Opening an old chat NEVER creates a new chat.
     */
    fun selectSession(sessionId: String, context: Context) {
        selectSession(sessionId, context, SyncEngine.historySource(context))
    }

    internal fun selectSession(sessionId: String, context: Context, history: SessionHistory) {
        if (sessionId.isBlank()) return
        bindChatOwner(history.uid ?: "local_user")
        val appContext = context.applicationContext
        cachedAppContext = appContext

        val previousSessionId = _currentSessionId.value
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _showAttachPopup.value = false
        if (previousSessionId != sessionId) {
            clearTransientUiCaches()
            _responsePlansByMessageId.value = emptyMap()
        }
        ChatSessionManager.hasHandledColdStart = true

        val sessionMeta = _sessions.value.find { it.id == sessionId } ?: localGuestSessions[sessionId]
        setActiveSessionId(sessionId)
        _currentSessionTitle.value = sessionMeta?.title?.ifBlank { "Conversation" } ?: "Conversation"
        _activePersonaId.value = sessionMeta?.personaId?.ifBlank { SparkMemoryEngine.defaultPersonaId.value }
            ?: SparkMemoryEngine.defaultPersonaId.value
        _dontUseMemoryForCurrentChat.value = sessionMeta?.dontUseMemory ?: false
        _examModeForCurrentChat.value = sessionMeta?.examMode ?: false

        if (sessionMeta?.selectedToolId != null && sessionMeta.selectedToolLabel != null) {
            _selectedTool.value = SelectedTool(
                id = sessionMeta.selectedToolId,
                label = sessionMeta.selectedToolLabel,
                prompt = ""
            )
        } else {
            _selectedTool.value = null
        }

        // Immediately display in-memory cached messages if available
        val cached = localSessionMessages[sessionId]
        if (previousSessionId != sessionId) {
            _linkedConversationContext.value = cached?.firstOrNull { it.messageType == "linked" }?.linkedFullText
        }
        if (!cached.isNullOrEmpty()) {
            _messages.value = cached
            _uiState.value = ChatUiState.Success(cached.lastOrNull()?.text.orEmpty())
        } else if (previousSessionId != sessionId) {
            _messages.value = emptyList()
            _uiState.value = ChatUiState.Idle
        }

        val owner = history.uid ?: "local_user"

        // The observer delivers both the initial Room snapshot and subsequent Firestore merges.
        _isLoadingSession.value = _messages.value.isEmpty()
        observeRoomMessagesForSession(appContext, sessionId, owner)

        sessionLoadJob = viewModelScope.launch {
            try {
                val linkedProject = if (!sparkAccess.allows(SparkPlace.PROJECTS)) null else runCatching {
                    com.example.data.projects.ProjectsWorkspaceEngine.getProjectForChatOnce(appContext, sessionId)
                }.getOrNull()
                ensureActive()
                _activeProjectId.value = linkedProject?.id?.takeIf { sparkAccess.allows(SparkPlace.PROJECTS) }
                _activeProjectName.value = linkedProject?.name?.takeIf { sparkAccess.allows(SparkPlace.PROJECTS) }

                val dao = SparkDatabase.getInstance(appContext).chatDao()
                val roomChat = dao.getChatById(sessionId)
                ensureActive()
                if (roomChat != null && roomChat.uid == owner) {
                    if (roomChat.title.isNotBlank()) {
                        _currentSessionTitle.value = roomChat.title
                    }
                    _activePersonaId.value = roomChat.personaId.ifBlank { SparkMemoryEngine.defaultPersonaId.value }
                    _dontUseMemoryForCurrentChat.value = roomChat.dontUseMemory
                    _examModeForCurrentChat.value = roomChat.examMode
                }
                val issue = history.refresh(sessionId)
                ensureActive()
                // The Firestore merge returns before Room may emit its first decoded page.
                // Do not flash the greeting in between those two callbacks.
                if (_messages.value.isEmpty() && !dao.hasOwnedMessages(sessionId, owner)) {
                    ensureActive()
                    if (_currentSessionId.value == sessionId && _messages.value.isEmpty()) {
                        _sessionIssue.value = issue
                        _isLoadingSession.value = false
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (isActive && _currentSessionId.value == sessionId && _messages.value.isEmpty()) {
                    _sessionIssue.value = "Couldn’t open this conversation. Try again."
                    _isLoadingSession.value = false
                }
            }
        }
    }

    /**
     * Stages deletion of a chat session and displays an Undo snackbar in the sidebar.
     * Commits deletion to Room tombstone + Firestore after 4.2s if Undo is not tapped.
     */
    fun deleteSession(sessionId: String, context: Context) {
        val appContext = context.applicationContext
        _pendingUndoSession.value?.let { previousPending ->
            stagedDeleteCommitJob?.cancel()
            commitPermanentDelete(previousPending.id, appContext)
        }

        val sessionToDelete = _sessions.value.find { it.id == sessionId }
            ?: localGuestSessions[sessionId]
            ?: FirestoreChatSession(id = sessionId, title = "Chat")

        stagedUndoMessages = localSessionMessages[sessionId].orEmpty()
        stagedUndoWasCurrent = (_currentSessionId.value == sessionId)
        _pendingUndoSession.value = sessionToDelete

        localSessionMessages.remove(sessionId)
        localGuestSessions.remove(sessionId)
        _sessions.update { list -> list.filterNot { it.id == sessionId } }

        if (stagedUndoWasCurrent) {
            resetChat()
        }

        stagedDeleteCommitJob?.cancel()
        stagedDeleteCommitJob = viewModelScope.launch {
            kotlinx.coroutines.delay(4200L)
            val stillPending = _pendingUndoSession.value
            if (stillPending != null && stillPending.id == sessionId) {
                _pendingUndoSession.value = null
                commitPermanentDelete(sessionId, appContext)
                val uid = try { Firebase.auth.currentUser?.uid } catch (_: Exception) { null }
                com.example.data.space.SpaceSearchEngine.removeBySourceIdAsync(appContext, uid, sessionId)
            }
        }
    }

    /**
     * Restores the most recently deleted session when the user taps "Undo" in the sidebar snackbar.
     */
    fun undoDeleteSession(context: Context) {
        val restored = _pendingUndoSession.value ?: return
        stagedDeleteCommitJob?.cancel()
        stagedDeleteCommitJob = null
        _pendingUndoSession.value = null

        if (stagedUndoMessages.isNotEmpty()) {
            localSessionMessages[restored.id] = stagedUndoMessages
        }
        localGuestSessions[restored.id] = restored

        _sessions.update { current ->
            (listOf(restored) + current.filterNot { it.id == restored.id }).sortedByDescending {
                it.updatedAt?.toDate()?.time ?: 0L
            }
        }

        if (stagedUndoWasCurrent || _currentSessionId.value == null) {
            setActiveSessionId(restored.id)
            _currentSessionTitle.value = restored.title.ifBlank { "Conversation" }
            if (stagedUndoMessages.isNotEmpty()) {
                _messages.value = stagedUndoMessages
                _uiState.value = ChatUiState.Success(stagedUndoMessages.lastOrNull()?.text.orEmpty())
            } else {
                selectSession(restored.id, context)
            }
        }
    }

    private fun commitPermanentDelete(sessionId: String, appContext: Context) {
        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        viewModelScope.launch {
            if (uid != null) {
                ChatRepository(appContext).deleteSession(sessionId, uid)
            } else {
                val dao = SparkDatabase.getInstance(appContext).chatDao()
                dao.deleteMessagesForChat(sessionId)
                dao.deleteChatPermanently(sessionId)
            }
        }
    }

    /**
     * Toggles whether a session is pinned in the sidebar and persists the pin set in Room + SharedPreferences.
     */
    fun togglePinSession(sessionId: String, context: Context) {
        val appContext = context.applicationContext
        val isNowPinned: Boolean
        val updated = _pinnedSessionIds.value.toMutableSet().apply {
            isNowPinned = if (!add(sessionId)) {
                remove(sessionId)
                false
            } else {
                true
            }
        }.toSet()
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        val owner = uid ?: "local_user"
        if (memoryOwner != null && memoryOwner != owner) return
        _pinnedSessionIds.value = updated
        appContext.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("pinned_session_ids:$owner", updated)
            .apply()
        viewModelScope.launch {
            val dao = SparkDatabase.getInstance(appContext).chatDao()
            val existing = dao.getChatById(sessionId)
            if (existing != null && existing.uid == owner) {
                dao.upsertChat(
                    existing.copy(
                        pinned = isNowPinned,
                        updatedAt = System.currentTimeMillis(),
                        syncState = "pending"
                    )
                )
                if (uid != null) {
                    SyncEngine.schedulePushPending(appContext, uid)
                }
            }
        }
    }

    /**
     * Renames a session locally in Room and schedules sync to Firestore.
     */
    fun renameSession(sessionId: String, newTitle: String, context: Context) {
        val safeTitle = newTitle.trim().take(120)
        if (safeTitle.isEmpty()) return
        geminiTitledSessionIds.add(sessionId)

        if (_currentSessionId.value == sessionId) {
            _currentSessionTitle.value = safeTitle
        }

        _sessions.update { list ->
            list.map { session ->
                if (session.id == sessionId) session.copy(title = safeTitle) else session
            }
        }

        localGuestSessions[sessionId]?.let { guest ->
            localGuestSessions[sessionId] = guest.copy(title = safeTitle)
        }

        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val appContext = context.applicationContext
        val targetSession = _sessions.value.find { it.id == sessionId }
        viewModelScope.launch {
            if (currentUser != null && !currentUser.isAnonymous) {
                ChatRepository(appContext).updateSessionSummary(
                    sessionId = sessionId,
                    title = safeTitle,
                    lastMessagePreview = targetSession?.lastMessagePreview.orEmpty(),
                    messageCount = targetSession?.messageCount ?: 1,
                    selectedToolId = targetSession?.selectedToolId,
                    selectedToolLabel = targetSession?.selectedToolLabel,
                    targetUserId = currentUser.uid
                )
            } else {
                val dao = SparkDatabase.getInstance(appContext).chatDao()
                val existing = dao.getChatById(sessionId)
                if (existing != null) {
                    dao.upsertChat(existing.copy(title = safeTitle, updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }

    fun renameCurrentChat(newTitle: String, context: Context) {
        val safeTitle = newTitle.trim().take(120)
        if (safeTitle.isEmpty()) return
        val existingId = _currentSessionId.value
        if (!existingId.isNullOrBlank()) {
            renameSession(existingId, safeTitle, context)
        } else {
            val newId = UUID.randomUUID().toString()
            setActiveSessionId(newId)
            _currentSessionTitle.value = safeTitle
            geminiTitledSessionIds.add(newId)
        }
    }

    fun togglePinCurrentChat(context: Context) {
        val existingId = _currentSessionId.value ?: UUID.randomUUID().toString().also {
            setActiveSessionId(it)
        }
        togglePinSession(existingId, context)
    }

    fun deleteCurrentChat(context: Context) {
        val existingId = _currentSessionId.value
        if (!existingId.isNullOrBlank()) {
            deleteSession(existingId, context)
        } else {
            resetChat()
        }
    }

    fun selectModel(model: SparkAiModel, context: Context? = null) {
        _selectedModel.value = model
        context?.applicationContext?.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("selected_model_id", model.id)
            ?.apply()
    }

    fun setReasoningIntensity(intensity: ReasoningIntensity, context: Context? = null) {
        _reasoningIntensity.value = intensity
        context?.applicationContext?.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("reasoning_intensity_id", intensity.id)
            ?.apply()
    }

    /**
     * Cleanly toggles Think Harder for the current task without permanently overwriting
     * the user's saved base [ReasoningIntensity] preference.
     */
    fun toggleThinkHarderForCurrentTask(context: Context) {
        val appContext = context.applicationContext
        com.example.data.context.SparkThinkHarderStore.init(appContext)
        val sessionId = _currentSessionId.value
        val currentThink = com.example.data.context.SparkThinkHarderStore.state.value
        val isActive = currentThink.isEffectiveForConversation(sessionId) ||
            _reasoningIntensity.value == ReasoningIntensity.HIGH
        if (isActive) {
            com.example.data.context.SparkThinkHarderStore.disable(appContext)
            if (_reasoningIntensity.value == ReasoningIntensity.HIGH) {
                setReasoningIntensity(ReasoningIntensity.MEDIUM, appContext)
            }
        } else {
            com.example.data.context.SparkThinkHarderStore.enableForCurrentTask(
                context = appContext,
                conversationId = sessionId
            )
        }
    }

    /**
     * Part A: Sets the active persona for the current chat and persists it to Room + Firestore.
     */
    fun selectPersonaForCurrentChat(personaId: String, context: Context) {
        val safePersonaId = personaId.ifBlank { "default" }
        _activePersonaId.value = safePersonaId
        val sessionId = _currentSessionId.value ?: return
        localGuestSessions[sessionId]?.let { g ->
            localGuestSessions[sessionId] = g.copy(personaId = safePersonaId)
        }
        _sessions.update { list ->
            list.map { s -> if (s.id == sessionId) s.copy(personaId = safePersonaId) else s }
        }
        val appContext = context.applicationContext
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        viewModelScope.launch {
            ChatRepository(appContext).updateSessionPersona(sessionId, safePersonaId, uid.orEmpty())
        }
    }

    /**
     * Part B: Toggles "Don't use memory" for the current chat and persists it to Room + Firestore.
     */
    fun setDontUseMemoryForCurrentChat(dontUse: Boolean, context: Context) {
        _dontUseMemoryForCurrentChat.value = dontUse
        val sessionId = _currentSessionId.value ?: return
        localGuestSessions[sessionId]?.let { g ->
            localGuestSessions[sessionId] = g.copy(dontUseMemory = dontUse)
        }
        _sessions.update { list ->
            list.map { s -> if (s.id == sessionId) s.copy(dontUseMemory = dontUse) else s }
        }
        val appContext = context.applicationContext
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        viewModelScope.launch {
            ChatRepository(appContext).updateSessionDontUseMemory(sessionId, dontUse, uid.orEmpty())
        }
    }

    /**
     * Study Tools Part C: Toggles "Exam mode" for the current chat (concise answers & key points only)
     * and persists it to Room + Firestore.
     */
    fun setExamModeForCurrentChat(enabled: Boolean, context: Context) {
        _examModeForCurrentChat.value = enabled
        val sessionId = _currentSessionId.value ?: return
        localGuestSessions[sessionId]?.let { g ->
            localGuestSessions[sessionId] = g.copy(examMode = enabled)
        }
        _sessions.update { list ->
            list.map { s -> if (s.id == sessionId) s.copy(examMode = enabled) else s }
        }
        val appContext = context.applicationContext ?: context
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        viewModelScope.launch {
            ChatRepository(appContext).updateSessionExamMode(sessionId, enabled, uid.orEmpty())
        }
    }

    /**
     * Suite 1 Part B: Reads a link using SmartInputEngine (URL context / YouTube video understanding + 24h cache)
     * and appends a Link Card + summary to the active chat.
     */
    fun readLinkInChat(url: String, context: Context) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext

        val isNewSession = _currentSessionId.value == null
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString()
        if (isNewSession) {
            setActiveSessionId(sessionId)
            val domain = com.example.data.smartinput.SmartInputEngine.extractDomain(cleanUrl)
            _currentSessionTitle.value = "Link: $domain"
        }

        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = "Read this link: $cleanUrl",
            status = "done",
            createdAtClient = now
        )
        val aiMsgId = UUID.randomUUID().toString()
        val placeholderAi = ChatMessage(
            id = aiMsgId,
            isUser = false,
            text = "",
            isStreaming = true,
            thinkingStageText = "Reading link (${com.example.data.smartinput.SmartInputEngine.extractDomain(cleanUrl)})...",
            status = "streaming",
            createdAtClient = now + 1L
        )

        _messages.update { prev -> prev + userMsg + placeholderAi }
        localSessionMessages[sessionId] = _messages.value
        _isGenerating.value = true
        _uiState.value = ChatUiState.Loading

        persistUserMessageForSession(
            sessionId = sessionId,
            isNewSession = isNewSession,
            sessionTitle = _currentSessionTitle.value,
            userMessage = userMsg,
            aiPlaceholderMessage = placeholderAi,
            tool = _selectedTool.value,
            context = appContext
        )

        viewModelScope.launch {
            try {
                val entry = com.example.data.smartinput.SmartInputEngine.readLink(
                    context = appContext,
                    url = cleanUrl
                )
                val metaJson = com.example.data.smartinput.SmartInputEngine.serializeAttachmentsMetadataOnly(
                    attachments = emptyList(),
                    linkCard = entry
                )
                val formattedBody = buildString {
                    appendLine("### ${entry.title}")
                    appendLine(entry.summary)
                    if (entry.keyPoints.isNotBlank()) {
                        appendLine()
                        appendLine("**Key Points**")
                        appendLine(entry.keyPoints)
                    }
                }.trim()

                updateAiMessage(sessionId, aiMsgId) {
                    it.copy(
                        text = formattedBody,
                        isStreaming = false,
                        thinkingStageText = null,
                        attachmentsMetaJson = metaJson,
                        status = "done"
                    )
                }
                _uiState.value = ChatUiState.Success(formattedBody)
                persistAiMessageWithMeta(
                    sessionId = sessionId,
                    aiMessageId = aiMsgId,
                    finalText = formattedBody,
                    attachmentsMetaJson = metaJson,
                    messageType = "link_reader",
                    variantsJson = "[]",
                    createdAtClient = now + 1L,
                    context = appContext
                )
            } finally {
                _isGenerating.value = false
            }
        }
    }

    /**
     * Suite 1 Part D: Appends a processed Voice Note transcript/summary/action items to the current chat.
     * Raw audio is never synced or logged.
     */
    fun recordVoiceNoteResult(
        userLabel: String,
        aiResponse: String,
        context: Context
    ) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        val isNewSession = _currentSessionId.value == null
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString()
        if (isNewSession) {
            setActiveSessionId(sessionId)
            _currentSessionTitle.value = "Voice Note"
        }

        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = userLabel,
            status = "done",
            createdAtClient = now
        )
        val aiMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = aiResponse,
            messageType = "voice_note",
            status = "done",
            createdAtClient = now + 1L
        )
        _messages.update { prev -> prev + userMsg + aiMsg }
        localSessionMessages[sessionId] = _messages.value
        _uiState.value = ChatUiState.Success(aiResponse)

        persistUserMessageForSession(
            sessionId = sessionId,
            isNewSession = isNewSession,
            sessionTitle = _currentSessionTitle.value,
            userMessage = userMsg,
            aiPlaceholderMessage = null,
            tool = _selectedTool.value,
            context = appContext
        )
        persistAiMessageWithMeta(
            sessionId = sessionId,
            aiMessageId = aiMsg.id,
            finalText = aiResponse,
            attachmentsMetaJson = "[]",
            messageType = "voice_note",
            variantsJson = "[]",
            createdAtClient = now + 1L,
            context = appContext
        )
    }

    /**
     * Suite 2 Part A: Appends a Step Reveal Homework Solver card to the current chat.
     */
    fun recordHomeworkSolution(
        userPrompt: String,
        payload: com.example.data.study.HomeworkSolutionPayload,
        context: Context
    ) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        val isNewSession = _currentSessionId.value == null
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString()
        if (isNewSession) {
            setActiveSessionId(sessionId)
            _currentSessionTitle.value = "${payload.subject} Solver"
        }

        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = userPrompt.ifBlank { "[${payload.subject}] Solve step by step" },
            status = "done",
            createdAtClient = now
        )
        val summaryText = buildString {
            appendLine("**${payload.subject} Step-by-Step Solution** (${payload.steps.size} steps)")
            payload.steps.forEachIndexed { idx, s ->
                appendLine("${idx + 1}. **${s.title}**: ${s.explanation}")
            }
            if (payload.finalAnswer.isNotBlank()) {
                appendLine()
                appendLine("**Final Answer:** ${payload.finalAnswer}")
            }
        }.trim()
        val variantsStr = payload.toJsonString()
        val aiMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = summaryText,
            messageType = "homework_stepper",
            variantsJson = variantsStr,
            status = "done",
            createdAtClient = now + 1L
        )
        _messages.update { prev -> prev + userMsg + aiMsg }
        localSessionMessages[sessionId] = _messages.value
        _uiState.value = ChatUiState.Success(summaryText)

        persistUserMessageForSession(
            sessionId = sessionId,
            isNewSession = isNewSession,
            sessionTitle = _currentSessionTitle.value,
            userMessage = userMsg,
            aiPlaceholderMessage = null,
            tool = _selectedTool.value,
            context = appContext
        )
        persistAiMessageWithMeta(
            sessionId = sessionId,
            aiMessageId = aiMsg.id,
            finalText = summaryText,
            attachmentsMetaJson = "[]",
            messageType = "homework_stepper",
            variantsJson = variantsStr,
            createdAtClient = now + 1L,
            context = appContext
        )
    }

    private fun persistAiMessageWithMeta(
        sessionId: String,
        aiMessageId: String,
        finalText: String,
        attachmentsMetaJson: String,
        messageType: String,
        variantsJson: String,
        createdAtClient: Long,
        context: Context
    ) {
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val isSignedIn = currentUser != null && !currentUser.isAnonymous
        if (!isSignedIn) return
        val uid = currentUser!!.uid
        val appContext = context.applicationContext ?: context
        viewModelScope.launch {
            val repo = ChatRepository(appContext)
            repo.saveMessage(
                sessionId = sessionId,
                role = "model",
                text = finalText,
                messageId = aiMessageId,
                createdAtClient = createdAtClient,
                status = "done",
                attachmentsMeta = attachmentsMetaJson,
                messageType = messageType,
                targetUserId = uid
            )
            if (variantsJson.isNotBlank() && variantsJson != "[]") {
                try {
                    val dao = SparkDatabase.getInstance(appContext).chatDao()
                    val existing = dao.getMessagesForChatOnce(sessionId).firstOrNull { it.id == aiMessageId }
                    if (existing != null) {
                        dao.upsertMessage(existing.copy(variants = variantsJson))
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Part B: Saves a suggested memory fact ONLY when the user explicitly taps Save.
     */
    fun acceptMemorySuggestion(messageId: String, fact: String, context: Context) {
        val sessionId = _currentSessionId.value.orEmpty()
        val sessionTitle = _currentSessionTitle.value.ifBlank { "Chat" }
        val saveResult = SparkMemoryEngine.addMemoryChecked(
            context = context,
            content = fact,
            category = MemoryCategory.PREFERENCE.displayName,
            sourceChatId = sessionId,
            sourceChatTitle = sessionTitle
        )
        val saved = saveResult.memory
        _memorySuggestionsByMessageId.update { it - messageId }
        if (saveResult.wasNewlySaved && saved != null && sessionId.isNotBlank()) {
            val memEvent = ActivityEvent(
                conversationId = sessionId,
                researchTaskId = messageId,
                agentName = "MemoryEngine",
                toolName = "memory_save",
                operation = "Added to memory",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf(
                    "memoryId" to saved.id,
                    "memoryText" to saved.content
                )
            )
            updateAiMessage(sessionId, messageId) { msg ->
                val updatedEvents = msg.activityEvents + memEvent
                val rebuilt = ActivityHumanizer.buildSummary(
                    events = updatedEvents,
                    sources = msg.groundingSources.map { src ->
                        SourceDomainChip(src.uri, src.title, src.domain, src.snippet, src.pageRead)
                    },
                    isStreaming = false,
                    hasAnswerStarted = true,
                    customTitle = msg.activitySummaryTitle
                ).copy(elapsedMs = msg.persistedActivitySummary?.elapsedMs)
                val newJson = ActivityHumanizer.serializeCompactSummaryToJson(rebuilt)
                msg.copy(
                    activityEvents = updatedEvents,
                    activitySummaryTitle = rebuilt.title,
                    persistedActivitySummary = rebuilt,
                    usedMemoryIds = (msg.usedMemoryIds + saved.id).distinct(),
                    variantsJson = if (newJson != "[]") newJson else msg.variantsJson
                )
            }
        }
    }

    fun dismissMemorySuggestion(messageId: String) {
        _memorySuggestionsByMessageId.update { it - messageId }
    }

    fun removeUsedMemory(memoryId: String, context: Context) {
        SparkMemoryEngine.deleteMemory(context, memoryId)
    }

    /**
     * Step 3: Home handoff always starts a NEW chat and auto-sends the pending message once.
     */
    fun consumePendingAndSend(pending: PendingMessage, context: Context) {
        if (!consumedPendingIds.add(pending.id)) {
            return
        }
        Log.d(TAG, "consumePendingAndSend (Home handoff): pendingId=${pending.id} textLen=${pending.text.length}")
        // Step 3: Home handoff is one of the 3 allowed ways to create a NEW chat
        resetChat()
        if (pending.selectedTool != null) {
            _selectedTool.value = pending.selectedTool
        }
        _isWebSearchEnabled.value = pending.webSearch
        sendFullMessage(
            promptText = pending.text,
            messageAttachments = pending.attachments,
            webSearch = pending.webSearch,
            tool = pending.selectedTool,
            context = context.applicationContext,
            bypassDebounce = true
        )
    }

    /**
     * PART E: Edits a previously sent user message, truncates any subsequent turns,
     * and regenerates the AI response.
     */
    fun editAndResendMessage(
        originalMessageId: String,
        newPrompt: String,
        context: Context? = null
    ) {
        val currentAttachments = _attachments.value.toList()
        val currentWebSearch = _isWebSearchEnabled.value
        val currentTool = _selectedTool.value
        val trimmed = newPrompt.trim()
        if (trimmed.isEmpty() && currentAttachments.isEmpty()) return

        _showAttachPopup.value = false

        val existingList = _messages.value
        val targetIndex = existingList.indexOfFirst { it.id == originalMessageId && it.isUser }
        if (targetIndex >= 0) {
            _messages.value = existingList.subList(0, targetIndex).map {
                if (it.followUpQuestions.isNotEmpty()) it.copy(followUpQuestions = emptyList()) else it
            }
        }

        val sent = sendFullMessage(
            promptText = trimmed,
            messageAttachments = currentAttachments,
            webSearch = currentWebSearch,
            tool = currentTool,
            context = context?.applicationContext,
            bypassDebounce = true
        )
        if (sent) {
            _attachments.value = emptyList()
        }
    }

    /**
     * Standard send from the Chat input bar (also supports legacy 1-arg calls).
     */
    fun sendMessage(prompt: String, context: Context? = null): Boolean {
        val currentAttachments = _attachments.value.toList()
        val currentWebSearch = _isWebSearchEnabled.value
        val currentTool = _selectedTool.value
        val trimmed = prompt.trim().ifEmpty { currentTool?.prompt?.trim().orEmpty() }
        if (trimmed.isEmpty() && currentAttachments.isEmpty()) return false

        _showAttachPopup.value = false

        val sent = sendFullMessage(
            promptText = trimmed,
            messageAttachments = currentAttachments,
            webSearch = currentWebSearch,
            tool = currentTool,
            context = context?.applicationContext ?: cachedAppContext,
            bypassDebounce = false
        )
        if (sent) {
            _attachments.value = emptyList()
        }
        return sent
    }

    /**
     * Step 2: Retries an offline-queued user message (`status == "sending"`), either automatically
     * when connectivity returns while the chat screen is open, or when the user taps Retry.
     */
    fun retryQueuedUserMessage(userMessageId: String, context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val sessionId = _currentSessionId.value ?: return
        val userMsg = _messages.value.find { it.id == userMessageId && it.isUser } ?: return
        if (!SyncEngine.checkConnectivity(appContext)) {
            showStatusMessage("Still offline — message will send when connected")
            return
        }

        Log.d(TAG, "retryQueuedUserMessage: msgId=$userMessageId sessionId=$sessionId")
        val nowMs = System.currentTimeMillis()
        val aiMessageId = UUID.randomUUID().toString()
        val effectiveWebSearch = userMsg.usedWebSearch || (_selectedTool.value?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK)
        val placeholderAiMessage = ChatMessage(
            id = aiMessageId,
            isUser = false,
            text = "",
            selectedTool = userMsg.selectedTool ?: _selectedTool.value,
            usedWebSearch = effectiveWebSearch,
            isSearchingWeb = effectiveWebSearch,
            isStreaming = true,
            thinkingStageText = "Understanding your request...",
            status = "streaming",
            createdAtClient = nowMs + 1L
        )

        _messages.update { list ->
            val updatedList = list.map { msg ->
                if (msg.id == userMessageId) msg.copy(status = "done") else msg
            }
            if (updatedList.lastOrNull()?.isUser == true) {
                updatedList + placeholderAiMessage
            } else {
                updatedList
            }
        }
        localSessionMessages[sessionId] = _messages.value
        _isGenerating.value = true
        _uiState.value = ChatUiState.Loading

        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        viewModelScope.launch {
            val dao = SparkDatabase.getInstance(appContext).chatDao()
            dao.updateMessageStreamingState(
                messageId = userMessageId,
                text = userMsg.text,
                status = "done",
                syncState = "pending"
            )
            if (uid != null) {
                ChatRepository(appContext).saveMessage(
                    sessionId = sessionId,
                    role = "model",
                    text = "",
                    usedWebSearch = effectiveWebSearch,
                    messageId = aiMessageId,
                    createdAtClient = nowMs + 1L,
                    status = "streaming",
                    targetUserId = uid
                )
                SyncEngine.schedulePushPending(appContext, uid)
            }
        }

        streamResponseForAiMessage(
            sessionId = sessionId,
            aiMessageId = aiMessageId,
            tool = userMsg.selectedTool ?: _selectedTool.value,
            webSearch = effectiveWebSearch,
            context = appContext
        )
    }

    private fun sendFullMessage(
        promptText: String,
        messageAttachments: List<HomeAttachment>,
        webSearch: Boolean,
        tool: SelectedTool?,
        context: Context?,
        bypassDebounce: Boolean
    ): Boolean {
        if (!requireAllowed(tool)) return false
        val trimmed = promptText.trim()
        if (trimmed.isEmpty() && messageAttachments.isEmpty()) return false

        val now = System.currentTimeMillis()
        val signature = "$trimmed|${messageAttachments.map { it.uri }}|$webSearch|${tool?.id}"
        if (!bypassDebounce && signature == lastSendSignature && (now - lastSendTimestampMs) < 550L) {
            return false
        }
        lastSendSignature = signature
        lastSendTimestampMs = now

        activeGenerationJob?.cancel()

        val resolvedInline: List<ResolvedInlineAttachment> = if (context != null && messageAttachments.isNotEmpty()) {
            val attIds = messageAttachments.map { it.id }
            com.example.data.workspace.SparkAttachmentQueueManager.markUploading(attIds)
            try {
                GeminiRestClient.readInlineAttachments(context, messageAttachments)
            } catch (ex: UnsupportedAttachmentException) {
                val msg = ex.localizedMessage?.take(96) ?: "Could not open selected file"
                attIds.forEach { com.example.data.workspace.SparkAttachmentQueueManager.markFailed(it, msg) }
                showStatusMessage(msg)
                return false
            } catch (ex: AttachmentTooLargeException) {
                val msg = "Attachments exceed 20MB limit"
                attIds.forEach { com.example.data.workspace.SparkAttachmentQueueManager.markFailed(it, msg) }
                showStatusMessage(msg)
                return false
            } catch (ex: Exception) {
                val msg = ex.localizedMessage?.take(96) ?: "Could not prepare attachment"
                attIds.forEach { com.example.data.workspace.SparkAttachmentQueueManager.markFailed(it, msg) }
                showStatusMessage(msg)
                return false
            }
        } else {
            emptyList()
        }

        // Step 2: A chat is created locally on the first message with a client-generated UUID
        val isNewSession = _currentSessionId.value == null
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString()
        if (isNewSession) {
            setActiveSessionId(sessionId)
            val derivedTitle = deriveSessionTitle(trimmed, messageAttachments, tool)
            _currentSessionTitle.value = derivedTitle
            Log.d(TAG, "Created new local chat on first message: chatId=$sessionId")
        } else if (_currentSessionTitle.value == "New Chat" || _currentSessionTitle.value == "New Conversation") {
            val derivedTitle = deriveSessionTitle(trimmed, messageAttachments, tool)
            _currentSessionTitle.value = derivedTitle
        }

        val currentProjId = _activeProjectId.value
        if (currentProjId != null && context != null) {
            val appCtx = context.applicationContext
            val titleSnap = _currentSessionTitle.value
            viewModelScope.launch {
                com.example.data.projects.ProjectsWorkspaceEngine.recordProjectChatActivity(
                    context = appCtx,
                    projectId = currentProjId,
                    chatId = sessionId,
                    titleSnapshot = titleSnap,
                    lastMessagePreview = trimmed,
                    incrementMessagesBy = 1
                )
            }
        }

        val isOnline = context == null || SyncEngine.checkConnectivity(context)
        val hasImageAttachments = resolvedInline.any { it.mimeType.startsWith("image/", ignoreCase = true) }
        val webSearchAllowedByParent = sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(context)
        if (webSearch && !webSearchAllowedByParent) {
            _isWebSearchEnabled.value = false
            showStatusMessage(com.example.data.family.ParentalControlsManager.WEB_SEARCH_RESTRICTED_MESSAGE)
        }
        val isExplicitToolWeb = webSearchAllowedByParent && (webSearch || (tool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK))
        val detectedIntent = IntentDetectionService.detectIntent(
            userQuery = trimmed,
            attachments = resolvedInline,
            selectedTool = tool,
            explicitWebSearch = isExplicitToolWeb
        )
        val searchDecision = SearchDecisionEngine.evaluate(
            userQuery = trimmed,
            intent = detectedIntent,
            explicitWebSearch = isExplicitToolWeb
        )
        val autoWebEnabled = com.example.util.UiPrefs.stateFlow.value.automaticWebResearch
        val effectiveWebSearch = if (!webSearchAllowedByParent || (!autoWebEnabled && !isExplicitToolWeb)) {
            false
        } else {
            searchDecision.shouldSearch
        }
        val userStatus = if (isOnline) "done" else "sending"

        val metaJsonForUser = serializeAttachmentsMeta(messageAttachments)
        val userMessage = ChatMessage(
            isUser = true,
            text = trimmed,
            attachments = messageAttachments,
            inlineAttachments = resolvedInline,
            selectedTool = tool,
            usedWebSearch = effectiveWebSearch,
            detectedIntent = detectedIntent.name,
            attachmentsMetaJson = metaJsonForUser,
            status = userStatus,
            createdAtClient = now
        )

        // Delete any temporary audio/capture files flagged deleteAfterSend once read into memory
        messageAttachments.filter { it.deleteAfterSend }.forEach { att ->
            try {
                att.uri.path?.let { p -> java.io.File(p).takeIf { f -> f.exists() }?.delete() }
            } catch (_: Exception) {
            }
        }

        if (!isOnline) {
            // Step 2 Offline send: save the message as pending ("sending") with a clock icon;
            // when back online and the screen is open it sends automatically; otherwise a Retry button shows.
            Log.d(TAG, "Device is offline: queueing userMessage=${userMessage.id} with status='sending'")
            _messages.update { prev ->
                prev.map { msg ->
                    if (msg.followUpQuestions.isNotEmpty()) msg.copy(followUpQuestions = emptyList()) else msg
                } + userMessage
            }
            localSessionMessages[sessionId] = _messages.value
            _isGenerating.value = false
            _uiState.value = ChatUiState.Idle

            persistUserMessageForSession(
                sessionId = sessionId,
                isNewSession = isNewSession,
                sessionTitle = _currentSessionTitle.value,
                userMessage = userMessage,
                aiPlaceholderMessage = null,
                tool = tool,
                context = context
            )
            return true
        }

        val resolvedPerMessageOverride = when {
            isExplicitToolWeb -> com.example.data.engine.PerMessageWebOverride.FORCE_ON
            _perMessageWebOverride.value == com.example.data.engine.PerMessageWebOverride.FORCE_OFF ->
                com.example.data.engine.PerMessageWebOverride.FORCE_OFF
            else -> com.example.data.engine.PerMessageWebOverride.AUTO
        }
        val responsePlan = com.example.data.engine.SparkChatIntentRouter.classifyDeterministic(
            userQuery = trimmed,
            hasImageAttachments = hasImageAttachments,
            attachments = resolvedInline,
            selectedTool = tool,
            globalWebSearchEnabled = autoWebEnabled,
            perMessageOverride = resolvedPerMessageOverride,
            parentalWebAllowed = webSearchAllowedByParent
        )
        val shouldGenerateImage = responsePlan.mode == com.example.data.engine.SparkResponseMode.IMAGE_GENERATION &&
            !responsePlan.constraints.noImageGeneration &&
            !responsePlan.constraints.noImages
        if ((shouldGenerateImage && !sparkAccess.allows(SparkPlace.IMAGES)) ||
            (responsePlan.mode == com.example.data.engine.SparkResponseMode.BUILD_HANDOFF && !sparkAccess.allows(SparkPlace.CODE))) {
            showStatusMessage("This tool is unavailable for your account.")
            return false
        }
        if (shouldGenerateImage && !com.example.data.family.ParentalControlsManager.isImageGenerationAllowed(context)) {
            showStatusMessage(com.example.data.family.ParentalControlsManager.IMAGE_GEN_RESTRICTED_MESSAGE)
            return false
        }

        // Strict Chat vs Build separation: full multi-file project builds hand off cleanly via an inline "Open in Build" card
        // without creating or modifying workspace files inside Chat.
        if (responsePlan.mode == com.example.data.engine.SparkResponseMode.BUILD_HANDOFF) {
            val aiMessageId = UUID.randomUUID().toString()
            val lang = com.example.data.engine.LanguageAndLengthController.detectUserLanguage(trimmed)
            val handoffText = when (lang) {
                com.example.data.engine.LanguageAndLengthController.DetectedLanguage.HINGLISH ->
                    "Pura multi-file app aur project files Build workspace me bante hain — Chat me project files modify nahi ki jaati. Neeche **Open in Build** par tap karein is prompt ke saath workspace kholne ke liye."
                com.example.data.engine.LanguageAndLengthController.DetectedLanguage.HINDI ->
                    "पूरे मल्टी-फ़ाइल ऐप और प्रोजेक्ट फ़ाइलें Build वर्कस्पेस में बनाई जाती हैं — Chat में वर्कस्पेस फ़ाइलें नहीं बदली जातीं। इस प्रॉम्प्ट के साथ प्रोजेक्ट शुरू करने के लिए नीचे **Open in Build** पर टैप करें।"
                com.example.data.engine.LanguageAndLengthController.DetectedLanguage.ENGLISH ->
                    "Full multi-file apps and project files are built in the Build workspace so Chat never modifies project files unexpectedly. Tap **Open in Build** below to launch this project in Build."
            }
            val handoffMetaJson = JSONObject().put("handoffPrompt", trimmed).toString()
            val handoffMessage = ChatMessage(
                id = aiMessageId,
                isUser = false,
                text = handoffText,
                selectedTool = tool,
                usedWebSearch = false,
                isSearchingWeb = false,
                isStreaming = false,
                detectedIntent = responsePlan.mode.name,
                messageType = "build_handoff",
                variantsJson = handoffMetaJson,
                status = "done",
                createdAtClient = now + 1L
            )
            _responsePlansByMessageId.update { it + (aiMessageId to responsePlan) }
            _messages.update { prev ->
                prev.map { msg ->
                    if (msg.followUpQuestions.isNotEmpty()) msg.copy(followUpQuestions = emptyList()) else msg
                } + userMessage + handoffMessage
            }
            localSessionMessages[sessionId] = _messages.value
            _isGenerating.value = false
            _uiState.value = ChatUiState.Success(handoffText)

            persistUserMessageForSession(
                sessionId = sessionId,
                isNewSession = isNewSession,
                sessionTitle = _currentSessionTitle.value,
                userMessage = userMessage,
                aiPlaceholderMessage = null,
                tool = tool,
                context = context
            )
            persistAiMessageForSession(
                sessionId = sessionId,
                aiMessageId = aiMessageId,
                finalText = handoffText,
                usedWebSearch = false,
                searchQueries = emptyList(),
                variantsJson = handoffMetaJson,
                tool = tool,
                createdAtClient = now + 1L,
                context = context
            )
            if (messageAttachments.isNotEmpty()) {
                com.example.data.workspace.SparkAttachmentQueueManager.markUploadedAndCleanup(
                    messageAttachments.map { it.id }
                )
            }
            return true
        }

        val planWebSearch = !shouldGenerateImage && effectiveWebSearch && responsePlan.searchAllowed
        val initialStageText = when {
            shouldGenerateImage -> "Creating your image…"
            responsePlan.mode == com.example.data.engine.SparkResponseMode.UI_PREVIEW -> "Designing interactive UI"
            responsePlan.mode == com.example.data.engine.SparkResponseMode.CHART -> "Preparing chart"
            hasImageAttachments -> "Inspecting attachment"
            planWebSearch -> "Searching the web"
            else -> null
        }

        val aiMessageId = UUID.randomUUID().toString()
        _responsePlansByMessageId.update { it + (aiMessageId to responsePlan) }
        val placeholderAiMessage = ChatMessage(
            id = aiMessageId,
            isUser = false,
            text = "",
            selectedTool = tool,
            usedWebSearch = planWebSearch,
            isSearchingWeb = planWebSearch,
            isStreaming = true,
            thinkingStageText = initialStageText,
            detectedIntent = responsePlan.mode.name,
            messageType = if (shouldGenerateImage) "generated_image" else "normal",
            status = "streaming",
            createdAtClient = now + 1L,
            workStartedAtMs = now + 1L
        )

        // PART D: Clear follow-up chips on previous messages the moment a new message is sent
        _messages.update { prev ->
            prev.map { msg ->
                if (msg.followUpQuestions.isNotEmpty()) msg.copy(followUpQuestions = emptyList()) else msg
            } + userMessage + placeholderAiMessage
        }
        localSessionMessages[sessionId] = _messages.value
        _isGenerating.value = true
        _uiState.value = ChatUiState.Loading

        // Persist session, user message, and initial streaming AI message to Room & SyncEngine
        persistUserMessageForSession(
            sessionId = sessionId,
            isNewSession = isNewSession,
            sessionTitle = _currentSessionTitle.value,
            userMessage = userMessage,
            aiPlaceholderMessage = placeholderAiMessage,
            tool = tool,
            context = context
        )

        if (shouldGenerateImage && context != null) {
            val explicitRatio = tool?.prompt?.trim()?.takeIf {
                it == "1:1" || it == "3:4" || it == "4:3" || it == "9:16" || it == "16:9"
            }
            generateImageForAiMessage(
                sessionId = sessionId,
                aiMessageId = aiMessageId,
                userPrompt = trimmed,
                referenceAttachment = messageAttachments.firstOrNull { it.isImage },
                explicitAspectRatioId = explicitRatio,
                createdAtClient = now + 1L,
                context = context.applicationContext ?: context
            )
        } else {
            streamResponseForAiMessage(
                sessionId = sessionId,
                aiMessageId = aiMessageId,
                tool = tool,
                webSearch = planWebSearch,
                responsePlan = responsePlan,
                context = context
            )
            if (messageAttachments.isNotEmpty()) {
                com.example.data.workspace.SparkAttachmentQueueManager.markUploadedAndCleanup(
                    messageAttachments.map { it.id }
                )
            }
        }
        return true
    }

    private fun isExplicitImageGenerationPrompt(
        userQuery: String,
        hasImageAttachments: Boolean
    ): Boolean {
        val q = userQuery.trim().lowercase()
        if (q.isEmpty()) return false
        if (q.startsWith("/imagine") || q.startsWith("imagine ")) return true

        val directCreateRegex = Regex(
            """^(please\s+)?(create|generate|draw|paint|sketch|render|design|illustrate)\s+(an?\s+|me\s+an?\s+|a\s+new\s+)?(image|picture|photo|photograph|artwork|illustration|wallpaper|logo|poster|portrait|avatar|figurine|plush|sticker|icon|scene)\b"""
        )
        if (directCreateRegex.containsMatchIn(q)) return true

        if (hasImageAttachments) {
            val editPhotoRegex = Regex(
                """^(please\s+)?(restyle|transform|turn\s+this|make\s+it|make\s+this|change\s+the\s+background|edit\s+this\s+photo|edit\s+this\s+image|convert\s+this\s+into|turn\s+me\s+into)\b"""
            )
            if (editPhotoRegex.containsMatchIn(q)) return true
        }
        return false
    }

    private fun inferAspectRatioFromPrompt(prompt: String): com.example.data.imagegen.AspectRatio {
        val lower = prompt.lowercase()
        return when {
            lower.contains("9:16") || lower.contains("wallpaper") || lower.contains("story") || lower.contains("vertical") ->
                com.example.data.imagegen.AspectRatio.VERTICAL_9_16
            lower.contains("16:9") || lower.contains("widescreen") || lower.contains("cinematic") || lower.contains("landscape") ->
                com.example.data.imagegen.AspectRatio.CINEMA_16_9
            lower.contains("3:4") || lower.contains("portrait") || lower.contains("poster") || lower.contains("figurine") ->
                com.example.data.imagegen.AspectRatio.PORTRAIT_3_4
            lower.contains("4:3") ->
                com.example.data.imagegen.AspectRatio.LANDSCAPE_4_3
            else -> com.example.data.imagegen.AspectRatio.SQUARE_1_1
        }
    }

    private fun inferStyleIdFromPrompt(prompt: String): String? {
        val lower = prompt.lowercase()
        return com.example.data.imagegen.PromptComposer.templates.firstOrNull { template ->
            lower.contains(template.title.lowercase()) || lower.contains(template.id.replace('_', ' '))
        }?.id
    }

    private fun generateImageForAiMessage(
        sessionId: String,
        aiMessageId: String,
        userPrompt: String,
        referenceAttachment: HomeAttachment?,
        explicitAspectRatioId: String? = null,
        createdAtClient: Long,
        context: Context
    ) {
        val appContext = context.applicationContext ?: context
        activeGenerationJob?.cancel()
        if (!sparkAccess.allows(SparkPlace.IMAGES)) {
            _isGenerating.value = false
            updateAiMessage(sessionId, aiMessageId) { it.copy(status = "error", isStreaming = false,
                errorText = "Image creation is unavailable for your account.") }
            return
        }
        val aspectRatio = if (!explicitAspectRatioId.isNullOrBlank()) {
            com.example.data.imagegen.AspectRatio.fromString(explicitAspectRatioId)
        } else {
            inferAspectRatioFromPrompt(userPrompt)
        }
        val styleId = inferStyleIdFromPrompt(userPrompt)
        val cleanedSubject = userPrompt
            .removePrefix("/imagine")
            .trim()
            .ifBlank { "A creative visual artwork" }

        activeGenerationJob = viewModelScope.launch {
            try {
                val repo = com.example.data.imagegen.ImageGenerationRepository(appContext)
                val result = repo.generateImage(
                    prompt = cleanedSubject,
                    styleId = styleId,
                    aspectRatio = aspectRatio,
                    inputImageUri = referenceAttachment?.uri
                )

                result.onSuccess { generated ->
                    val galleryItem = generated.toGalleryItem()
                    com.example.data.imagegen.ImageGalleryRepository(appContext).addImage(galleryItem)

                    val metaJson = JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("type", "generated_image")
                                put("id", galleryItem.id)
                                put("filePath", galleryItem.filePath)
                                put("prompt", galleryItem.prompt)
                                put("style", galleryItem.styleName)
                                put("aspectRatio", galleryItem.aspectRatio)
                                put("timestamp", galleryItem.createdAt)
                                put("width", galleryItem.width)
                                put("height", galleryItem.height)
                            }
                        )
                    }.toString()

                    val captionText = "Created image for **\"$cleanedSubject\"**"
                    updateAiMessage(sessionId, aiMessageId) {
                        it.copy(
                            text = captionText,
                            isStreaming = false,
                            thinkingStageText = null,
                            messageType = "generated_image",
                            attachmentsMetaJson = metaJson,
                            errorText = null,
                            status = "done"
                        )
                    }
                    _isGenerating.value = false
                    _uiState.value = ChatUiState.Success(captionText)
                    persistAiMessageWithMeta(
                        sessionId = sessionId,
                        aiMessageId = aiMessageId,
                        finalText = captionText,
                        attachmentsMetaJson = metaJson,
                        messageType = "generated_image",
                        variantsJson = "[]",
                        createdAtClient = createdAtClient,
                        context = appContext
                    )
                }.onFailure { err ->
                    val friendlyErr = err.message ?: "Couldn't create your image. Please try again."
                    updateAiMessage(sessionId, aiMessageId) {
                        it.copy(
                            isStreaming = false,
                            thinkingStageText = null,
                            messageType = "generated_image",
                            errorText = friendlyErr,
                            status = "error"
                        )
                    }
                    _isGenerating.value = false
                    _uiState.value = ChatUiState.Error(friendlyErr)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        isStreaming = false,
                        thinkingStageText = null,
                        status = "interrupted"
                    )
                }
                _isGenerating.value = false
                _uiState.value = ChatUiState.Idle
            } catch (e: Exception) {
                val friendlyErr = e.message ?: "Couldn't create your image. Please try again."
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        isStreaming = false,
                        thinkingStageText = null,
                        messageType = "generated_image",
                        errorText = friendlyErr,
                        status = "error"
                    )
                }
                _isGenerating.value = false
                _uiState.value = ChatUiState.Error(friendlyErr)
            }
        }
    }

    fun regenerateImageForMessage(aiMessageId: String, context: Context) {
        val sessionId = _currentSessionId.value ?: return
        val currentList = _messages.value
        val aiIndex = currentList.indexOfFirst { it.id == aiMessageId }
        if (aiIndex < 0) return
        val userMsg = currentList.take(aiIndex).lastOrNull { it.isUser }
        val promptToUse = userMsg?.text?.takeIf { it.isNotBlank() } ?: "Creative visual artwork"
        val refAttachment = userMsg?.attachments?.firstOrNull { it.isImage }

        updateAiMessage(sessionId, aiMessageId) {
            it.copy(
                isStreaming = true,
                thinkingStageText = "Creating your image…",
                errorText = null,
                status = "streaming"
            )
        }
        _isGenerating.value = true
        generateImageForAiMessage(
            sessionId = sessionId,
            aiMessageId = aiMessageId,
            userPrompt = promptToUse,
            referenceAttachment = refAttachment,
            createdAtClient = System.currentTimeMillis(),
            context = context
        )
    }

    /**
     * Fallback first-words title (2-4 words) before Gemini generates the final 2-4 word title.
     */
    private fun deriveSessionTitle(
        promptText: String,
        attachments: List<HomeAttachment>,
        tool: SelectedTool?
    ): String {
        val cleaned = promptText
            .replace("\n", " ")
            .replace(Regex("^(?i)(quick|title|topic|chat)\\s*:\\s*"), "")
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), "")
            .replace(Regex("[\\u2600-\\u27BF\\uFE00-\\uFE0F]+"), "")
            .replace(Regex("[\"'`*#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            cleaned.isNotEmpty() -> {
                val words = cleaned.split(" ").filter { it.isNotBlank() }
                words.take(4).joinToString(" ").take(40).ifBlank { "New Chat" }
            }
            tool != null -> tool.label
            attachments.isNotEmpty() -> attachments.first().name.substringBeforeLast(".").take(24).ifBlank { "File Analysis" }
            else -> "New Chat"
        }
    }

    private fun persistUserMessageForSession(
        sessionId: String,
        isNewSession: Boolean,
        sessionTitle: String,
        userMessage: ChatMessage,
        aiPlaceholderMessage: ChatMessage?,
        tool: SelectedTool?,
        context: Context?
    ) {
        val rawPreview = userMessage.text.ifBlank {
            if (userMessage.attachments.isNotEmpty()) {
                "Attached ${userMessage.attachments.first().name}"
            } else {
                sessionTitle
            }
        }
        val preview = GeminiConstants.stripMarkdownForPreview(rawPreview, maxChars = 60)
        val count = _messages.value.count { !it.isStreaming && it.errorText == null }.coerceAtLeast(1)

        val nowTimestamp = Timestamp(Date())
        val existingGuest = localGuestSessions[sessionId]
        val existingSession = _sessions.value.find { it.id == sessionId } ?: existingGuest
        val resolvedSource = when {
            tool != null -> "tool"
            existingSession?.source == "quick" || sessionTitle.startsWith("Quick:", ignoreCase = true) -> "quick"
            else -> existingSession?.source ?: "chat"
        }
        val resolvedUsedWeb = userMessage.usedWebSearch || (existingSession?.usedWeb == true)
        val initialCategory = existingSession?.category?.takeIf { it != "general" }
            ?: GeminiRestClient.inferCategoryHeuristic("${sessionTitle} ${userMessage.text}")

        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val isSignedIn = currentUser != null && !currentUser.isAnonymous

        val localSessionObj = FirestoreChatSession(
            id = sessionId,
            userId = if (isSignedIn) currentUser!!.uid else "",
            title = sessionTitle,
            lastMessagePreview = preview,
            messageCount = count,
            selectedToolId = tool?.id ?: existingGuest?.selectedToolId,
            selectedToolLabel = tool?.label ?: existingGuest?.selectedToolLabel,
            source = resolvedSource,
            usedWeb = resolvedUsedWeb,
            category = initialCategory,
            pinned = _pinnedSessionIds.value.contains(sessionId),
            personaId = _activePersonaId.value,
            dontUseMemory = _dontUseMemoryForCurrentChat.value,
            examMode = _examModeForCurrentChat.value,
            createdAt = existingGuest?.createdAt ?: nowTimestamp,
            updatedAt = nowTimestamp
        )

        val usageCtx = context ?: cachedAppContext
        if (usageCtx != null) {
            val uidForUsage = if (isSignedIn) currentUser?.uid else null
            com.example.data.account.AccountUsageRepository.recordUserMessageSent(
                context = usageCtx,
                overrideUid = uidForUsage
            )
        }

        if (!isSignedIn) {
            // Step 2: Guests remain temporary (memory only) with the banner
            localGuestSessions[sessionId] = localSessionObj
            _sessions.value = localGuestSessions.values.sortedByDescending {
                it.updatedAt?.toDate()?.time ?: 0L
            }
            return
        }

        if (context == null) return
        val appContext = context.applicationContext
        val uid = currentUser!!.uid
        val attachmentsMetaJson = serializeAttachmentsMeta(userMessage.attachments)

        // Ensure Room message observer is attached to this sessionId
        if (observedMessageSessionId != sessionId || activeMessagesObserverJob?.isActive != true) {
            observeRoomMessagesForSession(appContext, sessionId)
        }

        viewModelScope.launch {
            _hasPendingWrites.value = true
            val repo = ChatRepository(appContext)
            if (isNewSession) {
                repo.createSession(
                    title = sessionTitle,
                    lastMessagePreview = preview,
                    messageCount = count,
                    selectedToolId = tool?.id,
                    selectedToolLabel = tool?.label,
                    source = resolvedSource,
                    usedWeb = resolvedUsedWeb,
                    category = initialCategory,
                    pinned = _pinnedSessionIds.value.contains(sessionId),
                    personaId = _activePersonaId.value,
                    dontUseMemory = _dontUseMemoryForCurrentChat.value,
                    examMode = _examModeForCurrentChat.value,
                    sessionId = sessionId,
                    targetUserId = uid
                )
            } else {
                repo.updateSessionSummary(
                    sessionId = sessionId,
                    title = sessionTitle,
                    lastMessagePreview = preview,
                    messageCount = count,
                    selectedToolId = tool?.id,
                    selectedToolLabel = tool?.label,
                    source = resolvedSource,
                    usedWeb = resolvedUsedWeb,
                    category = initialCategory,
                    pinned = _pinnedSessionIds.value.contains(sessionId),
                    personaId = _activePersonaId.value,
                    dontUseMemory = _dontUseMemoryForCurrentChat.value,
                    examMode = _examModeForCurrentChat.value,
                    targetUserId = uid
                )
            }
            repo.saveMessage(
                sessionId = sessionId,
                role = "user",
                text = userMessage.text.ifBlank { preview },
                usedWebSearch = userMessage.usedWebSearch,
                messageId = userMessage.id,
                createdAtClient = userMessage.createdAtClient,
                status = userMessage.status,
                attachmentsMeta = attachmentsMetaJson,
                targetUserId = uid
            )
            // Step 2: Insert AI message ("streaming") in Room so process death can mark it "interrupted"
            if (aiPlaceholderMessage != null) {
                repo.saveMessage(
                    sessionId = sessionId,
                    role = "model",
                    text = "",
                    usedWebSearch = aiPlaceholderMessage.usedWebSearch,
                    messageId = aiPlaceholderMessage.id,
                    createdAtClient = aiPlaceholderMessage.createdAtClient,
                    status = "streaming",
                    targetUserId = uid
                )
            }
        }
    }

    private fun persistAiMessageForSession(
        sessionId: String,
        aiMessageId: String,
        finalText: String,
        usedWebSearch: Boolean,
        searchQueries: List<String>,
        usedMemoryIds: List<String> = emptyList(),
        variantsJson: String = "[]",
        tool: SelectedTool?,
        createdAtClient: Long,
        context: Context?
    ) {
        val currentTitle = _currentSessionTitle.value.ifBlank { "New Chat" }
        val preview = GeminiConstants.stripMarkdownForPreview(finalText, maxChars = 60)
        val count = _messages.value.count { !it.isStreaming && it.errorText == null }.coerceAtLeast(2)
        val nowTimestamp = Timestamp(Date())
        val existingGuest = localGuestSessions[sessionId]
        val existingSession = _sessions.value.find { it.id == sessionId } ?: existingGuest
        val resolvedSource = when {
            tool != null -> "tool"
            existingSession?.source == "quick" -> "quick"
            else -> existingSession?.source ?: "chat"
        }
        val resolvedUsedWeb = usedWebSearch || (existingSession?.usedWeb == true)
        val resolvedCategory = existingSession?.category?.takeIf { it != "general" }
            ?: GeminiRestClient.inferCategoryHeuristic("$currentTitle $finalText")

        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val isSignedIn = currentUser != null && !currentUser.isAnonymous

        if (context != null && currentUser != null && !currentUser.isAnonymous) {
            val userMsg = _messages.value.lastOrNull { it.isUser }
            if (userMsg != null && userMsg.text.isNotBlank()) {
                com.example.data.space.SpaceSearchEngine.indexChatMessageAsync(
                    context = context,
                    uid = currentUser.uid,
                    chatId = sessionId,
                    chatTitle = existingSession?.title ?: currentTitle,
                    messageId = userMsg.id,
                    messageText = userMsg.text,
                    updatedAt = userMsg.createdAtClient
                )
            }
            com.example.data.space.SpaceSearchEngine.indexChatMessageAsync(
                context = context,
                uid = currentUser.uid,
                chatId = sessionId,
                chatTitle = existingSession?.title ?: currentTitle,
                messageId = aiMessageId,
                messageText = finalText,
                isGeneratedImagePrompt = tool?.id == "image_generator" || tool?.id == "create_image",
                updatedAt = createdAtClient
            )
        }

        if (!isSignedIn) {
            localGuestSessions[sessionId] = FirestoreChatSession(
                id = sessionId,
                userId = "",
                title = existingGuest?.title ?: currentTitle,
                lastMessagePreview = preview,
                messageCount = count,
                selectedToolId = tool?.id ?: existingGuest?.selectedToolId,
                selectedToolLabel = tool?.label ?: existingGuest?.selectedToolLabel,
                source = resolvedSource,
                usedWeb = resolvedUsedWeb,
                category = resolvedCategory,
                personaId = _activePersonaId.value,
                dontUseMemory = _dontUseMemoryForCurrentChat.value,
                createdAt = existingGuest?.createdAt ?: nowTimestamp,
                updatedAt = nowTimestamp
            )
            _sessions.value = localGuestSessions.values.sortedByDescending {
                it.updatedAt?.toDate()?.time ?: 0L
            }
        }

        val firstUserPrompt = _messages.value.firstOrNull { it.isUser }?.text.orEmpty()
        val needsGeminiTitle = !geminiTitledSessionIds.contains(sessionId) && firstUserPrompt.isNotBlank()

        if (needsGeminiTitle && context != null) {
            geminiTitledSessionIds.add(sessionId)
            val appCtx = context.applicationContext
            viewModelScope.launch {
                val generated = try {
                    GeminiRestClient(appCtx).generateTitleAndCategory(
                        userPrompt = firstUserPrompt,
                        aiReply = finalText
                    )
                } catch (_: Exception) {
                    null
                }
                val aiTitle = generated?.title.orEmpty()
                val aiCategory = generated?.category?.ifBlank { resolvedCategory } ?: resolvedCategory
                if (aiTitle.isNotBlank()) {
                    if (_currentSessionId.value == sessionId) {
                        _currentSessionTitle.value = aiTitle
                    }
                    localGuestSessions[sessionId]?.let { g ->
                        localGuestSessions[sessionId] = g.copy(title = aiTitle, category = aiCategory)
                    }
                    _sessions.update { list ->
                        list.map { s -> if (s.id == sessionId) s.copy(title = aiTitle, category = aiCategory) else s }
                    }
                    val userNow = try { Firebase.auth.currentUser } catch (_: Exception) { null }
                    if (userNow != null && !userNow.isAnonymous) {
                        ChatRepository(appCtx).updateSessionSummary(
                            sessionId = sessionId,
                            title = aiTitle,
                            lastMessagePreview = preview,
                            messageCount = count,
                            selectedToolId = tool?.id,
                            selectedToolLabel = tool?.label,
                            source = resolvedSource,
                            usedWeb = resolvedUsedWeb,
                            category = aiCategory,
                            pinned = _pinnedSessionIds.value.contains(sessionId),
                            personaId = _activePersonaId.value,
                            dontUseMemory = _dontUseMemoryForCurrentChat.value,
                            targetUserId = userNow.uid
                        )
                    }
                }
            }
        }

        if (context == null) {
            return
        }

        val appContext = context.applicationContext
        val usedMemoryIdsJsonStr = JSONArray(usedMemoryIds).toString()
        if (!isSignedIn) {
            if (variantsJson.isNotBlank() && variantsJson != "[]") {
                viewModelScope.launch {
                    try {
                        val dao = SparkDatabase.getInstance(appContext).chatDao()
                        val existing = dao.getMessageById(aiMessageId)
                        if (existing != null) {
                            dao.upsertMessage(existing.copy(variants = variantsJson))
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            return
        }

        val uid = currentUser!!.uid
        viewModelScope.launch {
            _hasPendingWrites.value = true
            val repo = ChatRepository(appContext)
            repo.saveMessage(
                sessionId = sessionId,
                role = "model",
                text = finalText,
                usedWebSearch = usedWebSearch,
                webSearchQueries = searchQueries,
                messageId = aiMessageId,
                createdAtClient = createdAtClient,
                status = "done",
                usedMemoryIdsJson = usedMemoryIdsJsonStr,
                targetUserId = uid
            )
            if (variantsJson.isNotBlank() && variantsJson != "[]") {
                try {
                    val dao = SparkDatabase.getInstance(appContext).chatDao()
                    val existing = dao.getMessageById(aiMessageId)
                    if (existing != null) {
                        dao.upsertMessage(existing.copy(variants = variantsJson))
                    }
                } catch (_: Exception) {
                }
            }
            repo.updateSessionSummary(
                sessionId = sessionId,
                title = _currentSessionTitle.value.ifBlank { currentTitle },
                lastMessagePreview = preview,
                messageCount = count,
                selectedToolId = tool?.id,
                selectedToolLabel = tool?.label,
                source = resolvedSource,
                usedWeb = resolvedUsedWeb,
                category = resolvedCategory,
                pinned = _pinnedSessionIds.value.contains(sessionId),
                personaId = _activePersonaId.value,
                dontUseMemory = _dontUseMemoryForCurrentChat.value,
                targetUserId = uid
            )
        }
    }

    /**
     * PART E: Lazily generates a 2-4 word Flash-Lite title and topic category for old chats
     * when first visible in the sidebar (max 5 at a time).
     */
    fun lazyRegenerateTitleIfNeeded(session: FirestoreChatSession, context: Context) {
        if (session.id.isBlank()) return
        if (geminiTitledSessionIds.contains(session.id)) return

        val rawTitle = session.title.trim()
        val cleanPreview = GeminiConstants.stripMarkdownForPreview(session.lastMessagePreview, maxChars = 60)
        val words = rawTitle.split(Regex("\\s+")).filter { it.isNotBlank() }

        val looksHeuristicOrDirty = rawTitle.isBlank() ||
            rawTitle.equals("New Chat", ignoreCase = true) ||
            rawTitle.equals("Conversation", ignoreCase = true) ||
            rawTitle.startsWith("Quick:", ignoreCase = true) ||
            rawTitle.startsWith("Follow-up:", ignoreCase = true) ||
            rawTitle.endsWith("...") ||
            rawTitle.endsWith("…") ||
            words.size > 4 ||
            rawTitle.contains("\"") ||
            rawTitle.contains("*") ||
            (cleanPreview.isNotBlank() && cleanPreview.startsWith(rawTitle, ignoreCase = true))

        val needsCategory = session.category.isBlank() ||
            (session.category == "general" && GeminiRestClient.inferCategoryHeuristic("$rawTitle $cleanPreview") != "general")

        if (!looksHeuristicOrDirty && !needsCategory) {
            geminiTitledSessionIds.add(session.id)
            return
        }

        if (!geminiTitledSessionIds.add(session.id)) return
        val appCtx = context.applicationContext

        viewModelScope.launch {
            lazyTitleSemaphore.withPermit {
                val cachedMsgs = localSessionMessages[session.id]
                val userPrompt = cachedMsgs?.firstOrNull { it.isUser }?.text
                    ?.takeIf { it.isNotBlank() }
                    ?: rawTitle.removePrefix("Quick:").removePrefix("quick:").trim()
                val aiReply = cachedMsgs?.firstOrNull { !it.isUser }?.text
                    ?.takeIf { it.isNotBlank() }
                    ?: cleanPreview

                if (userPrompt.isBlank() && aiReply.isBlank()) return@withPermit

                val generated = try {
                    GeminiRestClient(appCtx).generateTitleAndCategory(
                        userPrompt = userPrompt,
                        aiReply = aiReply
                    )
                } catch (_: Exception) {
                    null
                }

                val finalTitle = if (looksHeuristicOrDirty && !generated?.title.isNullOrBlank()) {
                    generated!!.title
                } else {
                    rawTitle
                }
                val finalCategory = generated?.category?.takeIf { it.isNotBlank() }
                    ?: GeminiRestClient.inferCategoryHeuristic("$rawTitle $cleanPreview")

                if (finalTitle != rawTitle || finalCategory != session.category) {
                    if (_currentSessionId.value == session.id && finalTitle.isNotBlank()) {
                        _currentSessionTitle.value = finalTitle
                    }
                    localGuestSessions[session.id]?.let { g ->
                        localGuestSessions[session.id] = g.copy(
                            title = finalTitle,
                            lastMessagePreview = cleanPreview,
                            category = finalCategory
                        )
                    }
                    _sessions.update { list ->
                        list.map { s ->
                            if (s.id == session.id) {
                                s.copy(
                                    title = finalTitle,
                                    lastMessagePreview = cleanPreview,
                                    category = finalCategory
                                )
                            } else {
                                s
                            }
                        }
                    }
                    val userNow = try { Firebase.auth.currentUser } catch (_: Exception) { null }
                    if (userNow != null && !userNow.isAnonymous) {
                        ChatRepository(appCtx).updateSessionSummary(
                            sessionId = session.id,
                            title = finalTitle,
                            lastMessagePreview = cleanPreview,
                            messageCount = session.messageCount.coerceAtLeast(1),
                            selectedToolId = session.selectedToolId,
                            selectedToolLabel = session.selectedToolLabel,
                            source = session.source,
                            usedWeb = session.usedWeb,
                            category = finalCategory,
                            pinned = _pinnedSessionIds.value.contains(session.id),
                            targetUserId = userNow.uid
                        )
                    }
                }
            }
        }
    }

    private fun streamResponseForAiMessage(
        sessionId: String,
        aiMessageId: String,
        tool: SelectedTool?,
        webSearch: Boolean,
        context: Context?,
        responsePlan: com.example.data.engine.SparkResponsePlan? = null,
        confirmedRelayText: String? = null
    ) {
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val currentList = _messages.value
            val aiIndex = currentList.indexOfFirst { it.id == aiMessageId }
            if (aiIndex <= 0) {
                _isGenerating.value = false
                return@launch
            }
            val aiCreatedAtClient = currentList[aiIndex].createdAtClient
            val streamStartMs = System.currentTimeMillis()

            // Build history up to the user message preceding this AI message (last 20 messages sent in GeminiRestClient)
            val historyMessages = currentList.subList(0, aiIndex).filter {
                it.errorText == null && (it.text.isNotBlank() || it.inlineAttachments.isNotEmpty())
            }
            val lastUserPrompt = historyMessages.lastOrNull { it.isUser }?.text.orEmpty()
            val turnsList = mutableListOf<ConversationTurn>()
            val linkedContext = _linkedConversationContext.value
            if (!linkedContext.isNullOrBlank()) {
                turnsList.add(
                    ConversationTurn(
                        isUser = false,
                        text = "Context from linked discussion:\n$linkedContext"
                    )
                )
            }
            turnsList.addAll(historyMessages.map { msg ->
                ConversationTurn(
                    isUser = msg.isUser,
                    text = msg.text,
                    inlineAttachments = msg.inlineAttachments
                )
            })
            val historyTurns = turnsList

            if (context == null) {
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        isStreaming = false,
                        isSearchingWeb = false,
                        errorText = "Reopen Spark to reconnect this conversation.",
                        isBusyError = true,
                        status = "failed"
                    )
                }
                _uiState.value = ChatUiState.Error("Reopen Spark to reconnect this conversation.")
                _isGenerating.value = false
                return@launch
            }

            val appContext = context.applicationContext
            com.example.data.context.SparkThinkHarderStore.init(appContext)
            com.example.data.context.DeviceContextManager.init(appContext)

            // Part 10: Inject ONLY explicitly user-selected Device Context items (never silent phone scanning)
            val deviceContextBlock = com.example.data.context.DeviceContextManager.state.value.buildPromptContextBlock()
            val effectiveHistoryTurns = if (deviceContextBlock.isNotBlank()) {
                listOf(
                    ConversationTurn(
                        isUser = false,
                        text = deviceContextBlock
                    )
                ) + historyTurns
            } else {
                historyTurns
            }

            // Part 9 + Phase 2: Resolve Think Harder deeper reasoning effort (respects model support & task scoping)
            val thinkHarderState = com.example.data.context.SparkThinkHarderStore.state.value
            val isThinkHarderActiveForTask = thinkHarderState.isEffectiveForConversation(sessionId)
            val effectiveReasoningIntensity = thinkHarderState.resolveEffectiveIntensity(
                baseIntensity = _reasoningIntensity.value,
                model = _selectedModel.value,
                conversationId = sessionId
            )
            com.example.data.context.SparkThinkHarderStore.consumeAfterMessageSent(appContext, sessionId)

            // Phase 2: Cleanly resolve Global Web Search, Per-message override, Deep Think (never forces web),
            // Research intensity, and simple greeting/math guards via WebSearchControlPolicy.
            val effectivePerMessageOverride = when {
                webSearch -> com.example.data.engine.PerMessageWebOverride.FORCE_ON
                _perMessageWebOverride.value == com.example.data.engine.PerMessageWebOverride.FORCE_OFF ->
                    com.example.data.engine.PerMessageWebOverride.FORCE_OFF
                else -> com.example.data.engine.PerMessageWebOverride.AUTO
            }
            val preDetectedIntent = com.example.data.engine.IntentDetectionService.detectIntent(
                userQuery = lastUserPrompt,
                attachments = effectiveHistoryTurns.lastOrNull { it.isUser }?.inlineAttachments.orEmpty(),
                selectedTool = tool,
                explicitWebSearch = effectivePerMessageOverride == com.example.data.engine.PerMessageWebOverride.FORCE_ON
            )
            val webPolicyDecision = com.example.data.engine.WebSearchControlPolicy.resolve(
                com.example.data.engine.WebSearchPolicyInput(
                    globalWebSearchEnabled = UiPrefs.stateFlow.value.automaticWebResearch,
                    perMessageOverride = effectivePerMessageOverride,
                    deepThinkEnabled = isThinkHarderActiveForTask,
                    explicitResearchTier = _selectedResearchDepth.value,
                    selectedTool = tool,
                    userQuery = lastUserPrompt,
                    detectedIntent = preDetectedIntent,
                    parentalWebAllowed = (sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null))
                )
            )
            val strictlyDisableWeb = !webPolicyDecision.allowExternalWeb
            val resolvedExplicitWebSearch = webPolicyDecision.shouldExecuteSearch &&
                (effectivePerMessageOverride == com.example.data.engine.PerMessageWebOverride.FORCE_ON ||
                    tool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK ||
                    tool?.id == "deep_research")

            // Record genuine wall-clock work start timestamp for elapsed work timer UI
            updateAiMessage(sessionId, aiMessageId) {
                it.copy(workStartedAtMs = streamStartMs, workCompletedAtMs = null)
            }

            val dao = SparkDatabase.getInstance(appContext).chatDao()
            val orchestrator = ChatOrchestrator(appContext, hasAccess = { sparkAccess.allows(it) })
            val generationToken = activeGenerationSequence.incrementAndGet()
            val accumulated = StringBuilder()
            var lastUiEmitMs = 0L
            var lastRoomPersistMs = android.os.SystemClock.elapsedRealtime()
            var finalUsedWebSearch = false
            var pendingUiFlushJob: Job? = null
            var streamedQueries = emptyList<String>()
            var streamedSources = emptyList<WebSourceChip>()

            fun emitStreamingSnapshotNow() {
                if (activeGenerationSequence.get() != generationToken) return
                lastUiEmitMs = android.os.SystemClock.elapsedRealtime()
                val currentText = accumulated.toString()
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        text = currentText,
                        webSearchQueries = streamedQueries.ifEmpty { it.webSearchQueries },
                        groundingSources = streamedSources.ifEmpty { it.groundingSources },
                        isSearchingWeb = false,
                        isStreaming = true,
                        thinkingStageText = null,
                        errorText = null,
                        status = "streaming"
                    )
                }
                _uiState.value = ChatUiState.Streaming(currentText)
            }

            val basePlan = responsePlan ?: com.example.data.engine.SparkChatIntentRouter.classifyDeterministic(
                userQuery = lastUserPrompt,
                hasImageAttachments = effectiveHistoryTurns.lastOrNull { it.isUser }?.inlineAttachments?.any {
                    it.mimeType.startsWith("image/", ignoreCase = true)
                } == true,
                attachments = effectiveHistoryTurns.lastOrNull { it.isUser }?.inlineAttachments.orEmpty(),
                selectedTool = tool,
                globalWebSearchEnabled = UiPrefs.stateFlow.value.automaticWebResearch,
                perMessageOverride = effectivePerMessageOverride,
                parentalWebAllowed = (sparkAccess.allows(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null))
            )
            val resolvedPlan = if (basePlan.isAmbiguous && confirmedRelayText == null) {
                com.example.data.engine.SparkChatIntentRouter.classifyWithOptionalLlmRefinement(
                    deterministicPlan = basePlan,
                    userQuery = lastUserPrompt,
                    fastClassifierCall = { classifierPrompt ->
                        val sb = StringBuilder()
                        GeminiRestClient(appContext).streamChat(
                            historyLast20 = listOf(ConversationTurn(isUser = true, text = classifierPrompt)),
                            selectedTool = null,
                            webSearchEnabled = false,
                            extraSystemInstruction = "Return ONLY one minified JSON object.",
                            selectedModel = SparkAiModel.SPARK_CORE,
                            reasoningIntensity = ReasoningIntensity.LOW
                        ).collect { ev ->
                            when (ev) {
                                is GeminiStreamEvent.TextChunk -> {
                                    sb.clear()
                                    sb.append(ev.accumulatedText)
                                }
                                is GeminiStreamEvent.Completed -> {
                                    if (sb.isEmpty() && ev.fullText.isNotEmpty()) sb.append(ev.fullText)
                                }
                                else -> Unit
                            }
                        }
                        sb.toString()
                    }
                )
            } else {
                basePlan
            }
            _responsePlansByMessageId.update { it + (aiMessageId to resolvedPlan) }

            try {
                orchestrator.executeAndStream(
                    conversationId = sessionId,
                    historyTurns = effectiveHistoryTurns,
                    selectedTool = tool,
                    explicitWebSearch = resolvedExplicitWebSearch && resolvedPlan.searchAllowed,
                    requestedModel = _selectedModel.value,
                    reasoningIntensity = effectiveReasoningIntensity,
                    activePersonaId = _activePersonaId.value,
                    dontUseMemoryForChat = _dontUseMemoryForCurrentChat.value,
                    examMode = _examModeForCurrentChat.value,
                    webSearchStrictlyDisabled = confirmedRelayText != null || strictlyDisableWeb || !resolvedPlan.searchAllowed,
                    perMessageWebOverride = effectivePerMessageOverride,
                    explicitResearchTier = _selectedResearchDepth.value,
                    deepThinkActive = isThinkHarderActiveForTask,
                    responsePlan = resolvedPlan,
                    confirmedRelayText = confirmedRelayText
                ).collect { event ->
                    if (activeGenerationSequence.get() != generationToken) {
                        throw CancellationException("Superseded by newer generation")
                    }
                    when (event) {
                        is OrchestratorStreamEvent.ActivityUpdated -> {
                            activeResearchTaskId = event.latestEvent.researchTaskId
                            val isSearchingNow = event.latestEvent.toolName in setOf(
                                "web_search",
                                "browser_inspect",
                                "product_extraction",
                                "product_comparison"
                            ) && event.latestEvent.status == ExecutionStatus.RUNNING
                            if (isSearchingNow) {
                                finalUsedWebSearch = true
                            }
                            updateAiMessage(sessionId, aiMessageId) {
                                it.copy(
                                    researchTaskId = event.latestEvent.researchTaskId,
                                    usedWebSearch = it.usedWebSearch || isSearchingNow,
                                    isSearchingWeb = isSearchingNow,
                                    isStreaming = true,
                                    thinkingStageText = if (it.text.isEmpty()) event.stageSummary else null,
                                    activityEvents = event.allEvents
                                )
                            }
                        }

                        is OrchestratorStreamEvent.ActionDialRequested -> {
                            _pendingDialRequest.tryEmit(
                                DialActionRequest(
                                    contactName = event.contactName,
                                    phoneNumber = event.phoneNumber
                                )
                            )
                        }

                        is OrchestratorStreamEvent.TextDelta -> {
                            if (event.sources.isNotEmpty()) streamedSources = event.sources
                            if (event.searchQueries.isNotEmpty()) streamedQueries = event.searchQueries
                            // Keep ordering exact and prevent lost/duplicated chunks even on auto-repair snapshots
                            if (event.accumulatedText.isNotEmpty() &&
                                (event.delta.isEmpty() || event.accumulatedText.length >= accumulated.length)
                            ) {
                                accumulated.clear()
                                accumulated.append(event.accumulatedText)
                            } else if (event.delta.isNotEmpty()) {
                                accumulated.append(event.delta)
                            }

                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            if (lastUiEmitMs == 0L || nowMs - lastUiEmitMs >= 24L) {
                                pendingUiFlushJob?.cancel()
                                pendingUiFlushJob = null
                                emitStreamingSnapshotNow()
                            } else if (pendingUiFlushJob?.isActive != true) {
                                val remainingMs = (24L - (nowMs - lastUiEmitMs)).coerceIn(8L, 24L)
                                pendingUiFlushJob = launch {
                                    kotlinx.coroutines.delay(remainingMs)
                                    emitStreamingSnapshotNow()
                                }
                            }
                            // Step 2: Persist partial text to Room every 2s during streaming
                            if (nowMs - lastRoomPersistMs >= 2000L) {
                                lastRoomPersistMs = nowMs
                                val snapshotText = accumulated.toString()
                                launch {
                                    try {
                                        dao.updateMessageStreamingState(
                                            messageId = aiMessageId,
                                            text = snapshotText,
                                            status = "streaming",
                                            syncState = "local_streaming"
                                        )
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        }

                        is OrchestratorStreamEvent.Completed -> {
                            pendingUiFlushJob?.cancel()
                            pendingUiFlushJob = null
                            activeResearchTaskId = null
                            finalUsedWebSearch = event.usedWebSearch
                            com.example.data.context.SparkThinkHarderStore.finishTaskScopedAfterCompletion(
                                context = appContext,
                                conversationId = sessionId
                            )
                            val finalText = event.fullText.trim().ifEmpty { accumulated.toString().trim() }
                            if (finalText.isNotEmpty()) {
                                val isBookStudio = tool?.id == GeminiConstants.TOOL_ID_BOOK_STUDIO ||
                                    _selectedTool.value?.id == GeminiConstants.TOOL_ID_BOOK_STUDIO
                                val initialFollowUps = if (isBookStudio) {
                                    GeminiConstants.BOOK_STUDIO_FOLLOW_UPS
                                } else {
                                    emptyList()
                                }
                                val initialActivitySummary = ActivityHumanizer.buildSummary(
                                    events = event.activityEvents,
                                    sources = event.sources.map { src ->
                                        SourceDomainChip(
                                            url = src.uri,
                                            title = src.title,
                                            domain = src.domain,
                                            snippet = src.snippet,
                                            pageRead = src.pageRead
                                        )
                                    },
                                    isStreaming = false,
                                    hasAnswerStarted = true,
                                    userQueryHint = lastUserPrompt
                                ).copy(elapsedMs = (System.currentTimeMillis() - streamStartMs).coerceAtLeast(0L))
                                val summaryVariantsJson = if (initialActivitySummary.hasMeaningfulWork && !isBookStudio) {
                                    ActivityHumanizer.serializeCompactSummaryToJson(initialActivitySummary)
                                } else {
                                    "[]"
                                }
                                updateAiMessage(sessionId, aiMessageId) {
                                    it.copy(
                                        text = finalText,
                                        usedWebSearch = event.usedWebSearch,
                                        isSearchingWeb = false,
                                        isStreaming = false,
                                        thinkingStageText = null,
                                        webSearchQueries = event.searchQueries,
                                        groundingSources = event.sources,
                                        detectedIntent = event.intent.name,
                                        activityEvents = event.activityEvents,
                                        activitySummaryTitle = if (initialActivitySummary.hasMeaningfulWork) initialActivitySummary.title else null,
                                        persistedActivitySummary = if (initialActivitySummary.hasMeaningfulWork) initialActivitySummary else null,
                                        structuredPayload = event.structuredPayload,
                                        usedMemoryIds = event.usedMemoryIds,
                                        variantsJson = if (summaryVariantsJson != "[]") summaryVariantsJson else it.variantsJson,
                                        errorText = null,
                                        isBusyError = false,
                                        followUpQuestions = initialFollowUps,
                                        status = "done",
                                        isFastAnswer = event.isFastAnswer,
                                        workStartedAtMs = it.workStartedAtMs ?: streamStartMs,
                                        workCompletedAtMs = System.currentTimeMillis(),
                                        visualEvidence = event.visualEvidence,
                                        visualCapabilityNotice = event.visualCapabilityNotice
                                    )
                                }
                                _uiState.value = ChatUiState.Success(finalText)
                                persistAiMessageForSession(
                                    sessionId = sessionId,
                                    aiMessageId = aiMessageId,
                                    finalText = finalText,
                                    usedWebSearch = event.usedWebSearch,
                                    searchQueries = event.searchQueries,
                                    usedMemoryIds = event.usedMemoryIds,
                                    variantsJson = summaryVariantsJson,
                                    tool = tool,
                                    createdAtClient = aiCreatedAtClient,
                                    context = appContext
                                )
                                val elapsedMs = System.currentTimeMillis() - streamStartMs
                                val isLongReply = elapsedMs >= 5_000L || finalText.length >= 240
                                if (!com.example.data.notifications.SparkNotificationCenter.isAppInForeground.value &&
                                    isLongReply &&
                                    finalText.isNotBlank()
                                ) {
                                    val isProjectChat = !_activeProjectId.value.isNullOrBlank()
                                    val preview = finalText
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                        .take(140)
                                    com.example.data.notifications.SparkNotificationCenter.dispatch(
                                        context = appContext,
                                        category = if (isProjectChat) {
                                            com.example.data.notifications.SparkNotificationCategory.PROJECTS
                                        } else {
                                            com.example.data.notifications.SparkNotificationCategory.RESPONSES
                                        },
                                        eventKey = "reply_$aiMessageId",
                                        title = if (isProjectChat) "Project reply ready" else "Spark finished replying",
                                        body = preview,
                                        deepLinkUri = "spark://chat/session?id=${android.net.Uri.encode(sessionId)}",
                                        extraActionLabel = "Open chat"
                                    )
                                }
                                if (initialActivitySummary.hasMeaningfulWork && !isBookStudio) {
                                    viewModelScope.launch {
                                        val refinedTitle = try {
                                            GeminiRestClient(appContext).generatePastTenseActivityTitle(
                                                userPrompt = lastUserPrompt,
                                                stepsSummary = initialActivitySummary.steps.joinToString("; ") { s -> s.primaryText },
                                                fallbackTitle = initialActivitySummary.title
                                            )
                                        } catch (_: Exception) {
                                            initialActivitySummary.title
                                        }
                                        if (refinedTitle.isNotBlank() && refinedTitle != initialActivitySummary.title) {
                                            val refinedSummary = initialActivitySummary.copy(title = refinedTitle)
                                            val refinedJson = ActivityHumanizer.serializeCompactSummaryToJson(refinedSummary)
                                            updateAiMessage(sessionId, aiMessageId) { msg ->
                                                msg.copy(
                                                    activitySummaryTitle = refinedTitle,
                                                    persistedActivitySummary = refinedSummary,
                                                    variantsJson = refinedJson
                                                )
                                            }
                                            try {
                                                val dao = SparkDatabase.getInstance(appContext).chatDao()
                                                val existing = dao.getMessageById(aiMessageId)
                                                if (existing != null) {
                                                    dao.upsertMessage(existing.copy(variants = refinedJson))
                                                }
                                            } catch (_: Exception) {
                                            }
                                        }
                                    }
                                }
                                // Update Project Chat activity & automatically extract project-scoped memory if inside a Project
                                viewModelScope.launch {
                                    val project = _activeProjectId.value?.let { pid ->
                                        com.example.data.projects.ProjectsWorkspaceEngine.getProjectByIdOnce(appContext, pid)
                                    } ?: com.example.data.projects.ProjectsWorkspaceEngine.getProjectForChatOnce(appContext, sessionId)
                                    if (project != null) {
                                        _activeProjectId.value = project.id
                                        _activeProjectName.value = project.name
                                        com.example.data.projects.ProjectsWorkspaceEngine.recordProjectChatActivity(
                                            context = appContext,
                                            projectId = project.id,
                                            chatId = sessionId,
                                            titleSnapshot = _currentSessionTitle.value,
                                            lastMessagePreview = GeminiConstants.stripMarkdownForPreview(finalText, maxChars = 120),
                                            incrementMessagesBy = 1
                                        )
                                        com.example.data.projects.ProjectsWorkspaceEngine.extractAndSaveProjectMemoryFromTurn(
                                            context = appContext,
                                            projectId = project.id,
                                            chatId = sessionId,
                                            userPrompt = lastUserPrompt,
                                            aiResponse = finalText
                                        )
                                    }
                                }
                                // Step 3A: Lightweight debounced post-turn Gemini memory extraction with dedupe & per-user isolation.
                                // Emits "Added to memory" ONLY when >= 1 genuinely new memory was saved.
                                val dontUseMem = _dontUseMemoryForCurrentChat.value
                                val isInActiveProject = !_activeProjectId.value.isNullOrBlank()
                                if (
                                    UiPrefs.stateFlow.value.memoryAndPersonasEnabled &&
                                    !dontUseMem &&
                                    !isInActiveProject &&
                                    !isBookStudio
                                ) {
                                    SparkMemoryEngine.schedulePostTurnMemoryExtraction(
                                        context = appContext,
                                        chatId = sessionId,
                                        chatTitle = _currentSessionTitle.value.ifBlank { "Chat" },
                                        userMessage = lastUserPrompt,
                                        assistantReply = finalText,
                                        dontUseMemoryForChat = dontUseMem,
                                        onMemoriesSaved = { savedMemories ->
                                            if (savedMemories.isEmpty()) return@schedulePostTurnMemoryExtraction
                                            val previewText = savedMemories.joinToString(" • ") { it.content }.take(180)
                                            val memEvent = ActivityEvent(
                                                conversationId = sessionId,
                                                researchTaskId = aiMessageId,
                                                agentName = "MemoryEngine",
                                                toolName = "memory_save",
                                                operation = "Added to memory",
                                                status = ExecutionStatus.COMPLETED,
                                                metadata = mapOf(
                                                    "memoryId" to savedMemories.first().id,
                                                    "memoryText" to previewText
                                                )
                                            )
                                            updateAiMessage(sessionId, aiMessageId) { msg ->
                                                val updatedEvents = msg.activityEvents + memEvent
                                                val rebuilt = ActivityHumanizer.buildSummary(
                                                    events = updatedEvents,
                                                    sources = msg.groundingSources.map { src ->
                                                        SourceDomainChip(src.uri, src.title, src.domain, src.snippet, src.pageRead)
                                                    },
                                                    isStreaming = false,
                                                    hasAnswerStarted = true,
                                                    customTitle = msg.activitySummaryTitle
                                                ).copy(elapsedMs = msg.persistedActivitySummary?.elapsedMs)
                                                val newJson = ActivityHumanizer.serializeCompactSummaryToJson(rebuilt)
                                                msg.copy(
                                                    activityEvents = updatedEvents,
                                                    activitySummaryTitle = rebuilt.title,
                                                    persistedActivitySummary = rebuilt,
                                                    usedMemoryIds = (msg.usedMemoryIds + savedMemories.map { it.id }).distinct(),
                                                    variantsJson = if (newJson != "[]") newJson else msg.variantsJson
                                                )
                                            }
                                        }
                                    )
                                }
                                if (!isBookStudio) {
                                    viewModelScope.launch {
                                        try {
                                            val suggestions = GeminiRestClient(appContext)
                                                .generateFollowUpSuggestions(
                                                    answerText = finalText,
                                                    userPrompt = lastUserPrompt
                                                )
                                            val currentLatestAiId = _messages.value.lastOrNull { !it.isUser }?.id
                                            if (suggestions.isNotEmpty() && currentLatestAiId == aiMessageId && !_isGenerating.value) {
                                                updateAiMessage(sessionId, aiMessageId) {
                                                    it.copy(followUpQuestions = suggestions)
                                                }
                                            }
                                        } catch (_: Exception) {}
                                    }
                                }
                            } else {
                                updateAiMessage(sessionId, aiMessageId) {
                                    it.copy(
                                        isSearchingWeb = false,
                                        isStreaming = false,
                                        errorText = com.example.data.gemini.SparkChatFailure.Reason.EMPTY.detail,
                                        isBusyError = true,
                                        status = "failed"
                                    )
                                }
                                dao.updateMessageStreamingState(aiMessageId, "", "failed", "local_failed")
                                _uiState.value = ChatUiState.Error(com.example.data.gemini.SparkChatFailure.Reason.EMPTY.detail)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                val cancelledTaskId = activeResearchTaskId
                cancelledTaskId?.let { taskId ->
                    ActivityEventEngine.cancelTask(taskId, sessionId)
                }
                activeResearchTaskId = null
                val partial = accumulated.toString().trim()
                val stoppedEvents = cancelledTaskId?.let { ActivityEventEngine.getTaskEvents(it) }.orEmpty()
                val stoppedSummary = if (stoppedEvents.isNotEmpty()) {
                    ActivityHumanizer.buildSummary(
                        events = stoppedEvents,
                        isStreaming = false,
                        hasAnswerStarted = partial.isNotEmpty(),
                        userQueryHint = lastUserPrompt
                    )
                } else {
                    null
                }
                val stoppedJson = if (stoppedSummary != null && stoppedSummary.hasMeaningfulWork) {
                    ActivityHumanizer.serializeCompactSummaryToJson(stoppedSummary)
                } else {
                    "[]"
                }
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        text = if (partial.isNotEmpty()) partial else it.text,
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        activityEvents = if (stoppedEvents.isNotEmpty()) stoppedEvents else it.activityEvents,
                        activitySummaryTitle = stoppedSummary?.title ?: it.activitySummaryTitle,
                        persistedActivitySummary = stoppedSummary ?: it.persistedActivitySummary,
                        variantsJson = if (stoppedJson != "[]") stoppedJson else it.variantsJson,
                        status = if (partial.isNotEmpty()) "done" else "interrupted"
                    )
                }
                if (partial.isNotEmpty()) {
                    _uiState.value = ChatUiState.Success(partial)
                    persistAiMessageForSession(
                        sessionId = sessionId,
                        aiMessageId = aiMessageId,
                        finalText = partial,
                        usedWebSearch = finalUsedWebSearch,
                        searchQueries = emptyList(),
                        variantsJson = stoppedJson,
                        tool = tool,
                        createdAtClient = aiCreatedAtClient,
                        context = appContext
                    )
                } else {
                    dao.updateMessageStreamingState(aiMessageId, "", "interrupted", "pending")
                    _uiState.value = ChatUiState.Idle
                }
                throw e
            } catch (e: com.example.data.engine.WebSearchFailedException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val msg = e.message ?: "Web search failed. Tap Retry to search again."
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        usedWebSearch = false,
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        errorText = msg,
                        isBusyError = true,
                        status = "failed"
                    )
                }
                dao.updateMessageStreamingState(aiMessageId, "", "failed", "local_failed")
                _uiState.value = ChatUiState.Error(msg)
            } catch (e: NoInternetException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val partial = accumulated.toString().trim()
                val msg = e.message ?: "No internet connection. Check your network and try again."
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        text = if (partial.isNotEmpty()) partial else it.text,
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        errorText = msg,
                        isBusyError = false,
                        status = if (partial.isNotEmpty()) "interrupted" else "failed"
                    )
                }
                dao.updateMessageStreamingState(aiMessageId, partial, "failed", "local_failed")
                _uiState.value = ChatUiState.Error(msg)
            } catch (e: AllKeysExhaustedException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val partial = accumulated.toString().trim()
                val hasImageInTurn = effectiveHistoryTurns.lastOrNull { it.isUser }?.inlineAttachments
                    ?.any { it.mimeType.startsWith("image/", ignoreCase = true) } == true
                val baseMsg = com.example.data.chat.ChatErrorClassifier.toCleanInlineMessage(
                    rawMessage = e.message ?: "quota exhausted",
                    throwable = e
                )
                val msg = if (hasImageInTurn) {
                    "Image analysis couldn't run right now ($baseMsg). Your image is kept in the conversation — tap Retry when ready."
                } else {
                    baseMsg
                }
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        text = if (partial.isNotEmpty()) partial else it.text,
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        errorText = msg,
                        isBusyError = true,
                        status = if (partial.isNotEmpty()) "interrupted" else "failed"
                    )
                }
                dao.updateMessageStreamingState(aiMessageId, partial, "failed", "local_failed")
                _uiState.value = ChatUiState.Error(msg)
            } catch (e: AttachmentTooLargeException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val msg = e.message ?: "Attachment exceeds the supported size limit. Please choose a smaller file."
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        errorText = msg,
                        isBusyError = false,
                        status = "failed"
                    )
                }
                dao.updateMessageStreamingState(aiMessageId, "", "failed", "local_failed")
                _uiState.value = ChatUiState.Error(msg)
            } catch (e: UnsupportedAttachmentException) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val msg = e.message ?: "Unsupported or unreadable attachment format."
                updateAiMessage(sessionId, aiMessageId) {
                    it.copy(
                        isSearchingWeb = false,
                        isStreaming = false,
                        thinkingStageText = null,
                        errorText = msg,
                        isBusyError = false,
                        status = "failed"
                    )
                }
                dao.updateMessageStreamingState(aiMessageId, "", "failed", "local_failed")
                _uiState.value = ChatUiState.Error(msg)
            } catch (e: Exception) {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                activeResearchTaskId = null
                val classified = com.example.data.chat.ChatErrorClassifier.classify(e.message, e)
                Log.e(TAG, "Gemini stream error category=${classified.category} type=${e.javaClass.simpleName}")
                val partial = accumulated.toString().trim()
                val msg = "${classified.userTitle}. ${classified.userMessage}"
                if (partial.isNotEmpty()) {
                    updateAiMessage(sessionId, aiMessageId) {
                        it.copy(
                            text = partial,
                            isSearchingWeb = false,
                            isStreaming = false,
                            thinkingStageText = null,
                            errorText = msg,
                            isBusyError = classified.isRetryable,
                            status = "interrupted"
                        )
                    }
                    dao.updateMessageStreamingState(aiMessageId, partial, "interrupted", "pending")
                    _uiState.value = ChatUiState.Error(msg)
                } else {
                    updateAiMessage(sessionId, aiMessageId) {
                        it.copy(
                            isSearchingWeb = false,
                            isStreaming = false,
                            thinkingStageText = null,
                            errorText = msg,
                            isBusyError = classified.isRetryable,
                            status = "failed"
                        )
                    }
                    dao.updateMessageStreamingState(aiMessageId, "", "failed", "local_failed")
                    _uiState.value = ChatUiState.Error(msg)
                }
            } finally {
                pendingUiFlushJob?.cancel()
                pendingUiFlushJob = null
                if (activeGenerationSequence.get() == generationToken) {
                    _isGenerating.value = false
                }
                updateAiMessage(sessionId, aiMessageId) {
                    if (it.workCompletedAtMs == null) {
                        it.copy(
                            workStartedAtMs = it.workStartedAtMs ?: streamStartMs,
                            workCompletedAtMs = System.currentTimeMillis()
                        )
                    } else {
                        it
                    }
                }
                com.example.data.context.SparkThinkHarderStore.finishTaskScopedAfterCompletion(
                    context = appContext,
                    conversationId = sessionId
                )
            }
        }
    }

    /**
     * PART C: Stop button while generating.
     */
    fun stopGenerating() {
        activeResearchTaskId?.let { taskId ->
            ActivityEventEngine.cancelTask(taskId, _currentSessionId.value.orEmpty())
        }
        _messages.value.mapNotNull { it.inlineAgentTaskId }.forEach { taskId ->
            com.example.data.agent.InlineAgentOrchestrator.stopTask(null, taskId)
        }
        activeResearchTaskId = null
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _messages.update { list ->
            list.map { msg ->
                if (msg.isStreaming || msg.isSearchingWeb) {
                    val fallbackText = if (msg.text.isBlank()) "Generation stopped." else msg.text
                    msg.copy(
                        text = fallbackText,
                        isStreaming = false,
                        isSearchingWeb = false,
                        thinkingStageText = null,
                        status = "interrupted"
                    )
                } else {
                    msg
                }
            }
        }
        _currentSessionId.value?.let { activeId ->
            localSessionMessages[activeId] = _messages.value
        }
    }

    private fun syncChatMessageFromInlineTask(
        sessionId: String,
        aiMessageId: String,
        taskState: com.example.data.agent.InlineAgentTaskState,
        appContext: Context,
        tool: SelectedTool? = null,
        createdAtClient: Long = System.currentTimeMillis()
    ) {
        val isStillRunning = taskState.status == com.example.data.agent.InlineAgentStatus.RUNNING ||
            taskState.status == com.example.data.agent.InlineAgentStatus.PLANNING
        val statusStr = when (taskState.status) {
            com.example.data.agent.InlineAgentStatus.FAILED -> "failed"
            com.example.data.agent.InlineAgentStatus.STOPPED,
            com.example.data.agent.InlineAgentStatus.PAUSED_CHECKPOINT,
            com.example.data.agent.InlineAgentStatus.AWAITING_PERMISSION -> "interrupted"
            com.example.data.agent.InlineAgentStatus.COMPLETED -> "done"
            else -> "streaming"
        }
        val activeOp = com.example.data.agent.InlineAgentOrchestrator.resolveActiveInlineOperationLabel(taskState)
        val nowMs = System.currentTimeMillis()

        updateAiMessage(sessionId, aiMessageId) { msg ->
            msg.copy(
                inlineAgentTaskId = taskState.taskId,
                text = if (taskState.summaryMarkdown.isNotBlank()) taskState.summaryMarkdown else msg.text,
                isStreaming = isStillRunning,
                isSearchingWeb = false,
                thinkingStageText = if (isStillRunning) activeOp else null,
                errorText = taskState.errorMessage,
                status = statusStr,
                workCompletedAtMs = if (!isStillRunning) nowMs else null
            )
        }
        if (!isStillRunning) {
            _isGenerating.value = false
            _uiState.value = if (taskState.status == com.example.data.agent.InlineAgentStatus.FAILED) {
                ChatUiState.Error(taskState.errorMessage ?: "Execution failed")
            } else {
                ChatUiState.Idle
            }
            if (taskState.status == com.example.data.agent.InlineAgentStatus.COMPLETED) {
                com.example.util.SparkHaptics.success(appContext)
            } else if (taskState.status == com.example.data.agent.InlineAgentStatus.AWAITING_PERMISSION) {
                com.example.util.SparkHaptics.warning(appContext)
            }
            if (taskState.status == com.example.data.agent.InlineAgentStatus.COMPLETED && taskState.summaryMarkdown.isNotBlank()) {
                persistAiMessageForSession(
                    sessionId = sessionId,
                    aiMessageId = aiMessageId,
                    finalText = taskState.summaryMarkdown,
                    usedWebSearch = false,
                    searchQueries = emptyList(),
                    tool = tool,
                    createdAtClient = createdAtClient,
                    context = appContext
                )
            }
        }
    }

    fun approveInlineAgentPermission(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        val task = com.example.data.agent.InlineAgentOrchestrator.getTask(taskId) ?: return
        com.example.data.agent.InlineAgentOrchestrator.approvePermission(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
    }

    fun denyInlineAgentPermission(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        com.example.data.agent.InlineAgentOrchestrator.denyPermission(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
    }

    fun continueInlineAgentFromCheckpoint(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        com.example.data.agent.InlineAgentOrchestrator.continueFromCheckpoint(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
    }

    fun retryInlineAgentTask(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        com.example.data.agent.InlineAgentOrchestrator.retryTask(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
    }

    fun stopInlineAgentTask(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        com.example.data.agent.InlineAgentOrchestrator.stopTask(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
    }

    fun rollbackInlineAgentSnapshot(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        val restored = com.example.data.agent.InlineAgentOrchestrator.restorePreviousSnapshot(appCtx, taskId) { updated ->
            syncChatMessageFromInlineTask(updated.conversationId, updated.messageId, updated, appCtx)
        }
        if (restored) {
            showStatusMessage("Restored previous project snapshot")
        }
    }

    fun requestInlineBrowserTakeover(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        val updated = com.example.data.agent.InlineAgentOrchestrator.requestBrowserTakeover(
            context = appCtx,
            taskId = taskId
        ) { state ->
            syncChatMessageFromInlineTask(state.conversationId, state.messageId, state, appCtx)
        }
        if (updated != null) {
            showStatusMessage("Browser session paused for manual takeover")
        }
    }

    fun resumeInlineBrowserTakeover(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        val updated = com.example.data.agent.InlineAgentOrchestrator.resumeBrowserTakeover(
            context = appCtx,
            taskId = taskId
        ) { state ->
            syncChatMessageFromInlineTask(state.conversationId, state.messageId, state, appCtx)
        }
        if (updated != null) {
            showStatusMessage("Browser operator resumed")
        }
    }

    fun replayInlineTimeMachineSafeSteps(taskId: String, context: Context) {
        val appCtx = context.applicationContext ?: context
        val result = com.example.data.agent.InlineAgentOrchestrator.replaySafeTimeMachineSteps(
            context = appCtx,
            taskId = taskId
        ) { state ->
            syncChatMessageFromInlineTask(state.conversationId, state.messageId, state, appCtx)
        }
        showStatusMessage(result.summary)
    }

    fun copyInlineTimeMachineBugReport(taskId: String, context: Context) {
        val report = com.example.data.agent.InlineAgentOrchestrator.generateTimeMachineBugReport(taskId)
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Spark Bug Report", report))
            showStatusMessage("Copied reproducible bug report")
        }
    }

    fun shareInlineZipArtifact(taskId: String, context: Context) {
        val task = com.example.data.agent.InlineAgentOrchestrator.getTask(taskId) ?: return
        val appCtx = context.applicationContext ?: context
        val zipFile = task.exportedZipPath?.let { java.io.File(it) }?.takeIf { it.exists() }
            ?: task.projectId?.let { pid ->
                com.example.data.agent.InlineCodeExecutionEngine.exportProjectZip(appCtx, pid).getOrNull()
            }
        if (zipFile == null || !zipFile.exists()) {
            showStatusMessage("Unable to prepare ZIP export")
            return
        }
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile
            )
            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(sendIntent, "Export ${zipFile.name}")
            chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (_: Exception) {
            showStatusMessage("Saved ZIP: ${zipFile.name}")
        }
    }

    /**
     * PART C & Feature 6: Better Regeneration on AI messages (including "interrupted" AI messages).
     * Cleanly resets the target AI message slot to the thinking animation without creating duplicate responses,
     * preserves the original user query and previous messages, and streams a fresh response.
     */
    fun regenerateMessage(aiMessageId: String, context: Context, confirmedRelay: Boolean = false) {
        val currentList = _messages.value
        val targetMsg = currentList.find { it.id == aiMessageId && !it.isUser } ?: return
        val retryText = if (confirmedRelay) {
            val user = currentList.getOrNull(currentList.indexOf(targetMsg) - 1)
            if (user == null || !user.isUser || user.inlineAttachments.isNotEmpty() ||
                targetMsg.usedWebSearch || targetMsg.selectedTool != null || targetMsg.text.isNotBlank() ||
                targetMsg.messageType == "generated_image" ||
                !com.example.data.gemini.SparkChatRelay.eligible(targetMsg.errorText)) {
                showStatusMessage("The relay is only available for a failed text message.")
                return
            }
            user.text
        } else null
        if (targetMsg.messageType == "generated_image") {
            regenerateImageForMessage(aiMessageId, context)
            return
        }
        val webSearch = targetMsg.usedWebSearch
        val tool = targetMsg.selectedTool
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString().also { setActiveSessionId(it) }

        updateAiMessage(sessionId, aiMessageId) {
            it.copy(
                text = "",
                isSearchingWeb = webSearch,
                isStreaming = true,
                thinkingStageText = if (webSearch) "Searching the web" else null,
                webSearchQueries = emptyList(),
                groundingSources = emptyList(),
                activityEvents = emptyList(),
                activitySummaryTitle = null,
                persistedActivitySummary = null,
                structuredPayload = null,
                followUpQuestions = emptyList(),
                errorText = null,
                isBusyError = false,
                status = "streaming"
            )
        }
        _isGenerating.value = true
        _uiState.value = ChatUiState.Loading

        streamResponseForAiMessage(
            sessionId = sessionId,
            aiMessageId = aiMessageId,
            tool = tool,
            webSearch = webSearch,
            context = context.applicationContext,
            confirmedRelayText = retryText
        )
    }

    private fun updateAiMessage(
        sessionId: String,
        aiMessageId: String,
        transform: (ChatMessage) -> ChatMessage
    ) {
        fun updateRows(list: List<ChatMessage>) = list.withAssistantChange(aiMessageId, transform)

        // Cancellation can finish after a switch. Never save the visible chat under the old ID.
        if (_currentSessionId.value != sessionId) {
            localSessionMessages[sessionId]?.let { localSessionMessages[sessionId] = updateRows(it) }
            return
        }
        _messages.update { updateRows(it) }
        localSessionMessages[sessionId] = _messages.value
    }

    fun resetChat(clearProjectContext: Boolean = true) {
        Log.d(TAG, "resetChat(clearProjectContext=$clearProjectContext) called -> starting fresh empty chat state")
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        activeMessagesObserverJob?.cancel()
        activeMessagesObserverJob = null
        observedMessageSessionId = null
        _isGenerating.value = false
        setActiveSessionId(null)
        _currentSessionTitle.value = "New Chat"
        _messages.value = emptyList()
        clearTransientUiCaches()
        _responsePlansByMessageId.value = emptyMap()
        seenMessageIds.clear()
        _attachments.value = emptyList()
        _selectedTool.value = null
        _showAttachPopup.value = false
        _uiState.value = ChatUiState.Idle
        _linkedConversationContext.value = null
        _highlightedMessageId.value = null
        _activePersonaId.value = SparkMemoryEngine.defaultPersonaId.value
        _dontUseMemoryForCurrentChat.value = false
        _examModeForCurrentChat.value = false
        _perMessageWebOverride.value = com.example.data.engine.PerMessageWebOverride.AUTO
        _isWebSearchEnabled.value = false
        _selectedResearchDepth.value = null
        cachedAppContext?.let { appCtx ->
            com.example.data.context.SparkThinkHarderStore.clearTaskScopedOnNewChat(appCtx, null)
        }
        if (clearProjectContext) {
            _activeProjectId.value = null
            _activeProjectName.value = null
        }
    }

    fun startNewProjectChat(projectId: String, projectName: String, context: Context) {
        if (!sparkAccess.allows(SparkPlace.PROJECTS)) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        resetChat(clearProjectContext = false)
        _activeProjectId.value = projectId
        _activeProjectName.value = projectName
        val newSessionId = UUID.randomUUID().toString()
        setActiveSessionId(newSessionId)
        _currentSessionTitle.value = "New Conversation"
        viewModelScope.launch {
            com.example.data.projects.ProjectsWorkspaceEngine.linkChatToProject(
                context = appContext,
                projectId = projectId,
                chatId = newSessionId,
                titleSnapshot = "New Conversation",
                lastMessagePreview = ""
            )
        }
    }

    fun openExistingProjectChat(projectId: String, projectName: String, chatId: String, context: Context) {
        if (!sparkAccess.allows(SparkPlace.PROJECTS)) return
        _activeProjectId.value = projectId
        _activeProjectName.value = projectName
        selectSession(chatId, context)
    }

    fun clearActiveProjectContext() {
        _activeProjectId.value = null
        _activeProjectName.value = null
    }

    /**
     * Cleanly exits a Project Chat back into the Main Chat workspace.
     * Prevents BUG A (Project Navigation Lock) where closing the Projects overlay
     * would drop the user back into a locked Project Chat without main navigation controls.
     */
    fun exitProjectChatToMainChat() {
        if (!_activeProjectId.value.isNullOrBlank()) {
            resetChat(clearProjectContext = true)
        } else {
            clearActiveProjectContext()
        }
    }

    // TTS & Voice Player Control
    fun speakMessage(context: Context, messageId: String, text: String) {
        TtsVoiceManager.speakMessage(context, messageId, text)
    }

    fun toggleVoicePlayPause() {
        TtsVoiceManager.togglePlayPause()
    }

    fun seekVoiceTo(positionMs: Long) {
        TtsVoiceManager.seekTo(positionMs)
    }

    fun skipVoiceBy(deltaMs: Long) {
        TtsVoiceManager.skipBy(deltaMs)
    }

    fun cycleVoiceSpeed(): Float {
        return TtsVoiceManager.cycleSpeed()
    }

    fun dismissVoicePlayer() {
        TtsVoiceManager.dismissPlayer()
    }

    fun saveVoiceToDownloads(context: Context, messageId: String): Result<Uri> {
        return TtsVoiceManager.saveToDownloads(context, messageId)
    }

    fun dismissTtsMissingDialog() {
        TtsVoiceManager.dismissMissingDataDialog()
    }

    // Ratings & Feedback
    fun rateMessage(
        messageId: String,
        rating: String?,
        dislikeReason: String? = null,
        context: Context?
    ) {
        val sessionId = _currentSessionId.value
        _messages.update { list ->
            list.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(rating = rating, dislikeReason = dislikeReason)
                } else msg
            }
        }
        if (sessionId != null) {
            localSessionMessages[sessionId] = _messages.value
            val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
            if (currentUser != null && !currentUser.isAnonymous && context != null) {
                viewModelScope.launch {
                    val repo = ChatRepository(context.applicationContext)
                    repo.updateMessageRating(
                        sessionId = sessionId,
                        messageId = messageId,
                        rating = rating,
                        dislikeReason = dislikeReason,
                        targetUserId = currentUser.uid
                    )
                }
            }
        }
    }

    // Continue in New Chat (Link)
    fun continueInNewChat(sourceMessage: ChatMessage, context: Context?): String {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _attachments.value = emptyList()
        _showAttachPopup.value = false

        val oldSessionId = _currentSessionId.value.orEmpty()
        val oldTitle = _currentSessionTitle.value.ifBlank { "Previous Conversation" }
        val newSessionId = UUID.randomUUID().toString()
        val newTitle = "Follow-up: " + oldTitle.take(24)

        setActiveSessionId(newSessionId)
        _currentSessionTitle.value = newTitle
        _linkedConversationContext.value = sourceMessage.text

        val preview = sourceMessage.text.lines()
            .filter { it.isNotBlank() }
            .take(3)
            .joinToString("\n")

        val linkedMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = preview,
            messageType = "linked",
            linkedChatId = oldSessionId,
            linkedMessageId = sourceMessage.id,
            linkedChatTitle = oldTitle,
            linkedFullText = sourceMessage.text,
            status = "done"
        )

        _messages.value = listOf(linkedMsg)
        localSessionMessages[newSessionId] = _messages.value
        _uiState.value = ChatUiState.Success(preview)

        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        if (currentUser != null && !currentUser.isAnonymous && context != null) {
            viewModelScope.launch {
                val repo = ChatRepository(context.applicationContext)
                repo.createSession(
                    title = newTitle,
                    lastMessagePreview = preview,
                    messageCount = 1,
                    sessionId = newSessionId,
                    targetUserId = currentUser.uid
                )
                repo.saveMessage(
                    sessionId = newSessionId,
                    role = "model",
                    text = preview,
                    messageId = linkedMsg.id,
                    messageType = "linked",
                    linkedChatId = oldSessionId,
                    linkedMessageId = sourceMessage.id,
                    linkedChatTitle = oldTitle,
                    targetUserId = currentUser.uid
                )
            }
        }
        return newSessionId
    }

    /**
     * Appends a finalized spoken or typed turn from Advanced Voice Mode into the active chat thread.
     */
    fun appendVoiceTurnMessage(isUser: Boolean, text: String, context: Context) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val isNewSession = _currentSessionId.value == null
        val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString()
        if (isNewSession) {
            setActiveSessionId(sessionId)
            val title = if (isUser) {
                clean.split(Regex("\\s+")).take(5).joinToString(" ").take(42).ifBlank { "Voice Conversation" }
            } else {
                "Voice Conversation"
            }
            _currentSessionTitle.value = title
        } else if (isUser && (_currentSessionTitle.value == "New Chat" || _currentSessionTitle.value == "Voice Conversation")) {
            _currentSessionTitle.value =
                clean.split(Regex("\\s+")).take(5).joinToString(" ").take(42).ifBlank { _currentSessionTitle.value }
        }

        val last = _messages.value.lastOrNull()
        if (last != null && last.isUser == isUser && last.text == clean) return

        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = isUser,
            text = clean,
            status = "done"
        )
        _messages.update { it + msg }
        localSessionMessages[sessionId] = _messages.value

        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val uid = currentUser?.takeIf { !it.isAnonymous }?.uid
        val titleSnapshot = _currentSessionTitle.value
        val msgCount = _messages.value.size
        viewModelScope.launch {
            val repo = ChatRepository(appContext)
            if (isNewSession && uid != null) {
                repo.createSession(
                    title = titleSnapshot,
                    lastMessagePreview = clean.take(180),
                    messageCount = msgCount,
                    sessionId = sessionId,
                    targetUserId = uid
                )
            }
            if (uid != null) {
                repo.saveMessage(
                    sessionId = sessionId,
                    role = if (isUser) "user" else "model",
                    text = clean,
                    messageId = msg.id,
                    createdAtClient = msg.createdAtClient,
                    status = "done",
                    targetUserId = uid
                )
                repo.updateSessionSummary(
                    sessionId = sessionId,
                    title = titleSnapshot,
                    lastMessagePreview = clean.take(180),
                    messageCount = msgCount,
                    targetUserId = uid
                )
            }
        }
    }

    // Export TXT / PDF
    fun exportContent(
        context: Context,
        singleMessage: ChatMessage?,
        isPdf: Boolean
    ): Result<ExportResult> {
        val messagesToExport = if (singleMessage != null) {
            listOf(singleMessage)
        } else {
            _messages.value.filter { it.errorText == null && it.text.isNotBlank() }
        }
        val title = _currentSessionTitle.value.ifBlank { "Spark AI Conversation" }
        val result = if (isPdf) {
            ExportManager.exportToPdf(context, title, messagesToExport, isSingleAnswer = singleMessage != null)
        } else {
            ExportManager.exportToTxt(context, title, messagesToExport, isSingleAnswer = singleMessage != null)
        }
        result.onSuccess {
            _exportResult.value = it
        }
        return result
    }

    // Export as Book PDF (Cover page, Table of Contents, and assistant's chapters only)
    fun exportBook(context: Context): Result<ExportResult> {
        val messagesToExport = _messages.value.filter { !it.isUser && it.errorText == null && it.text.isNotBlank() }
        val title = _currentSessionTitle.value
            .takeIf { it.isNotBlank() && it != "New Chat" }
            ?: "Spark Book Studio"
        val result = ExportManager.exportAsBookPdf(context, title, messagesToExport)
        result.onSuccess {
            _exportResult.value = it
        }
        return result
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    fun exportSessionById(sessionId: String, context: Context) {
        val session = _sessions.value.find { it.id == sessionId } ?: localGuestSessions[sessionId]
        val title = session?.title?.ifBlank { "Spark AI Conversation" } ?: "Spark AI Conversation"
        val cached = localSessionMessages[sessionId]
        if (!cached.isNullOrEmpty()) {
            val result = ExportManager.exportToTxt(
                context = context,
                chatTitle = title,
                messages = cached.filter { it.errorText == null && it.text.isNotBlank() },
                isSingleAnswer = false
            )
            result.onSuccess { _exportResult.value = it }
            return
        }
        val fallbackMsg = ChatMessage(
            isUser = false,
            text = session?.lastMessagePreview?.ifBlank { title } ?: title
        )
        val result = ExportManager.exportToTxt(
            context = context,
            chatTitle = title,
            messages = listOf(fallbackMsg),
            isSingleAnswer = false
        )
        result.onSuccess { _exportResult.value = it }
    }

    fun shareSessionById(sessionId: String, context: Context) {
        val session = _sessions.value.find { it.id == sessionId } ?: localGuestSessions[sessionId]
        val title = session?.title?.ifBlank { "Spark AI Conversation" } ?: "Spark AI Conversation"
        val cached = localSessionMessages[sessionId]
        val body = if (!cached.isNullOrEmpty()) {
            cached.filter { it.errorText == null && it.text.isNotBlank() }
                .joinToString("\n\n") { msg ->
                    val prefix = if (msg.isUser) "You" else "Spark AI"
                    "$prefix: ${msg.text}"
                }
        } else {
            "$title\n\n${session?.lastMessagePreview.orEmpty()}"
        }
        try {
            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                putExtra(android.content.Intent.EXTRA_TEXT, body)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = android.content.Intent.createChooser(sendIntent, "Share conversation").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
        }
    }

    fun setHighlightedMessage(messageId: String) {
        _highlightedMessageId.value = messageId
    }

    fun clearHighlightedMessage() {
        _highlightedMessageId.value = null
    }

    /**
     * Feature 5: Chat Search across both session titles and full message text (in-memory + Room).
     */
    fun searchConversationsAndMessages(query: String, context: Context) {
        val trimmed = query.trim()
        messageSearchJob?.cancel()
        if (trimmed.isEmpty()) {
            _messageSearchMatches.value = emptyMap()
            return
        }
        val appContext = context.applicationContext ?: context
        messageSearchJob = viewModelScope.launch {
            val matches = LinkedHashMap<String, MessageSearchMatch>()

            // 1. Check in-memory cached session messages first
            for ((sessionId, msgList) in localSessionMessages) {
                val found = msgList.lastOrNull { it.text.contains(trimmed, ignoreCase = true) }
                if (found != null) {
                    matches[sessionId] = MessageSearchMatch(
                        sessionId = sessionId,
                        messageId = found.id,
                        snippet = buildMatchedSnippet(found.text, trimmed)
                    )
                }
            }

            // 2. Query Room messages table scoped strictly to the active user
            try {
                val activeUid = observedUid ?: "local_user"
                val dao = SparkDatabase.getInstance(appContext).chatDao()
                val roomHits = dao.searchMessagesByTextForUser(activeUid, trimmed)
                for (entity in roomHits) {
                    if (!matches.containsKey(entity.chatId)) {
                        matches[entity.chatId] = MessageSearchMatch(
                            sessionId = entity.chatId,
                            messageId = entity.id,
                            snippet = buildMatchedSnippet(entity.text, trimmed)
                        )
                    }
                }
            } catch (_: Exception) {
            }

            _messageSearchMatches.value = matches
        }
    }

    private fun buildMatchedSnippet(fullText: String, query: String): String {
        val clean = GeminiConstants.stripMarkdownForPreview(fullText, maxChars = 400)
        val idx = clean.indexOf(query, ignoreCase = true)
        if (idx < 0) return clean.take(80)
        val start = (idx - 22).coerceAtLeast(0)
        val end = (idx + query.length + 46).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return prefix + clean.substring(start, end).trim() + suffix
    }

    /**
     * Observes PluginOAuthManager completion events so if a user completes browser OAuth
     * (GitHub or Google) while a chat task is paused in AUTHENTICATION_REQUIRED,
     * the plugin is activated and the paused prompt automatically resumes in the conversation.
     */
    private fun startPluginOAuthCompletionObserverIfNeeded(appContext: Context) {
        if (pluginOAuthObserverJob?.isActive == true) return
        pluginOAuthObserverJob = viewModelScope.launch {
            com.example.data.plugins.PluginOAuthManager.oauthCompletionEvents.collect { event ->
                if (!sparkAccess.allows(SparkPlace.PLUGINS)) return@collect
                val currentOwnerId = try {
                    Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
                        ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                } catch (_: Exception) {
                    com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                }
                val pluginRepo = com.example.data.plugins.PluginRepository(appContext)
                val matchingPlugin = com.example.data.plugins.PluginRegistry.catalog.firstOrNull { spec ->
                    event.integrationId in spec.connectorDependencies
                }
                if (matchingPlugin != null) {
                    pluginRepo.authorizeConnectorsAndInstallPlugin(
                        ownerId = currentOwnerId,
                        pluginId = matchingPlugin.pluginId,
                        accountEmail = event.accountEmail,
                        authMethod = if (event.tokenExchangedLive) {
                            "OAuth 2.0 + PKCE Live Token"
                        } else {
                            "OAuth 2.0 + PKCE (S256)"
                        }
                    )
                    showStatusMessage("${event.providerName} connected (${event.accountEmail})")
                    // Check if any message in the active conversation was paused awaiting this plugin's auth
                    val pausedCard = _messages.value
                        .asReversed()
                        .mapNotNull { msg ->
                            msg.researchTaskId?.let {
                                com.example.data.plugins.PluginAgentBridge.getCardStateForTask(it)
                            }
                        }
                        .firstOrNull { card ->
                            val primary = card.primaryActivity
                            primary != null &&
                                (primary.pluginId == matchingPlugin.pluginId ||
                                    primary.requiredConnectorId == event.integrationId) &&
                                primary.uiStage == com.example.data.plugins.AutonomousCardUiStage.AUTHENTICATION_REQUIRED &&
                                primary.pendingUserPrompt.isNotBlank()
                        }
                    if (pausedCard != null) {
                        val resumePrompt = pausedCard.primaryActivity?.pendingUserPrompt.orEmpty()
                        com.example.data.plugins.PluginAgentBridge.markTaskAuthenticatedAndResuming(
                            taskId = pausedCard.taskId,
                            accountEmail = event.accountEmail
                        )
                        if (resumePrompt.isNotBlank()) {
                            sendFullMessage(
                                promptText = resumePrompt,
                                messageAttachments = emptyList(),
                                webSearch = _isWebSearchEnabled.value,
                                tool = _selectedTool.value,
                                context = appContext,
                                bypassDebounce = true
                            )
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            com.example.data.plugins.PluginOAuthManager.lastOAuthCallbackError.collect { err ->
                if (!err.isNullOrBlank()) {
                    showStatusMessage(err)
                }
            }
        }
    }

    /**
     * Handles the GitHub OAuth callback directly in ChatViewModel using Client ID
     * `Ov23liZkoCnrnaOMFs9i`, performs token exchange (`https://github.com/login/oauth/access_token`),
     * verifies live repository access (`https://api.github.com/user/repos`), and resumes any
     * pending GitHub plugin task in the active conversation.
     */
    fun handleGitHubOAuthCallback(
        code: String,
        state: String,
        context: Context
    ) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        viewModelScope.launch {
            val currentOwnerId = try {
                Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
                    ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            } catch (_: Exception) {
                com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            }
            val uri = Uri.parse(
                "${com.example.data.plugins.PluginOAuthManager.REDIRECT_URI}?code=${Uri.encode(code)}&state=${Uri.encode(state)}&provider=GitHub"
            )
            val callbackSuccess = com.example.data.plugins.PluginOAuthManager.handleOAuthCallbackUri(appContext, uri)
            if (callbackSuccess) {
                val repoAccessSummary = com.example.data.plugins.PluginOAuthManager.executeGitHubApiAction(
                    context = appContext,
                    userPrompt = "list my repositories"
                )
                val pluginRepo = com.example.data.plugins.PluginRepository(appContext)
                pluginRepo.authorizeConnectorsAndInstallPlugin(
                    ownerId = currentOwnerId,
                    pluginId = com.example.data.plugins.PluginRegistry.ID_GITHUB_PLUGIN,
                    accountEmail = "developer@github.com",
                    authMethod = "OAuth 2.0 + PKCE Live Token"
                )
                showStatusMessage("GitHub OAuth verified (${repoAccessSummary.lines().firstOrNull().orEmpty().take(60)})")
            } else {
                showStatusMessage("GitHub OAuth callback verification failed")
            }
        }
    }

    /**
     * Authorizes a plugin directly from the in-chat permission sheet using Play Services
     * AuthorizationClient (for Google plugins) or PKCE browser OAuth (for non-Google apps),
     * and automatically resumes the paused user task in the same conversation.
     */
    fun authorizePluginInChatAndResume(
        taskId: String,
        pluginId: String,
        accountEmail: String,
        launchBrowser: Boolean,
        context: Context,
        selectedScopes: List<String> = emptyList(),
        isIncrementalGrant: Boolean = false
    ) {
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        viewModelScope.launch {
            val currentOwnerId = try {
                Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
                    ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            } catch (_: Exception) {
                com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            }
            val spec = com.example.data.plugins.PluginRegistry.catalog.firstOrNull {
                it.pluginId == pluginId
            } ?: return@launch
            val resolvedEmail = accountEmail.trim().ifBlank {
                try {
                    Firebase.auth.currentUser?.email?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                } ?: ""
            }

            val cardState = com.example.data.plugins.PluginAgentBridge.getCardStateForTask(taskId)
            val resumePrompt = cardState?.primaryActivity?.pendingUserPrompt.orEmpty()
            val depId = spec.connectorDependencies.firstOrNull()

            if (com.example.data.plugins.GooglePluginAuthManager.isGooglePlugin(pluginId) ||
                (depId != null && com.example.data.plugins.PluginOAuthManager.isGoogleIntegration(depId))
            ) {
                val googleScopes = selectedScopes.takeIf { it.isNotEmpty() }
                    ?: com.example.data.plugins.GooglePluginAuthManager.defaultRequestedScopesForPlugin(pluginId)
                val outcome = com.example.data.plugins.GooglePluginAuthManager.beginAuthorization(
                    context = appContext,
                    ownerId = currentOwnerId,
                    pluginIdOrIntegrationId = pluginId,
                    requestedScopes = googleScopes,
                    isIncrementalGrant = isIncrementalGrant,
                    pendingChatTaskId = taskId,
                    pendingRetryPrompt = resumePrompt
                )
                when (outcome) {
                    is com.example.data.plugins.GoogleAuthLaunchOutcome.NeedsResolution -> {
                        _pendingGoogleAuthResolution.value = outcome
                    }
                    is com.example.data.plugins.GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                        com.example.data.plugins.PluginAgentBridge.markTaskAuthenticatedAndResuming(
                            taskId = taskId,
                            accountEmail = outcome.accountEmail
                        )
                        showStatusMessage("${spec.name} connected (${outcome.accountEmail})")
                        if (resumePrompt.isNotBlank()) {
                            sendFullMessage(
                                promptText = resumePrompt,
                                messageAttachments = emptyList(),
                                webSearch = _isWebSearchEnabled.value,
                                tool = _selectedTool.value,
                                context = appContext,
                                bypassDebounce = true
                            )
                        }
                    }
                    is com.example.data.plugins.GoogleAuthLaunchOutcome.Failed -> {
                        showStatusMessage(outcome.userMessage)
                    }
                    null -> Unit
                }
                return@launch
            }

            val scopes = selectedScopes.ifEmpty { spec.security.scopedPermissions }
            if (depId != null) {
                val (authUrl, _) = com.example.data.plugins.PluginOAuthManager.buildAndRecordPkceAuthorizationUrl(
                    context = appContext,
                    integrationId = depId,
                    providerName = spec.name,
                    requestedScopes = scopes,
                    loginHintEmail = resolvedEmail.takeIf { it.contains("@") }
                )
                if (launchBrowser && !authUrl.isNullOrBlank()) {
                    com.example.data.plugins.PluginOAuthManager.launchBrowserOAuth(appContext, authUrl)
                    return@launch
                }
            }

            val pluginRepo = com.example.data.plugins.PluginRepository(appContext)
            pluginRepo.authorizeConnectorsAndInstallPlugin(
                ownerId = currentOwnerId,
                pluginId = pluginId,
                accountEmail = resolvedEmail,
                authMethod = "OAuth 2.0 + PKCE (S256)"
            )

            com.example.data.plugins.PluginAgentBridge.markTaskAuthenticatedAndResuming(
                taskId = taskId,
                accountEmail = resolvedEmail
            )
            showStatusMessage("${spec.name} connected ($resolvedEmail)")

            if (resumePrompt.isNotBlank()) {
                sendFullMessage(
                    promptText = resumePrompt,
                    messageAttachments = emptyList(),
                    webSearch = _isWebSearchEnabled.value,
                    tool = _selectedTool.value,
                    context = appContext,
                    bypassDebounce = true
                )
            }
        }
    }

    /**
     * Grants a single missing capability scope incrementally from the in-chat card (`Grant <Capability>`)
     * and automatically retries the paused prompt once granted.
     */
    fun grantMissingScopeInChat(
        cardState: com.example.data.plugins.AutonomousExecutionCardState,
        context: Context
    ) {
        val activity = cardState.primaryActivity ?: return
        val missingScope = activity.missingScope?.takeIf { it.isNotBlank() } ?: return
        authorizePluginInChatAndResume(
            taskId = cardState.taskId,
            pluginId = activity.pluginId,
            accountEmail = "",
            launchBrowser = false,
            context = context,
            selectedScopes = listOf(missingScope),
            isIncrementalGrant = true
        )
    }

    /**
     * Completes Play Services Authorization resolution triggered from Chat and auto-resumes the paused request.
     */
    fun handleGoogleResolutionResultInChat(
        resultCode: Int,
        data: android.content.Intent?,
        context: Context
    ) {
        val pending = _pendingGoogleAuthResolution.value ?: return
        _pendingGoogleAuthResolution.value = null
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        viewModelScope.launch {
            val currentOwnerId = try {
                Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
                    ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            } catch (_: Exception) {
                com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            }
            val outcome = com.example.data.plugins.GooglePluginAuthManager.handleResolutionActivityResult(
                context = appContext,
                ownerId = currentOwnerId,
                pendingRequest = pending.pendingRequest,
                resultCode = resultCode,
                data = data
            )
            when (outcome) {
                is com.example.data.plugins.GoogleAuthLaunchOutcome.VerifiedImmediate -> {
                    val pluginName = com.example.data.plugins.PluginRegistry.getPluginById(outcome.pluginId)?.name ?: "Google"
                    val taskId = pending.pendingRequest.pendingChatTaskId
                    if (!taskId.isNullOrBlank()) {
                        com.example.data.plugins.PluginAgentBridge.markTaskAuthenticatedAndResuming(
                            taskId = taskId,
                            accountEmail = outcome.accountEmail
                        )
                    }
                    showStatusMessage("$pluginName connected (${outcome.accountEmail})")
                    val retryPrompt = pending.pendingRequest.pendingRetryPrompt.orEmpty()
                    if (retryPrompt.isNotBlank()) {
                        sendFullMessage(
                            promptText = retryPrompt,
                            messageAttachments = emptyList(),
                            webSearch = _isWebSearchEnabled.value,
                            tool = _selectedTool.value,
                            context = appContext,
                            bypassDebounce = true
                        )
                    }
                }
                is com.example.data.plugins.GoogleAuthLaunchOutcome.Failed -> {
                    showStatusMessage(outcome.userMessage)
                }
                else -> Unit
            }
        }
    }

    /**
     * Confirms and executes a pending DESTRUCTIVE plugin action (Send Email, Delete Email/Draft,
     * Delete Calendar Event) right inside the active conversation.
     */
    fun confirmPendingPluginAction(
        promptToConfirm: String,
        context: Context
    ) {
        val trimmed = promptToConfirm.trim()
        if (trimmed.isEmpty()) return
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        sendFullMessage(
            promptText = trimmed,
            messageAttachments = emptyList(),
            webSearch = _isWebSearchEnabled.value,
            tool = _selectedTool.value,
            context = appContext,
            bypassDebounce = true
        )
    }

    /**
     * Retries a failed or paused plugin operation from the floating execution card.
     */
    fun retryPluginAction(
        promptToRetry: String,
        context: Context
    ) {
        val trimmed = promptToRetry.trim()
        if (trimmed.isEmpty()) return
        val appContext = context.applicationContext ?: context
        cachedAppContext = appContext
        sendFullMessage(
            promptText = trimmed,
            messageAttachments = emptyList(),
            webSearch = _isWebSearchEnabled.value,
            tool = _selectedTool.value,
            context = appContext,
            bypassDebounce = true
        )
    }
}

data class MessageSearchMatch(
    val sessionId: String,
    val messageId: String,
    val snippet: String
)
