package com.example.ui.screens.main

import androidx.activity.compose.BackHandler
import com.example.ui.theme.sparkLayeredShadow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.GlassLevel
import com.example.ui.components.HazeState
import com.example.ui.components.hazeEffect
import com.example.ui.components.hazeSource
import com.example.ui.theme.PlusJakartaSans
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.example.data.account.AccountUsageRepository
import com.example.data.account.AgeGroupProvider
import com.example.data.account.AgeVerificationState
import com.example.data.account.ProfilePhotoStorage
import com.example.data.family.ParentalAppGateState
import com.example.data.family.ParentalControlsManager
import com.example.data.imagegen.GeneratedImageItem
import com.example.data.repository.UserRepository
import com.example.ui.screens.builder.SparkBuilderScreen
import com.example.ui.screens.imagegen.ImageStudioSheet
import com.example.ui.screens.settings.ParentalQuietOrLimitOverlay
import com.example.ui.screens.settings.Under13BlockedScreen
import com.example.ui.screens.splash.LocalSparkAnimatedVisibilityScope
import com.example.ui.screens.splash.LocalSparkSharedTransitionScope
import com.example.util.DetectedScreenshot
import com.example.util.ScreenshotAssistantPreferences
import com.example.util.ScreenshotDetectionManager
import com.example.util.ScreenshotImageHelper
import com.example.util.UiPrefs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.security.PasswordVaultManager
import com.example.data.security.SparkSecurityLockManager
import com.example.ui.screens.customize.MemoryScreen
import com.example.ui.screens.customize.PasswordsScreen
import com.example.ui.screens.customize.SparkSecurityUnlockDialog
import java.io.File
import kotlin.math.absoluteValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

import androidx.compose.animation.Crossfade
import com.example.ui.navigation.*
import com.example.data.navigation.*
import com.example.ui.navigation.SparkBottomNavMetrics
import com.example.ui.navigation.SparkBottomNavVisibilityPolicy
import com.example.ui.navigation.SparkBottomNavigationBar
import com.example.ui.navigation.SparkDestinationLoadingOverlay
import com.example.ui.navigation.SparkNavigationIcons
import com.example.ui.navigation.rememberSparkNavigationController

enum class MainTab(
    val routeKey: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHAT(
        routeKey = "tab_chat",
        label = "Chat",
        selectedIcon = SparkNavigationIcons.ChatFilled,
        unselectedIcon = SparkNavigationIcons.ChatOutlined
    ),
    AERA(
        routeKey = "tab_aera",
        label = SparkPlace.AERA.label,
        selectedIcon = SparkNavigationIcons.AeraFilled,
        unselectedIcon = SparkNavigationIcons.AeraOutlined
    ),
    PROJECTS(
        routeKey = "tab_projects",
        label = "Projects",
        selectedIcon = SparkNavigationIcons.ProjectsFilled,
        unselectedIcon = SparkNavigationIcons.ProjectsOutlined
    ),
    CODE(
        routeKey = "tab_code",
        label = "Spark Code",
        selectedIcon = SparkNavigationIcons.CodeFilled,
        unselectedIcon = SparkNavigationIcons.CodeOutlined
    ),
    HUB(
        routeKey = "tab_hub",
        label = SparkPlace.HUB.label,
        selectedIcon = SparkNavigationIcons.HubFilled,
        unselectedIcon = SparkNavigationIcons.HubOutlined
    )
}

/**
 * PART F: TalkBack announcement helper ("Home, tab 1 of 4, selected").
 */
fun buildTabTalkBackDescription(tab: MainTab, isSelected: Boolean): String {
    val index = tab.ordinal + 1
    val total = MainTab.entries.size
    return if (isSelected) {
        "${tab.label}, tab $index of $total, selected"
    } else {
        "${tab.label}, tab $index of $total"
    }
}

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class
)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    initialTab: MainTab = MainTab.CHAT,
    initialChatId: String? = null,
    shouldLoadLastChatOnStart: Boolean = false,
    onOpenSparkBuilder: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val saveableStateHolder = rememberSaveableStateHolder()

    // --- CP4 Aera personal assistant & single-session voice call owner ---
    val aeraRepository = remember(context) { com.example.data.aera.AeraRepository(context.applicationContext) }
    val aeraCapabilities = remember(context, aeraRepository, coroutineScope) {
        com.example.data.aera.AeraCapabilityRegistry(context.applicationContext, aeraRepository, coroutineScope)
    }
    var aeraProfile by remember(aeraRepository) { mutableStateOf(aeraRepository.loadProfile()) }
    var aeraMessages by remember(aeraRepository) { mutableStateOf(aeraRepository.loadMessages()) }
    var aeraDraft by remember(aeraRepository) { mutableStateOf(aeraRepository.loadDraft()) }
    var aeraTasks by remember(aeraRepository) { mutableStateOf(aeraRepository.loadTasks()) }
    var aeraCustomPresets by remember(aeraRepository) { mutableStateOf(aeraRepository.loadCustomPresets()) }
    var aeraMemories by remember(aeraRepository) { mutableStateOf(aeraRepository.loadMemories()) }
    var aeraPlugins by remember(aeraRepository) { mutableStateOf(aeraRepository.defaultPlugins()) }
    val aeraAiClient = remember { com.example.data.aera.AeraAiClient() }
    val aeraCallController = remember(context, aeraRepository, aeraCapabilities, aeraAiClient, coroutineScope) {
        com.example.data.aera.AeraCallController(
            context = context.applicationContext,
            repository = aeraRepository,
            capabilities = aeraCapabilities,
            aiClient = aeraAiClient,
            scope = coroutineScope,
            onSummaryReady = { summary ->
                val msg = com.example.data.aera.AeraMessage(
                    id = "summary_${summary.sessionId}",
                    isUser = false,
                    text = "Call summary",
                    timestampMs = System.currentTimeMillis(),
                    summaryCard = summary
                )
                aeraMessages = (aeraMessages.filterNot { it.id == msg.id } + msg)
                aeraRepository.saveMessages(aeraMessages)
            },
            onTranscriptTurn = { isUser, text ->
                val msg = com.example.data.aera.AeraMessage(
                    id = "turn_${java.util.UUID.randomUUID()}",
                    isUser = isUser,
                    text = text,
                    timestampMs = System.currentTimeMillis()
                )
                aeraMessages = aeraMessages + msg
                aeraRepository.saveMessages(aeraMessages)
            }
        )
    }
    androidx.compose.runtime.DisposableEffect(aeraCallController, aeraCapabilities) {
        onDispose {
            aeraCallController.dispose()
            aeraCapabilities.release()
        }
    }
    val aeraCallActive by aeraCallController.isActive.collectAsStateWithLifecycle()
    val aeraCallState by aeraCallController.callState.collectAsStateWithLifecycle()
    val aeraCallPresentation by aeraCallController.presentation.collectAsStateWithLifecycle()
    val aeraCallElapsed by aeraCallController.elapsedSeconds.collectAsStateWithLifecycle()
    val aeraCallMuted by aeraCallController.isMuted.collectAsStateWithLifecycle()
    val aeraCallSpeaker by aeraCallController.isSpeakerOn.collectAsStateWithLifecycle()
    val aeraCallAudioLevel by aeraCallController.audioLevel.collectAsStateWithLifecycle()
    val aeraCallStatusDetail by aeraCallController.statusDetail.collectAsStateWithLifecycle()
    val aeraAvailableVoices by aeraCallController.availableVoices.collectAsStateWithLifecycle()
    val aeraMicPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            aeraCallController.startCall(aeraProfile)
        }
    }
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    val sharedAppViewModel: SharedAppViewModel = if (activity != null) viewModel(activity) else viewModel()
    val chatViewModel: ChatViewModel = if (activity != null) viewModel(activity) else viewModel()
    val builderViewModel: com.example.ui.screens.builder.BuilderViewModel =
        if (activity != null) viewModel(activity) else viewModel()
    val scheduleViewModel: com.example.ui.screens.schedule.ScheduleViewModel =
        if (activity != null) viewModel(activity) else viewModel()
    val pluginViewModel: com.example.ui.screens.plugins.PluginViewModel =
        if (activity != null) viewModel(activity) else viewModel()

    LaunchedEffect(context) {
        chatViewModel.initializeSessionSync(context)
        builderViewModel.initialize(context)
        com.example.data.customize.VoiceSettingsRepository.initializeIfNeeded(context)
        com.example.data.notifications.NotificationPreferencesRepository.initializeIfNeeded(context)
        com.example.device.DeviceCapabilityRegistry.ensureInitialized(context)
        com.example.data.schedule.ScheduleWorkAndAlarmScheduler.restoreAllEligibleSchedules(context)
    }

    LaunchedEffect(chatViewModel, context) {
        chatViewModel.pendingDialRequest.collect { request ->
            val launched = com.example.data.customize.SparkContactsResolver.launchDialer(
                context = context,
                phoneNumber = request.phoneNumber
            )
            if (!launched) {
                android.widget.Toast.makeText(
                    context,
                    "No phone dialer app available to call ${request.contactName}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val sessions by chatViewModel.sessions.collectAsStateWithLifecycle()
    val currentSessionId by chatViewModel.currentSessionId.collectAsStateWithLifecycle()
    val pinnedSessionIds by chatViewModel.pinnedSessionIds.collectAsStateWithLifecycle()
    val pendingUndoSession by chatViewModel.pendingUndoSession.collectAsStateWithLifecycle()
    val isGenerating by chatViewModel.isGenerating.collectAsStateWithLifecycle()
    val hasPendingWrites by chatViewModel.hasPendingWrites.collectAsStateWithLifecycle()
    val messageSearchMatches by chatViewModel.messageSearchMatches.collectAsStateWithLifecycle()
    val builderProjects by builderViewModel.projects.collectAsStateWithLifecycle()
    val currentBuilderProject by builderViewModel.currentProject.collectAsStateWithLifecycle()

    // Navigation System 2.0 single source of truth (survives tab switches, rotation, and process restore)
    val navController = rememberSparkNavigationController(initialTab = initialTab)
    val selectedTab = navController.activeTab
    var isChatComposerExpandedFocused by remember { mutableStateOf(false) }
    var isSettingsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isResearchScreenOpen by rememberSaveable { mutableStateOf(false) }
    var homeInputText by rememberSaveable { mutableStateOf("") }
    var chatInputText by rememberSaveable { mutableStateOf("") }
    var isSidebarOpen by rememberSaveable { mutableStateOf(false) }
    val drawerMotion = remember { SparkDrawerMotion(isSidebarOpen) }
    var showSidebarGuestSignInSheet by remember { mutableStateOf(false) }
    var isChatOverlayOpen by remember { mutableStateOf(false) }
    var isAccountSheetOpen by remember { mutableStateOf(false) }
    var showScreenshotPermissionSheet by remember { mutableStateOf(false) }
    var pendingScreenshotPrompt by remember { mutableStateOf<String?>(null) }
    var pendingScreenshotAction by remember { mutableStateOf<ScreenshotChipAction?>(null) }
    var showImageStudioSheet by rememberSaveable { mutableStateOf(false) }
    var initialImageStudioPrompt by rememberSaveable { mutableStateOf("") }
    var didAutoLoadLastChat by rememberSaveable { mutableStateOf(false) }
    var deepLinkImportToolPayload by remember { mutableStateOf<String?>(null) }
    var isScheduleDashboardOpen by rememberSaveable { mutableStateOf(false) }
    var isNewTaskConversationOpen by rememberSaveable { mutableStateOf(false) }
    var isIntegrationsHubOpen by rememberSaveable { mutableStateOf(false) }
    var isPluginMarketplaceOpen by rememberSaveable { mutableStateOf(false) }
    var pluginMarketplaceInitialId by rememberSaveable { mutableStateOf<String?>(null) }
    var isCustomizeHubOpen by rememberSaveable { mutableStateOf(false) }
    var isPersonalityScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isLocationScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isContactsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isMemoryScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isPasswordsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isInstalledPluginsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isPhoneControlScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isSparkModesScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isActivityPrivacyScreenOpen by rememberSaveable { mutableStateOf(false) }
    var isMyToolsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var myToolsInitialProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var myToolsInitialSubModal by rememberSaveable { mutableStateOf<String?>(null) }
    var isProjectsSubScreenOpen by rememberSaveable { mutableStateOf(false) }
    var projectsRequestedId by rememberSaveable { mutableStateOf<String?>(null) }
    var projectsRequestNonce by rememberSaveable { mutableIntStateOf(0) }
    var isAutomationsOpen by rememberSaveable { mutableStateOf(false) }
    var isMissionControlOpen by rememberSaveable { mutableStateOf(false) }
    var isActionInboxOpen by rememberSaveable { mutableStateOf(false) }
    var isFontSettingsOverlayOpen by rememberSaveable { mutableStateOf(false) }
    var isPromptLibraryOpen by rememberSaveable { mutableStateOf(false) }
    var isSavedSnippetsOpen by rememberSaveable { mutableStateOf(false) }
    var isActivityCenterOpen by rememberSaveable { mutableStateOf(false) }
    var isApprovalCenterOpen by rememberSaveable { mutableStateOf(false) }
    var isCodingWorkspaceOpen by rememberSaveable { mutableStateOf(false) }
    var codingWorkspaceInitialPrompt by rememberSaveable { mutableStateOf("") }
    var openParentalControlsTrigger by rememberSaveable { mutableIntStateOf(0) }

    val actionApprovals by com.example.data.workspace.ActionApprovalManager.approvals.collectAsStateWithLifecycle()
    val pendingApprovalCount = remember(actionApprovals) {
        actionApprovals.count { it.status == com.example.data.workspace.ApprovalDecisionStatus.PENDING }
    }

    val lockedSessionIds by SparkSecurityLockManager.lockedChatIds.collectAsStateWithLifecycle()
    var pendingSecurityTitle by remember { mutableStateOf("") }
    var pendingSecuritySubtitle by remember { mutableStateOf("") }
    var pendingSecurityAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(context) {
        SparkSecurityLockManager.ensureLoaded(context)
        PasswordVaultManager.refreshMetadataCount(context)
        com.example.data.workspace.ActionApprovalManager.ensureInitialized(context)
        com.example.data.automations.SparkAutomationsEngine.ensureInitialized(context)
    }

    val openChatWithLockGate: (String?, () -> Unit) -> Unit = { chatId, onAuthorized ->
        if (!chatId.isNullOrBlank() && SparkSecurityLockManager.requiresUnlockToOpen(context, chatId)) {
            pendingSecurityTitle = "Unlock chat"
            pendingSecuritySubtitle = "Verify with fingerprint, screen lock, or Spark password to open this chat."
            pendingSecurityAction = {
                SparkSecurityLockManager.markChatTemporarilyUnlocked(chatId)
                onAuthorized()
            }
        } else {
            onAuthorized()
        }
    }

    val toggleSidebarChatLock: (String) -> Unit = { sessionId ->
        if (lockedSessionIds.contains(sessionId)) {
            pendingSecurityTitle = "Unlock chat"
            pendingSecuritySubtitle = "Verify with fingerprint, screen lock, or Spark password to remove chat lock."
            pendingSecurityAction = {
                SparkSecurityLockManager.setChatLocked(context, sessionId, false)
                chatViewModel.showStatusMessage("Chat unlocked")
            }
        } else if (!SparkSecurityLockManager.canUseBiometricOrDeviceLock(context) &&
            !SparkSecurityLockManager.hasSparkPassword.value
        ) {
            pendingSecurityTitle = "Set Spark lock password"
            pendingSecuritySubtitle = "Create a Spark lock password to lock chats."
            pendingSecurityAction = {
                SparkSecurityLockManager.setChatLocked(context, sessionId, true)
                chatViewModel.showStatusMessage("Chat locked")
            }
        } else {
            SparkSecurityLockManager.setChatLocked(context, sessionId, true)
            chatViewModel.showStatusMessage("Chat locked")
        }
    }

    // Step 3: If a chatId route argument was passed, load that chat directly (respecting chat lock) and never create a new one
    LaunchedEffect(initialChatId) {
        if (!initialChatId.isNullOrBlank()) {
            android.util.Log.d("ChatTrace", "MainScreen initialChatId route argument: $initialChatId")
            ChatSessionManager.hasHandledColdStart = true
            openChatWithLockGate(initialChatId) {
                chatViewModel.selectSession(initialChatId, context)
            }
        } else if (!ChatSessionManager.hasHandledColdStart) {
            ChatSessionManager.hasHandledColdStart = true
            android.util.Log.d("ChatTrace", "MainScreen normal cold start (once per process): activeChatId=${chatViewModel.currentSessionId.value}")
        }
    }

    // Support start_screen = "last_chat" preference without creating a Firestore session when start_screen = "chat"
    LaunchedEffect(shouldLoadLastChatOnStart, sessions) {
        if (shouldLoadLastChatOnStart && !didAutoLoadLastChat && sessions.isNotEmpty() && currentSessionId == null && initialChatId.isNullOrBlank()) {
            didAutoLoadLastChat = true
            val firstChatId = sessions.first().id
            openChatWithLockGate(firstChatId) {
                chatViewModel.selectSession(firstChatId, context)
            }
        }
    }

    val currentScreenshotEvent by ScreenshotDetectionManager.currentEvent.collectAsStateWithLifecycle()

    // Observe FirebaseAuth state live so signing in from Guest sheet updates Home, Chat & Sidebar immediately
    var authRefreshTick by remember { mutableIntStateOf(0) }
    var currentUser by remember {
        mutableStateOf(
            try {
                Firebase.auth.currentUser
            } catch (_: Exception) {
                null
            }
        )
    }

    DisposableEffect(Unit) {
        val authInstance = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
            authRefreshTick++
            chatViewModel.initializeSessionSync(context)
            scheduleViewModel.refreshAuthStateAndObservers()
            pluginViewModel.refreshAuthStateAndObservers()
            ParentalControlsManager.ensureSubscribedForCurrentUser(context)
        }
        authInstance?.addAuthStateListener(listener)
        onDispose {
            authInstance?.removeAuthStateListener(listener)
        }
    }

    val mainLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(mainLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                SparkSecurityLockManager.relockAllTemporaryUnlocks()
                PasswordVaultManager.lockVault()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                ParentalControlsManager.refreshAppGate(context)
            }
        }
        mainLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { mainLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val uiPrefsState by UiPrefs.stateFlow.collectAsStateWithLifecycle()
    val customAvatarPath by ProfilePhotoStorage.customAvatarPath.collectAsStateWithLifecycle()
    val ageState by AgeGroupProvider.state.collectAsStateWithLifecycle()
    val familyState by ParentalControlsManager.state.collectAsStateWithLifecycle()

    val account = currentUser?.takeUnless { it.isAnonymous }?.uid
    val projectHomeCache = remember(currentUser?.uid) { com.example.ui.screens.projects.ProjectHomeCache() }
    val tabStore = remember(account) { SparkNavigationPreferences(context.applicationContext, account) }
    DisposableEffect(tabStore) {
        tabStore.start()
        onDispose(tabStore::close)
    }
    val tabState by tabStore.state.collectAsStateWithLifecycle()
    val restricted = remember(familyState, ageState) {
        buildSet {
            if (!ParentalControlsManager.isPluginsAllowed(context)) add(SparkPlace.PLUGINS)
            if (!ParentalControlsManager.isWebSearchAllowed(context)) add(SparkPlace.RESEARCH)
            if (!ParentalControlsManager.isImageGenerationAllowed(context)) add(SparkPlace.IMAGES)
        }
    }
    val access = remember(tabState.access, restricted) { tabState.access.withRestrictions(restricted) }
    androidx.compose.runtime.SideEffect { chatViewModel.applyAccess(access) }
    val pins = remember(access, tabState.personalOrder) { access.visible(tabState.personalOrder) }
    var editTabs by remember(account) { mutableStateOf(false) }
    var editFocus by remember(account) { mutableStateOf<SparkPlace?>(null) }
    val shareCards = com.example.ui.sharing.rememberShareCardController(account)
    val switchToTab: (MainTab) -> Unit = remember(navController, access) {
        { target ->
            if (target != MainTab.CHAT) isChatComposerExpandedFocused = false
            if (access.allows(target.place)) {
                navController.selectDestination(target)
            } else {
                chatViewModel.showStatusMessage("This workspace is unavailable for your account.")
            }
        }
    }
    val openPlace: (SparkPlace) -> Unit = { place ->
        if (!access.allows(place)) {
            chatViewModel.showStatusMessage("This tool is unavailable for your account.")
        } else {
            isSidebarOpen = false
            when (place) {
                SparkPlace.SETTINGS -> isSettingsScreenOpen = true
                SparkPlace.PLUGINS -> { pluginMarketplaceInitialId = null; isPluginMarketplaceOpen = true }
                SparkPlace.SCHEDULE -> isScheduleDashboardOpen = true
                SparkPlace.RESEARCH -> isResearchScreenOpen = true
                SparkPlace.CUSTOMIZE -> isCustomizeHubOpen = true
                SparkPlace.IMAGES -> { initialImageStudioPrompt = ""; showImageStudioSheet = true }
                SparkPlace.SHARE -> shareCards.open(null)
                else -> place.screen?.let(switchToTab)
            }
        }
    }
    // Reconcile restored routes, deep links and already open overlays on revocation.
    LaunchedEffect(access, selectedTab, isPluginMarketplaceOpen, isIntegrationsHubOpen,
        isInstalledPluginsScreenOpen, isScheduleDashboardOpen, isNewTaskConversationOpen,
        isCustomizeHubOpen, isResearchScreenOpen, isCodingWorkspaceOpen, showImageStudioSheet) {
        if (!access.allows(selectedTab.place)) switchToTab(MainTab.CHAT)
        if (!access.allows(SparkPlace.PLUGINS)) {
            isPluginMarketplaceOpen = false
            isIntegrationsHubOpen = false
            isInstalledPluginsScreenOpen = false
        }
        if (!access.allows(SparkPlace.SCHEDULE)) {
            isScheduleDashboardOpen = false
            isNewTaskConversationOpen = false
        }
        if (!access.allows(SparkPlace.CODE)) isCodingWorkspaceOpen = false
        if (!access.allows(SparkPlace.CUSTOMIZE)) isCustomizeHubOpen = false
        if (!access.allows(SparkPlace.RESEARCH)) isResearchScreenOpen = false
        if (!access.allows(SparkPlace.IMAGES)) showImageStudioSheet = false
        if (!access.allows(SparkPlace.SHARE)) shareCards.close()
    }

    val deepLinkAction by sharedAppViewModel.deepLinkAction.collectAsStateWithLifecycle()
    LaunchedEffect(deepLinkAction) {
        val action = sharedAppViewModel.consumeDeepLink() ?: return@LaunchedEffect
        val required = when (action.type) {
            DeepLinkType.OPEN_SCHEDULE_TASK -> SparkPlace.SCHEDULE
            DeepLinkType.OPEN_PLUGIN_MARKETPLACE -> SparkPlace.PLUGINS
            DeepLinkType.OPEN_PROJECTS -> SparkPlace.PROJECTS
            else -> null
        }
        if (required != null && !access.allows(required)) {
            chatViewModel.showStatusMessage("This tool is unavailable for your account.")
            return@LaunchedEffect
        }
        when (action.type) {
            DeepLinkType.NEW_CHAT -> {
                chatViewModel.resetChat()
                if (!action.prompt.isNullOrBlank()) {
                    sharedAppViewModel.submitPendingMessage(
                        text = action.prompt,
                        attachments = emptyList(),
                        webSearch = false,
                        selectedTool = null
                    )
                }
                switchToTab(MainTab.CHAT)
            }
            DeepLinkType.OPEN_SESSION -> {
                android.util.Log.d("ChatTrace", "DeepLink OPEN_SESSION: sessionId=${action.sessionId} hasPrompt=${!action.prompt.isNullOrBlank()}")
                if (!action.sessionId.isNullOrBlank()) {
                    val targetId = action.sessionId
                    openChatWithLockGate(targetId) {
                        chatViewModel.selectSession(targetId, context)
                        switchToTab(MainTab.CHAT)
                    }
                } else if (!action.prompt.isNullOrBlank()) {
                    sharedAppViewModel.submitPendingMessage(
                        text = action.prompt,
                        attachments = emptyList(),
                        webSearch = false,
                        selectedTool = null
                    )
                    switchToTab(MainTab.CHAT)
                } else {
                    switchToTab(MainTab.CHAT)
                }
            }
            DeepLinkType.VOICE_INPUT -> {
                switchToTab(MainTab.CHAT)
                sharedAppViewModel.triggerVoiceInput()
            }
            DeepLinkType.CAMERA_INPUT -> {
                switchToTab(MainTab.CHAT)
                sharedAppViewModel.triggerCameraInput()
            }
            DeepLinkType.IMPORT_TOOL -> {
                deepLinkImportToolPayload = action.toolPayload ?: action.prompt ?: ""
                isMyToolsScreenOpen = true
            }
            DeepLinkType.OPEN_SCHEDULE_TASK -> {
                isScheduleDashboardOpen = true
                if (!action.sessionId.isNullOrBlank()) {
                    scheduleViewModel.openTaskDetailsById(action.sessionId)
                }
            }
            DeepLinkType.OPEN_PLUGIN_MARKETPLACE -> {
                isIntegrationsHubOpen = false
                isScheduleDashboardOpen = false
                pluginMarketplaceInitialId = action.pluginId
                isPluginMarketplaceOpen = true
            }
            DeepLinkType.OPEN_PARENTAL_CONTROLS -> {
                isSidebarOpen = false
                isScheduleDashboardOpen = false
                isNewTaskConversationOpen = false
                isIntegrationsHubOpen = false
                isPluginMarketplaceOpen = false
                isCustomizeHubOpen = false
                isMyToolsScreenOpen = false
                isResearchScreenOpen = false
                isSettingsScreenOpen = true
                openParentalControlsTrigger++
            }
            DeepLinkType.OPEN_MODES -> {
                isSidebarOpen = false
                isScheduleDashboardOpen = false
                isIntegrationsHubOpen = false
                isPluginMarketplaceOpen = false
                isMyToolsScreenOpen = false
                isSparkModesScreenOpen = true
            }
            DeepLinkType.OPEN_PROJECTS -> {
                isSidebarOpen = false
                isScheduleDashboardOpen = false
                isIntegrationsHubOpen = false
                isPluginMarketplaceOpen = false
                isMyToolsScreenOpen = false
                if (!action.sessionId.isNullOrBlank()) {
                    projectsRequestedId = action.sessionId
                    projectsRequestNonce++
                }
                switchToTab(MainTab.PROJECTS)
            }
        }
    }

    val screenshotPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        coroutineScope.launch {
            ScreenshotAssistantPreferences.setAllowed(context)
        }
    }

    val screenshotPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri == null) {
            pendingScreenshotAction = null
            pendingScreenshotPrompt = null
        } else {
            coroutineScope.launch {
                val downscaled = runCatching { ScreenshotImageHelper.downscaleToMax1600WithFile(context, pickedUri) }
                    .getOrElse { chatViewModel.showStatusMessage("Can’t read that image. Choose another."); return@launch }
                if (pendingScreenshotAction == ScreenshotChipAction.BUILD_THIS) {
                    val promptText = pendingScreenshotPrompt ?: ScreenshotChipAction.BUILD_THIS.prompt
                    pendingScreenshotPrompt = null
                    pendingScreenshotAction = null
                    ScreenshotDetectionManager.dismissPopup()
                    builderViewModel.openWithScreenshotToBuild(
                        context = context,
                        imageUri = downscaled.uri,
                        prompt = promptText
                    ) { projectId ->
                        onOpenSparkBuilder(projectId)
                    }
                } else {
                    val attachment = HomeAttachment(
                        uri = downscaled.uri,
                        name = "screenshot_${System.currentTimeMillis()}.jpg",
                        isImage = true,
                        mimeType = "image/jpeg",
                        sizeBytes = downscaled.sizeBytes,
                        localFilePath = downscaled.localFilePath
                    )
                    com.example.data.workspace.SparkAttachmentQueueManager.registerAlreadyStaged(attachment)
                    val prompt = pendingScreenshotPrompt
                    if (prompt != null) {
                        sharedAppViewModel.submitPendingMessage(
                            text = prompt,
                            attachments = listOf(attachment),
                            webSearch = false,
                            selectedTool = null
                        )
                        pendingScreenshotPrompt = null
                        pendingScreenshotAction = null
                        homeInputText = ""
                        chatInputText = ""
                    } else {
                        chatViewModel.addAttachments(listOf(attachment))
                    }
                    switchToTab(MainTab.CHAT)
                    ScreenshotDetectionManager.dismissPopup()
                }
            }
        }
    }



    LaunchedEffect(currentUser?.uid, context) {
        SparkSecurityLockManager.onAccountChanged(context)
        PasswordVaultManager.lockVault()
        PasswordVaultManager.refreshMetadataCount(context)
        com.example.data.memory.MemorySummaryManager.startObserving(context)
        AgeGroupProvider.refreshForCurrentUser(context)
        ParentalControlsManager.ensureSubscribedForCurrentUser(context)
        ProfilePhotoStorage.refreshForCurrentUser(context)
        AccountUsageRepository.refreshSnapshot(context)
        val activeUid = currentUser?.takeIf { !it.isAnonymous }?.uid
        if (!activeUid.isNullOrBlank()) {
            UserRepository(context).syncCloudProfileToLocalState(context, activeUid)
        }
    }

    // Active foreground minute tracker for privacy-preserving child daily usage & app gate evaluation
    LaunchedEffect(currentUser?.uid, mainLifecycleOwner) {
        ParentalControlsManager.refreshAppGate(context)
        while (true) {
            kotlinx.coroutines.delay(60_000L)
            if (mainLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                ParentalControlsManager.recordActiveForegroundMinute(context)
                ParentalControlsManager.refreshAppGate(context)
            }
        }
    }

    val isGuest = remember(currentUser, authRefreshTick) {
        currentUser == null || currentUser?.isAnonymous == true
    }

    // Shared displayName helper ("Guest" for guests, custom override or Google displayName for signed-in users)
    val baseFirstName = remember(currentUser, authRefreshTick) {
        resolveUserDisplayName(currentUser)
    }

    val baseFullName = remember(currentUser, authRefreshTick) {
        resolveUserFullName(currentUser)
    }

    val fullName = remember(baseFullName, uiPrefsState.displayNameOverride) {
        uiPrefsState.displayNameOverride.trim().ifBlank { baseFullName }
    }

    val firstName = remember(baseFirstName, uiPrefsState.displayNameOverride) {
        uiPrefsState.displayNameOverride.trim().split(" ").firstOrNull()
            ?.takeIf { it.isNotBlank() } ?: baseFirstName
    }

    val userEmail = remember(currentUser, authRefreshTick) {
        currentUser?.email.orEmpty()
    }

    val googlePhotoUrl = remember(currentUser, authRefreshTick) {
        currentUser?.photoUrl?.toString()
    }

    val photoUrl = remember(customAvatarPath, googlePhotoUrl) {
        val customFile = customAvatarPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
        if (customFile != null) Uri.fromFile(customFile).toString() else googlePhotoUrl
    }

    val initialLetter = remember(firstName) {
        firstName.firstOrNull()?.uppercaseChar()?.toString() ?: "S"
    }

    val performSignOut: () -> Unit = {
        val prevUid = currentUser?.uid
        try {
            Firebase.auth.signOut()
        } catch (_: Exception) {
        }
        UiPrefs.setDisplayNameOverride(context, "")
        AgeGroupProvider.refreshForCurrentUser(context, AgeVerificationState.GUEST_OWNER_KEY)
        ParentalControlsManager.ensureSubscribedForCurrentUser(context)
        ProfilePhotoStorage.refreshForCurrentUser(context, "guest_local")
        currentUser = null
        authRefreshTick++
        chatViewModel.onUserSignedOut(context, prevUid)
    }

    val isTopLevelSheetOpen = showSidebarGuestSignInSheet ||
        showScreenshotPermissionSheet ||
        showImageStudioSheet ||
        isSettingsScreenOpen ||
        isResearchScreenOpen ||
        isScheduleDashboardOpen ||
        isNewTaskConversationOpen ||
        isIntegrationsHubOpen ||
        isPluginMarketplaceOpen ||
        isInstalledPluginsScreenOpen ||
        isPhoneControlScreenOpen ||
        isCustomizeHubOpen ||
        isPersonalityScreenOpen ||
        isLocationScreenOpen ||
        isContactsScreenOpen ||
        isMemoryScreenOpen ||
        isPasswordsScreenOpen ||
        isMyToolsScreenOpen ||
        isAutomationsOpen ||
        isMissionControlOpen ||
        isActionInboxOpen ||
        isFontSettingsOverlayOpen ||
        isPromptLibraryOpen ||
        isSavedSnippetsOpen ||
        isActivityCenterOpen ||
        isApprovalCenterOpen ||
        isCodingWorkspaceOpen ||
        shareCards.visible || editTabs

    // Blocking overlays hide the fixed bottom nav; opening the sidebar NEVER hides or shifts the bottom nav
    val isBlockingOverlayOpen = isTopLevelSheetOpen ||
        isChatOverlayOpen ||
        isAccountSheetOpen

    val isAnyOverlayOpen = isSidebarOpen || isBlockingOverlayOpen
    val canPrompt = !isAnyOverlayOpen && selectedTab == MainTab.CHAT && currentSessionId != null &&
        access.allows(SparkPlace.SHARE) && !ageState.isUnder13Blocked &&
        familyState.appGateState is ParentalAppGateState.Allowed
    DisposableEffect(canPrompt, account) {
        ScreenshotDetectionManager.setMainScreenActive(canPrompt)
        onDispose { ScreenshotDetectionManager.setMainScreenActive(false) }
    }

    // Status and nav bar icons follow the active screen theme across all destinations
    val sparkTokens = com.example.ui.theme.LocalSparkTokens.current
    val reduceNavMotion = uiPrefsState.reduceMotion || UiPrefs.shouldReduceMotionOrBatterySaver(context)
    val isLightStatusBar = !sparkTokens.isDark ||
        isCustomizeHubOpen ||
        isInstalledPluginsScreenOpen ||
        isPhoneControlScreenOpen ||
        isPersonalityScreenOpen ||
        isLocationScreenOpen ||
        isContactsScreenOpen ||
        isMemoryScreenOpen ||
        isPasswordsScreenOpen
    val view = LocalView.current
    LaunchedEffect(isLightStatusBar, view) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = isLightStatusBar
        insetsController.isAppearanceLightNavigationBars = isLightStatusBar
    }

    // Complete Android Back priority chain:
    // 1) Chat expanded composer / Chat sheets (handled inside ChatTab)
    // 2) Full-screen overlays & modals (including Settings & Research)
    // 3) Sidebar drawer (dismisses completely off-screen)
    // 4) Non-Chat destination (Projects / Spark Code / Artifacts) -> returns to Chat
    BackHandler(
        enabled = !ageState.isUnder13Blocked &&
            !isSidebarOpen &&
            !isBlockingOverlayOpen &&
            !(selectedTab == MainTab.PROJECTS && isProjectsSubScreenOpen) &&
            selectedTab != MainTab.CHAT
    ) {
        navController.handleDestinationBack()
    }

    BackHandler(enabled = isSidebarOpen && !isTopLevelSheetOpen) {
        isSidebarOpen = false
    }

    BackHandler(enabled = isTopLevelSheetOpen) {
        when {
            isNewTaskConversationOpen -> isNewTaskConversationOpen = false
            isIntegrationsHubOpen -> isIntegrationsHubOpen = false
            isPluginMarketplaceOpen -> isPluginMarketplaceOpen = false
            isInstalledPluginsScreenOpen -> isInstalledPluginsScreenOpen = false
            isPhoneControlScreenOpen -> isPhoneControlScreenOpen = false
            isMemoryScreenOpen -> isMemoryScreenOpen = false
            isPasswordsScreenOpen -> isPasswordsScreenOpen = false
            isPersonalityScreenOpen -> isPersonalityScreenOpen = false
            isLocationScreenOpen -> isLocationScreenOpen = false
            isContactsScreenOpen -> isContactsScreenOpen = false
            isCustomizeHubOpen -> isCustomizeHubOpen = false
            isApprovalCenterOpen -> isApprovalCenterOpen = false
            isCodingWorkspaceOpen -> isCodingWorkspaceOpen = false
            isActionInboxOpen -> isActionInboxOpen = false
            isMissionControlOpen -> isMissionControlOpen = false
            isFontSettingsOverlayOpen -> isFontSettingsOverlayOpen = false
            isPromptLibraryOpen -> isPromptLibraryOpen = false
            isSavedSnippetsOpen -> isSavedSnippetsOpen = false
            isActivityCenterOpen -> isActivityCenterOpen = false
            isAutomationsOpen -> isAutomationsOpen = false
            isScheduleDashboardOpen -> isScheduleDashboardOpen = false
            isMyToolsScreenOpen -> isMyToolsScreenOpen = false
            isResearchScreenOpen -> isResearchScreenOpen = false
            isSettingsScreenOpen -> isSettingsScreenOpen = false
            showImageStudioSheet -> showImageStudioSheet = false
            showSidebarGuestSignInSheet -> showSidebarGuestSignInSheet = false
            showScreenshotPermissionSheet -> showScreenshotPermissionSheet = false
            currentScreenshotEvent != null -> ScreenshotDetectionManager.dismissPopup()
        }
    }

    val chatStatusMessage by chatViewModel.statusMessage.collectAsState()

    // Pass 0f sidebarOpenProgress so opening/closing the sidebar NEVER translates or scales the fixed bottom navigation bar
    val hubDrag = remember(account) { com.example.ui.navigation.HubDrag(account) }
    val studioDraft = remember(account) { com.example.ui.screens.coding.StudioDraft() }
    val settingsQuery = remember(account) { mutableStateOf("") }
    val dockSurface = com.example.ui.components.rememberDockSurface()
    CompositionLocalProvider(LocalSparkAccess provides access,
        com.example.ui.navigation.LocalHubDrag provides hubDrag,
        com.example.ui.sharing.LocalShareCards provides shareCards.takeIf { access.allows(SparkPlace.SHARE) },
        com.example.ui.screens.coding.LocalStudioDraft provides studioDraft) {
    com.example.ui.components.AppRoot(
        modifier = modifier
            .fillMaxSize()
            .background(sparkTokens.bgStart)
            .testTag("main_screen_root"),
        hasExternalSheetOrSidebar = false,
        sidebarOpenProgress = 0f,
        isLightOverlayTheme = isLightStatusBar,
        appContent = {
            if (ageState.isUnder13Blocked) {
                Under13BlockedScreen(
                    tokens = sparkTokens,
                    isGuest = isGuest,
                    onSignOutClick = performSignOut,
                    onSignInDifferentAccountClick = { showSidebarGuestSignInSheet = true }
                )
            } else if (familyState.appGateState !is ParentalAppGateState.Allowed && !isSettingsScreenOpen) {
                ParentalQuietOrLimitOverlay(
                    tokens = sparkTokens,
                    gateState = familyState.appGateState,
                    onOpenParentalControls = {
                        isSettingsScreenOpen = true
                        openParentalControlsTrigger++
                    }
                )
            } else {
                val showBottomNav = SparkBottomNavVisibilityPolicy.shouldShowBottomNav(
                    activeTab = selectedTab,
                    isChatComposerExpandedFocused = isChatComposerExpandedFocused,
                    isBlockingOverlayOpen = isBlockingOverlayOpen || (selectedTab == MainTab.PROJECTS && isProjectsSubScreenOpen)
                )
                val fixedBottomNavHeightDp = SparkBottomNavMetrics.BarContentHeight
                val chatBottomClearanceDp by animateDpAsState(
                    targetValue = if (showBottomNav) fixedBottomNavHeightDp else 0.dp,
                    animationSpec = tween(
                        durationMillis = if (showBottomNav) {
                            SparkBottomNavMetrics.RESTORE_FROM_COMPOSER_MS
                        } else {
                            SparkBottomNavMetrics.HIDE_FOR_COMPOSER_MS
                        },
                        easing = FastOutSlowInEasing
                    ),
                    label = "chat_bottom_nav_clearance_dp"
                )

                val committedTab = navController.committedTab.takeIf { access.allows(it.place) } ?: MainTab.CHAT
                val isTransitioningTab = navController.isTransitioningTab
                val destinationEnterAnim = remember { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(committedTab, isTransitioningTab, reduceNavMotion) {
                    if (isTransitioningTab) {
                        destinationEnterAnim.snapTo(0f)
                    } else if (reduceNavMotion) {
                        destinationEnterAnim.snapTo(1f)
                    } else {
                        destinationEnterAnim.snapTo(0f)
                        destinationEnterAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = SparkBottomNavMetrics.SCREEN_FADE_MS,
                                easing = FastOutSlowInEasing
                            )
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Single-mounted destination host: NEVER composes two heavy screens at once
                    if (!isTransitioningTab) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = destinationEnterAnim.value.coerceIn(0f, 1f)
                                    // Keep the input anchor opaque and stationary during local switches.
                                    alpha = .92f + .08f * p
                                }
                                .testTag("spark_nav_destination_host")
                        ) {
                            CompositionLocalProvider(com.example.ui.components.LocalDockSurface provides dockSurface) {
                            saveableStateHolder.SaveableStateProvider(key = committedTab.routeKey) {
                                when (committedTab) {
                                    MainTab.CHAT -> {
                                        ChatTab(
                                            firstName = firstName,
                                            inputText = chatInputText,
                                            onInputTextChange = { chatInputText = it },
                                            onBackClick = {
                                                if (currentSessionId != null) {
                                                    chatViewModel.resetChat()
                                                } else {
                                                    isSidebarOpen = true
                                                }
                                            },
                                            onOpenSidebar = {
                                                isSidebarOpen = true
                                            },
                                            onOverlayVisibilityChanged = { isOpen ->
                                                isChatOverlayOpen = isOpen
                                            },
                                            onReturnToProjectHome = { projectId, _ ->
                                                isMyToolsScreenOpen = false
                                                projectsRequestedId = projectId
                                                projectsRequestNonce++
                                                switchToTab(MainTab.PROJECTS)
                                            },
                                            onOpenPinnedProject = { projectId ->
                                                isMyToolsScreenOpen = false
                                                projectsRequestedId = projectId
                                                projectsRequestNonce++
                                                switchToTab(MainTab.PROJECTS)
                                            },
                                            onExitProjectToMainChat = {
                                                isMyToolsScreenOpen = false
                                                myToolsInitialProjectId = null
                                                myToolsInitialSubModal = null
                                            },
                                            onOpenCodingWorkspace = { initialPrompt ->
                                                if (initialPrompt.isNotBlank()) {
                                                    codingWorkspaceInitialPrompt = initialPrompt
                                                }
                                                switchToTab(MainTab.CODE)
                                            },
                                            isChatTabActive = (selectedTab == MainTab.CHAT),
                                            isSidebarOpen = isSidebarOpen,
                                            drawerProgress = drawerMotion.fraction,
                                            floatingNavClearanceDp = chatBottomClearanceDp,
                                            isFloatingNavVisible = showBottomNav,
                                            isNavHiddenByScroll = false,
                                            onScrollDirectionChanged = {},
                                            onComposerExpandedFocusedChanged = { expandedFocused ->
                                                isChatComposerExpandedFocused = expandedFocused
                                            },
                                            sharedAppViewModel = sharedAppViewModel,
                                            chatViewModel = chatViewModel
                                        )
                                    }

                                    MainTab.AERA -> {
                                        com.example.ui.screens.aera.AeraRootScreen(
                                            isDark = sparkTokens.isDark,
                                            reduceMotion = reduceNavMotion,
                                            profile = aeraProfile,
                                            messages = aeraMessages,
                                            draft = aeraDraft,
                                            tasks = aeraTasks,
                                            customPresets = aeraCustomPresets,
                                            memories = aeraMemories,
                                            plugins = aeraPlugins,
                                            availableVoices = aeraAvailableVoices,
                                            bottomNavClearanceDp = fixedBottomNavHeightDp,
                                            repository = aeraRepository,
                                            capabilities = aeraCapabilities,
                                            onOpenSidebar = { isSidebarOpen = true },
                                            onUpdateProfile = { updated ->
                                                aeraProfile = updated
                                                aeraRepository.saveProfile(updated)
                                            },
                                            onDraftChange = { next ->
                                                aeraDraft = next
                                                aeraRepository.saveDraft(next)
                                            },
                                            onSendMessage = { text ->
                                                val userMsg = com.example.data.aera.AeraMessage(
                                                    id = "u_${java.util.UUID.randomUUID()}",
                                                    isUser = true,
                                                    text = text,
                                                    timestampMs = System.currentTimeMillis()
                                                )
                                                aeraDraft = ""
                                                aeraRepository.saveDraft("")
                                                val actionRes = aeraCapabilities.handleNaturalCommand(text)
                                                if (actionRes != null) {
                                                    val botMsg = com.example.data.aera.AeraMessage(
                                                        id = "a_${java.util.UUID.randomUUID()}",
                                                        isUser = false,
                                                        text = actionRes.message,
                                                        timestampMs = System.currentTimeMillis() + 1L
                                                    )
                                                    aeraMessages = aeraMessages + userMsg + botMsg
                                                    aeraRepository.saveMessages(aeraMessages)
                                                } else {
                                                    val pendingId = "a_${java.util.UUID.randomUUID()}"
                                                    val pendingMsg = com.example.data.aera.AeraMessage(
                                                        id = pendingId,
                                                        isUser = false,
                                                        text = "Thinking...",
                                                        timestampMs = System.currentTimeMillis() + 1L,
                                                        status = com.example.data.aera.AeraMessageStatus.STREAMING
                                                    )
                                                    aeraMessages = aeraMessages + userMsg + pendingMsg
                                                    aeraRepository.saveMessages(aeraMessages)
                                                    val hist = aeraMessages.dropLast(1).map { it.isUser to it.text }
                                                    coroutineScope.launch {
                                                        val st = aeraRepository.readActiveProjectStatus()
                                                        val res = aeraAiClient.generateReply(
                                                            apiKey = aeraRepository.loadApiKey(),
                                                            model = aeraRepository.loadAiModel(),
                                                            agentName = aeraProfile.displayName,
                                                            userText = text,
                                                            history = hist,
                                                            projectContext = "${st.name} | ${st.buildStatus} | ${st.currentStep}",
                                                            voiceMode = false
                                                        )
                                                        val finalText = when (res) {
                                                            is com.example.data.aera.AeraAiClient.AiResult.Success -> res.text
                                                            is com.example.data.aera.AeraAiClient.AiResult.Error -> res.message
                                                        }
                                                        val finalStatus = if (res is com.example.data.aera.AeraAiClient.AiResult.Success) {
                                                            com.example.data.aera.AeraMessageStatus.SENT
                                                        } else {
                                                            com.example.data.aera.AeraMessageStatus.FAILED
                                                        }
                                                        aeraMessages = aeraMessages.map { m ->
                                                            if (m.id == pendingId) m.copy(text = finalText, status = finalStatus) else m
                                                        }
                                                        aeraRepository.saveMessages(aeraMessages)
                                                    }
                                                }
                                            },
                                            onSaveCustomPreset = { preset ->
                                                aeraRepository.saveCustomPreset(preset)
                                                aeraCustomPresets = aeraRepository.loadCustomPresets()
                                            },
                                            onDeleteMemory = { id ->
                                                aeraMemories = aeraMemories.filterNot { it.id == id }
                                                aeraRepository.saveMemories(aeraMemories)
                                            },
                                            onTogglePlugin = { id ->
                                                aeraPlugins = aeraPlugins.map { pl ->
                                                    if (pl.id == id) {
                                                        val nextConn = !pl.connected
                                                        pl.copy(
                                                            connected = nextConn,
                                                            statusLabel = if (nextConn) "Connected (opt-in scope)" else "Disconnected · revoked"
                                                        )
                                                    } else pl
                                                }
                                            },
                                            onStartCall = {
                                                if (aeraCallController.hasMicPermission()) {
                                                    aeraCallController.startCall(aeraProfile)
                                                } else {
                                                    aeraMicPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                                }
                                            },
                                            onPreviewVoice = { vid, name ->
                                                aeraCallController.previewVoice(vid, name)
                                            },
                                            onDeclineOnboarding = {
                                                switchToTab(MainTab.CHAT)
                                            }
                                        )
                                    }

                                    MainTab.PROJECTS -> {
                                        com.example.ui.screens.projects.SparkProjectsRootScreen(
                                            cache = projectHomeCache,
                                            bottomNavClearanceDp = fixedBottomNavHeightDp,
                                            requestedProjectId = projectsRequestedId,
                                            requestedProjectNonce = projectsRequestNonce,
                                            onRequestedProjectConsumed = {
                                                projectsRequestedId = null
                                            },
                                            onOpenSidebar = {
                                                isSidebarOpen = true
                                            },
                                            onSubScreenVisibilityChanged = { isSubScreen ->
                                                isProjectsSubScreenOpen = isSubScreen
                                            },
                                            onStartNewProjectChat = { project ->
                                                chatInputText = ""
                                                chatViewModel.startNewProjectChat(project.id, project.name, context)
                                                switchToTab(MainTab.CHAT)
                                            },
                                            onOpenExistingProjectChat = { project, chatId ->
                                                chatInputText = ""
                                                chatViewModel.openExistingProjectChat(project.id, project.name, chatId, context)
                                                switchToTab(MainTab.CHAT)
                                            }
                                        )
                                    }

                                    MainTab.CODE -> {
                                        com.example.ui.screens.coding.CodingWorkspaceScreen(
                                            onBack = { switchToTab(MainTab.CHAT) },
                                            initialPrompt = codingWorkspaceInitialPrompt,
                                            isEmbeddedTab = true,
                                            onOpenSidebar = {
                                                isSidebarOpen = true
                                            },
                                            bottomNavClearanceDp = fixedBottomNavHeightDp
                                        )
                                    }

                                    MainTab.HUB -> {
                                        val integrations by pluginViewModel.uiState.collectAsStateWithLifecycle()
                                        val connected = integrations.plugins.count { it.isConnectedIntegrationReady }
                                        SparkHubScreen(
                                            onOpenSidebar = { isSidebarOpen = true },
                                            onOpen = openPlace,
                                            onReorder = { editFocus = null; editTabs = true },
                                            onChange = tabStore::choose, pins = pins,
                                            access = tabState.access, blocked = restricted,
                                            bottomNavClearanceDp = fixedBottomNavHeightDp,
                                            reduceMotion = reduceNavMotion,
                                            availability = buildMap {
                                                put(SparkPlace.PLUGINS, when {
                                                    isGuest -> "Sign in to connect"
                                                    connected > 0 -> "$connected connected"
                                                    else -> "Browse integrations"
                                                })
                                                put(SparkPlace.CODE, if (isGuest) "Local files · Sign in for cloud" else "Files, GitHub and builds")
                                                restricted.forEach { put(it, "Restricted by family settings") }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    }
                    // Lightweight anti-aliased per-tab fading icon shown during uncached warmup or rapid switches
                    com.example.ui.navigation.SparkTabFadeLoadingView(
                        tab = selectedTab,
                        visible = isTransitioningTab,
                        isDark = sparkTokens.isDark,
                        reduceMotion = reduceNavMotion
                    )

                    // Persistent single-session Aera Call overlay (FULL / COMPACT_CARD / TOP_PILL)
                    com.example.ui.screens.aera.AeraCallOverlayHost(
                        isActive = aeraCallActive,
                        presentation = aeraCallPresentation,
                        profile = aeraProfile,
                        callState = aeraCallState,
                        elapsedSeconds = aeraCallElapsed,
                        isMuted = aeraCallMuted,
                        isSpeakerOn = aeraCallSpeaker,
                        audioLevel = aeraCallAudioLevel,
                        statusDetail = aeraCallStatusDetail,
                        reduceMotion = reduceNavMotion,
                        onSetPresentation = { aeraCallController.setPresentation(it) },
                        onToggleMute = { aeraCallController.toggleMute() },
                        onToggleSpeaker = { aeraCallController.toggleSpeaker() },
                        onTapListen = { aeraCallController.interruptAndListen() },
                        onEndCall = { aeraCallController.endCall() }
                    )

                    // One dock, including tools opened as full-screen overlays.
                    SparkBottomNavigationBar(
                        pins = pins,
                        onToolSelected = openPlace,
                        onEditTabs = { editFocus = it; editTabs = true },
                        selectedTab = selectedTab,
                        isDark = sparkTokens.isDark,
                        isVisible = showBottomNav,
                        reduceMotion = reduceNavMotion,
                        onTabSelected = { newTab ->
                            switchToTab(newTab)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                    if (committedTab == MainTab.HUB) com.example.ui.navigation.HubDragPreview(hubDrag)
                }
            }
        },
        overlayHostContent = {
            if (!ageState.isUnder13Blocked) {
            if (familyState.appGateState is ParentalAppGateState.Allowed) {
                if (editTabs) SparkTabEditor(
                    pins, access, tabState.sync, editFocus, reduceNavMotion,
                    tabStore::choose, tabStore::start, onClose = { editTabs = false }
                )
                if (access.allows(SparkPlace.SHARE)) com.example.ui.sharing.SparkShareCardEditor(shareCards)
            }
            // Shared AppSidebar / ChatSidebarDrawer for Chat and Builder
            ChatSidebarDrawer(
                onOpenPlace = openPlace,
                isOpen = isSidebarOpen,
                sessions = sessions,
                currentSessionId = currentSessionId,
                pinnedSessionIds = pinnedSessionIds,
                pendingUndoSession = pendingUndoSession,
                isGuest = isGuest,
                userDisplayName = firstName,
                userEmail = userEmail,
                userPhotoUrl = photoUrl,
                userInitial = initialLetter,
                onClose = { isSidebarOpen = false },
                onOpen = { isSidebarOpen = true },
                motion = drawerMotion,
                onNewChatClick = {
                    chatViewModel.resetChat()
                    switchToTab(MainTab.CHAT)
                },
                onSelectSession = { sessionId ->
                    android.util.Log.d("ChatTrace", "Sidebar tap onSelectSession: chatId=$sessionId")
                    openChatWithLockGate(sessionId) {
                        chatViewModel.selectSession(sessionId, context)
                        switchToTab(MainTab.CHAT)
                    }
                },
                onDeleteSession = { sessionId ->
                    chatViewModel.deleteSession(sessionId, context)
                },
                onUndoDelete = {
                    chatViewModel.undoDeleteSession(context)
                },
                onTogglePinSession = { sessionId ->
                    chatViewModel.togglePinSession(sessionId, context)
                },
                onRenameSession = { sessionId, newTitle ->
                    chatViewModel.renameSession(sessionId, newTitle, context)
                },
                onLazyRegenerateTitle = { session ->
                    chatViewModel.lazyRegenerateTitleIfNeeded(session, context)
                },
                onExportSession = { sessionId ->
                    chatViewModel.exportSessionById(sessionId, context)
                },
                onShareSession = { sessionId ->
                    chatViewModel.shareSessionById(sessionId, context)
                },
                onSignInClick = {
                    showSidebarGuestSignInSheet = true
                },
                onNavigateHome = {
                    switchToTab(MainTab.CHAT)
                },
                onNavigateSchedule = {
                    isIntegrationsHubOpen = false
                    isNewTaskConversationOpen = false
                    isPluginMarketplaceOpen = false
                    isMyToolsScreenOpen = false
                    isAutomationsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isScheduleDashboardOpen = true
                },
                onNavigatePlugins = {
                    if (!ParentalControlsManager.isPluginsAllowed(context)) {
                        chatViewModel.showStatusMessage(ParentalControlsManager.PLUGINS_RESTRICTED_MESSAGE)
                    } else {
                        isScheduleDashboardOpen = false
                        isNewTaskConversationOpen = false
                        isIntegrationsHubOpen = false
                        isCustomizeHubOpen = false
                        isInstalledPluginsScreenOpen = false
                        isPhoneControlScreenOpen = false
                        isMyToolsScreenOpen = false
                        isAutomationsOpen = false
                        isActivityCenterOpen = false
                        isApprovalCenterOpen = false
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = true
                    }
                },
                onNavigateAutomations = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isMyToolsScreenOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isAutomationsOpen = true
                },
                onNavigateActivityCenter = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isMyToolsScreenOpen = false
                    isAutomationsOpen = false
                    isApprovalCenterOpen = false
                    isActivityCenterOpen = true
                },
                onNavigateApprovals = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isMyToolsScreenOpen = false
                    isAutomationsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = true
                },
                pendingApprovalCount = pendingApprovalCount,
                onNavigateCustomize = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isInstalledPluginsScreenOpen = false
                    isPhoneControlScreenOpen = false
                    isMyToolsScreenOpen = false
                    isAutomationsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isCustomizeHubOpen = true
                },
                onNavigateMyTools = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isAutomationsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    myToolsInitialProjectId = null
                    myToolsInitialSubModal = null
                    isMyToolsScreenOpen = false
                    switchToTab(MainTab.PROJECTS)
                },
                onNavigateImagine = {
                    if (!ParentalControlsManager.isImageGenerationAllowed(context)) {
                        chatViewModel.showStatusMessage(ParentalControlsManager.IMAGE_GEN_RESTRICTED_MESSAGE)
                    } else {
                        initialImageStudioPrompt = ""
                        showImageStudioSheet = true
                    }
                },
                onNavigateIntegrations = {
                    isNewTaskConversationOpen = false
                    isScheduleDashboardOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isMyToolsScreenOpen = false
                    isAutomationsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isIntegrationsHubOpen = true
                },
                onNavigateAccount = {
                    isMyToolsScreenOpen = false
                    isResearchScreenOpen = false
                    isSettingsScreenOpen = true
                },
                initialArea = SidebarArea.CHATS,
                isLightTheme = !sparkTokens.isDark,
                builderProjects = builderProjects,
                currentProjectId = currentBuilderProject.id,
                isGenerating = isGenerating,
                hasPendingWrites = hasPendingWrites,
                onNewBuildClick = {
                    builderViewModel.createNewProject("Untitled Build") { created ->
                        onOpenSparkBuilder(created.id)
                    }
                },
                onSelectBuild = { projectId ->
                    builderViewModel.selectProject(projectId)
                    onOpenSparkBuilder(projectId)
                },
                onRenameBuild = { projectId, newTitle ->
                    builderViewModel.renameProjectById(projectId, newTitle)
                },
                onDuplicateBuild = { projectId ->
                    builderViewModel.duplicateProjectById(projectId)
                },
                onDeleteBuild = { projectId ->
                    builderViewModel.deleteProjectById(projectId)
                },
                onSelectTemplate = { templateName, prompt ->
                    builderViewModel.createNewBuildWithTemplate(context, templateName, prompt) { createdId ->
                        onOpenSparkBuilder(createdId)
                    }
                },
                messageSearchMatches = messageSearchMatches,
                onSearchQueryChanged = { q ->
                    chatViewModel.searchConversationsAndMessages(q, context)
                },
                onSelectMatchedMessage = { sessionId, matchedMessageId ->
                    openChatWithLockGate(sessionId) {
                        chatViewModel.selectSession(sessionId, context)
                        chatViewModel.setHighlightedMessage(matchedMessageId)
                        switchToTab(MainTab.CHAT)
                    }
                },
                activePersonaId = chatViewModel.activePersonaId.collectAsState().value,
                onStartNewChatWithPersona = { chosenPersonaId ->
                    chatViewModel.resetChat()
                    chatViewModel.selectPersonaForCurrentChat(chosenPersonaId, context)
                    switchToTab(MainTab.CHAT)
                },
                lockedSessionIds = lockedSessionIds,
                onToggleLockSession = toggleSidebarChatLock,
                onNavigateProjects = {
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isAutomationsOpen = false
                    isMissionControlOpen = false
                    isActionInboxOpen = false
                    isFontSettingsOverlayOpen = false
                    isPromptLibraryOpen = false
                    isSavedSnippetsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    myToolsInitialProjectId = null
                    myToolsInitialSubModal = null
                    isMyToolsScreenOpen = false
                    switchToTab(MainTab.PROJECTS)
                },
                onSelectProject = { projectId ->
                    isScheduleDashboardOpen = false
                    isNewTaskConversationOpen = false
                    isIntegrationsHubOpen = false
                    isPluginMarketplaceOpen = false
                    isCustomizeHubOpen = false
                    isAutomationsOpen = false
                    isMissionControlOpen = false
                    isActionInboxOpen = false
                    isFontSettingsOverlayOpen = false
                    isPromptLibraryOpen = false
                    isSavedSnippetsOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    myToolsInitialProjectId = null
                    myToolsInitialSubModal = null
                    isMyToolsScreenOpen = false
                    projectsRequestedId = projectId
                    projectsRequestNonce++
                    switchToTab(MainTab.PROJECTS)
                },
                onNavigateMissionControl = {
                    isScheduleDashboardOpen = false
                    isPluginMarketplaceOpen = false
                    isAutomationsOpen = false
                    isActionInboxOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isMissionControlOpen = true
                },
                onNavigateActionInbox = {
                    isScheduleDashboardOpen = false
                    isPluginMarketplaceOpen = false
                    isAutomationsOpen = false
                    isMissionControlOpen = false
                    isActivityCenterOpen = false
                    isApprovalCenterOpen = false
                    isActionInboxOpen = true
                },
                onNavigatePromptLibrary = {
                    isPromptLibraryOpen = true
                },
                onNavigateSavedSnippets = {
                    isSavedSnippetsOpen = true
                },
                onOpenFontSettings = {
                    isFontSettingsOverlayOpen = true
                },
                onOpenSettingsSearchEntry = { entry ->
                    if (entry.destination == com.example.ui.screens.settings.SettingsDestination.FONT_TYPOGRAPHY) {
                        isFontSettingsOverlayOpen = true
                    } else {
                        isMyToolsScreenOpen = false
                        isResearchScreenOpen = false
                        isSettingsScreenOpen = true
                    }
                },
                onNavigateResearch = {
                    isMyToolsScreenOpen = false
                    isSettingsScreenOpen = false
                    isResearchScreenOpen = true
                },
                onNavigateSettings = {
                    isMyToolsScreenOpen = false
                    isResearchScreenOpen = false
                    isSettingsScreenOpen = true
                }
            )

            if (showSidebarGuestSignInSheet) {
                GuestSignInBottomSheet(
                    onDismiss = { showSidebarGuestSignInSheet = false },
                    onSignInSuccess = {
                        showSidebarGuestSignInSheet = false
                        currentUser = try {
                            Firebase.auth.currentUser
                        } catch (_: Exception) {
                            null
                        }
                        authRefreshTick++
                        chatViewModel.initializeSessionSync(context)
                    },
                    onStatusMessage = { msg ->
                        chatViewModel.showStatusMessage(msg)
                    }
                )
            }

            // Screenshot Assistant Slide-down Glass Popup in OverlayHost (light glass on Explore & Builder, dark glass elsewhere)
            ScreenshotAssistantPopup(
                event = currentScreenshotEvent?.takeIf { canPrompt &&
                    familyState.appGateState is ParentalAppGateState.Allowed && shareCards.selected == null },
                onCard = { shareCards.open(it.uri) },
                onDismiss = { ScreenshotDetectionManager.dismissPopup() },
                onPillClick = { event ->
                    if (event.isPhotoPickerRequired || event.uri == null) {
                        pendingScreenshotPrompt = null
                        pendingScreenshotAction = null
                        screenshotPhotoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    } else {
                        coroutineScope.launch {
                            val downscaled = ScreenshotImageHelper.downscaleToMax1600WithFile(context, event.uri)
                            val attachment = HomeAttachment(
                                uri = downscaled.uri,
                                name = "screenshot_${System.currentTimeMillis()}.jpg",
                                isImage = true,
                                mimeType = "image/jpeg",
                                sizeBytes = downscaled.sizeBytes,
                                localFilePath = downscaled.localFilePath
                            )
                            com.example.data.workspace.SparkAttachmentQueueManager.registerAlreadyStaged(attachment)
                            chatViewModel.addAttachments(listOf(attachment))
                            switchToTab(MainTab.CHAT)
                            ScreenshotDetectionManager.dismissPopup()
                        }
                    }
                },
                onChipClick = { event, chipAction ->
                    if (event.isPhotoPickerRequired || event.uri == null) {
                        pendingScreenshotPrompt = chipAction.prompt
                        pendingScreenshotAction = chipAction
                        screenshotPhotoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    } else if (chipAction == ScreenshotChipAction.BUILD_THIS) {
                        coroutineScope.launch {
                            val downscaled = ScreenshotImageHelper.downscaleToMax1600WithFile(context, event.uri)
                            ScreenshotDetectionManager.dismissPopup()
                            builderViewModel.openWithScreenshotToBuild(
                                context = context,
                                imageUri = downscaled.uri,
                                prompt = chipAction.prompt
                            ) { projectId ->
                                onOpenSparkBuilder(projectId)
                            }
                        }
                    } else {
                        coroutineScope.launch {
                            val downscaled = ScreenshotImageHelper.downscaleToMax1600WithFile(context, event.uri)
                            val attachment = HomeAttachment(
                                uri = downscaled.uri,
                                name = "screenshot_${System.currentTimeMillis()}.jpg",
                                isImage = true,
                                mimeType = "image/jpeg",
                                sizeBytes = downscaled.sizeBytes,
                                localFilePath = downscaled.localFilePath
                            )
                            com.example.data.workspace.SparkAttachmentQueueManager.registerAlreadyStaged(attachment)
                            sharedAppViewModel.submitPendingMessage(
                                text = chipAction.prompt,
                                attachments = listOf(attachment),
                                webSearch = false,
                                selectedTool = null
                            )
                            homeInputText = ""
                            chatInputText = ""
                            switchToTab(MainTab.CHAT)
                            ScreenshotDetectionManager.dismissPopup()
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // Permission flow glass sheet on first Home open after login
            if (showScreenshotPermissionSheet) {
                ScreenshotPermissionBottomSheet(
                    onAllow = {
                        showScreenshotPermissionSheet = false
                        coroutineScope.launch {
                            ScreenshotAssistantPreferences.setAllowed(context)
                        }
                        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Manifest.permission.READ_MEDIA_IMAGES
                        } else {
                            Manifest.permission.READ_EXTERNAL_STORAGE
                        }
                        screenshotPermissionLauncher.launch(permission)
                    },
                    onNotNow = {
                        showScreenshotPermissionSheet = false
                        coroutineScope.launch {
                            ScreenshotAssistantPreferences.setNotNow(context)
                        }
                    }
                )
            }

            // Image Studio / Imagine Screen
            if (access.allows(SparkPlace.IMAGES) && showImageStudioSheet) {
                ImageStudioSheet(
                    onDismiss = { showImageStudioSheet = false },
                    initialPrompt = initialImageStudioPrompt,
                    onAskInChat = { item ->
                        val file = File(item.filePath)
                        if (file.exists()) {
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            val attachment = HomeAttachment(
                                uri = uri,
                                name = file.name,
                                isImage = true,
                                mimeType = "image/jpeg",
                                sizeBytes = file.length()
                            )
                            chatViewModel.setAttachments(listOf(attachment))
                        }
                        switchToTab(MainTab.CHAT)
                        showImageStudioSheet = false
                    }
                )
            }

            deepLinkImportToolPayload?.let { payload ->
                com.example.ui.components.CustomToolImportTrustSheet(
                    initialPayload = payload,
                    preParsedTool = null,
                    onDismiss = { deepLinkImportToolPayload = null },
                    onToolTrustedAndImported = { imported ->
                        com.example.data.tools.CustomToolsEngine.saveCustomTool(context, imported)
                        deepLinkImportToolPayload = null
                        chatViewModel.showStatusMessage("Imported tool: ${imported.name}")
                    }
                )
            }

            // Step 5: Dedicated full-screen My Tools -> Projects Workspace destination
            if (isMyToolsScreenOpen) {
                MyToolsScreen(
                    onBack = {
                        isMyToolsScreenOpen = false
                        myToolsInitialProjectId = null
                        myToolsInitialSubModal = null
                    },
                    onExitToMainChat = {
                        isMyToolsScreenOpen = false
                        myToolsInitialProjectId = null
                        myToolsInitialSubModal = null
                        chatViewModel.exitProjectChatToMainChat()
                        switchToTab(MainTab.CHAT)
                    },
                    initialProjectId = myToolsInitialProjectId,
                    initialSubModal = myToolsInitialSubModal,
                    onStartNewProjectChat = { project ->
                        isMyToolsScreenOpen = false
                        myToolsInitialProjectId = null
                        myToolsInitialSubModal = null
                        chatInputText = ""
                        chatViewModel.startNewProjectChat(project.id, project.name, context)
                        switchToTab(MainTab.CHAT)
                    },
                    onOpenExistingProjectChat = { project, chatId ->
                        isMyToolsScreenOpen = false
                        myToolsInitialProjectId = null
                        myToolsInitialSubModal = null
                        chatInputText = ""
                        chatViewModel.openExistingProjectChat(project.id, project.name, chatId, context)
                        switchToTab(MainTab.CHAT)
                    }
                )
            }

            if (access.allows(SparkPlace.SCHEDULE) && isScheduleDashboardOpen && !isNewTaskConversationOpen && !isIntegrationsHubOpen && !isPluginMarketplaceOpen && !isMyToolsScreenOpen && !isAutomationsOpen && !isActivityCenterOpen && !isApprovalCenterOpen) {
                com.example.ui.screens.schedule.ScheduleDashboardScreen(
                    viewModel = scheduleViewModel,
                    onBack = { isScheduleDashboardOpen = false },
                    onOpenNewTaskConversation = {
                        isNewTaskConversationOpen = true
                    },
                    onOpenIntegrations = {
                        isIntegrationsHubOpen = true
                    }
                )
            }

            if (access.allows(SparkPlace.SCHEDULE) && isNewTaskConversationOpen) {
                com.example.ui.screens.schedule.NewTaskConversationScreen(
                    viewModel = scheduleViewModel,
                    onBackToScheduleDashboard = {
                        isNewTaskConversationOpen = false
                        isScheduleDashboardOpen = true
                    },
                    onOpenIntegrations = {
                        isNewTaskConversationOpen = false
                        isIntegrationsHubOpen = true
                    },
                    onRequestSignIn = {
                        showSidebarGuestSignInSheet = true
                    }
                )
            }

            if (isAutomationsOpen && !isApprovalCenterOpen && !isPluginMarketplaceOpen) {
                com.example.ui.screens.automations.SparkAutomationsScreen(
                    onBack = { isAutomationsOpen = false },
                    onOpenPlugins = {
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = true
                    },
                    onOpenApprovals = {
                        isApprovalCenterOpen = true
                    }
                )
            }

            if (isActivityCenterOpen && !isApprovalCenterOpen) {
                com.example.ui.screens.workspace.SparkActivityCenterScreen(
                    scheduleViewModel = scheduleViewModel,
                    onBack = { isActivityCenterOpen = false },
                    onOpenApprovals = {
                        isApprovalCenterOpen = true
                    }
                )
            }

            if (isApprovalCenterOpen) {
                com.example.ui.screens.workspace.ActionApprovalCenterScreen(
                    onBack = { isApprovalCenterOpen = false }
                )
            }

            val screensTier = com.example.ui.screens.customize.CustomizeMotionManager.resolveScreensAndMenusTier(context)
            val reduceScreenMotion = screensTier == com.example.ui.screens.customize.ResolvedMotionTier.OFF ||
                com.example.util.rememberIsReduceMotion()
            val slideAnimDuration = com.example.ui.screens.customize.CustomizeMotionSpec.panelDurationMs(screensTier)
            val sharedAxisSlidePx = with(androidx.compose.ui.platform.LocalDensity.current) { 30.dp.roundToPx() }
            val sharedAxisEnter = if (reduceScreenMotion) {
                fadeIn(animationSpec = tween(durationMillis = 90))
            } else {
                androidx.compose.animation.slideInHorizontally(
                    animationSpec = tween(durationMillis = slideAnimDuration, easing = FastOutSlowInEasing),
                    initialOffsetX = { sharedAxisSlidePx }
                ) + fadeIn(animationSpec = tween(durationMillis = slideAnimDuration))
            }
            val sharedAxisExit = if (reduceScreenMotion) {
                fadeOut(animationSpec = tween(durationMillis = 80))
            } else {
                androidx.compose.animation.slideOutHorizontally(
                    animationSpec = tween(durationMillis = slideAnimDuration, easing = FastOutSlowInEasing),
                    targetOffsetX = { sharedAxisSlidePx }
                ) + fadeOut(animationSpec = tween(durationMillis = slideAnimDuration))
            }

            AnimatedVisibility(
                visible = access.allows(SparkPlace.CUSTOMIZE) && isCustomizeHubOpen &&
                    !isInstalledPluginsScreenOpen &&
                    !isPhoneControlScreenOpen &&
                    !isSparkModesScreenOpen &&
                    !isActivityPrivacyScreenOpen &&
                    !isMemoryScreenOpen &&
                    !isPasswordsScreenOpen &&
                    !isPersonalityScreenOpen &&
                    !isLocationScreenOpen &&
                    !isContactsScreenOpen &&
                    !isPluginMarketplaceOpen &&
                    !isIntegrationsHubOpen &&
                    !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.CustomizeHubScreen(
                    pluginViewModel = pluginViewModel,
                    scheduleViewModel = scheduleViewModel,
                    isGuest = isGuest,
                    onBack = {
                        isCustomizeHubOpen = false
                    },
                    onOpenPlugins = {
                        isInstalledPluginsScreenOpen = true
                    },
                    onOpenMemory = {
                        isMemoryScreenOpen = true
                    },
                    onOpenPersonality = {
                        isPersonalityScreenOpen = true
                    },
                    onOpenModes = {
                        isSparkModesScreenOpen = true
                    },
                    onOpenEmailCalendar = {
                        pluginMarketplaceInitialId = com.example.data.plugins.PluginRegistry.ID_GMAIL_PLUGIN
                        isPluginMarketplaceOpen = true
                    },
                    onOpenContacts = {
                        isContactsScreenOpen = true
                    },
                    onOpenPasswords = {
                        isPasswordsScreenOpen = true
                    },
                    onOpenLocation = {
                        isLocationScreenOpen = true
                    },
                    onOpenPhoneControl = {
                        isPhoneControlScreenOpen = true
                    },
                    onOpenActivityPrivacy = {
                        isActivityPrivacyScreenOpen = true
                    }
                )
            }

            AnimatedVisibility(
                visible = isSparkModesScreenOpen &&
                    !isIntegrationsHubOpen &&
                    !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.SparkModesScreen(
                    onBack = {
                        isSparkModesScreenOpen = false
                    }
                )
            }

            AnimatedVisibility(
                visible = isActivityPrivacyScreenOpen &&
                    !isIntegrationsHubOpen &&
                    !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.ActivityAndPrivacyScreen(
                    onBack = {
                        isActivityPrivacyScreenOpen = false
                    }
                )
            }

            AnimatedVisibility(
                visible = access.allows(SparkPlace.PLUGINS) && isInstalledPluginsScreenOpen &&
                    !isPluginMarketplaceOpen &&
                    !isIntegrationsHubOpen &&
                    !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.InstalledPluginsScreen(
                    pluginViewModel = pluginViewModel,
                    onBack = {
                        isInstalledPluginsScreenOpen = false
                    },
                    onManagePlugin = { plugin ->
                        pluginMarketplaceInitialId = plugin.pluginId
                        isPluginMarketplaceOpen = true
                    },
                    onBrowsePlugins = {
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = true
                    }
                )
            }

            AnimatedVisibility(
                visible = isPhoneControlScreenOpen &&
                    !isActivityPrivacyScreenOpen &&
                    !isIntegrationsHubOpen &&
                    !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.PhoneControlScreen(
                    onBack = {
                        isPhoneControlScreenOpen = false
                    },
                    onOpenActivityPrivacy = {
                        isActivityPrivacyScreenOpen = true
                    }
                )
            }

            AnimatedVisibility(
                visible = isMemoryScreenOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                MemoryScreen(
                    isGuest = isGuest,
                    onBack = {
                        isMemoryScreenOpen = false
                    },
                    onRequestGoogleSignIn = {
                        showSidebarGuestSignInSheet = true
                    }
                )
            }

            AnimatedVisibility(
                visible = isPasswordsScreenOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                PasswordsScreen(
                    onBack = {
                        isPasswordsScreenOpen = false
                    }
                )
            }

            AnimatedVisibility(
                visible = isPersonalityScreenOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.PersonalityScreen(
                    isGuest = isGuest,
                    onBack = {
                        isPersonalityScreenOpen = false
                    },
                    onRequestGoogleSignIn = {
                        showSidebarGuestSignInSheet = true
                    }
                )
            }

            AnimatedVisibility(
                visible = isLocationScreenOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.LocationScreen(
                    onBack = {
                        isLocationScreenOpen = false
                    }
                )
            }

            AnimatedVisibility(
                visible = isContactsScreenOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.customize.ContactsScreen(
                    onBack = {
                        isContactsScreenOpen = false
                    }
                )
            }

            AnimatedVisibility(
                visible = access.allows(SparkPlace.PLUGINS) && isPluginMarketplaceOpen && !isIntegrationsHubOpen && !isMyToolsScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.plugins.PluginMarketplaceScreen(
                    viewModel = pluginViewModel,
                    initialPluginId = pluginMarketplaceInitialId,
                    onBack = {
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = false
                    },
                    onOpenIntegrations = {
                        isIntegrationsHubOpen = true
                    },
                    onUsePluginInChat = { pluginState ->
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = false
                        isCustomizeHubOpen = false
                        chatViewModel.selectTool(
                            SelectedTool(
                                id = "${com.example.data.plugins.PluginAgentBridge.TOOL_PREFIX_PLUGIN}${pluginState.pluginId}",
                                label = pluginState.spec.mentionHandle.ifBlank { "@${pluginState.name}" },
                                prompt = pluginState.spec.skills.firstOrNull()?.samplePrompt ?: "Use @${pluginState.name}"
                            )
                        )
                        switchToTab(MainTab.CHAT)
                    },
                    onTryPromptInChat = { pluginState, showcasePrompt ->
                        pluginMarketplaceInitialId = null
                        isPluginMarketplaceOpen = false
                        isCustomizeHubOpen = false
                        chatViewModel.selectTool(
                            SelectedTool(
                                id = "${com.example.data.plugins.PluginAgentBridge.TOOL_PREFIX_PLUGIN}${pluginState.pluginId}",
                                label = pluginState.spec.mentionHandle.ifBlank { "@${pluginState.name}" },
                                prompt = showcasePrompt
                            )
                        )
                        chatInputText = showcasePrompt
                        switchToTab(MainTab.CHAT)
                    }
                )
            }

            AnimatedVisibility(
                visible = access.allows(SparkPlace.PLUGINS) && isIntegrationsHubOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.integrations.IntegrationsHubScreen(
                    viewModel = scheduleViewModel,
                    onBack = {
                        isIntegrationsHubOpen = false
                    },
                    onRequestGoogleSignInIfNeeded = {
                        showSidebarGuestSignInSheet = true
                    }
                )
            }

            // Part 9: Automation Mission Control Overlay
            AnimatedVisibility(
                visible = isMissionControlOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.automations.AutomationMissionControlScreen(
                    onBack = { isMissionControlOpen = false },
                    onOpenAutomationsBuilder = {
                        isMissionControlOpen = false
                        isAutomationsOpen = true
                    },
                    onOpenSchedule = {
                        isMissionControlOpen = false
                        isScheduleDashboardOpen = true
                    }
                )
            }

            // Part 10: Unified Action Inbox Overlay
            AnimatedVisibility(
                visible = isActionInboxOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.automations.UnifiedActionInboxScreen(
                    onBack = { isActionInboxOpen = false },
                    onOpenApprovals = {
                        isActionInboxOpen = false
                        isApprovalCenterOpen = true
                    },
                    onOpenMissionControl = {
                        isActionInboxOpen = false
                        isMissionControlOpen = true
                    },
                    onOpenPlugins = {
                        isActionInboxOpen = false
                        isPluginMarketplaceOpen = true
                    },
                    onOpenSchedule = {
                        isActionInboxOpen = false
                        isScheduleDashboardOpen = true
                    }
                )
            }

            // Part 1: Direct Font Settings Overlay (accessible from Sidebar My Tools & Search)
            AnimatedVisibility(
                visible = isFontSettingsOverlayOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.settings.FontSettingsScreen(
                    onBack = { isFontSettingsOverlayOpen = false }
                )
            }

            // Relocated Sidebar Destination: Settings (preserves all Settings screens & Parental Controls)
            AnimatedVisibility(
                visible = isSettingsScreenOpen &&
                    !isCustomizeHubOpen &&
                    !isInstalledPluginsScreenOpen &&
                    !isActivityPrivacyScreenOpen &&
                    !isPluginMarketplaceOpen &&
                    !isIntegrationsHubOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                AccountTab(
                    isGuest = isGuest,
                    fullName = fullName,
                    firstName = firstName,
                    userEmail = userEmail,
                    photoUrl = photoUrl,
                    initialLetter = initialLetter,
                    isAccountTabActive = isSettingsScreenOpen,
                    savedQuery = settingsQuery,
                    settingsRail = if (familyState.appGateState !is ParentalAppGateState.Allowed) null else ({
                        SparkBottomNavigationBar(selectedTab, sparkTokens.isDark, true, reduceNavMotion,
                            onTabSelected = { isSettingsScreenOpen = false; switchToTab(it) },
                            pins = pins, activePlace = SparkPlace.SETTINGS,
                            onToolSelected = { if (it != SparkPlace.SETTINGS) { isSettingsScreenOpen = false; openPlace(it) } },
                            onEditTabs = { isSettingsScreenOpen = false; editFocus = it; editTabs = true })
                    }),
                    onEditTabs = { editFocus = null; editTabs = true },
                    openParentalControlsTrigger = openParentalControlsTrigger,
                    onSignInClick = {
                        showSidebarGuestSignInSheet = true
                    },
                    onSignOutClick = performSignOut,
                    onScrollDirectionChanged = {},
                    onSheetVisibilityChanged = { isOpen ->
                        isAccountSheetOpen = isOpen
                    },
                    onOpenCustomize = {
                        isCustomizeHubOpen = true
                    },
                    onOpenIntegrations = {
                        if (!ParentalControlsManager.isPluginsAllowed(context)) {
                            chatViewModel.showStatusMessage(ParentalControlsManager.PLUGINS_RESTRICTED_MESSAGE)
                        } else {
                            isInstalledPluginsScreenOpen = true
                        }
                    },
                    onOpenPlugins = {
                        if (!ParentalControlsManager.isPluginsAllowed(context)) {
                            chatViewModel.showStatusMessage(ParentalControlsManager.PLUGINS_RESTRICTED_MESSAGE)
                        } else {
                            isInstalledPluginsScreenOpen = true
                        }
                    },
                    onOpenActivityPrivacy = {
                        isActivityPrivacyScreenOpen = true
                    },
                    chatViewModel = chatViewModel,
                    onBack = { isSettingsScreenOpen = false }
                )
            }

            // Relocated Sidebar Destination: Research (preserves live web research, starters & session history)
            AnimatedVisibility(
                visible = access.allows(SparkPlace.RESEARCH) && isResearchScreenOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                SparkResearchTab(
                    sessions = sessions,
                    isActive = isResearchScreenOpen,
                    onOpenSidebar = {
                        isSidebarOpen = true
                    },
                    onStartResearch = { promptText, tool ->
                        chatInputText = ""
                        isResearchScreenOpen = false
                        sharedAppViewModel.submitPendingMessage(
                            text = promptText,
                            attachments = emptyList(),
                            webSearch = true,
                            selectedTool = tool
                        )
                        switchToTab(MainTab.CHAT)
                    },
                    onOpenSession = { sessionId ->
                        openChatWithLockGate(sessionId) {
                            isResearchScreenOpen = false
                            chatViewModel.selectSession(sessionId, context)
                            switchToTab(MainTab.CHAT)
                        }
                    },
                    onScrollDirectionChanged = {},
                    bottomNavClearanceDp = 0.dp,
                    onBack = { isResearchScreenOpen = false }
                )
            }

            // Parts 11-12: Advanced Coding AI Workspace Fullscreen Overlay (legacy deep-link fallback)
            AnimatedVisibility(
                visible = access.allows(SparkPlace.CODE) && isCodingWorkspaceOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                com.example.ui.screens.coding.CodingWorkspaceScreen(
                    onBack = { isCodingWorkspaceOpen = false },
                    initialPrompt = codingWorkspaceInitialPrompt
                )
            }

            // Sidebar My Tools: Prompt Library
            AnimatedVisibility(
                visible = isPromptLibraryOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                PromptLibraryScreen(
                    onBack = { isPromptLibraryOpen = false },
                    onUsePrompt = { promptText ->
                        isPromptLibraryOpen = false
                        chatInputText = promptText
                        switchToTab(MainTab.CHAT)
                    }
                )
            }

            // Sidebar My Tools: Saved Snippets
            AnimatedVisibility(
                visible = isSavedSnippetsOpen,
                enter = sharedAxisEnter,
                exit = sharedAxisExit
            ) {
                SavedSnippetsScreen(
                    onBack = { isSavedSnippetsOpen = false },
                    onInsertIntoChat = { snippetText ->
                        isSavedSnippetsOpen = false
                        chatInputText = snippetText
                        switchToTab(MainTab.CHAT)
                    }
                )
            }

            val securityGateAction = pendingSecurityAction
            if (securityGateAction != null) {
                SparkSecurityUnlockDialog(
                    title = pendingSecurityTitle,
                    subtitle = pendingSecuritySubtitle,
                    onAuthenticated = {
                        val action = pendingSecurityAction
                        pendingSecurityAction = null
                        action?.invoke()
                    },
                    onDismiss = { pendingSecurityAction = null }
                )
            }
            } else if (showSidebarGuestSignInSheet) {
                GuestSignInBottomSheet(
                    onDismiss = { showSidebarGuestSignInSheet = false },
                    onSignInSuccess = {
                        showSidebarGuestSignInSheet = false
                        currentUser = try {
                            Firebase.auth.currentUser
                        } catch (_: Exception) {
                            null
                        }
                        authRefreshTick++
                        chatViewModel.initializeSessionSync(context)
                    },
                    onStatusMessage = { msg ->
                        chatViewModel.showStatusMessage(msg)
                    }
                )
            }

            // Step 11: Foreground iOS-style translucent glass notification banner host (FIFO queue, never stacks)
            com.example.ui.components.InAppNotificationBannerHost(
                onOpenDeepLink = { uriString ->
                    if (!uriString.isNullOrBlank()) {
                        val parsed = runCatching { android.net.Uri.parse(uriString) }.getOrNull()
                        when {
                            uriString.startsWith("spark://family/controls") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(type = DeepLinkType.OPEN_PARENTAL_CONTROLS)
                                )
                            }
                            uriString.startsWith("spark://plugins/reconnect") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.OPEN_PLUGIN_MARKETPLACE,
                                        pluginId = parsed?.getQueryParameter("pluginId")
                                    )
                                )
                            }
                            uriString.startsWith("spark://schedule/task") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.OPEN_SCHEDULE_TASK,
                                        sessionId = parsed?.getQueryParameter("id")
                                    )
                                )
                            }
                            uriString.startsWith("spark://chat/session") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.OPEN_SESSION,
                                        sessionId = parsed?.getQueryParameter("id"),
                                        prompt = parsed?.getQueryParameter("prompt")
                                    )
                                )
                            }
                            uriString.startsWith("spark://notifications/tip") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.NEW_CHAT,
                                        prompt = parsed?.getQueryParameter("prompt")
                                    )
                                )
                            }
                            uriString.startsWith("spark://modes") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(type = DeepLinkType.OPEN_MODES)
                                )
                            }
                            uriString.startsWith("spark://projects/open") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.OPEN_PROJECTS,
                                        sessionId = parsed?.getQueryParameter("id")
                                    )
                                )
                            }
                            uriString.startsWith("spark://chat/new") -> {
                                sharedAppViewModel.postDeepLink(
                                    DeepLinkAction(
                                        type = DeepLinkType.NEW_CHAT,
                                        prompt = parsed?.getQueryParameter("prompt")
                                    )
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    )
    }
}
