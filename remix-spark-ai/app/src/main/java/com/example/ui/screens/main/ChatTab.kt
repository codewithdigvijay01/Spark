package com.example.ui.screens.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.data.memory.SparkMemoryEngine
import com.example.data.security.SparkSecurityLockManager
import com.example.data.workspace.AttachmentQueueStatus
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.data.workspace.SparkHomeWorkspaceStore
import com.example.data.workspace.rememberSparkConnectivityState
import com.example.ui.components.GlassPopover
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.screens.customize.SparkSecurityUnlockDialog
import com.example.ui.screens.customize.rememberActiveCustomizeMotionTier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkNetworkStatusPill
import com.example.ui.theme.SparkUndoBanner
import com.example.ui.theme.SparkUndoBannerState
import com.example.ui.theme.SquircleShape
import com.example.util.ExportManager
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatTab(
    firstName: String,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    onBackClick: () -> Unit,
    onOpenSidebar: () -> Unit = {},
    onOverlayVisibilityChanged: (Boolean) -> Unit = {},
    onReturnToProjectHome: (projectId: String, subModal: String?) -> Unit = { _, _ -> },
    onOpenPinnedProject: (projectId: String) -> Unit = {},
    onExitProjectToMainChat: () -> Unit = {},
    onOpenCodingWorkspace: (initialPrompt: String) -> Unit = {},
    isChatTabActive: Boolean = true,
    isSidebarOpen: Boolean = false,
    drawerProgress: () -> Float = { 0f },
    floatingNavClearanceDp: Dp = 0.dp,
    isFloatingNavVisible: Boolean = true,
    isNavHiddenByScroll: Boolean = false,
    onScrollDirectionChanged: (Boolean) -> Unit = {},
    onComposerExpandedFocusedChanged: (Boolean) -> Unit = {},
    sharedAppViewModel: SharedAppViewModel = viewModel(),
    chatViewModel: ChatViewModel = viewModel()
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val tokens = LocalSparkTokens.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = uiPrefs.reduceMotion || UiPrefs.shouldReduceMotionOrBatterySaver(context)

    val messageRows = chatViewModel.messages.collectAsState()
    val messages by rememberThreadStructure(messageRows)
    val isGenerating by chatViewModel.isGenerating.collectAsState()
    val selectedTool by chatViewModel.selectedTool.collectAsState()
    val selectedModel by chatViewModel.selectedModel.collectAsState()
    val reasoningIntensity by chatViewModel.reasoningIntensity.collectAsState()
    val isWebSearchEnabled by chatViewModel.isWebSearchEnabled.collectAsState()
    val attachments by chatViewModel.attachments.collectAsState()
    val showAttachPopup by chatViewModel.showAttachPopup.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val voiceAmplitude = chatViewModel.voiceAmplitude.collectAsState()
    val statusMessage by chatViewModel.statusMessage.collectAsState()
    val currentSessionId by chatViewModel.currentSessionId.collectAsState()
    val currentSessionTitle by chatViewModel.currentSessionTitle.collectAsState()
    val hasPlayedHomeEntrance by chatViewModel.hasPlayedHomeEntrance.collectAsState()
    val privateSessionState by com.example.data.privacy.SparkPrivateSessionManager.state.collectAsState()
    DisposableEffect(Unit) {
        onDispose {
            if (com.example.data.privacy.SparkPrivateSessionManager.state.value.isActive) {
                com.example.data.privacy.SparkPrivateSessionManager.endSession(context)
            }
        }
    }
    val isLoadingSession by chatViewModel.isLoadingSession.collectAsState()
    val sessionIssue by chatViewModel.sessionIssue.collectAsState()
    val pendingMessage by sharedAppViewModel.pendingMessage.collectAsState()
    val voicePlayerState by chatViewModel.voicePlayerState.collectAsState()
    val exportResult by chatViewModel.exportResult.collectAsState()
    val highlightedMessageId by chatViewModel.highlightedMessageId.collectAsState()
    val activePersonaId by chatViewModel.activePersonaId.collectAsState()
    val dontUseMemoryForCurrentChat by chatViewModel.dontUseMemoryForCurrentChat.collectAsState()
    val examModeForCurrentChat by chatViewModel.examModeForCurrentChat.collectAsState()
    val activeProjectId by chatViewModel.activeProjectId.collectAsState()
    val activeProjectName by chatViewModel.activeProjectName.collectAsState()
    val pinnedHomeProjectsFlow = remember(context) {
        com.example.data.projects.ProjectsWorkspaceEngine.observePinnedHomeProjects(context)
    }
    val pinnedHomeProjects by pinnedHomeProjectsFlow.collectAsState(initial = emptyList())
    val customPersonas by SparkMemoryEngine.customPersonas.collectAsState()
    val activePersona = remember(activePersonaId, customPersonas) {
        SparkMemoryEngine.resolvePersona(activePersonaId)
    }

    val pendingGoogleAuthResolution by chatViewModel.pendingGoogleAuthResolution.collectAsState()
    val googleChatAuthLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        chatViewModel.handleGoogleResolutionResultInChat(result.resultCode, result.data, context)
    }
    LaunchedEffect(pendingGoogleAuthResolution) {
        val pending = pendingGoogleAuthResolution ?: return@LaunchedEffect
        runCatching {
            googleChatAuthLauncher.launch(pending.intentSenderRequest)
        }.onFailure {
            chatViewModel.handleGoogleResolutionResultInChat(android.app.Activity.RESULT_CANCELED, null, context)
        }
    }

    // Input focus & TextFieldValue state (single authoritative saveable state; never mutated during composition)
    val inputFocusRequester = remember { FocusRequester() }
    var isInputFocused by remember { mutableStateOf(false) }
    var textFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(text = inputText, selection = TextRange(inputText.length)))
    }
    var lastReportedInputText by rememberSaveable { mutableStateOf(inputText) }
    LaunchedEffect(inputText) {
        if (inputText != textFieldValue.text && inputText != lastReportedInputText) {
            textFieldValue = TextFieldValue(
                text = inputText,
                selection = TextRange(inputText.length)
            )
            lastReportedInputText = inputText
        }
    }

    // Keyboard visibility detection via derivedStateOf so root ChatTab NEVER recomposes
    // on every pixel frame of the 120 Hz IME open/close animation (only on boolean open <-> closed flip).
    val imeInsets = WindowInsets.ime
    val imeThresholdPx = with(density) { 48.dp.toPx() }
    val isKeyboardVisible by remember(density, imeThresholdPx) {
        derivedStateOf { imeInsets.getBottom(density) > imeThresholdPx }
    }

    // Editing previous user message state
    var editingMessageId by remember { mutableStateOf<String?>(null) }

    // Title (Model Selector) Popover, Top Options (•••) Popover & Rename Sheet states (PART B)
    var showTitlePopover by remember { mutableStateOf(false) }
    var titleAnchorBounds by remember { mutableStateOf(IntRect.Zero) }
    var showTopOptionsPopover by remember { mutableStateOf(false) }
    var topOptionsAnchorBounds by remember { mutableStateOf(IntRect.Zero) }
    var showRenameChatSheet by remember { mutableStateOf(false) }
    var renameDraftText by remember { mutableStateOf("") }
    var showSavedBookmarksSheet by remember { mutableStateOf(false) }
    var showArtifactLibrarySheet by remember { mutableStateOf(false) }
    var showDeleteChatConfirmDialog by remember { mutableStateOf(false) }
    var showAdvancedVoiceMode by rememberSaveable { mutableStateOf(false) }
    val lockedChatIds by SparkSecurityLockManager.lockedChatIds.collectAsState()
    var pendingLockAuthTitle by remember { mutableStateOf("") }
    var pendingLockAuthSubtitle by remember { mutableStateOf("") }
    var pendingLockAuthAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val toggleLockForSession: (String) -> Unit = { sid ->
        val currentlyLocked = lockedChatIds.contains(sid)
        if (currentlyLocked) {
            pendingLockAuthTitle = "Unlock chat"
            pendingLockAuthSubtitle = "Verify with fingerprint, screen lock, or Spark password to remove chat lock."
            pendingLockAuthAction = {
                SparkSecurityLockManager.setChatLocked(context, sid, false)
                chatViewModel.showStatusMessage("Chat unlocked")
            }
        } else if (!SparkSecurityLockManager.canUseBiometricOrDeviceLock(context) &&
            !SparkSecurityLockManager.hasSparkPassword.value
        ) {
            pendingLockAuthTitle = "Set Spark lock password"
            pendingLockAuthSubtitle = "Create a Spark lock password to protect locked chats."
            pendingLockAuthAction = {
                SparkSecurityLockManager.setChatLocked(context, sid, true)
                chatViewModel.showStatusMessage("Chat locked")
            }
        } else {
            SparkSecurityLockManager.setChatLocked(context, sid, true)
            chatViewModel.showStatusMessage("Chat locked")
        }
    }

    LaunchedEffect(context) {
        UiPrefs.init(context)
        com.example.voice.VoicePreferences.init(context)
        SparkSecurityLockManager.ensureLoaded(context)
    }

    val dialogs = remember { ChatMessageDialogState() }
    val tools = remember { ChatToolState() }
    val measurements = remember { ChatThreadMeasurements() }
    val insertDraft: (String) -> Unit = { draft ->
        onInputTextChange(draft)
        textFieldValue = TextFieldValue(draft, TextRange(draft.length))
    }
    val focusComposer: () -> Unit = {
        coroutineScope.launch {
            delay(50)
            runCatching {
                inputFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    // Phase 1.4 + Prompt 2 Part 1: Shared-element 3-stage send-flight & runway spacer metrics
    val sendFlightController = remember { com.example.ui.components.SparkSendFlightController() }
    var chatRootWindowTopLeft by remember { mutableStateOf(Offset.Zero) }
    var composerTextRectInRoot by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var composerTextBaselineOffsetPx by remember { mutableFloatStateOf(0f) }
    var chatContainerWidthPx by remember { mutableIntStateOf(0) }
    var chatViewportHeightPx by remember { mutableIntStateOf(0) }
    var isHomeExitingToChat by remember { mutableStateOf(false) }
    var isResettingToHome by remember { mutableStateOf(false) }
    var homeSparkProSelected by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentSessionId) {
        sendFlightController.cancel()
        isHomeExitingToChat = false
        measurements.reset()
    }
    var hasSentInCurrentView by remember { mutableStateOf(false) }
    LaunchedEffect(isChatTabActive) {
        if (isChatTabActive) hasSentInCurrentView = false
    }

    var showWorkspaceHubSheet by remember { mutableStateOf(false) }
    var workspaceHubInitialTab by remember { mutableStateOf(SparkWorkspaceHubTab.SEARCH) }
    var showHomeCustomizeSheet by remember { mutableStateOf(false) }
    var undoBannerState by remember { mutableStateOf<SparkUndoBannerState?>(null) }

    val thinkHarderState by com.example.data.context.SparkThinkHarderStore.state.collectAsState()
    val deviceContextState by com.example.data.context.DeviceContextManager.state.collectAsState()

    val allSessions by chatViewModel.sessions.collectAsState()
    val workspacePinnedIds by SparkHomeWorkspaceStore.pinnedChatIds.collectAsState()
    val attachmentQueueEntries by SparkAttachmentQueueManager.entries.collectAsState()
    val connectivityState = rememberSparkConnectivityState()

    val showUndoToast: (String, () -> Unit) -> Unit = { message, undoAction ->
        undoBannerState = SparkUndoBannerState(
            id = java.util.UUID.randomUUID().toString(),
            message = message,
            onUndo = undoAction
        )
    }

    LaunchedEffect(undoBannerState?.id) {
        if (undoBannerState != null) {
            delay(4200L)
            undoBannerState = null
        }
    }

    // Initialize local workspace store, Think Harder & Device Context stores
    LaunchedEffect(Unit) {
        SparkHomeWorkspaceStore.init(context)
        com.example.data.context.SparkThinkHarderStore.init(context)
        com.example.data.context.DeviceContextManager.init(context)
    }
    LaunchedEffect(currentSessionId) {
        SparkHomeWorkspaceStore.init(context)
        if (inputText.isBlank()) {
            val restored = SparkHomeWorkspaceStore.getDraft(context, currentSessionId)
            if (restored.isNotBlank()) {
                onInputTextChange(restored)
                textFieldValue = TextFieldValue(restored, TextRange(restored.length))
            }
        }
    }
    LaunchedEffect(inputText, currentSessionId) {
        delay(240L)
        SparkHomeWorkspaceStore.saveDraft(context, currentSessionId, inputText)
    }

    // Sync composer attachments with real preparation/retry/cancel queue
    LaunchedEffect(attachments) {
        val activeIds = attachments.map { it.id }.toSet()
        SparkAttachmentQueueManager.syncWithActiveAttachments(activeIds)
        attachments.forEach { item ->
            if (!SparkAttachmentQueueManager.entries.value.containsKey(item.id)) {
                SparkAttachmentQueueManager.enqueue(context, item)
            }
        }
    }

    val isAnyChatOverlayOpen = showAdvancedVoiceMode ||
        privateSessionState.isActive ||
        showAttachPopup ||
        showTitlePopover ||
        showTopOptionsPopover ||
        showRenameChatSheet ||
        showSavedBookmarksSheet ||
        dialogs.showPersonaSheet ||
        tools.showPromptWandSheet ||
        tools.showPluginPickerSheet ||
        showDeleteChatConfirmDialog ||
        showArtifactLibrarySheet ||
        tools.showNewFeaturesSheet ||
        tools.showThinkHarderSheet ||
        tools.showDeviceContextSheet ||
        showWorkspaceHubSheet ||
        showHomeCustomizeSheet ||
        tools.showVoiceNoteSheet ||
        tools.showHomeworkSolverSheet ||
        tools.activeFlashcardDeck != null ||
        tools.activeQuizDeck != null ||
        tools.activeStudyNote != null ||
        dialogs.memoryUsedSheetIds != null ||
        dialogs.dislikeModalTargetMessage != null ||
        dialogs.exportDialogTargetMessage != null ||
        dialogs.showExportDialogForWholeChat ||
        dialogs.showMissingVoiceDataDialog ||
        dialogs.previewLinkedMessage != null ||
        dialogs.fullScreenPreviewAttachment != null ||
        dialogs.longPressMenuTargetMessage != null

    LaunchedEffect(isAnyChatOverlayOpen) {
        onOverlayVisibilityChanged(isAnyChatOverlayOpen)
    }

    // Phase 2 Four-State Adaptive Composer controller (MINI -> COMPACT -> EXPANDED -> COLLAPSING -> MINI)
    val composerController = com.example.ui.components.rememberSparkComposerStateController()
    val collapseComposerToMini: () -> Unit = {
        composerController.beginCollapse(
            scope = coroutineScope,
            reduceMotion = reduceMotion,
            onHideKeyboard = {
                isInputFocused = false
                focusManager.clearFocus()
                keyboardController?.hide()
            }
        )
    }

    // Single source of truth for composer expanded/focused editing state driving Navigation 3.0 visibility
    val isComposerExpandedFocused = isChatTabActive && (
        composerController.shouldHideBottomNavigation ||
            isInputFocused ||
            editingMessageId != null
        )
    LaunchedEffect(isComposerExpandedFocused) {
        onComposerExpandedFocusedChanged(isComposerExpandedFocused)
    }

    BackHandler(
        enabled = isChatTabActive &&
            !isAnyChatOverlayOpen &&
            !isSidebarOpen &&
            (composerController.isInteractiveEditing || isInputFocused || editingMessageId != null)
    ) {
        if (editingMessageId != null) {
            editingMessageId = null
            onInputTextChange("")
        }
        // Preserves unsent draft text while collapsing cleanly back to MINI and restoring bottom navigation
        collapseComposerToMini()
    }

    BackHandler(enabled = isAnyChatOverlayOpen) {
        when {
            privateSessionState.isActive -> com.example.data.privacy.SparkPrivateSessionManager.requestExit(context)
            dialogs.fullScreenPreviewAttachment != null -> dialogs.fullScreenPreviewAttachment = null
            dialogs.longPressMenuTargetMessage != null -> dialogs.longPressMenuTargetMessage = null
            dialogs.previewLinkedMessage != null -> dialogs.previewLinkedMessage = null
            tools.activeStudyNote != null -> tools.activeStudyNote = null
            tools.activeQuizDeck != null -> tools.activeQuizDeck = null
            tools.activeFlashcardDeck != null -> tools.activeFlashcardDeck = null
            tools.showHomeworkSolverSheet -> tools.showHomeworkSolverSheet = false
            tools.showVoiceNoteSheet -> tools.showVoiceNoteSheet = false
            showHomeCustomizeSheet -> showHomeCustomizeSheet = false
            showWorkspaceHubSheet -> showWorkspaceHubSheet = false
            tools.showDeviceContextSheet -> tools.showDeviceContextSheet = false
            tools.showThinkHarderSheet -> tools.showThinkHarderSheet = false
            tools.showNewFeaturesSheet -> tools.showNewFeaturesSheet = false
            showDeleteChatConfirmDialog -> showDeleteChatConfirmDialog = false
            showArtifactLibrarySheet -> showArtifactLibrarySheet = false
            tools.showPluginPickerSheet -> tools.showPluginPickerSheet = false
            tools.showPromptWandSheet -> tools.showPromptWandSheet = false
            dialogs.memoryUsedSheetIds != null -> dialogs.memoryUsedSheetIds = null
            dialogs.showPersonaSheet -> dialogs.showPersonaSheet = false
            dialogs.dislikeModalTargetMessage != null -> dialogs.dislikeModalTargetMessage = null
            dialogs.exportDialogTargetMessage != null -> dialogs.exportDialogTargetMessage = null
            dialogs.showExportDialogForWholeChat -> dialogs.showExportDialogForWholeChat = false
            dialogs.showMissingVoiceDataDialog -> dialogs.showMissingVoiceDataDialog = false
            showSavedBookmarksSheet -> showSavedBookmarksSheet = false
            showRenameChatSheet -> showRenameChatSheet = false
            showTopOptionsPopover -> showTopOptionsPopover = false
            showTitlePopover -> showTitlePopover = false
            showAttachPopup -> chatViewModel.setShowAttachPopup(false)
        }
    }

    // Initialize real-time Firestore sessions sync
    LaunchedEffect(Unit) {
        chatViewModel.initializeSessionSync(context)
    }

    // Consume pending message from Home/Explore
    LaunchedEffect(pendingMessage) {
        val pending = pendingMessage ?: return@LaunchedEffect
        hasSentInCurrentView = true
        chatViewModel.consumePendingAndSend(pending, context)
        sharedAppViewModel.consumePendingMessage(pending.id)
        onInputTextChange("")
    }

    // Auto-clear transient status banner
    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(3500)
            chatViewModel.showStatusMessage(null)
        }
    }

    val scroll = rememberChatScrollState(
        chatViewModel.scrollAnchors,
        messages, currentSessionId, highlightedMessageId, isChatTabActive, onScrollDirectionChanged
    )
    val listState = scroll.listState
    val isHeaderVisible = true

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            sendFlightController.cancel()
        }
    }

    var queryBoxHeightPx by remember { mutableIntStateOf(0) }
    val queryBoxHeightDp = if (queryBoxHeightPx > 0) {
        with(density) { queryBoxHeightPx.toDp() }
    } else {
        64.dp
    }
    val bottomNavClearanceDp = floatingNavClearanceDp
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val baseTier = rememberActiveCustomizeMotionTier()
    val motionSwitches by CustomizeMotionManager.categorySwitches.collectAsState()
    val chatTier = if (motionSwitches.chatMotion) baseTier else ResolvedMotionTier.OFF

    val triggerNewChatReset: () -> Unit = {
        if (!isResettingToHome) {
            editingMessageId = null
            onInputTextChange("")
            textFieldValue = TextFieldValue("")
            lastReportedInputText = ""
            val resettingSession = currentSessionId
            if (messages.isEmpty() || reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF) {
                chatViewModel.resetChat()
            } else {
                isResettingToHome = true
                coroutineScope.launch {
                    delay(150L)
                    if (chatViewModel.currentSessionId.value == resettingSession) chatViewModel.resetChat()
                    isResettingToHome = false
                }
            }
        }
    }

    val voice = rememberChatVoiceActions(chatViewModel, inputText, onInputTextChange, isListening) {
        showAdvancedVoiceMode = true
    }
    val voiceDeepLinkTrigger by sharedAppViewModel.triggerVoiceInput.collectAsState()
    LaunchedEffect(voiceDeepLinkTrigger) {
        if (voiceDeepLinkTrigger && sharedAppViewModel.consumeVoiceTrigger()) {
            voice.openAdvanced()
        }
    }

    val handleSendAction = {
        val textToSend = inputText.trim()
        val canSubmitNow = (textToSend.isNotEmpty() || attachments.isNotEmpty()) && !isGenerating

        if (canSubmitNow) {
            val hasFailedAttachment = attachments.any { att ->
                attachmentQueueEntries[att.id]?.status == AttachmentQueueStatus.FAILED
            }
            val hasPreparingAttachment = attachments.any { att ->
                attachmentQueueEntries[att.id]?.status?.isInProgress == true
            }

            if (hasFailedAttachment) {
                chatViewModel.showStatusMessage("Tap Retry or remove the failed attachment before sending")
            } else if (hasPreparingAttachment) {
                chatViewModel.showStatusMessage("Preparing your attachment… please wait a moment")
            } else if (composerController.tryBeginSubmit(canSubmit = true)) {
                if (isListening) {
                    voice.stop()
                }
                val wasEmpty = messages.isEmpty()
                val targetEditId = editingMessageId

                val accepted = if (targetEditId != null) {
                    editingMessageId = null
                    chatViewModel.editAndResendMessage(
                        originalMessageId = targetEditId,
                        newPrompt = textToSend,
                        context = context
                    )
                    true
                } else {
                    chatViewModel.sendMessage(textToSend, context)
                }

                if (accepted) {
                    SparkHaptics.confirm(view, context)
                    val shouldFollowNewMessage = wasEmpty || scroll.isAtBottom || scroll.autoScrollLocked || !scroll.isScrolledFarFromBottom
                    if (shouldFollowNewMessage) {
                        scroll.autoScrollLocked = true
                    }
                    hasSentInCurrentView = true
                    measurements.reset()

                    // Home -> Conversation smooth overlap: fade & lift greeting/chips away over 185ms while query flies
                    if (wasEmpty && !reduceMotion && chatTier != com.example.ui.screens.customize.ResolvedMotionTier.OFF) {
                        isHomeExitingToChat = true
                        coroutineScope.launch {
                            delay(com.example.ui.components.SparkChatMotion.WELCOME_EXIT_MS.toLong() + 24L)
                            isHomeExitingToChat = false
                        }
                    } else {
                        isHomeExitingToChat = false
                    }

                    val effectiveReduceMotion = reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF
                    if (textToSend.isNotEmpty() && shouldFollowNewMessage) {
                        sendFlightController.startFlight(
                            text = textToSend,
                            sourceRect = composerTextRectInRoot,
                            reduceMotion = effectiveReduceMotion,
                            sourceBaselineOffsetPx = composerTextBaselineOffsetPx,
                            isFromEmptyHome = wasEmpty
                        )
                    } else {
                        sendFlightController.cancel()
                    }

                    SparkHomeWorkspaceStore.clearDraft(context, currentSessionId)
                    onInputTextChange("")
                    textFieldValue = TextFieldValue("")
                    lastReportedInputText = ""
                    composerController.finishSubmit(
                        accepted = true,
                        scope = coroutineScope,
                        reduceMotion = reduceMotion,
                        onHideKeyboard = {
                            isInputFocused = false
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    )
                } else {
                    // Preserves user draft and editing state cleanly on failed send
                    composerController.finishSubmit(accepted = false)
                }
            }
        }
    }

    // B5: Auto-clear any active text selection on scroll, message updates, or outside taps
    var selectionClearNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            selectionClearNonce++
        }
    }
    LaunchedEffect(messages.size) {
        selectionClearNonce++
    }

    val chatColorTokens = remember(tokens.isDark) {
        com.example.ui.components.SparkChatColorTokens.resolve(tokens.isDark)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.example.ui.screens.main.output.LocalSparkRichBlockUiStateStore provides chatViewModel.richBlockUiStateStore
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    if (size.width > 0 && size.width != chatContainerWidthPx) {
                        chatContainerWidthPx = size.width
                    }
                }
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        chatRootWindowTopLeft = coords.boundsInWindow().topLeft
                    }
                }
                .background(chatColorTokens.bgApp)
                .graphicsLayer {
                    val clamped = drawerProgress().coerceIn(0f, 1f)
                    if (clamped > 0.001f) {
                        val transform = com.example.ui.components.SparkDrawerGesturePolicy.computeMainSurfaceTransform(
                            drawerProgress = clamped,
                            reduceMotion = reduceMotion
                        )
                        scaleX = transform.scale
                        scaleY = transform.scale
                        translationX = size.width * transform.translationXFraction
                    }
                }
                .pointerInput(showAttachPopup, showTitlePopover, showTopOptionsPopover) {
                    if (showAttachPopup || showTitlePopover || showTopOptionsPopover) {
                        detectTapGestures {
                            if (showAttachPopup) chatViewModel.setShowAttachPopup(false)
                            if (showTitlePopover) showTitlePopover = false
                            if (showTopOptionsPopover) showTopOptionsPopover = false
                            selectionClearNonce++
                        }
                    }
                }
                .testTag("chat_screen_container")
        ) {
            // PART A: Single unified bg-app canvas (zero stacked washes or white bands, 120 Hz clean)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(chatColorTokens.bgApp)
            ) {

                // Main Content Column (Empty State or Thread) — single inset owner: does NOT double-apply imePadding()
                // per frame; the composer dock owns the single IME translation cleanly.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    // Top Slide-Down Preparing Voice Pill / Music Player Card
                    AnimatedVisibility(
                        visible = voicePlayerState.isPreparing,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(200)),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(150)),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = statusBarTopDp + 52.dp)
                    ) {
                        PreparingVoicePill(
                            progress = voicePlayerState.prepProgress,
                            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = voicePlayerState.isVisible && !voicePlayerState.isPreparing,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(240)),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(180))
                    ) {
                        TopVoicePlayerCard(
                            playerState = voicePlayerState,
                            onPlayPause = { chatViewModel.toggleVoicePlayPause() },
                            onSeekTo = { pos -> chatViewModel.seekVoiceTo(pos) },
                            onSkipBy = { delta -> chatViewModel.skipVoiceBy(delta) },
                            onCycleSpeed = { chatViewModel.cycleVoiceSpeed() },
                            onClose = { chatViewModel.dismissVoicePlayer() },
                            onSaveToDownloads = {
                                val activeId = voicePlayerState.activeMessageId
                                if (!activeId.isNullOrBlank()) {
                                    chatViewModel.saveVoiceToDownloads(context, activeId)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    // Status & export banners moved to bottom overlay above composer (B3: never cover top chat text)

                    // Thread / Empty State Area:
                    // Only crossfade on switching between DIFFERENT saved sessions (NEVER blank-flash on empty-home -> first-send!)
                    val sessionSwitchAnim = remember { Animatable(1f) }
                    var previousSessionIdForAnim by remember { mutableStateOf(currentSessionId) }
                    LaunchedEffect(currentSessionId) {
                        val changedRealSession = previousSessionIdForAnim != null &&
                            currentSessionId != null &&
                            previousSessionIdForAnim != currentSessionId
                        previousSessionIdForAnim = currentSessionId
                        if (!changedRealSession || reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF) {
                            sessionSwitchAnim.snapTo(1f)
                        } else {
                            sessionSwitchAnim.snapTo(0.88f)
                            sessionSwitchAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = com.example.ui.components.SparkChatMotion.entranceSpec(
                                    com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS,
                                    reduceMotion = false
                                )
                            )
                        }
                    }

                    val resetFadeAlpha by animateFloatAsState(
                        targetValue = if (isResettingToHome) 0f else 1f,
                        animationSpec = tween(
                            durationMillis = if (reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF) 0 else 150,
                            easing = com.example.ui.components.SparkChatMotion.StandardEasing
                        ),
                        label = "chat_reset_to_home_alpha"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onSizeChanged { chatViewportHeightPx = it.height }
                            .graphicsLayer {
                                val p = sessionSwitchAnim.value.coerceIn(0f, 1f)
                                alpha = p * resetFadeAlpha
                                translationY = if (reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF) {
                                    0f
                                } else {
                                    (1f - p) * 8.dp.toPx()
                                }
                            }
                    ) {
                        if (isLoadingSession && messages.isEmpty()) {
                            ConversationSkeleton(statusBarTopDp + 66.dp)
                        } else if (sessionIssue != null && messages.isEmpty()) {
                            ConversationUnavailable(sessionIssue.orEmpty(), onRetry = {
                                currentSessionId?.let { chatViewModel.selectSession(it, context) }
                            }, onNewChat = triggerNewChatReset)
                        } else if (messages.isEmpty()) {
                            // Phase 2.1 + Prompt 2 Part 4: Orb-free optically centered Home Empty State
                            com.example.ui.components.SparkHomeEmptyState2(
                                firstName = firstName,
                                activeProjectName = activeProjectName,
                                pinnedHomeProjects = pinnedHomeProjects,
                                onOpenPinnedProject = { project ->
                                    SparkHaptics.tick(context)
                                    onOpenPinnedProject(project.id)
                                },
                                isDark = tokens.isDark,
                                isKeyboardOpen = isKeyboardVisible,
                                reduceMotion = reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF,
                                bottomNavClearanceDp = bottomNavClearanceDp,
                                isLearnActive = selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL,
                                isSparkProActive = homeSparkProSelected && selectedModel == SparkAiModel.SPARK_PRO,
                                isWebSearchActive = isWebSearchEnabled,
                                isExitingToConversation = false,
                                hasPlayedEntrance = hasPlayedHomeEntrance,
                                onMarkEntrancePlayed = { chatViewModel.markHomeEntrancePlayed() },
                                hasTypedText = textFieldValue.text.isNotEmpty(),
                                onSuggestionClick = { starter ->
                                    onInputTextChange(starter)
                                    textFieldValue = TextFieldValue(starter, TextRange(starter.length))
                                    lastReportedInputText = starter
                                    composerController.activateFromMini(
                                        hasMultilineOrAttachments = starter.contains('\n') || attachments.isNotEmpty() || selectedTool != null,
                                        hasTypedText = true
                                    )
                                    coroutineScope.launch {
                                        delay(45)
                                        runCatching {
                                            inputFocusRequester.requestFocus()
                                            keyboardController?.show()
                                        }
                                    }
                                },
                                onEnterPrivateSession = {
                                    SparkHaptics.soft(context)
                                    keyboardController?.hide()
                                    com.example.data.privacy.SparkPrivateSessionManager.startSession(context)
                                },
                                onLearnClick = {
                                    homeSparkProSelected = false
                                    if (selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL) {
                                        chatViewModel.clearSelectedTool()
                                    } else {
                                        if (isWebSearchEnabled) chatViewModel.toggleWebSearch()
                                        chatViewModel.selectTool(
                                            SelectedTool(
                                                id = GeminiConstants.TOOL_ID_EXPLAIN_LEVEL,
                                                label = "Learn",
                                                prompt = "Student"
                                            )
                                        )
                                    }
                                },
                                onSparkProClick = {
                                    if (selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL) {
                                        chatViewModel.clearSelectedTool()
                                    }
                                    if (isWebSearchEnabled) chatViewModel.toggleWebSearch()
                                    if (homeSparkProSelected && selectedModel == SparkAiModel.SPARK_PRO) {
                                        homeSparkProSelected = false
                                    } else {
                                        homeSparkProSelected = true
                                        if (selectedModel != SparkAiModel.SPARK_PRO) {
                                            chatViewModel.selectModel(SparkAiModel.SPARK_PRO, context)
                                        }
                                    }
                                },
                                onWebSearchClick = {
                                    homeSparkProSelected = false
                                    if (selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL) {
                                        chatViewModel.clearSelectedTool()
                                    }
                                    chatViewModel.toggleWebSearch()
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            ChatThread(
                                pullEnabled = !isKeyboardVisible && !isSidebarOpen && !isResettingToHome &&
                                    !privateSessionState.isActive && isChatTabActive && editingMessageId == null,
                                onNewChat = triggerNewChatReset,
                                chatViewModel = chatViewModel,
                                messages = messages,
                                messageRows = messageRows,
                                scroll = scroll,
                                dialogs = dialogs,
                                measurements = measurements,
                                chatViewportHeightPx = chatViewportHeightPx,
                                queryBoxHeightPx = queryBoxHeightPx,
                                queryBoxHeightDp = queryBoxHeightDp,
                                bottomNavClearanceDp = bottomNavClearanceDp,
                                statusBarTopDp = statusBarTopDp,
                                chatRootWindowTopLeft = chatRootWindowTopLeft,
                                chatTier = chatTier,
                                reduceMotion = reduceMotion,
                                hasSentInCurrentView = hasSentInCurrentView,
                                sendFlightController = sendFlightController,
                                selectionClearNonce = selectionClearNonce,
                                voicePlayerState = voicePlayerState,
                                onOpenCodingWorkspace = onOpenCodingWorkspace,
                                onInputTextChange = onInputTextChange,
                                onInsertDraft = insertDraft,
                                onFocusComposer = focusComposer,
                                showUndoToast = showUndoToast
                            )
                        }
                    }
                }
            }

            // PART A: FLOATING HEADER (Project Chat Header when inside a Project, otherwise standard ChatTopHeaderBar)
            val currentProjId = activeProjectId
            val currentProjName = activeProjectName
            if (!currentProjId.isNullOrBlank() && !currentProjName.isNullOrBlank()) {
                // Ensure Android System Back cleanly returns to Project Overview instead of trapping or exiting app
                androidx.activity.compose.BackHandler(enabled = isChatTabActive && !isSidebarOpen) {
                    SparkHaptics.tick(context)
                    onReturnToProjectHome(currentProjId, null)
                }
                ProjectChatTopHeaderBar(
                    projectName = currentProjName,
                    isHeaderVisible = isHeaderVisible,
                    showLockOption = !currentSessionId.isNullOrBlank(),
                    isChatLocked = currentSessionId != null && lockedChatIds.contains(currentSessionId),
                    onBackToProjectHome = {
                        SparkHaptics.tick(context)
                        onReturnToProjectHome(currentProjId, null)
                    },
                    onExitProjectToMainChat = {
                        SparkHaptics.tick(context)
                        chatViewModel.exitProjectChatToMainChat()
                        onExitProjectToMainChat()
                    },
                    onOpenProjectInstructions = {
                        SparkHaptics.tick(context)
                        onReturnToProjectHome(currentProjId, "instructions")
                    },
                    onOpenProjectFiles = {
                        SparkHaptics.tick(context)
                        onReturnToProjectHome(currentProjId, "files")
                    },
                    onToggleLockChat = {
                        SparkHaptics.tick(context)
                        val sid = currentSessionId
                        if (!sid.isNullOrBlank()) {
                            toggleLockForSession(sid)
                        }
                    },
                    onArchiveChat = {
                        SparkHaptics.tick(context)
                        val sid = currentSessionId
                        coroutineScope.launch {
                            if (!sid.isNullOrBlank()) {
                                com.example.data.projects.ProjectsWorkspaceEngine.archiveProjectChat(
                                    context = context,
                                    projectId = currentProjId,
                                    chatId = sid
                                )
                            }
                            chatViewModel.resetChat(clearProjectContext = true)
                            onReturnToProjectHome(currentProjId, null)
                        }
                    },
                    onDeleteChat = {
                        SparkHaptics.tick(context)
                        val sid = currentSessionId
                        coroutineScope.launch {
                            if (!sid.isNullOrBlank()) {
                                com.example.data.projects.ProjectsWorkspaceEngine.deleteProjectChat(
                                    context = context,
                                    projectId = currentProjId,
                                    chatId = sid
                                )
                            }
                            chatViewModel.resetChat(clearProjectContext = true)
                            onReturnToProjectHome(currentProjId, null)
                        }
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            } else if (messages.isEmpty() && currentSessionId == null && selectedTool == null) {
                SparkWelcomeHeader(selectedModel.displayName, reduceMotion, drawerProgress,
                    onMenu = onOpenSidebar, onVoice = voice.openAdvanced,
                    onModel = { titleAnchorBounds = it; showTitlePopover = true },
                    modifier = Modifier.align(Alignment.TopCenter))
            } else {
                ChatTopHeaderBar(
                    tokens = tokens,
                    selectedModelName = selectedModel.displayName,
                    activePersonaName = activePersona.name,
                    activeToolName = selectedTool?.label,
                    showPersonaChip = uiPrefs.personasEnabled,
                    showNewChatButton = messages.isNotEmpty(),
                    drawerProgress = drawerProgress,
                    reduceMotion = reduceMotion,
                    isTitlePopoverOpen = showTitlePopover,
                    isMoreOptionsOpen = showTopOptionsPopover,
                    onBackClick = {
                        SparkHaptics.tick(context)
                        onBackClick()
                    },
                    onMenuClick = {
                        SparkHaptics.tick(context)
                        onOpenSidebar()
                    },
                    onNewChatClick = {
                        SparkHaptics.tick(context)
                        showTitlePopover = false
                        showTopOptionsPopover = false
                        triggerNewChatReset()
                    },
                    onTitleClick = { bounds ->
                        SparkHaptics.tick(context)
                        showTopOptionsPopover = false
                        titleAnchorBounds = bounds
                        showTitlePopover = !showTitlePopover
                    },
                    onPersonaChipClick = {
                        SparkHaptics.tick(context)
                        showTitlePopover = false
                        showTopOptionsPopover = false
                        dialogs.showPersonaSheet = true
                    },
                    onMoreOptionsClick = { bounds ->
                        SparkHaptics.tick(context)
                        showTitlePopover = false
                        topOptionsAnchorBounds = bounds
                        showTopOptionsPopover = !showTopOptionsPopover
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            ChatHeaderBackdrop(showTitlePopover || showTopOptionsPopover) {
                showTitlePopover = false
                showTopOptionsPopover = false
            }

            // Prompt 2 Part 1.3: Non-interactive exiting Home welcome layer (fades & lifts away cleanly over 185ms
            // while the user's first message arcs into the live conversation canvas underneath — zero blank screen!)
            if (isHomeExitingToChat && messages.isNotEmpty()) {
                com.example.ui.components.SparkHomeEmptyState2(
                    firstName = firstName,
                    activeProjectName = activeProjectName,
                    pinnedHomeProjects = emptyList(),
                    onOpenPinnedProject = {},
                    isDark = tokens.isDark,
                    isKeyboardOpen = false,
                    reduceMotion = reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF,
                    bottomNavClearanceDp = bottomNavClearanceDp,
                    isLearnActive = selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL,
                    isSparkProActive = homeSparkProSelected && selectedModel == SparkAiModel.SPARK_PRO,
                    isWebSearchActive = isWebSearchEnabled,
                    isExitingToConversation = true,
                    hasPlayedEntrance = true,
                    onLearnClick = {},
                    onSparkProClick = {},
                    onWebSearchClick = {},
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Prompt 2 Part 1: Signature 3-Stage Shared-Element GPU-Only Send-Flight Overlay
            val chatWidthDp = if (chatContainerWidthPx > 0) {
                with(density) { chatContainerWidthPx.toDp() }
            } else {
                360.dp
            }
            val dynamicFallbackTarget = remember(
                chatContainerWidthPx,
                chatViewportHeightPx,
                statusBarTopDp,
                sendFlightController.activeFlight?.flightId
            ) {
                val widthPx = if (chatContainerWidthPx > 0) chatContainerWidthPx.toFloat() else with(density) { 360.dp.toPx() }
                val topPx = with(density) { (statusBarTopDp + 56.dp).toPx() }
                val estBubbleW = (widthPx * 0.56f).coerceIn(with(density) { 120.dp.toPx() }, widthPx * 0.82f)
                val marginPx = with(density) { 16.dp.toPx() }
                com.example.ui.components.SparkSendFlightChoreography.computeDynamicFallbackTarget(
                    containerWidthPx = widthPx,
                    topClearancePx = topPx,
                    estimatedBubbleWidthPx = estBubbleW,
                    horizontalMarginPx = marginPx,
                    isFromEmptyHome = sendFlightController.activeFlight?.isFromEmptyHome == true,
                    viewportBottomY = if (chatViewportHeightPx > 0) chatViewportHeightPx.toFloat() else with(density) { 640.dp.toPx() }
                )
            }
            com.example.ui.components.SparkSendFlyingBubbleOverlay(
                controller = sendFlightController,
                isDark = tokens.isDark,
                reduceMotion = reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF,
                fallbackTargetTopLeft = dynamicFallbackTarget,
                containerWidthDp = chatWidthDp
            )

            // SINGLE IME-DRIVEN BOTTOM DOCK (banners + unified bg-app scrim + 3-state composer)
            // Consolidates all bottom IME coordination into ONE single imePadding() pass — zero double-translation or flicker.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                com.example.ui.components.SparkComposerBottomScrim(
                    bgApp = chatColorTokens.bgApp,
                    fadeHeightDp = 32.dp,
                    solidHeightDp = queryBoxHeightDp + bottomNavClearanceDp + 16.dp,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                // Bottom toast/export banners docked cleanly above the composer (never covering top chat text)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = queryBoxHeightDp + bottomNavClearanceDp + 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Think Harder & Web Search now live inline inside the composer; keep only Device Context pill here
                    ComposerContextStatusStrip(
                        isThinkHarderEnabled = false,
                        thinkHarderLabel = "",
                        deviceContextBadge = deviceContextState.composerBadgeText,
                        isWebSearchEnabled = false,
                        onClickThinkHarder = {
                            SparkHaptics.tick(context)
                            tools.showThinkHarderSheet = true
                        },
                        onDisableThinkHarder = {
                            SparkHaptics.tick(context)
                            com.example.data.context.SparkThinkHarderStore.disable(context)
                        },
                        onClickDeviceContext = {
                            SparkHaptics.tick(context)
                            tools.showDeviceContextSheet = true
                        },
                        onRevokeDeviceContext = {
                            SparkHaptics.tick(context)
                            com.example.data.context.DeviceContextManager.revokeAll(context)
                        },
                        onToggleWebSearch = {
                            SparkHaptics.tick(context)
                            chatViewModel.toggleWebSearch()
                        },
                        onOpenCodingWorkspace = {
                            SparkHaptics.tick(context)
                            onOpenCodingWorkspace(inputText)
                        },
                        tokens = tokens
                    )
                    SparkNetworkStatusPill(
                        isOffline = connectivityState.isOffline,
                        justReconnected = connectivityState.justReconnected,
                        onOpenOfflineWorkspace = {
                            workspaceHubInitialTab = SparkWorkspaceHubTab.PROMPTS
                            showWorkspaceHubSheet = true
                        }
                    )
                    SparkUndoBanner(
                        state = undoBannerState,
                        onDismiss = { undoBannerState = null }
                    )
                    AnimatedVisibility(
                        visible = statusMessage != null,
                        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.95f),
                        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.95f)
                    ) {
                        statusMessage?.let { msg ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 20.dp)
                                    .sparkHomeGlass(tokens = tokens, shape = SquircleShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = msg,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = tokens.text,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = exportResult != null,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(220)),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180))
                    ) {
                        exportResult?.let { res ->
                            ExportResultSnackbar(
                                result = res,
                                onOpen = {
                                    ExportManager.openFile(context, res)
                                    chatViewModel.clearExportResult()
                                },
                                onShare = {
                                    ExportManager.shareFile(context, res)
                                    chatViewModel.clearExportResult()
                                },
                                onDismiss = { chatViewModel.clearExportResult() }
                            )
                        }
                    }
                }

                // PART B: Phase 1.3 + Prompt 2 Part 2 Three-State Continuous Adaptive Composer
                ChatMinimalIosQueryBox(
                    tokens = tokens,
                    reduceMotion = reduceMotion,
                    composerController = composerController,
                    onCollapseComposer = collapseComposerToMini,
                    textFieldValue = textFieldValue,
                    onTextFieldValueChange = { newValue ->
                        textFieldValue = newValue
                        lastReportedInputText = newValue.text
                        if (newValue.text != inputText) {
                            onInputTextChange(newValue.text)
                        }
                        if (composerController.isMiniIdle && newValue.text.isNotEmpty()) {
                            composerController.activateFromMini(
                                hasMultilineOrAttachments = newValue.text.contains('\n') || attachments.isNotEmpty() || selectedTool != null,
                                hasTypedText = true
                            )
                        }
                    },
                    focusRequester = inputFocusRequester,
                    isInputFocused = isInputFocused,
                    onFocusChanged = { focused ->
                        isInputFocused = focused
                        if (focused) {
                            composerController.activateFromMini(
                                hasMultilineOrAttachments = textFieldValue.text.contains('\n') || attachments.isNotEmpty() || selectedTool != null || editingMessageId != null,
                                hasTypedText = textFieldValue.text.isNotEmpty()
                            )
                        } else {
                            composerController.onFocusLost(
                                hasDraftOrAttachments = textFieldValue.text.isNotBlank() || attachments.isNotEmpty() || selectedTool != null || editingMessageId != null,
                                scope = coroutineScope,
                                reduceMotion = reduceMotion
                            )
                        }
                    },
                    selectedTool = selectedTool,
                    selectedModel = selectedModel,
                    reasoningIntensity = if (thinkHarderState.isEffectiveForConversation(currentSessionId)) {
                        ReasoningIntensity.HIGH
                    } else {
                        reasoningIntensity
                    },
                    isWebSearchEnabled = isWebSearchEnabled,
                    isSparkProModeTagActive = false,
                    onClearSparkProModeTag = {
                        SparkHaptics.tick(context)
                        homeSparkProSelected = false
                    },
                    onToggleThinkHarder = {
                        SparkHaptics.tick(context)
                        chatViewModel.toggleThinkHarderForCurrentTask(context)
                    },
                    attachments = attachments,
                    isGenerating = isGenerating,
                    isListening = isListening,
                    voiceAmplitude = voiceAmplitude,
                    isEditingMessage = editingMessageId != null,
                    onCancelEditing = {
                        editingMessageId = null
                        onInputTextChange("")
                        collapseComposerToMini()
                    },
                    onPlusClick = {
                        SparkHaptics.tick(context)
                        val nextOpen = !showAttachPopup
                        if (nextOpen) {
                            keyboardController?.hide()
                        }
                        chatViewModel.setShowAttachPopup(nextOpen)
                    },
                    onToggleWebSearch = {
                        SparkHaptics.tick(context)
                        chatViewModel.toggleWebSearch()
                    },
                    onClearTool = {
                        SparkHaptics.tick(context)
                        chatViewModel.clearSelectedTool()
                    },
                    onUpdateTool = { updatedTool ->
                        SparkHaptics.tick(context)
                        chatViewModel.selectTool(updatedTool)
                    },
                    onRemoveAttachment = { id ->
                        SparkHaptics.tick(context)
                        chatViewModel.removeAttachment(id)
                    },
                    onMicClick = voice.toggle,
                    onSendClick = handleSendAction,
                    onVoiceModeClick = voice.openAdvanced,
                    onStopClick = {
                        SparkHaptics.tick(context)
                        sendFlightController.cancel()
                        chatViewModel.stopGenerating()
                    },
                    onModelChipClick = { bounds ->
                        SparkHaptics.tick(context)
                        showTopOptionsPopover = false
                        titleAnchorBounds = bounds
                        showTitlePopover = !showTitlePopover
                    },
                    smartInputToolsEnabled = uiPrefs.smartInputToolsEnabled,
                    onReadLinkClick = { detectedUrl ->
                        SparkHaptics.confirm(view, context)
                        onInputTextChange("")
                        textFieldValue = TextFieldValue("")
                        keyboardController?.hide()
                        chatViewModel.readLinkInChat(detectedUrl, context)
                    },
                    isAttachPopupOpen = showAttachPopup,
                    hasActiveInlineCodingTask = false,
                    attachmentQueueEntries = attachmentQueueEntries,
                    onCancelAttachment = { attId ->
                        SparkAttachmentQueueManager.cancel(attId)
                    },
                    onRetryAttachment = { att ->
                        SparkAttachmentQueueManager.retry(context, att)
                    },
                    onTextBoundsChanged = { rect ->
                        composerTextRectInRoot = rect.translate(-chatRootWindowTopLeft.x, -chatRootWindowTopLeft.y)
                    },
                    onTextBaselineChanged = { baselinePx ->
                        composerTextBaselineOffsetPx = baselinePx
                    },
                    onHeightChanged = { heightPx ->
                        queryBoxHeightPx = heightPx
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = com.example.ui.theme.SparkStyle.pageInset,
                            end = com.example.ui.theme.SparkStyle.pageInset,
                            bottom = com.example.ui.components.BottomInputDock.gap + bottomNavClearanceDp
                        )
                )
            }

            // PART B1: Compact iOS Liquid Glass Model Selector, Reasoning, Length & Persona Popover
            GlassPopover(
                visible = showTitlePopover,
                onDismiss = { showTitlePopover = false },
                anchorBounds = titleAnchorBounds,
                preferAbove = false,
                width = 274.dp,
                shape = SquircleShape(23.dp),
                isLightTheme = !tokens.isDark,
                customBackgroundColor = tokens.iosInputBackground,
                contentPadding = PaddingValues(vertical = 7.dp, horizontal = 7.dp),
                testTag = "chat_title_popover"
            ) {
                ChatTitlePopoverContent(
                    tokens = tokens,
                    selectedModel = selectedModel,
                    reasoningIntensity = reasoningIntensity,
                    isThinkHarderActive = thinkHarderState.isEffectiveForConversation(currentSessionId),
                    responseLength = uiPrefs.responseLength,
                    showPersonaSection = uiPrefs.personasEnabled,
                    activePersonaName = activePersona.name,
                    activePersonaIconName = activePersona.iconName,
                    onSelectModel = { model ->
                        SparkHaptics.tick(context)
                        chatViewModel.selectModel(model, context)
                    },
                    onSelectReasoningIntensity = { intensity ->
                        SparkHaptics.tick(context)
                        chatViewModel.setReasoningIntensity(intensity, context)
                    },
                    onSelectResponseLength = { length ->
                        SparkHaptics.tick(context)
                        UiPrefs.setResponseLength(context, length)
                    },
                    onOpenPersonaSheet = {
                        SparkHaptics.tick(context)
                        showTitlePopover = false
                        dialogs.showPersonaSheet = true
                    }
                )
            }

            // PART B2: Compact Top-Right Header Menu GlassPopover (Strictly New Chat, Lock, Export, Delete)
            GlassPopover(
                visible = showTopOptionsPopover,
                onDismiss = { showTopOptionsPopover = false },
                anchorBounds = topOptionsAnchorBounds,
                preferAbove = false,
                width = 188.dp,
                shape = SquircleShape(18.dp),
                isLightTheme = !tokens.isDark,
                customBackgroundColor = tokens.iosInputBackground,
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
                testTag = "chat_top_options_popover"
            ) {
                ChatTopOptionsPopoverContent(
                    tokens = tokens,
                    showLockOption = !currentSessionId.isNullOrBlank(),
                    isChatLocked = currentSessionId != null && lockedChatIds.contains(currentSessionId),
                    showPinOption = !currentSessionId.isNullOrBlank(),
                    isChatPinned = currentSessionId != null && workspacePinnedIds.contains(currentSessionId),
                    onNewChat = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        triggerNewChatReset()
                    },
                    onPrivateSession = {
                        showTopOptionsPopover = false
                        SparkHaptics.soft(context)
                        keyboardController?.hide()
                        com.example.data.privacy.SparkPrivateSessionManager.startSession(context)
                    },
                    onOpenWorkspaceHub = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        workspaceHubInitialTab = SparkWorkspaceHubTab.SEARCH
                        showWorkspaceHubSheet = true
                    },
                    onOpenPersonalizeHome = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        showHomeCustomizeSheet = true
                    },
                    onTogglePin = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        val sid = currentSessionId
                        if (!sid.isNullOrBlank()) {
                            val nowPinned = SparkHomeWorkspaceStore.togglePin(context, sid)
                            showUndoToast(if (nowPinned) "Pinned conversation" else "Unpinned conversation") {
                                SparkHomeWorkspaceStore.setPinned(context, sid, !nowPinned)
                            }
                        }
                    },
                    onToggleLock = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        val sid = currentSessionId
                        if (!sid.isNullOrBlank()) {
                            toggleLockForSession(sid)
                        }
                    },
                    onExport = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        dialogs.showExportDialogForWholeChat = true
                    },
                    onOpenArtifactsLibrary = {
                        showTopOptionsPopover = false
                        SparkHaptics.tick(context)
                        showArtifactLibrarySheet = true
                    },
                    onDelete = {
                        showTopOptionsPopover = false
                        SparkHaptics.warning(context)
                        showDeleteChatConfirmDialog = true
                    }
                )
            }

            if (showWorkspaceHubSheet) {
                SparkWorkspaceHubSheet(
                    initialTab = workspaceHubInitialTab,
                    sessions = allSessions,
                    selectedModelLabel = selectedModel.displayName,
                    isOffline = connectivityState.isOffline,
                    onDismiss = { showWorkspaceHubSheet = false },
                    onOpenChatSession = { sid ->
                        chatViewModel.selectSession(sid, context)
                    },
                    onInsertPromptIntoComposer = { promptText ->
                        onInputTextChange(promptText)
                        textFieldValue = TextFieldValue(promptText, TextRange(promptText.length))
                        coroutineScope.launch {
                            delay(60)
                            runCatching {
                                inputFocusRequester.requestFocus()
                                keyboardController?.show()
                            }
                        }
                    },
                    onShowUndo = showUndoToast
                )
            }

            if (showHomeCustomizeSheet) {
                SparkHomeCustomizeSheet(
                    onDismiss = { showHomeCustomizeSheet = false }
                )
            }

            if (showArtifactLibrarySheet) {
                com.example.ui.screens.main.output.SparkArtifactLibrarySheet(
                    onDismiss = { showArtifactLibrarySheet = false },
                    onOpenUrl = { url ->
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {
                        }
                    },
                    onSendStructuredReply = { _, wire ->
                        scroll.autoScrollLocked = true
                        chatViewModel.sendMessage(wire, context)
                    },
                    onToast = { msg -> chatViewModel.showStatusMessage(msg) }
                )
            }

            val authAction = pendingLockAuthAction
            if (authAction != null) {
                SparkSecurityUnlockDialog(
                    title = pendingLockAuthTitle,
                    subtitle = pendingLockAuthSubtitle,
                    onAuthenticated = {
                        val action = pendingLockAuthAction
                        pendingLockAuthAction = null
                        action?.invoke()
                    },
                    onDismiss = { pendingLockAuthAction = null }
                )
            }

            if (showDeleteChatConfirmDialog) {
                DeleteChatSheet(
                    onDismiss = { showDeleteChatConfirmDialog = false },
                    onConfirm = {
                        showDeleteChatConfirmDialog = false
                        SparkHaptics.tick(context)
                        chatViewModel.deleteCurrentChat(context)
                        onInputTextChange("")
                    }
                )
            }

            ChatAttachmentSheet(chatViewModel, tools, reduceMotion)
            tools.ToolSheets(inputText, insertDraft, focusComposer, chatViewModel)

            if (showRenameChatSheet) {
                RenameChatSheet(
                    renameDraftText = renameDraftText,
                    onDraftChange = { renameDraftText = it },
                    onDismiss = { showRenameChatSheet = false },
                    onConfirm = { chatViewModel.renameCurrentChat(it, context) }
                )
            }

            // Saved / Bookmarked Responses Sheet
            if (showSavedBookmarksSheet) {
                val savedBookmarks by UiPrefs.bookmarksFlow.collectAsState()
                SavedResponsesSheet(
                    tokens = tokens,
                    bookmarks = savedBookmarks,
                    onDismiss = { showSavedBookmarksSheet = false },
                    onCopyBookmark = { item ->
                        SparkHaptics.tick(context)
                        copyToClipboard(context, item.text)
                        chatViewModel.showStatusMessage("Copied saved response")
                    },
                    onOpenBookmarkChat = { item ->
                        showSavedBookmarksSheet = false
                        if (item.sessionId.isNotBlank()) {
                            chatViewModel.selectSession(item.sessionId, context)
                            chatViewModel.setHighlightedMessage(item.messageId)
                        }
                    },
                    onRemoveBookmark = { item ->
                        SparkHaptics.tick(context)
                        UiPrefs.removeBookmark(context, item.messageId)
                    }
                )
            }

            dialogs.MessageDialogs(
                chatViewModel = chatViewModel,
                scroll = scroll,
                tools = tools,
                onEditMessage = { message ->
                    editingMessageId = message.id
                    onInputTextChange(message.text)
                    focusComposer()
                },
                showMissingData = voicePlayerState.showMissingDataDialog,
                isBookToolActive = selectedTool?.id == GeminiConstants.TOOL_ID_BOOK_STUDIO,
                activePersonaId = activePersonaId
            )

            // Full-Screen ChatGPT-inspired Advanced Voice Mode Overlay
            com.example.voice.AdvancedVoiceModeScreen(
                visible = showAdvancedVoiceMode,
                onClose = { showAdvancedVoiceMode = false },
                onCommitTurnToChat = { isUser, text ->
                    chatViewModel.appendVoiceTurnMessage(isUser, text, context)
                }
            )

            // Stateless OLED Private Session Overlay (not saved to Spark history, cleared on close)
            if (privateSessionState.isActive) {
                com.example.ui.components.SparkPrivateSessionOverlay(
                    state = privateSessionState,
                    onSendMessage = { msg ->
                        SparkHaptics.tick(context)
                        com.example.data.privacy.SparkPrivateSessionManager.sendMessage(context, msg)
                    },
                    onStopGeneration = {
                        SparkHaptics.tick(context)
                        com.example.data.privacy.SparkPrivateSessionManager.stopGeneration()
                    },
                    onRetryLast = {
                        SparkHaptics.tick(context)
                        com.example.data.privacy.SparkPrivateSessionManager.retryLastMessage(context)
                    },
                    onExitPrivateSession = {
                        SparkHaptics.soft(context)
                        com.example.data.privacy.SparkPrivateSessionManager.requestExit(context)
                    },
                    onDismissExitConfirmation = {
                        com.example.data.privacy.SparkPrivateSessionManager.dismissExitConfirmation()
                    },
                    onConfirmExit = {
                        SparkHaptics.soft(context)
                        com.example.data.privacy.SparkPrivateSessionManager.confirmExit(context)
                    },
                    reduceMotion = reduceMotion || chatTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF
                )
            }
        }
    }
}
