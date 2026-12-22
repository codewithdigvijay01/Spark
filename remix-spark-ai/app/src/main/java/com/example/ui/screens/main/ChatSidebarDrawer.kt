package com.example.ui.screens.main

import com.example.ui.theme.accentInk
import com.example.data.navigation.SparkPlace
import com.example.ui.navigation.LocalSparkAccess
import com.example.ui.navigation.icon

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.screens.customize.sparkListEntryStagger
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import android.os.Build
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.ui.draw.blur
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.example.data.sync.SyncEngine
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.assistant.SparkBackHandler
import com.example.data.builder.BuilderProject
import com.example.data.builder.BuilderProjectStatus
import com.example.data.gemini.GeminiConstants
import com.example.data.memory.SparkMemoryEngine
import com.example.data.repository.FirestoreChatSession
import com.example.ui.components.GlassPopover
import com.example.ui.components.SparkPersonaSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.ThemeMode
import com.example.util.LiquidGlassSettings
import com.example.util.SidebarDensity
import com.example.util.SidebarFilter
import com.example.util.SidebarSort
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SidebarArea {
    CHATS,
    BUILDS
}

typealias SidebarSection = SidebarArea

data class SidebarTemplateSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    val accentColor: Color
)

val SIDEBAR_BUILD_TEMPLATES = listOf(
    SidebarTemplateSpec(
        id = "ecommerce_store",
        title = "E-commerce Store",
        subtitle = "Product catalog, cart drawer & checkout UI",
        prompt = "Build a modern luxury E-commerce storefront with interactive category filter pills, product cards, a slide-over shopping cart drawer with live total calculation, and a sleek checkout modal.",
        accentColor = Color(0xFF3B82F6)
    ),
    SidebarTemplateSpec(
        id = "task_manager",
        title = "Task Manager",
        subtitle = "Kanban board, priority tags & progress rings",
        prompt = "Build a productivity Task Manager web app with columns for To Do, In Progress, and Completed, priority badges, search filter, quick task creation, and completion analytics.",
        accentColor = Color(0xFF6D3BFF)
    ),
    SidebarTemplateSpec(
        id = "personal_portfolio",
        title = "Personal Portfolio",
        subtitle = "Interactive case studies, skills & contact form",
        prompt = "Build a designer & developer Personal Portfolio website with an animated hero section, filterable project showcase cards, interactive skill matrix, and a working contact form.",
        accentColor = Color(0xFF0EA5E9)
    ),
    SidebarTemplateSpec(
        id = "ai_dashboard",
        title = "AI Analytics Dashboard",
        subtitle = "Real-time KPI charts, activity feed & controls",
        prompt = "Build an AI SaaS Analytics Dashboard with KPI metric cards, interactive revenue and token usage charts, model latency breakdown, and a filterable customer activity table.",
        accentColor = Color(0xFF10B981)
    ),
    SidebarTemplateSpec(
        id = "landing_page",
        title = "Landing page",
        subtitle = "Hero showcase, feature grid & pricing tiers",
        prompt = "Build a high-converting SaaS Landing Page with an interactive hero product demo, bento feature grid, customer testimonials carousel, and a monthly/annual pricing toggle.",
        accentColor = Color(0xFFF59E0B)
    ),
    SidebarTemplateSpec(
        id = "blog_platform",
        title = "Blog",
        subtitle = "Editorial layout, reading time & topic tags",
        prompt = "Build a modern editorial Blog platform with featured article hero, category filter tabs, reading progress bar, interactive bookmarking, and clean typography.",
        accentColor = Color(0xFFEC4899)
    )
)

private data class ChatDateGroup(
    val key: String,
    val label: String,
    val sessions: List<FirestoreChatSession>
)

// Unified iOS-inspired minimal sidebar tokens
private val LightMainBg = Color(0xFFFFFFFF)
private val LightPrimaryText = Color(0xFF111111)
private val LightSecondaryText = Color(0xFF8E8E93)
private val LightSeparator = Color(0xFFE8E8ED)
private val LightActiveSurface = Color(0xFFF5F5F7)
private val RefinedBlue = Color(0xFF2563EB)

@Composable
private fun rememberLiveConnectivityState(context: Context): Boolean {
    var isConnected by remember {
        mutableStateOf(checkInitialConnectivity(context))
    }
    DisposableEffect(context) {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            onDispose { }
        } else {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    isConnected = true
                }

                override fun onLost(network: Network) {
                    isConnected = checkInitialConnectivity(appCtx)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    isConnected = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            try {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                }
            }
        }
    }
    return isConnected
}

private fun checkInitialConnectivity(context: Context): Boolean {
    return try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }
}

/**
 * Minimal, iOS-inspired production sidebar (`ChatSidebarDrawer`).
 * Features a clean text-first hierarchy:
 * 1. Top Header ("Spark AI" on left, Search & Close icons on right)
 * 2. Expandable Search Bar (when Search icon is tapped)
 * 3. Explore Navigation Row
 * 4. Subtle Divider + Recent Chats History (with date grouping, pin, rename, share, export, delete)
 * 5. Fixed Bottom Footer ([Account Profile] on LEFT, [+ New Chat] on RIGHT)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatSidebarDrawer(
    isOpen: Boolean,
    sessions: List<FirestoreChatSession>,
    currentSessionId: String?,
    pinnedSessionIds: Set<String>,
    pendingUndoSession: FirestoreChatSession?,
    isGuest: Boolean = false,
    userDisplayName: String = "Guest",
    userEmail: String = "",
    userPhotoUrl: String? = null,
    userInitial: String = "S",
    onClose: () -> Unit,
    onOpen: () -> Unit = {},
    onOpenProgressChanged: ((Float) -> Unit)? = null,
    motion: SparkDrawerMotion = remember { SparkDrawerMotion(isOpen) },
    onNewChatClick: () -> Unit = {},
    onSelectSession: (String) -> Unit = {},
    onDeleteSession: (String) -> Unit = {},
    onUndoDelete: () -> Unit = {},
    onTogglePinSession: (String) -> Unit = {},
    onRenameSession: (String, String) -> Unit = { _, _ -> },
    onLazyRegenerateTitle: (FirestoreChatSession) -> Unit = {},
    onExportSession: (String) -> Unit = {},
    onShareSession: (String) -> Unit = {},
    onSignInClick: () -> Unit = {},
    onNavigateHome: () -> Unit = {},
    onNavigateSchedule: () -> Unit = {},
    onNavigatePlugins: () -> Unit = {},
    onNavigateAutomations: () -> Unit = {},
    onNavigateActivityCenter: () -> Unit = {},
    onNavigateApprovals: () -> Unit = {},
    pendingApprovalCount: Int = 0,
    onNavigateCustomize: () -> Unit = {},
    onNavigateMyTools: () -> Unit = {},
    onNavigateImagine: () -> Unit = {},
    onNavigateIntegrations: () -> Unit = {},
    onNavigateAccount: () -> Unit = {},
    initialArea: SidebarArea = SidebarArea.CHATS,
    isLightTheme: Boolean = true,
    builderProjects: List<BuilderProject> = emptyList(),
    currentProjectId: String? = null,
    pinnedBuildIds: Set<String> = emptySet(),
    isGenerating: Boolean = false,
    hasPendingWrites: Boolean = false,
    onNewBuildClick: () -> Unit = {},
    onSelectBuild: (String) -> Unit = {},
    onTogglePinBuild: (String) -> Unit = {},
    onRenameBuild: (String, String) -> Unit = { _, _ -> },
    onDuplicateBuild: (String) -> Unit = {},
    onDeleteBuild: (String) -> Unit = {},
    onSelectTemplate: (String, String) -> Unit = { _, _ -> },
    messageSearchMatches: Map<String, MessageSearchMatch> = emptyMap(),
    onSearchQueryChanged: (String) -> Unit = {},
    onSelectMatchedMessage: (String, String) -> Unit = { sessionId, _ -> onSelectSession(sessionId) },
    activePersonaId: String = SparkMemoryEngine.defaultPersonaId.value,
    onStartNewChatWithPersona: (String) -> Unit = { _ -> onNewChatClick() },
    lockedSessionIds: Set<String> = emptySet(),
    onToggleLockSession: (String) -> Unit = {},
    onNavigateProjects: () -> Unit = onNavigateMyTools,
    onSelectProject: (String) -> Unit = { _ -> onNavigateProjects() },
    onNavigateMissionControl: () -> Unit = onNavigateAutomations,
    onNavigateActionInbox: () -> Unit = onNavigateApprovals,
    onNavigatePromptLibrary: () -> Unit = onNavigateHome,
    onNavigateSavedSnippets: () -> Unit = onNavigateHome,
    onOpenFontSettings: () -> Unit = onNavigateAccount,
    onOpenSettingsSearchEntry: (com.example.ui.screens.settings.SettingsSearchEntry) -> Unit = { _ -> onNavigateAccount() },
    onNavigateResearch: () -> Unit = {},
    onNavigateSettings: () -> Unit = onNavigateAccount,
    onOpenPlace: ((SparkPlace) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        UiPrefs.init(context)
    }
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val sidebarPrefs = uiPrefs.sidebarPrefs
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val isReduceMotion = uiPrefs.reduceMotion ||
        LiquidGlassSettings.isSystemReduceMotion(context) ||
        LiquidGlassSettings.isSystemBatterySaver(context)

    // Sidebar width: 82% of mobile screen width, max 400dp on larger screens
    val screenWidthDp = configuration.screenWidthDp.dp
    val drawerWidthDp = (screenWidthDp * .86f).coerceIn(272.dp, 410.dp)
    val drawerWidthPx = with(density) { drawerWidthDp.toPx().coerceAtLeast(1f) }

    val openProgress = motion.slide
    var isDraggingEdgeOrPanel by remember { mutableStateOf(false) }
    var drawerAnimJob by remember { mutableStateOf<Job?>(null) }
    var showAllChatsScreen by remember { mutableStateOf(false) }

    var predictiveBackProgress by motion.back

    val animateDrawerTo: (Float, Float) -> Unit = { target, initialVelocity ->
        drawerAnimJob?.cancel()
        drawerAnimJob = scope.launch {
            if (isReduceMotion) {
                openProgress.snapTo(target)
            } else {
                openProgress.animateTo(
                    targetValue = target,
                    initialVelocity = initialVelocity,
                    animationSpec = tween(
                        durationMillis = com.example.ui.components.SparkChatMotion.DRAWER_SETTLE_MS,
                        easing = if (target > 0.5f) {
                            com.example.ui.components.SparkChatMotion.EmphasizedDecelerate
                        } else {
                            com.example.ui.components.SparkChatMotion.StandardEasing
                        }
                    )
                )
            }
            if (target <= 0.01f) {
                openProgress.snapTo(0f)
            }
            isDraggingEdgeOrPanel = false
        }
    }

    val dismissSidebarCompletely: (Float) -> Unit = { initialVelocity ->
        isDraggingEdgeOrPanel = false
        predictiveBackProgress = 0f
        focusManager.clearFocus()
        showAllChatsScreen = false
        onClose()
        animateDrawerTo(0f, initialVelocity)
    }

    LaunchedEffect(isOpen) {
        if (!isOpen) {
            focusManager.clearFocus()
            showAllChatsScreen = false
            isDraggingEdgeOrPanel = false
            predictiveBackProgress = 0f
            animateDrawerTo(0f, 0f)
        } else if (!isDraggingEdgeOrPanel) {
            animateDrawerTo(1f, 0f)
        }
    }

    // Only changes to hit-testing and visibility should invalidate the contents.
    // Offsets, scrim opacity and the menu glyph read this same animation at draw time.
    // The separate Builder host still owns its root transform.
    val progressCallback by rememberUpdatedState(onOpenProgressChanged)
    if (onOpenProgressChanged != null) {
        LaunchedEffect(motion) {
            androidx.compose.runtime.snapshotFlow { motion.fraction() }.collect { progressCallback?.invoke(it) }
        }
    }
    val present by remember(motion) { derivedStateOf { motion.fraction() > 0.005f } }
    val handlesBack by remember(motion) { derivedStateOf { motion.slide.value > 0.01f } }

    com.example.ui.components.SparkPredictiveBackProgressHandler(
        enabled = showAllChatsScreen || isOpen || handlesBack,
        onProgressChanged = { p ->
            if (!showAllChatsScreen) {
                predictiveBackProgress = p
            }
        },
        onBackCommitted = {
            if (showAllChatsScreen) {
                showAllChatsScreen = false
            } else {
                dismissSidebarCompletely(0f)
            }
        }
    )

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Left-edge interactive swipe-to-open gesture detector:
    // 1. Starts BELOW the top toolbar (statusBarTop + 66.dp) so it NEVER covers or steals taps from the top-left Hamburger Circle Button!
    // 2. Stays in composition during the entire drag (`!isOpen || isDraggingEdgeOrPanel`) so the sidebar tracks the finger 1:1 (partial slide = partial open, < 44% snaps back to 0f, >= 44% snaps open to 1f).
    val zoneHeightPx = with(density) { 520.dp.toPx() }
    val zoneWidthPx = with(density) { 26.dp.toPx() }
    if (!isOpen || isDraggingEdgeOrPanel) {
        Box(
            modifier = Modifier
                .padding(top = statusBarTop + 66.dp, bottom = navBarBottom + 72.dp)
                .fillMaxHeight()
                .width(26.dp)
                .zIndex(99f)
                .systemGestureExclusion {
                    Rect(0f, 0f, zoneWidthPx, zoneHeightPx)
                }
                .pointerInput(drawerWidthPx, isReduceMotion, isOpen) {
                    val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            drawerAnimJob?.cancel()
                            isDraggingEdgeOrPanel = true
                            velocityTracker.resetTracking()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val next = (openProgress.value + (dragAmount / drawerWidthPx)).coerceIn(0f, 1f)
                            scope.launch {
                                openProgress.snapTo(next)
                            }
                        },
                        onDragEnd = {
                            val velPxPerSec = velocityTracker.calculateVelocity().x
                            val velDpPerSec = velPxPerSec / density.density
                            val normalizedVel = (velPxPerSec / drawerWidthPx).coerceIn(-6f, 6f)
                            val shouldOpen = com.example.ui.components.SparkDrawerGesturePolicy.shouldCompleteOpen(
                                currentProgress = openProgress.value,
                                velocityDpPerSec = velDpPerSec
                            )
                            if (shouldOpen) {
                                onOpen()
                                animateDrawerTo(1f, normalizedVel.coerceAtLeast(0f))
                            } else {
                                dismissSidebarCompletely(normalizedVel.coerceAtMost(0f))
                            }
                        },
                        onDragCancel = {
                            val shouldOpen = com.example.ui.components.SparkDrawerGesturePolicy.shouldCompleteOpen(
                                currentProgress = openProgress.value,
                                velocityDpPerSec = 0f
                            )
                            if (shouldOpen) {
                                onOpen()
                                animateDrawerTo(1f, 0f)
                            } else {
                                dismissSidebarCompletely(0f)
                            }
                        }
                    )
                }
        )
    }

    if (!isOpen && !present && !isDraggingEdgeOrPanel) {
        return
    }

    // Search state controlled from the top header Search icon
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var allChatsSearchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isOpen) {
        if (!isOpen) {
            isSearchExpanded = false
            searchQuery = ""
            allChatsSearchQuery = ""
        }
    }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            delay(80L)
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        } else {
            focusManager.clearFocus()
        }
    }

    // Context Menu Popover and Rename Dialog states
    var contextMenuSession by remember { mutableStateOf<FirestoreChatSession?>(null) }
    var contextMenuAnchorBounds by remember { mutableStateOf<IntRect?>(null) }

    var sessionToRename by remember { mutableStateOf<FirestoreChatSession?>(null) }
    var renameText by remember { mutableStateOf("") }

    var buildToRename by remember { mutableStateOf<BuilderProject?>(null) }
    var renameBuildText by remember { mutableStateOf("") }
    var showNewChatPersonaSheet by remember { mutableStateOf(false) }

    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }
    var templatesExpanded by remember { mutableStateOf(true) }

    val remoteHistory by SyncEngine.historyPage.collectAsState()
    var maxLoadedCount by remember { mutableIntStateOf(50) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            maxLoadedCount = 50
        }
    }

    // Sidebar 2.0 real data feeds: Automations live state, Projects, and Action Inbox count
    LaunchedEffect(context, isOpen) {
        if (isOpen) {
            com.example.data.automations.SparkAutomationsEngine.ensureInitialized(context)
            com.example.data.workspace.ActionApprovalManager.ensureInitialized(context)
        }
    }
    val sidebarAutomations by com.example.data.automations.SparkAutomationsEngine.automations.collectAsState()
    val sidebarRunningAutoIds by com.example.data.automations.SparkAutomationsEngine.runningAutomationIds.collectAsState()
    val sidebarLiveExecutions by com.example.data.automations.SparkAutomationsEngine.liveExecutions.collectAsState()
    val sidebarAutoRunHistory by com.example.data.automations.SparkAutomationsEngine.runHistory.collectAsState()
    val sidebarApprovals by com.example.data.workspace.ActionApprovalManager.approvals.collectAsState()
    val sidebarActiveProjects by remember(context) {
        com.example.data.projects.ProjectsWorkspaceEngine.observeActiveProjects(context)
    }.collectAsState(initial = emptyList())

    val automationSummary = remember(sidebarAutomations, sidebarRunningAutoIds, sidebarApprovals) {
        com.example.data.automations.SparkAutomationsEngine.buildSidebarSummary(
            automations = sidebarAutomations,
            runningIds = sidebarRunningAutoIds,
            pendingApprovals = sidebarApprovals
        )
    }

    val actionInboxAttentionCount = remember(sidebarApprovals, sidebarAutoRunHistory) {
        val pendingApr = sidebarApprovals.count {
            it.status == com.example.data.workspace.ApprovalDecisionStatus.PENDING
        }
        val failedOrReconnect = sidebarAutoRunHistory
            .filter {
                !it.dismissedFromInbox && (
                    it.status == com.example.data.automations.AutomationRunStatus.FAILED ||
                        it.status == com.example.data.automations.AutomationRunStatus.RECONNECT_REQUIRED
                    )
            }
            .map { it.automationId }
            .distinct()
            .size
        pendingApr + failedOrReconnect
    }

    var isAutomationsLiveExpanded by remember { mutableStateOf(false) }
    var isMyToolsExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(sidebarLiveExecutions.isNotEmpty()) {
        if (sidebarLiveExecutions.isNotEmpty()) {
            isAutomationsLiveExpanded = true
        }
    }

    val activeQuery = if (showAllChatsScreen) allChatsSearchQuery.trim() else searchQuery.trim()
    val trimmedQuery = activeQuery
    LaunchedEffect(trimmedQuery) {
        onSearchQueryChanged(trimmedQuery)
    }

    val policy = LocalSparkAccess.current
    val extraScreens = remember(policy, trimmedQuery, onOpenPlace != null) {
        if (onOpenPlace == null) emptyList() else listOf(SparkPlace.CHAT, SparkPlace.CODE, SparkPlace.HUB).filter {
            policy.allows(it) && (trimmedQuery.isBlank() || it.label.contains(trimmedQuery, true) || it.detail.contains(trimmedQuery, true))
        }
    }
    val availableTools = remember(policy) {
        SidebarMyTool.entries.filter {
            when (it) {
                SidebarMyTool.IMAGINE -> policy.allows(SparkPlace.IMAGES)
                SidebarMyTool.CUSTOMIZE -> policy.allows(SparkPlace.CUSTOMIZE)
                SidebarMyTool.INTEGRATIONS -> policy.allows(SparkPlace.PLUGINS)
                else -> true
            }
        }
    }
    val unifiedSearchResults = remember(trimmedQuery, sessions, sidebarActiveProjects, policy) {
        SidebarSearchEngine.search(
            query = trimmedQuery,
            sessions = sessions,
            projects = if (policy.allows(SparkPlace.PROJECTS)) sidebarActiveProjects else emptyList()
        ).let { found ->
            found.copy(
                features = found.features.filter { SparkPlace.parse(it.id)?.let(policy::allows) != false },
                tools = found.tools.filter { it in availableTools }
            )
        }
    }

    var spaceSearchHits by remember { mutableStateOf<List<com.example.data.space.SpaceSearchHit>>(emptyList()) }
    LaunchedEffect(trimmedQuery, uiPrefs.spaceSearchEnabled, isOpen) {
        if (!isOpen || !uiPrefs.spaceSearchEnabled || trimmedQuery.length < 2) {
            spaceSearchHits = emptyList()
        } else {
            delay(140L)
            val uid = try {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
            } catch (_: Exception) {
                null
            } ?: "local_spark_user"
            spaceSearchHits = com.example.data.space.SpaceSearchEngine.searchSpace(
                context = context,
                uid = uid,
                query = trimmedQuery,
                limit = 10
            )
        }
    }

    val filteredAndSortedSessions = remember(
        sessions,
        pinnedSessionIds,
        trimmedQuery,
        messageSearchMatches,
        sidebarPrefs.filter,
        sidebarPrefs.sort
    ) {
        val afterFilter = sessions.filter { session ->
            val matchesFilter = when (sidebarPrefs.filter) {
                SidebarFilter.ALL -> true
                SidebarFilter.PINNED -> pinnedSessionIds.contains(session.id)
                SidebarFilter.WEB_SEARCH -> session.usedWeb || session.selectedToolId == GeminiConstants.TOOL_ID_TRUTH_CHECK
                SidebarFilter.QUICK -> session.source.equals("quick", ignoreCase = true) ||
                    session.title.startsWith("Quick:", ignoreCase = true)
            }
            if (!matchesFilter) return@filter false
            if (trimmedQuery.isEmpty()) return@filter true
            val cleanPrev = GeminiConstants.stripMarkdownForPreview(session.lastMessagePreview, 120)
            session.title.contains(trimmedQuery, ignoreCase = true) ||
                cleanPrev.contains(trimmedQuery, ignoreCase = true) ||
                messageSearchMatches.containsKey(session.id)
        }

        when (sidebarPrefs.sort) {
            SidebarSort.RECENT -> afterFilter.sortedByDescending {
                (it.updatedAt ?: it.createdAt)?.toDate()?.time ?: 0L
            }
            SidebarSort.PINNED_FIRST -> afterFilter.sortedWith(
                compareByDescending<FirestoreChatSession> { pinnedSessionIds.contains(it.id) }
                    .thenByDescending { (it.updatedAt ?: it.createdAt)?.toDate()?.time ?: 0L }
            )
            SidebarSort.A_TO_Z -> afterFilter.sortedBy {
                cleanDisplayTitle(it.title).lowercase(Locale.getDefault())
            }
        }
    }

    val topSixSessions = remember(filteredAndSortedSessions) {
        filteredAndSortedSessions.take(6)
    }

    val paginatedSessions = remember(filteredAndSortedSessions, maxLoadedCount) {
        filteredAndSortedSessions.take(maxLoadedCount)
    }

    val dateGroups = remember(paginatedSessions, pinnedSessionIds, sidebarPrefs.sort) {
        buildChatDateGroups(
            sessions = paginatedSessions,
            pinnedIds = pinnedSessionIds,
            sort = sidebarPrefs.sort
        )
    }

    val filteredBuilds = remember(builderProjects, pinnedBuildIds, trimmedQuery) {
        val base = if (trimmedQuery.isEmpty()) {
            builderProjects
        } else {
            builderProjects.filter {
                it.title.contains(trimmedQuery, ignoreCase = true) ||
                    it.stack.chipLabel.contains(trimmedQuery, ignoreCase = true)
            }
        }
        base.sortedWith(
            compareByDescending<BuilderProject> { pinnedBuildIds.contains(it.id) }
                .thenByDescending { it.updatedAt }
        )
    }

    // Subtle background dimming proportional to openProgress (0 -> ~0.18 per Phase 1.6)


    // 28dp right corners per Step 4 spec
    val drawerShape = RoundedCornerShape(
        topStart = 0.dp,
        bottomStart = 0.dp,
        topEnd = 28.dp,
        bottomEnd = 28.dp
    )
    val panelSurfaceColor = com.example.ui.theme.LocalSparkTokens.current.iosBackground
    val separatorColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E5EA)

    var crossedDismissThresholdHaptic by remember { mutableStateOf(false) }

    val panelDragState = rememberDraggableState { deltaPx ->
        val next = (openProgress.value + (deltaPx / drawerWidthPx)).coerceIn(0f, 1f)
        val draggedClosed = 1f - next
        if (draggedClosed > com.example.ui.components.SparkDrawerGesturePolicy.CLOSE_DISTANCE_FRACTION && !crossedDismissThresholdHaptic) {
            crossedDismissThresholdHaptic = true
            SparkHaptics.tick(context)
        } else if (draggedClosed <= com.example.ui.components.SparkDrawerGesturePolicy.CLOSE_DISTANCE_FRACTION && crossedDismissThresholdHaptic) {
            crossedDismissThresholdHaptic = false
        }
        scope.launch {
            openProgress.snapTo(next)
        }
    }

    val handleSidebarDragStopped: (Float) -> Unit = { velocityPxPerSec ->
        crossedDismissThresholdHaptic = false
        val velocityDpPerSec = velocityPxPerSec / density.density
        val shouldDismiss = com.example.ui.components.SparkDrawerGesturePolicy.shouldCompleteClose(
            currentProgress = openProgress.value,
            velocityDpPerSec = velocityDpPerSec
        )
        val normalizedVelocity = (velocityPxPerSec / drawerWidthPx).coerceIn(-6f, 6f)
        if (shouldDismiss) {
            dismissSidebarCompletely(normalizedVelocity.coerceAtMost(0f))
        } else {
            onOpen()
            animateDrawerTo(1f, normalizedVelocity.coerceAtLeast(0f))
        }
    }

    val isBuildsMode = initialArea == SidebarArea.BUILDS

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
    ) {
        // Scrim behind the panel (tap or horizontal drag dismisses completely off-screen)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = com.example.ui.components.SparkDrawerGesturePolicy.SCRIM_MAX_ALPHA * motion.fraction()
                    drawRect(Color.Black.copy(alpha = alpha.coerceIn(0f, 0.22f)))
                }
                .draggable(
                    state = panelDragState,
                    orientation = Orientation.Horizontal,
                    onDragStarted = {
                        drawerAnimJob?.cancel()
                        isDraggingEdgeOrPanel = true
                        crossedDismissThresholdHaptic = false
                    },
                    onDragStopped = { velocity -> handleSidebarDragStopped(velocity) }
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissSidebarCompletely(0f) }
                )
                .testTag("sidebar_scrim")
        )

        // GPU-accelerated navigation drawer panel (zero per-frame blur lag, zero partial stuck state)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidthDp)
                .graphicsLayer {
                    translationX = -drawerWidthPx * (1f - motion.fraction())
                }
                .draggable(
                    state = panelDragState,
                    orientation = Orientation.Horizontal,
                    onDragStarted = {
                        drawerAnimJob?.cancel()
                        isDraggingEdgeOrPanel = true
                        crossedDismissThresholdHaptic = false
                    },
                    onDragStopped = { velocity -> handleSidebarDragStopped(velocity) }
                )
                .shadow(
                    elevation = 16.dp,
                    shape = drawerShape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.12f)
                )
                .clip(drawerShape)
                .background(panelSurfaceColor, drawerShape)
                .border(
                    width = 0.75.dp,
                    color = separatorColor,
                    shape = drawerShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { focusManager.clearFocus() }
                )
                .testTag("chat_sidebar_drawer")
        ) {
            val sparkTypography = com.example.ui.theme.LocalSparkTypography.current
            val primaryText = if (isDark) Color(0xFFF3F4F6) else Color(0xFF14151A)
            val secondaryText = if (isDark) Color(0xFF8E909A) else Color(0xFF6B6F7A)
            val accentColor = com.example.ui.theme.LocalSparkAccent.current.fillColor(isDark)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = (statusBarTop + 6.dp).coerceAtLeast(14.dp))
                ) {
                    // =========================================================================
                    // 1. TOP HEADER: Search Capsule + Accessible Close Button
                    // =========================================================================
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SidebarV2SearchCapsuleHeader(
                                query = searchQuery,
                                isDark = isDark,
                                focusRequester = searchFocusRequester,
                                onQueryChange = { searchQuery = it },
                                onClear = {
                                    SparkHaptics.tick(context)
                                    searchQuery = ""
                                    focusManager.clearFocus()
                                }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    dismissSidebarCompletely(0f)
                                }
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Close navigation menu"
                                }
                                .testTag("sidebar_close_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // =========================================================================
                    // 2. ONE NATURAL VERTICAL SCROLL AREA (Part 5):
                    //    Main Features + Collapsible My Tools + Recent Chats scroll together
                    // =========================================================================
                    if (isBuildsMode) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = 86.dp)
                        ) {
                            BuildsHistoryPage(
                                builds = filteredBuilds,
                                pinnedBuildIds = pinnedBuildIds,
                                currentBuildId = currentProjectId,
                                densityMode = sidebarPrefs.density,
                                showPreviews = sidebarPrefs.showPreviews,
                                templatesExpanded = templatesExpanded,
                                isDark = isDark,
                                reduceMotion = isReduceMotion,
                                onToggleTemplatesExpanded = {
                                    SparkHaptics.tick(context)
                                    templatesExpanded = !templatesExpanded
                                },
                                onSelectBuild = { buildId ->
                                    SparkHaptics.tick(context)
                                    onSelectBuild(buildId)
                                    onClose()
                                },
                                onStartTemplateBuild = { title, prompt ->
                                    SparkHaptics.contextClick(view, context)
                                    onSelectTemplate(title, prompt)
                                    onClose()
                                },
                                onTogglePinBuild = { buildId ->
                                    SparkHaptics.contextClick(view, context)
                                    onTogglePinBuild(buildId)
                                },
                                onRenameBuildRequest = { build ->
                                    buildToRename = build
                                    renameBuildText = build.title
                                },
                                onDeleteBuild = { buildId ->
                                    SparkHaptics.warning(context)
                                    onDeleteBuild(buildId)
                                }
                            )
                        }
                    } else {
                        val mainScrollState = rememberLazyListState()
                        LazyColumn(
                            state = mainScrollState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("sidebar_v2_unified_scroll_list"),
                            contentPadding = PaddingValues(
                                top = 6.dp,
                                bottom = (navBarBottom + 108.dp).coerceAtLeast(116.dp)
                            )
                        ) {
                            items(extraScreens, key = { "screen_" + it.id }) { place ->
                                SidebarV2NavRow(
                                    title = place.label, icon = place.icon, isDark = isDark,
                                    testTagName = "sidebar_nav_" + place.id,
                                    onClick = {
                                        SparkHaptics.tick(context)
                                        dismissSidebarCompletely(0f)
                                        onOpenPlace?.invoke(place)
                                    }
                                )
                            }
                            if (trimmedQuery.isNotEmpty()) {
                                // Unified Search Results across Features, Tools, Projects, Settings, Conversations
                                if (unifiedSearchResults.features.isNotEmpty()) {
                                    item(key = "sr_hdr_features") {
                                        Text(
                                            text = "FEATURES",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(unifiedSearchResults.features, key = { "sr_f_${it.id}" }) { feat ->
                                        SidebarV2NavRow(
                                            title = feat.label,
                                            icon = feat.icon,
                                            isDark = isDark,
                                            testTagName = "sidebar_search_feature_${feat.id}",
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onClose()
                                                when (feat) {
                                                    SidebarMainFeature.SCHEDULE -> onNavigateSchedule()
                                                    SidebarMainFeature.PROJECTS -> onNavigateProjects()
                                                    SidebarMainFeature.PLUGINS -> onNavigatePlugins()
                                                    SidebarMainFeature.AUTOMATIONS -> onNavigateAutomations()
                                                    SidebarMainFeature.ACTIVITY_CENTER -> onNavigateActivityCenter()
                                                }
                                            }
                                        )
                                    }
                                }

                                if (unifiedSearchResults.tools.isNotEmpty()) {
                                    item(key = "sr_hdr_tools") {
                                        Text(
                                            text = "MY TOOLS",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(unifiedSearchResults.tools, key = { "sr_t_${it.id}" }) { tool ->
                                        SidebarV2NavRow(
                                            title = tool.label,
                                            icon = tool.icon,
                                            isDark = isDark,
                                            compact = true,
                                            testTagName = "sidebar_search_tool_${tool.id}",
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onClose()
                                                when (tool) {
                                                    SidebarMyTool.ACTION_INBOX -> onNavigateActionInbox()
                                                    SidebarMyTool.APPROVALS -> onNavigateApprovals()
                                                    SidebarMyTool.CUSTOMIZE -> onNavigateCustomize()
                                                    SidebarMyTool.IMAGINE -> onNavigateImagine()
                                                    SidebarMyTool.PROMPT_LIBRARY -> onNavigatePromptLibrary()
                                                    SidebarMyTool.SAVED_SNIPPETS -> onNavigateSavedSnippets()
                                                    SidebarMyTool.FONT_TYPOGRAPHY -> onOpenFontSettings()
                                                    SidebarMyTool.INTEGRATIONS -> onNavigateIntegrations()
                                                }
                                            }
                                        )
                                    }
                                }

                                if (unifiedSearchResults.projects.isNotEmpty()) {
                                    item(key = "sr_hdr_projects") {
                                        Text(
                                            text = "PROJECTS",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(unifiedSearchResults.projects, key = { "sr_p_${it.id}" }) { proj ->
                                        SidebarV2NavRow(
                                            title = proj.name,
                                            icon = Icons.Outlined.FolderOpen,
                                            isDark = isDark,
                                            badgeText = if (proj.chatCount > 0) "${proj.chatCount}" else null,
                                            compact = true,
                                            testTagName = "sidebar_search_project_${proj.id}",
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onClose()
                                                onSelectProject(proj.id)
                                            }
                                        )
                                    }
                                }

                                if (unifiedSearchResults.settings.isNotEmpty()) {
                                    item(key = "sr_hdr_settings") {
                                        Text(
                                            text = "SETTINGS",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(unifiedSearchResults.settings, key = { "sr_s_${it.id}" }) { entry ->
                                        SidebarV2NavRow(
                                            title = entry.title,
                                            icon = Icons.Outlined.Settings,
                                            isDark = isDark,
                                            badgeText = entry.sectionLabel,
                                            compact = true,
                                            testTagName = "sidebar_search_setting_${entry.id}",
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onClose()
                                                onOpenSettingsSearchEntry(entry)
                                            }
                                        )
                                    }
                                }

                                if (filteredAndSortedSessions.isNotEmpty()) {
                                    item(key = "sr_hdr_chats") {
                                        Text(
                                            text = "CONVERSATIONS",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(filteredAndSortedSessions.take(15), key = { "sr_c_${it.id}" }) { session ->
                                        SidebarV2RecentChatRow(
                                            session = session,
                                            isActive = session.id == currentSessionId,
                                            isPinned = session.id in pinnedSessionIds,
                                            isLocked = session.id in lockedSessionIds,
                                            isDark = isDark,
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                val match = messageSearchMatches[session.id]
                                                if (match != null) {
                                                    onSelectMatchedMessage(session.id, match.messageId)
                                                } else {
                                                    onSelectSession(session.id)
                                                }
                                                onClose()
                                            },
                                            onLongPress = { bounds ->
                                                SparkHaptics.contextClick(view, context)
                                                contextMenuAnchorBounds = bounds
                                                contextMenuSession = session
                                            }
                                        )
                                    }
                                }

                                if (filteredAndSortedSessions.size > 15) {
                                    item(key = "all_search_matches") {
                                        androidx.compose.material3.TextButton(onClick = {
                                            allChatsSearchQuery = trimmedQuery
                                            showAllChatsScreen = true
                                        }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Show all matching chats", color = accentColor)
                                        }
                                    }
                                }
                                if (!isGuest && (remoteHistory.more || remoteHistory.issue != null)) {
                                    item(key = "older_search") { OlderConversations() }
                                }

                                if (extraScreens.isEmpty() && unifiedSearchResults.isEmpty && filteredAndSortedSessions.isEmpty()) {
                                    item(key = "sr_empty") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 28.dp)
                                                .testTag("sidebar_search_empty_state"),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "No results for \"$trimmedQuery\"",
                                                style = sparkTypography.uiBody,
                                                fontWeight = FontWeight.Medium,
                                                color = primaryText
                                            )
                                            Text(
                                                text = "Try searching chats, projects, tools, or settings.",
                                                style = sparkTypography.uiSecondary,
                                                color = secondaryText
                                            )
                                        }
                                    }
                                }
                            } else {
                                // =========================================================================
                                if (policy.allows(SparkPlace.RESEARCH)) item(key = "mf_research") {
                                    SidebarV2NavRow(
                                        title = "Research",
                                        icon = Icons.Outlined.Public,
                                        isDark = isDark,
                                        testTagName = "sidebar_nav_research",
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateResearch()
                                        }
                                    )
                                }

                                item(key = "mf_settings") {
                                    SidebarV2NavRow(
                                        title = "Settings",
                                        icon = Icons.Outlined.Settings,
                                        isDark = isDark,
                                        testTagName = "sidebar_nav_settings",
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateSettings()
                                        }
                                    )
                                }

                                if (policy.allows(SparkPlace.PROJECTS)) item(key = "mf_projects") {
                                    SidebarV2NavRow(
                                        title = SidebarMainFeature.PROJECTS.label,
                                        icon = SidebarMainFeature.PROJECTS.icon,
                                        isDark = isDark,
                                        badgeText = if (sidebarActiveProjects.isNotEmpty()) "${sidebarActiveProjects.size}" else null,
                                        testTagName = SidebarMainFeature.PROJECTS.testTag,
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateProjects()
                                        }
                                    )
                                }

                                item(key = "divider_before_tools") {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                        thickness = 0.65.dp,
                                        color = separatorColor
                                    )
                                }

                                item(key = "my_tools_header") {
                                    SidebarV2MyToolsHeader(
                                        isDark = isDark,
                                        expanded = isMyToolsExpanded,
                                        badgeCount = actionInboxAttentionCount,
                                        onToggle = {
                                            SparkHaptics.tick(context)
                                            isMyToolsExpanded = !isMyToolsExpanded
                                        }
                                    )
                                }

                                if (isMyToolsExpanded) {
                                if (policy.allows(SparkPlace.SHARE) && onOpenPlace != null) item("share_card") {
                                    SidebarV2NavRow(title = "Share card", icon = SparkPlace.SHARE.icon, isDark = isDark,
                                        testTagName = "sidebar_share_card",
                                        onClick = { dismissSidebarCompletely(0f); onOpenPlace(SparkPlace.SHARE) })
                                }
                                if (policy.allows(SparkPlace.SCHEDULE)) item(key = "mf_schedule") {
                                    SidebarV2NavRow(
                                        title = SidebarMainFeature.SCHEDULE.label,
                                        icon = SidebarMainFeature.SCHEDULE.icon,
                                        isDark = isDark,
                                        testTagName = SidebarMainFeature.SCHEDULE.testTag,
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateSchedule()
                                        }
                                    )
                                }

                                if (policy.allows(SparkPlace.PLUGINS)) item(key = "mf_plugins") {
                                    SidebarV2NavRow(
                                        title = SidebarMainFeature.PLUGINS.label,
                                        icon = SidebarMainFeature.PLUGINS.icon,
                                        isDark = isDark,
                                        testTagName = SidebarMainFeature.PLUGINS.testTag,
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigatePlugins()
                                        }
                                    )
                                }

                                item(key = "mf_automations_live") {
                                    SidebarV2AutomationsLiveRow(
                                        isDark = isDark,
                                        summary = automationSummary,
                                        automations = sidebarAutomations,
                                        liveExecutions = sidebarLiveExecutions,
                                        expanded = isAutomationsLiveExpanded,
                                        onToggleExpand = {
                                            SparkHaptics.tick(context)
                                            isAutomationsLiveExpanded = !isAutomationsLiveExpanded
                                        },
                                        onOpenAutomations = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateAutomations()
                                        },
                                        onOpenMissionControl = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateMissionControl()
                                        },
                                        onPauseAutomation = { autoId ->
                                            SparkHaptics.tick(context)
                                            scope.launch {
                                                com.example.data.automations.SparkAutomationsEngine.pauseAutomation(context, autoId)
                                            }
                                        },
                                        onResumeAutomation = { autoId ->
                                            SparkHaptics.tick(context)
                                            scope.launch {
                                                com.example.data.automations.SparkAutomationsEngine.resumeAutomation(context, autoId)
                                            }
                                        },
                                        onCancelRunning = { autoId ->
                                            SparkHaptics.tick(context)
                                            scope.launch {
                                                com.example.data.automations.SparkAutomationsEngine.cancelRunningAutomation(context, autoId)
                                            }
                                        },
                                        onRetryAutomation = { autoId ->
                                            SparkHaptics.tick(context)
                                            val auto = sidebarAutomations.firstOrNull { it.id == autoId }
                                            if (auto != null) {
                                                com.example.data.automations.SparkAutomationsEngine.launchAutomationAsync(context, auto)
                                            }
                                        }
                                    )
                                }

                                item(key = "mf_activity_center") {
                                    SidebarV2NavRow(
                                        title = SidebarMainFeature.ACTIVITY_CENTER.label,
                                        icon = SidebarMainFeature.ACTIVITY_CENTER.icon,
                                        isDark = isDark,
                                        testTagName = SidebarMainFeature.ACTIVITY_CENTER.testTag,
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            dismissSidebarCompletely(0f)
                                            onNavigateActivityCenter()
                                        }
                                    )
                                }

                                // =========================================================================
                                // SECTION B: COLLAPSIBLE MY TOOLS (Part 2 + Part 10 Action Inbox)
                                // =========================================================================
                                    items(availableTools, key = { "my_tool_${it.id}" }) { tool ->
                                        val toolBadge = when (tool) {
                                            SidebarMyTool.ACTION_INBOX -> if (actionInboxAttentionCount > 0) "$actionInboxAttentionCount" else null
                                            SidebarMyTool.APPROVALS -> if (pendingApprovalCount > 0) "$pendingApprovalCount" else null
                                            else -> null
                                        }
                                        SidebarV2NavRow(
                                            title = tool.label,
                                            icon = tool.icon,
                                            isDark = isDark,
                                            badgeText = toolBadge,
                                            badgeHighlight = toolBadge != null,
                                            compact = true,
                                            testTagName = tool.testTag,
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onClose()
                                                when (tool) {
                                                    SidebarMyTool.ACTION_INBOX -> onNavigateActionInbox()
                                                    SidebarMyTool.APPROVALS -> onNavigateApprovals()
                                                    SidebarMyTool.CUSTOMIZE -> onNavigateCustomize()
                                                    SidebarMyTool.IMAGINE -> onNavigateImagine()
                                                    SidebarMyTool.PROMPT_LIBRARY -> onNavigatePromptLibrary()
                                                    SidebarMyTool.SAVED_SNIPPETS -> onNavigateSavedSnippets()
                                                    SidebarMyTool.FONT_TYPOGRAPHY -> onOpenFontSettings()
                                                    SidebarMyTool.INTEGRATIONS -> onNavigateIntegrations()
                                                }
                                            }
                                        )
                                    }
                                }

                                // =========================================================================
                                // SECTION C: FULL-WIDTH RECENT CHATS (Part 5)
                                // =========================================================================
                                item(key = "divider_before_chats") {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                        thickness = 0.65.dp,
                                        color = separatorColor
                                    )
                                }

                                item(key = "hdr_recent_chats") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (pinnedSessionIds.isEmpty()) "Chats" else "History",
                                            style = sparkTypography.sectionLabel,
                                            color = secondaryText
                                        )
                                        if (filteredAndSortedSessions.size > 12 || !isGuest && (remoteHistory.more || remoteHistory.issue != null)) {
                                            Text(
                                                text = "See all (${filteredAndSortedSessions.size})",
                                                style = sparkTypography.uiLabel,
                                                color = accentColor,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        SparkHaptics.tick(context)
                                                        allChatsSearchQuery = ""
                                                        showAllChatsScreen = true
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    .testTag("sidebar_see_all_chats")
                                            )
                                        }
                                    }
                                }

                                if (filteredAndSortedSessions.isEmpty()) {
                                    item(key = "recent_chats_empty") {
                                        Text(
                                            text = "Your recent conversations will appear here.",
                                            style = sparkTypography.uiSecondary,
                                            color = secondaryText,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                                        )
                                    }
                                } else {
                                    val pinned = filteredAndSortedSessions.filter { it.id in pinnedSessionIds }
                                    val recent = filteredAndSortedSessions.filterNot { it.id in pinnedSessionIds }
                                    listOf("Pinned" to pinned, "Chats" to recent.take(24)).forEach { (label, rows) ->
                                        if (rows.isNotEmpty() && pinned.isNotEmpty()) item(key = "group_" + label) {
                                            Text(label, style = sparkTypography.uiSecondary, color = secondaryText,
                                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                                        }
                                        items(
                                        items = rows,
                                        key = { "chat_row_${it.id}" }
                                    ) { session ->
                                        SidebarV2RecentChatRow(
                                            session = session,
                                            isActive = session.id == currentSessionId,
                                            isPinned = session.id in pinnedSessionIds,
                                            isLocked = session.id in lockedSessionIds,
                                            isDark = isDark,
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onSelectSession(session.id)
                                                onClose()
                                            },
                                            onLongPress = { bounds ->
                                                SparkHaptics.contextClick(view, context)
                                                contextMenuAnchorBounds = bounds
                                                contextMenuSession = session
                                            }
                                        )
                                    }
                                    }
                                }
                            }
                        }
                    }
                }

                // Undo Delete Snackbar floating cleanly above the floating footer
                AnimatedVisibility(
                    visible = pendingUndoSession != null,
                    enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(160)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = (navBarBottom + 78.dp).coerceAtLeast(86.dp))
                ) {
                    val deletedTitle = cleanDisplayTitle(pendingUndoSession?.title.orEmpty()).ifBlank { "Chat" }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color(0xFF1E1E22) else LightPrimaryText)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("sidebar_undo_snackbar"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Deleted \"$deletedTitle\"",
                            style = sparkTypography.uiSecondary.copy(color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Undo",
                            style = sparkTypography.uiLabel.copy(color = Color(0xFF60A5FA)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onUndoDelete()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("sidebar_undo_delete_button")
                        )
                    }
                }

                // =========================================================================
                // 3. FLOATING ACCOUNT & NEW CHAT FOOTER (Part 6)
                // =========================================================================
                SidebarV2FloatingFooter(
                    isDark = isDark,
                    isGuest = isGuest,
                    userDisplayName = userDisplayName,
                    userPhotoUrl = userPhotoUrl,
                    userInitial = userInitial,
                    onAccountClick = {
                        SparkHaptics.tick(context)
                        onClose()
                        if (isGuest) {
                            onSignInClick()
                        } else {
                            onNavigateAccount()
                        }
                    },
                    onNewChatClick = {
                        SparkHaptics.tick(context)
                        if (isBuildsMode) {
                            onNewBuildClick()
                        } else {
                            onNewChatClick()
                        }
                        onClose()
                    },
                    onNewChatLongPress = {
                        SparkHaptics.contextClick(view, context)
                        showNewChatPersonaSheet = true
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        // Full-screen "All Chats" screen when user taps "See all…"
        AnimatedVisibility(
            visible = showAllChatsScreen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            AllChatsFullScreen(
                dateGroups = dateGroups,
                cloudHistory = !isGuest,
                totalMatchingCount = filteredAndSortedSessions.size,
                currentLoadedCount = paginatedSessions.size,
                pinnedSessionIds = pinnedSessionIds,
                lockedSessionIds = lockedSessionIds,
                currentSessionId = currentSessionId,
                isGenerating = isGenerating,
                searchQuery = allChatsSearchQuery,
                messageSearchMatches = messageSearchMatches,
                collapsedGroups = collapsedGroups,
                isDark = isDark,
                reduceMotion = isReduceMotion,
                statusBarTop = statusBarTop,
                navBarBottom = navBarBottom,
                onSearchQueryChange = { allChatsSearchQuery = it },
                onBack = {
                    SparkHaptics.tick(context)
                    showAllChatsScreen = false
                },
                onLoadMore = {
                    if (maxLoadedCount < filteredAndSortedSessions.size) {
                        maxLoadedCount += 50
                    }
                },
                onToggleGroupCollapse = { groupKey ->
                    SparkHaptics.tick(context)
                    val current = collapsedGroups[groupKey] ?: false
                    collapsedGroups[groupKey] = !current
                },
                onSelectSession = { sessionId ->
                    SparkHaptics.tick(context)
                    showAllChatsScreen = false
                    onSelectSession(sessionId)
                    onClose()
                },
                onTogglePinSession = { sessionId ->
                    SparkHaptics.contextClick(view, context)
                    onTogglePinSession(sessionId)
                },
                onDeleteSession = { sessionId ->
                    SparkHaptics.warning(context)
                    onDeleteSession(sessionId)
                },
                onLongPressSession = { session, bounds ->
                    SparkHaptics.contextClick(view, context)
                    contextMenuAnchorBounds = bounds
                    contextMenuSession = session
                },
                onEnsureCleanTitle = onLazyRegenerateTitle
            )
        }

        val popoverBgColor = if (isDark) Color(0xFF141417) else LightMainBg

        // Long-Press Chat Row Context Menu Popover (Rename, Pin, Export, Share, Delete)
        val activeMenuSession = contextMenuSession
        GlassPopover(
            visible = activeMenuSession != null,
            onDismiss = { contextMenuSession = null },
            anchorBounds = contextMenuAnchorBounds,
            width = 204.dp,
            isLightTheme = !isDark,
            customBackgroundColor = popoverBgColor,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
        ) {
            if (activeMenuSession != null) {
                val isPinned = pinnedSessionIds.contains(activeMenuSession.id)
                val isLocked = lockedSessionIds.contains(activeMenuSession.id)
                SidebarChatContextMenuContent(
                    isPinned = isPinned,
                    isLocked = isLocked,
                    isDark = isDark,
                    onRename = {
                        val target = activeMenuSession
                        contextMenuSession = null
                        sessionToRename = target
                        renameText = cleanDisplayTitle(target.title)
                    },
                    onTogglePin = {
                        val targetId = activeMenuSession.id
                        contextMenuSession = null
                        onTogglePinSession(targetId)
                    },
                    onToggleLock = {
                        val targetId = activeMenuSession.id
                        contextMenuSession = null
                        onToggleLockSession(targetId)
                    },
                    onExport = {
                        val targetId = activeMenuSession.id
                        contextMenuSession = null
                        onExportSession(targetId)
                    },
                    onShare = {
                        val targetId = activeMenuSession.id
                        contextMenuSession = null
                        onShareSession(targetId)
                    },
                    onDelete = {
                        val targetId = activeMenuSession.id
                        contextMenuSession = null
                        onDeleteSession(targetId)
                    }
                )
            }
        }
    }

    // Rename Chat Dialog
    val renamingChat = sessionToRename
    if (renamingChat != null) {
        AlertDialog(
            onDismissRequest = { sessionToRename = null },
            title = {
                Text(
                    text = "Rename conversation",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
            },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(80) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sidebar_rename_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameText.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameSession(renamingChat.id, trimmed)
                        }
                        sessionToRename = null
                    },
                    modifier = Modifier.testTag("sidebar_rename_confirm")
                ) {
                    Text("Save", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToRename = null }) {
                    Text("Cancel", fontFamily = InterFont)
                }
            }
        )
    }

    // Rename Build Dialog
    val renamingBuild = buildToRename
    if (renamingBuild != null) {
        AlertDialog(
            onDismissRequest = { buildToRename = null },
            title = {
                Text(
                    text = "Rename build",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
            },
            text = {
                OutlinedTextField(
                    value = renameBuildText,
                    onValueChange = { renameBuildText = it.take(80) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameBuildText.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameBuild(renamingBuild.id, trimmed)
                        }
                        buildToRename = null
                    }
                ) {
                    Text("Save", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { buildToRename = null }) {
                    Text("Cancel", fontFamily = InterFont)
                }
            }
        )
    }

    if (showNewChatPersonaSheet) {
        SparkPersonaSheet(
            selectedPersonaId = activePersonaId,
            isDefaultSelectorMode = false,
            isDark = isDark,
            onSelectPersona = { chosenPersonaId ->
                showNewChatPersonaSheet = false
                onStartNewChatWithPersona(chosenPersonaId)
                onClose()
            },
            onDismiss = { showNewChatPersonaSheet = false }
        )
    }
}

// ============================================================================
// 1. MODULAR TOP HEADER COMPONENT (Spark AI + Search + SparkBackButton `‹`)
// ============================================================================
@Composable
fun SidebarHeaderSection(
    isSearchActive: Boolean,
    isDark: Boolean,
    onToggleSearch: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val circleSurface = if (isDark) Color(0xFF1A1A1E) else Color(0xFFF5F5F7)
    val circleBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Spark AI",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 19.sp,
                lineHeight = 23.sp,
                letterSpacing = (-0.35).sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        // Search SparkIconButton (48dp touch target, 36dp circle)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleSearch)
                .semantics {
                    contentDescription = "Search conversations"
                    role = Role.Button
                }
                .testTag("sidebar_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSearchActive) Color(0xFF007AFF).copy(alpha = 0.14f) else circleSurface,
                        CircleShape
                    )
                    .border(0.75.dp, circleBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = if (isSearchActive) Color(0xFF007AFF) else primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // SparkBackButton (`‹` chevron in a circle) in place of `✕`
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onCloseClick)
                .semantics {
                    contentDescription = "Close sidebar"
                    role = Role.Button
                }
                .testTag("sidebar_close_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(circleSurface, CircleShape)
                    .border(0.75.dp, circleBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        moveTo(w * 0.64f, h * 0.18f)
                        lineTo(w * 0.30f, h * 0.50f)
                        lineTo(w * 0.64f, h * 0.82f)
                    }
                    drawPath(
                        path = path,
                        color = primaryText,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun SidebarSearchField(
    query: String,
    placeholder: String,
    isDark: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClearOrClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
    val fieldBg = if (isDark) Color(0xFF141417) else LightActiveSurface
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else LightSeparator

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(fieldBg, RoundedCornerShape(20.dp))
            .border(0.75.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = secondaryText,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        color = secondaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = primaryText
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("sidebar_search_input")
            )
        }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onClearOrClose)
                .testTag("sidebar_search_clear_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear search",
                tint = secondaryText,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

// ============================================================================
// 2. MODULAR NAVIGATION ITEMS (~50dp height, matching thin rounded outline icons)
// ============================================================================
@Composable
fun SidebarScheduleNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "Schedule"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_schedule"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.10f, h * 0.16f),
                size = Size(w * 0.72f, h * 0.68f),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = Stroke(width = strokePx)
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.28f, h * 0.08f),
                end = Offset(w * 0.28f, h * 0.23f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.62f, h * 0.08f),
                end = Offset(w * 0.62f, h * 0.23f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.12f, h * 0.34f),
                end = Offset(w * 0.80f, h * 0.34f),
                strokeWidth = strokePx
            )
            val clockCenter = Offset(w * 0.72f, h * 0.72f)
            val clockRadius = w * 0.22f
            drawCircle(
                color = if (isDark) Color(0xFF0A0A0C) else LightMainBg,
                radius = clockRadius + strokePx * 0.6f,
                center = clockCenter
            )
            drawCircle(
                color = primaryText,
                radius = clockRadius,
                center = clockCenter,
                style = Stroke(width = strokePx)
            )
            drawLine(
                color = primaryText,
                start = clockCenter,
                end = Offset(clockCenter.x, clockCenter.y - clockRadius * 0.52f),
                strokeWidth = strokePx * 0.9f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryText,
                start = clockCenter,
                end = Offset(clockCenter.x + clockRadius * 0.45f, clockCenter.y),
                strokeWidth = strokePx * 0.9f,
                cap = StrokeCap.Round
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Schedule",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SidebarWorkspaceActionRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isDark: Boolean,
    testTagName: String,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = if (badgeCount > 0) "$title, $badgeCount pending" else title
                role = Role.Button
            }
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = primaryText,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0A84FF))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = Color.White
                    )
                )
            }
        }
    }
}


@Composable
fun SidebarMyToolsNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "My Tools"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_my_tools"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thin rounded outline toolbox / wrench-sliders icon
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            // Toolbox rounded body
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.10f, h * 0.28f),
                size = Size(w * 0.80f, h * 0.56f),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = Stroke(width = strokePx)
            )
            // Top handle arch
            val handlePath = Path().apply {
                moveTo(w * 0.34f, h * 0.28f)
                lineTo(w * 0.34f, h * 0.18f)
                quadraticTo(w * 0.34f, h * 0.12f, w * 0.42f, h * 0.12f)
                lineTo(w * 0.58f, h * 0.12f)
                quadraticTo(w * 0.66f, h * 0.12f, w * 0.66f, h * 0.18f)
                lineTo(w * 0.66f, h * 0.28f)
            }
            drawPath(
                path = handlePath,
                color = primaryText,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Horizontal latch line + clasp
            drawLine(
                color = primaryText,
                start = Offset(w * 0.12f, h * 0.52f),
                end = Offset(w * 0.88f, h * 0.52f),
                strokeWidth = strokePx
            )
            drawCircle(
                color = primaryText,
                radius = w * 0.06f,
                center = Offset(w * 0.50f, h * 0.52f)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "My Tools",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SidebarImagineNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "Imagine"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_imagine"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thin rounded outline landscape frame + sparkle icon
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.10f, h * 0.14f),
                size = Size(w * 0.78f, h * 0.72f),
                cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                style = Stroke(width = strokePx)
            )
            // Sun circle
            drawCircle(
                color = primaryText,
                radius = w * 0.08f,
                center = Offset(w * 0.32f, h * 0.36f),
                style = Stroke(width = strokePx * 0.9f)
            )
            // Mountain curve
            val mountain = Path().apply {
                moveTo(w * 0.14f, h * 0.78f)
                lineTo(w * 0.42f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.68f)
                lineTo(w * 0.74f, h * 0.56f)
                lineTo(w * 0.86f, h * 0.74f)
            }
            drawPath(
                path = mountain,
                color = primaryText,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Imagine",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SidebarPluginsNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "Plugins"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_plugins"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            val boxSize = w * 0.34f
            val radius = CornerRadius(w * 0.08f, w * 0.08f)

            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.11f, h * 0.11f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.11f, h * 0.55f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.55f, h * 0.55f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.55f, h * 0.11f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.45f, h * 0.28f),
                end = Offset(w * 0.55f, h * 0.28f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.72f, h * 0.45f),
                end = Offset(w * 0.72f, h * 0.55f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Plugins",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SidebarCustomizeNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val bgFill = if (isDark) Color(0xFF0A0A0C) else LightMainBg

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "Customize"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_customize"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            val knobRadius = w * 0.12f

            // Top slider track + knob on right
            drawLine(
                color = primaryText,
                start = Offset(w * 0.12f, h * 0.28f),
                end = Offset(w * 0.88f, h * 0.28f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            val topKnob = Offset(w * 0.66f, h * 0.28f)
            drawCircle(color = bgFill, radius = knobRadius, center = topKnob)
            drawCircle(
                color = primaryText,
                radius = knobRadius,
                center = topKnob,
                style = Stroke(width = strokePx)
            )

            // Bottom slider track + knob on left
            drawLine(
                color = primaryText,
                start = Offset(w * 0.12f, h * 0.72f),
                end = Offset(w * 0.88f, h * 0.72f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            val bottomKnob = Offset(w * 0.34f, h * 0.72f)
            drawCircle(color = bgFill, radius = knobRadius, center = bottomKnob)
            drawCircle(
                color = primaryText,
                radius = knobRadius,
                center = bottomKnob,
                style = Stroke(width = strokePx)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Customize",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SidebarIntegrationsNavigationItem(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics {
                contentDescription = "Integrations"
                role = Role.Button
            }
            .testTag("sidebar_bottom_nav_integrations"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.65.dp.toPx()
            val w = size.width
            val h = size.height
            val boxSize = w * 0.34f
            val radius = CornerRadius(w * 0.08f, w * 0.08f)

            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.11f, h * 0.11f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.11f, h * 0.55f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = primaryText,
                topLeft = Offset(w * 0.55f, h * 0.55f),
                size = Size(boxSize, boxSize),
                cornerRadius = radius,
                style = Stroke(width = strokePx)
            )
            val nodeCenter = Offset(w * 0.72f, h * 0.28f)
            drawCircle(
                color = primaryText,
                radius = boxSize * 0.46f,
                center = nodeCenter,
                style = Stroke(width = strokePx)
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.45f, h * 0.28f),
                end = Offset(w * 0.56f, h * 0.28f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryText,
                start = Offset(w * 0.72f, h * 0.44f),
                end = Offset(w * 0.72f, h * 0.55f),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Integrations",
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================================================================
// 3. MODULAR RECENT CONVERSATION HISTORY SECTION (Top 6 single-line + See all…)
// ============================================================================
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarConversationHistorySection(
    topSixSessions: List<FirestoreChatSession>,
    dateGroups: List<ChatDateGroup>,
    totalMatchingCount: Int,
    currentLoadedCount: Int,
    pinnedSessionIds: Set<String>,
    lockedSessionIds: Set<String> = emptySet(),
    currentSessionId: String?,
    isGenerating: Boolean,
    searchQuery: String,
    messageSearchMatches: Map<String, MessageSearchMatch> = emptyMap(),
    spaceSearchHits: List<com.example.data.space.SpaceSearchHit> = emptyList(),
    showPreviews: Boolean,
    collapsedGroups: Map<String, Boolean>,
    isDark: Boolean,
    reduceMotion: Boolean,
    onSelectSpaceHit: (com.example.data.space.SpaceSearchHit) -> Unit = {},
    onSeeAllChats: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleGroupCollapse: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePinSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onLongPressSession: (FirestoreChatSession, IntRect) -> Unit,
    onEnsureCleanTitle: (FirestoreChatSession) -> Unit
) {
    val listState = rememberLazyListState()
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
    val strings = com.example.util.sparkStrings()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Recent Chats",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 0.1.sp,
                    color = secondaryText
                )
            )
        }

        if (topSixSessions.isEmpty() && spaceSearchHits.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .testTag("sidebar_empty_chats"),
                contentAlignment = Alignment.TopStart
            ) {
                Column {
                    Text(
                        text = if (searchQuery.isNotEmpty()) "No matching conversations" else "No recent chats",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (searchQuery.isNotEmpty()) {
                            "Try a different search keyword."
                        } else {
                            "Tap New Chat below to start a conversation."
                        },
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.5.sp,
                            color = secondaryText
                        )
                    )
                }
            }
            return
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("sidebar_sessions_list"),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            if (searchQuery.isEmpty()) {
                // Step 4 & Step 7: Show the 6 most recent chats with entry stagger (first 6 items) + animateItem reorder/remove
                itemsIndexed(
                    items = topSixSessions,
                    key = { _, session -> "top6_${session.id}" },
                    contentType = { _, _ -> "chat_session_row" }
                ) { idx, session ->
                    LaunchedEffect(session.id, session.title, session.category) {
                        onEnsureCleanTitle(session)
                    }
                    Box(
                        modifier = Modifier
                            .animateItem()
                            .sparkListEntryStagger(
                                index = idx,
                                isScrollingFast = listState.isScrollInProgress,
                                maxItems = 6
                            )
                    ) {
                        SidebarConversationRow(
                            session = session,
                            isSelected = session.id == currentSessionId,
                            isPinned = pinnedSessionIds.contains(session.id),
                            isLocked = lockedSessionIds.contains(session.id),
                            isGenerating = isGenerating && session.id == currentSessionId,
                            searchQuery = "",
                            matchedMessageSnippet = null,
                            showPreviews = false,
                            isDark = isDark,
                            reduceMotion = reduceMotion,
                            onSelect = { onSelectSession(session.id) },
                            onTogglePin = { onTogglePinSession(session.id) },
                            onDelete = { onDeleteSession(session.id) },
                            onLongPress = { bounds -> onLongPressSession(session, bounds) }
                        )
                    }
                }

                // "See all…" row opening full All Chats view
                item(key = "see_all_chats_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onSeeAllChats)
                            .padding(horizontal = 10.dp)
                            .semantics {
                                contentDescription = "See all chats"
                                role = Role.Button
                            }
                            .testTag("sidebar_see_all_chats_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "See all…",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = Color(0xFF007AFF)
                            )
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (totalMatchingCount > 6) {
                                Text(
                                    text = totalMatchingCount.toString(),
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                // When actively searching in the sidebar, show all matching sessions
                dateGroups.forEach { group ->
                    val isCollapsed = collapsedGroups[group.key] == true
                    item(key = "header_${group.key}") {
                        MinimalDateGroupHeader(
                            label = group.label,
                            isCollapsed = isCollapsed,
                            isDark = isDark,
                            reduceMotion = reduceMotion,
                            onClick = { onToggleGroupCollapse(group.key) }
                        )
                    }
                    if (!isCollapsed) {
                        itemsIndexed(
                            items = group.sessions,
                            key = { _, session -> "${group.key}_${session.id}" },
                            contentType = { _, _ -> "chat_session_row" }
                        ) { idx, session ->
                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .sparkListEntryStagger(
                                        index = idx,
                                        isScrollingFast = listState.isScrollInProgress,
                                        maxItems = 6
                                    )
                            ) {
                                SidebarConversationRow(
                                    session = session,
                                    isSelected = session.id == currentSessionId,
                                    isPinned = pinnedSessionIds.contains(session.id),
                                    isLocked = lockedSessionIds.contains(session.id),
                                    isGenerating = isGenerating && session.id == currentSessionId,
                                    searchQuery = searchQuery,
                                    matchedMessageSnippet = messageSearchMatches[session.id]?.snippet,
                                    showPreviews = false,
                                    isDark = isDark,
                                    reduceMotion = reduceMotion,
                                    onSelect = { onSelectSession(session.id) },
                                    onTogglePin = { onTogglePinSession(session.id) },
                                    onDelete = { onDeleteSession(session.id) },
                                    onLongPress = { bounds -> onLongPressSession(session, bounds) }
                                )
                            }
                        }
                    }
                }

                // Step 12: Unified Space Search results (chats, memories, files, images, schedules)
                if (spaceSearchHits.isNotEmpty()) {
                    item(key = "space_search_section_header") {
                        Text(
                            text = strings.spaceSearchSectionHeader,
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 0.6.sp,
                                color = RefinedBlue
                            ),
                            modifier = Modifier
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("sidebar_space_search_header")
                        )
                    }
                    items(
                        items = spaceSearchHits,
                        key = { hit -> "space_${hit.itemKey}" }
                    ) { hit ->
                        val kindLabel = if (strings.language == com.example.util.SparkAppLanguage.HINDI) {
                            hit.kind.hindiLabel
                        } else {
                            hit.kind.label
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color.White.copy(alpha = 0.06f) else LightActiveSurface)
                                .clickable { onSelectSpaceHit(hit) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("sidebar_space_hit_${hit.kind.storageKey}"),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = kindLabel.uppercase(),
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 10.sp,
                                        color = RefinedBlue
                                    )
                                )
                                Text(
                                    text = hit.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.5.sp,
                                        color = primaryText
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (hit.snippet.isNotBlank()) {
                                Text(
                                    text = hit.snippet,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = secondaryText
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// FULL-SCREEN "ALL CHATS" VIEW (Opened via "See all…" in Sidebar)
// ============================================================================
@Composable
private fun AllChatsFullScreen(
    dateGroups: List<ChatDateGroup>,
    cloudHistory: Boolean,
    totalMatchingCount: Int,
    currentLoadedCount: Int,
    pinnedSessionIds: Set<String>,
    lockedSessionIds: Set<String> = emptySet(),
    currentSessionId: String?,
    isGenerating: Boolean,
    searchQuery: String,
    messageSearchMatches: Map<String, MessageSearchMatch>,
    collapsedGroups: Map<String, Boolean>,
    isDark: Boolean,
    reduceMotion: Boolean,
    statusBarTop: androidx.compose.ui.unit.Dp,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onSearchQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleGroupCollapse: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePinSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onLongPressSession: (FirestoreChatSession, IntRect) -> Unit,
    onEnsureCleanTitle: (FirestoreChatSession) -> Unit
) {
    val bg = if (isDark) Color(0xFF000000) else Color.White
    val primaryText = if (isDark) Color(0xFFF5F5F7) else Color(0xFF0A0A0D)
    val secondaryText = if (isDark) Color(0xFF9A9AA3) else Color(0xFF6B6E76)
    val circleSurface = if (isDark) Color(0xFF1A1A1E) else Color(0xFFF5F5F7)
    val circleBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 3
        }
    }
    LaunchedEffect(shouldLoadMore, currentLoadedCount, totalMatchingCount) {
        if (shouldLoadMore && currentLoadedCount < totalMatchingCount) {
            onLoadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .imePadding()
            .padding(
                top = (statusBarTop + 8.dp).coerceAtLeast(16.dp),
                bottom = (navBarBottom + 8.dp).coerceAtLeast(12.dp)
            )
            .testTag("all_chats_full_screen")
    ) {
        // Top Header with SparkBackButton (`‹`) and "All Chats" title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .semantics {
                        contentDescription = "Back"
                        role = Role.Button
                    }
                    .testTag("all_chats_back_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(circleSurface, CircleShape)
                        .border(0.75.dp, circleBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(16.dp)) {
                        val w = size.width
                        val h = size.height
                        val path = Path().apply {
                            moveTo(w * 0.64f, h * 0.18f)
                            lineTo(w * 0.30f, h * 0.50f)
                            lineTo(w * 0.64f, h * 0.82f)
                        }
                        drawPath(
                            path = path,
                            color = primaryText,
                            style = Stroke(
                                width = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "All Chats",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp,
                    color = primaryText
                ),
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "$totalMatchingCount",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = secondaryText
                ),
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        // SparkSearchField
        SidebarSearchField(
            query = searchQuery,
            placeholder = "Search all chats",
            isDark = isDark,
            focusRequester = focusRequester,
            onQueryChange = onSearchQueryChange,
            onClearOrClose = { onSearchQueryChange("") }
        )

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            dateGroups.forEach { group ->
                val isCollapsed = collapsedGroups[group.key] == true
                item(key = "all_header_${group.key}") {
                    MinimalDateGroupHeader(
                        label = group.label,
                        isCollapsed = isCollapsed,
                        isDark = isDark,
                        reduceMotion = reduceMotion,
                        onClick = { onToggleGroupCollapse(group.key) }
                    )
                }
                if (!isCollapsed) {
                    items(
                        items = group.sessions,
                        key = { session -> "all_${group.key}_${session.id}" }
                    ) { session ->
                        LaunchedEffect(session.id, session.title, session.category) {
                            onEnsureCleanTitle(session)
                        }
                        SidebarConversationRow(
                            session = session,
                            isSelected = session.id == currentSessionId,
                            isPinned = pinnedSessionIds.contains(session.id),
                            isLocked = lockedSessionIds.contains(session.id),
                            isGenerating = isGenerating && session.id == currentSessionId,
                            searchQuery = searchQuery,
                            matchedMessageSnippet = null,
                            showPreviews = false,
                            isDark = isDark,
                            reduceMotion = reduceMotion,
                            onSelect = { onSelectSession(session.id) },
                            onTogglePin = { onTogglePinSession(session.id) },
                            onDelete = { onDeleteSession(session.id) },
                            onLongPress = { bounds -> onLongPressSession(session, bounds) }
                        )
                    }
                }
            }
            if (totalMatchingCount == 0) item(key = "empty_history") {
                Text("No matching chats on this device", color = secondaryText, modifier = Modifier.padding(22.dp))
            }
            if (cloudHistory && currentLoadedCount >= totalMatchingCount) {
                item(key = "earlier_history") { OlderConversations() }
            }
        }
    }
}

@Composable
private fun OlderConversations() {
    val page by SyncEngine.historyPage.collectAsState()
    if (!page.more && page.issue == null && !page.loading) return
    val colors = com.example.ui.theme.LocalSparkTokens.current
    androidx.compose.material3.TextButton(
        onClick = SyncEngine::loadOlderChats,
        enabled = !page.loading,
        modifier = Modifier.fillMaxWidth().testTag("load_older_chats")
    ) {
        if (page.loading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accentInk
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(page.issue ?: if (page.loading) "Loading chats…" else "Load older chats", color = colors.accentInk)
    }
}

@Composable
private fun MinimalDateGroupHeader(
    label: String,
    isCollapsed: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit
) {
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
    val rotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = if (reduceMotion) tween(0) else tween(160),
        label = "groupHeaderChevron_$label"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                color = secondaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isCollapsed) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Expand $label",
                tint = secondaryText,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = rotation }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarConversationRow(
    session: FirestoreChatSession,
    isSelected: Boolean,
    isPinned: Boolean,
    isLocked: Boolean = false,
    isGenerating: Boolean,
    searchQuery: String,
    matchedMessageSnippet: String? = null,
    showPreviews: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onLongPress: (IntRect) -> Unit
) {
    val density = LocalDensity.current
    var rowBounds by remember { mutableStateOf(IntRect.Zero) }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    val animatedSwipePx by animateFloatAsState(
        targetValue = swipeOffsetPx,
        animationSpec = if (reduceMotion) tween(0) else spring(dampingRatio = 0.82f, stiffness = 400f),
        label = "rowSwipe_${session.id}"
    )
    val swipeThresholdPx = with(density) { 68.dp.toPx() }

    val displayTitle = remember(session.title) {
        cleanDisplayTitle(session.title).ifBlank { "New Chat" }
    }
    val cleanedPreview = remember(session.lastMessagePreview, matchedMessageSnippet, isLocked) {
        if (isLocked) {
            "Locked chat"
        } else if (!matchedMessageSnippet.isNullOrBlank()) {
            matchedMessageSnippet
        } else {
            GeminiConstants.stripMarkdownForPreview(session.lastMessagePreview, maxChars = 72)
        }
    }

    val primaryText = if (isDark) Color.White else LightPrimaryText
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
    val selectedFill = if (isDark) Color(0xFF1C1C20) else LightActiveSurface
    val hasSubtlePreview = isLocked || (!matchedMessageSnippet.isNullOrBlank()) || (showPreviews && cleanedPreview.isNotBlank())

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .heightIn(min = 44.dp)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                rowBounds = IntRect(
                    left = b.left.roundToInt(),
                    top = b.top.roundToInt(),
                    right = b.right.roundToInt(),
                    bottom = b.bottom.roundToInt()
                )
            }
            .pointerInput(session.id) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        swipeOffsetPx = (swipeOffsetPx + dragAmount)
                            .coerceIn(-swipeThresholdPx * 1.35f, swipeThresholdPx * 1.35f)
                    },
                    onDragEnd = {
                        when {
                            swipeOffsetPx >= swipeThresholdPx -> {
                                swipeOffsetPx = 0f
                                onTogglePin()
                            }
                            swipeOffsetPx <= -swipeThresholdPx -> {
                                swipeOffsetPx = 0f
                                onDelete()
                            }
                            else -> {
                                swipeOffsetPx = 0f
                            }
                        }
                    },
                    onDragCancel = {
                        swipeOffsetPx = 0f
                    }
                )
            }
            .semantics {
                this.selected = isSelected
                customActions = listOf(
                    CustomAccessibilityAction(
                        label = if (isPinned) "Unpin conversation" else "Pin conversation",
                        action = {
                            onTogglePin()
                            true
                        }
                    ),
                    CustomAccessibilityAction(
                        label = "Delete conversation",
                        action = {
                            onDelete()
                            true
                        }
                    )
                )
            }
            .testTag("sidebar_session_${session.id}")
    ) {
        if (abs(animatedSwipePx) > 2f) {
            val isSwipingRight = animatedSwipePx > 0f
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSwipingRight) RefinedBlue else Color(0xFFEF4444)
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = if (isSwipingRight) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = if (isSwipingRight) Icons.Default.PushPin else Icons.Default.Delete,
                    contentDescription = if (isSwipingRight) "Pin" else "Delete",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (hasSubtlePreview) 46.dp else 38.dp)
                .offset { IntOffset(animatedSwipePx.roundToInt(), 0) }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isSelected) selectedFill else Color.Transparent,
                    RoundedCornerShape(10.dp)
                )
                .combinedClickable(
                    onClick = onSelect,
                    onLongClick = { onLongPress(rowBounds) }
                )
                .padding(horizontal = 10.dp, vertical = if (hasSubtlePreview) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = highlightQueryText(
                        text = displayTitle,
                        query = searchQuery,
                        highlightColor = RefinedBlue
                    ),
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 14.5.sp,
                        lineHeight = 19.sp,
                        color = primaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (hasSubtlePreview) {
                    Spacer(modifier = Modifier.height(1.5.dp))
                    Text(
                        text = highlightQueryText(
                            text = cleanedPreview,
                            query = searchQuery,
                            highlightColor = RefinedBlue
                        ),
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            color = secondaryText
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isLocked) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Locked chat",
                    tint = secondaryText.copy(alpha = 0.85f),
                    modifier = Modifier.size(12.dp)
                )
            }
            if (isGenerating) {
                Spacer(modifier = Modifier.width(8.dp))
                GeneratingMiniDots(
                    color = RefinedBlue,
                    reduceMotion = reduceMotion
                )
            } else if (isPinned) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.PushPin,
                    contentDescription = "Pinned",
                    tint = secondaryText.copy(alpha = 0.75f),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun GeneratingMiniDots(
    color: Color,
    reduceMotion: Boolean
) {
    val transition = rememberInfiniteTransition(label = "generatingRowDots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dotsPhase"
    )
    Row(
        modifier = Modifier.testTag("sidebar_row_generating_dots"),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0..2) {
            val dotAlpha = if (reduceMotion) {
                0.8f
            } else {
                0.35f + 0.65f * ((sin(phase + i * 0.9f) + 1f) * 0.5f)
            }
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = dotAlpha))
            )
        }
    }
}

// ============================================================================
// 4. MODULAR BOTTOM FOOTER ([ ACCOUNT PROFILE ] ON LEFT, [ + NEW CHAT ] ON RIGHT)
// ============================================================================
@Composable
fun SidebarBottomFooter(
    isGuest: Boolean,
    displayName: String,
    photoUrl: String?,
    userInitial: String,
    isDark: Boolean,
    newActionLabel: String = "New Chat",
    onOpenAccount: () -> Unit,
    onNewChatClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // LEFT SIDE: Account Profile Button
        SidebarAccountButton(
            isGuest = isGuest,
            displayName = displayName,
            photoUrl = photoUrl,
            userInitial = userInitial,
            isDark = isDark,
            onClick = onOpenAccount,
            modifier = Modifier.weight(1f, fill = false)
        )

        Spacer(modifier = Modifier.width(10.dp))

        // RIGHT SIDE: Black Pill + New Chat Button
        SidebarNewChatButton(
            label = newActionLabel,
            isDark = isDark,
            onClick = onNewChatClick
        )
    }
}

@Composable
fun SidebarAccountButton(
    isGuest: Boolean,
    displayName: String,
    photoUrl: String?,
    userInitial: String,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
    val avatarBg = if (isDark) Color(0xFF1C1C20) else LightActiveSurface
    val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else LightSeparator

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .semantics {
                contentDescription = if (isGuest) "Sign in to account" else "Account profile $displayName"
                role = Role.Button
            }
            .testTag("sidebar_user_profile_card"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(avatarBg, CircleShape)
                .border(0.75.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (!isGuest && !photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "$displayName profile photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            } else if (!isGuest && userInitial.isNotBlank()) {
                Text(
                    text = userInitial.take(1).uppercase(Locale.getDefault()),
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = primaryText
                    )
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (isGuest) {
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = "Guest",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.5.sp,
                        color = primaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Sign in",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = Color(0xFF007AFF)
                    ),
                    maxLines = 1,
                    modifier = Modifier.testTag("sidebar_guest_sign_in_btn")
                )
            }
        } else {
            Text(
                text = displayName.ifBlank { "Account" },
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    color = primaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SidebarNewChatButton(
    label: String,
    isDark: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = if (isDark) Color.White else Color(0xFF111111)
    val pillText = if (isDark) Color(0xFF111111) else Color.White

    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(pillBg, RoundedCornerShape(21.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .testTag("sidebar_new_chat_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        SquarePenComposeIcon(
            color = pillText,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = pillText
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun SquarePenComposeIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.115f

        // Rounded compose square with top-right opening for the pen
        val boxPath = Path().apply {
            moveTo(w * 0.54f, h * 0.16f)
            lineTo(w * 0.24f, h * 0.16f)
            quadraticTo(w * 0.12f, h * 0.16f, w * 0.12f, h * 0.28f)
            lineTo(w * 0.12f, h * 0.76f)
            quadraticTo(w * 0.12f, h * 0.88f, w * 0.24f, h * 0.88f)
            lineTo(w * 0.72f, h * 0.88f)
            quadraticTo(w * 0.84f, h * 0.88f, w * 0.84f, h * 0.76f)
            lineTo(w * 0.84f, h * 0.46f)
        }
        drawPath(
            path = boxPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Diagonal pen stroke from top-right into center
        drawLine(
            color = color,
            start = Offset(w * 0.86f, h * 0.14f),
            end = Offset(w * 0.44f, h * 0.56f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

// ============================================================================
// BUILDS PAGE (Preserved for Spark Builder drawer mode)
// ============================================================================
@Composable
private fun BuildsHistoryPage(
    builds: List<BuilderProject>,
    pinnedBuildIds: Set<String>,
    currentBuildId: String?,
    densityMode: SidebarDensity,
    showPreviews: Boolean,
    templatesExpanded: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onToggleTemplatesExpanded: () -> Unit,
    onSelectBuild: (String) -> Unit,
    onStartTemplateBuild: (String, String) -> Unit,
    onTogglePinBuild: (String) -> Unit,
    onRenameBuildRequest: (BuilderProject) -> Unit,
    onDeleteBuild: (String) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val groupSurfaceBg = if (isDark) Color(0xFF141417) else LightActiveSurface

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sidebar_builds_list"),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        if (builds.isNotEmpty()) {
            item(key = "builds_recent_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent builds",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (isDark) Color(0xFF94A3B8) else LightSecondaryText
                        )
                    )
                }
            }

            items(
                items = builds,
                key = { it.id }
            ) { project ->
                CompactBuildRow(
                    project = project,
                    isSelected = project.id == currentBuildId,
                    densityMode = densityMode,
                    showPreviews = showPreviews,
                    isDark = isDark,
                    onClick = { onSelectBuild(project.id) }
                )
            }
        }

        item(key = "builds_templates_header") {
            MinimalDateGroupHeader(
                label = "Templates",
                isCollapsed = !templatesExpanded,
                isDark = isDark,
                reduceMotion = reduceMotion,
                onClick = onToggleTemplatesExpanded
            )
        }

        if (templatesExpanded) {
            item(key = "builds_templates_group") {
                val groupShape = SquircleShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(groupShape)
                        .background(groupSurfaceBg, groupShape)
                        .border(0.5.dp, tokens.hairline, groupShape)
                ) {
                    SIDEBAR_BUILD_TEMPLATES.forEachIndexed { index, template ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clickable { onStartTemplateBuild(template.title, template.prompt) }
                                .padding(horizontal = 12.dp)
                                .testTag("sidebar_template_${template.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = template.title,
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 14.sp,
                                    color = if (isDark) Color.White else LightPrimaryText
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = if (isDark) Color(0xFF94A3B8) else LightSecondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (index < SIDEBAR_BUILD_TEMPLATES.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 12.dp),
                                thickness = 0.5.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.08f) else LightSeparator
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactBuildRow(
    project: BuilderProject,
    isSelected: Boolean,
    densityMode: SidebarDensity,
    showPreviews: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val isComfortable = densityMode == SidebarDensity.COMFORTABLE
    val minHeight = if (isComfortable) 44.dp else 38.dp
    val selectedFill = if (isDark) Color(0xFF1C1C20) else LightActiveSurface
    val primaryText = if (isDark) Color.White else LightPrimaryText
    val secondaryText = if (isDark) Color(0xFF94A3B8) else LightSecondaryText

    val fileCount = project.fileCount.coerceAtLeast(1)
    val subtitleText = "TSX · $fileCount ${if (fileCount == 1) "file" else "files"}"
    val timeText = remember(project.updatedAt) {
        formatSidebarRelativeTime(project.updatedAt)
    }
    val statusColor = when (project.status) {
        BuilderProjectStatus.BUILDING -> Color(0xFFF59E0B)
        BuilderProjectStatus.ERROR -> Color(0xFFEF4444)
        BuilderProjectStatus.READY -> Color(0xFF10B981)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) selectedFill else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("sidebar_build_${project.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = project.title.ifBlank { "Untitled Build" },
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.5.sp,
                    color = primaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showPreviews && isComfortable) {
                Text(
                    text = subtitleText,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = secondaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = timeText,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 11.5.sp,
                color = secondaryText
            ),
            maxLines = 1
        )
    }
}

// ============================================================================
// CONTEXT MENU POPOVER FOR CONVERSATIONS
// ============================================================================
@Composable
private fun SidebarChatContextMenuContent(
    isPinned: Boolean,
    isLocked: Boolean = false,
    isDark: Boolean,
    onRename: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleLock: () -> Unit = {},
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val primaryColor = if (isDark) Color.White else LightPrimaryText
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else LightSeparator
    val cardBg = if (isDark) Color.Transparent else LightMainBg

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg, RoundedCornerShape(14.dp))
            .padding(vertical = 4.dp)
    ) {
        ContextMenuActionRow(
            label = "Rename",
            icon = Icons.Default.Edit,
            color = primaryColor,
            onClick = onRename
        )
        ContextMenuActionRow(
            label = if (isPinned) "Unpin" else "Pin",
            icon = if (isPinned) Icons.Outlined.PushPin else Icons.Default.PushPin,
            color = primaryColor,
            onClick = onTogglePin
        )
        ContextMenuActionRow(
            label = if (isLocked) "Unlock chat" else "Lock chat",
            icon = if (isLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
            color = primaryColor,
            onClick = onToggleLock
        )
        ContextMenuActionRow(
            label = "Export",
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            color = primaryColor,
            onClick = onExport
        )
        ContextMenuActionRow(
            label = "Share",
            icon = Icons.Default.Share,
            color = primaryColor,
            onClick = onShare
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.75.dp,
            color = dividerColor
        )
        ContextMenuActionRow(
            label = "Delete",
            icon = Icons.Default.Delete,
            color = Color(0xFFEF4444),
            onClick = onDelete
        )
    }
}

@Composable
private fun ContextMenuActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = color
            )
        )
    }
}

// ============================================================================
// DATE GROUPING, SEARCH HIGHLIGHTING, & RELATIVE TIME HELPERS
// ============================================================================
private fun buildChatDateGroups(
    sessions: List<FirestoreChatSession>,
    pinnedIds: Set<String>,
    sort: SidebarSort
): List<ChatDateGroup> {
    if (sessions.isEmpty()) return emptyList()

    val groups = mutableListOf<ChatDateGroup>()
    val pinnedList = if (sort != SidebarSort.A_TO_Z) {
        sessions.filter { pinnedIds.contains(it.id) }
    } else {
        emptyList()
    }
    if (pinnedList.isNotEmpty()) {
        groups.add(ChatDateGroup(key = "pinned", label = "Pinned", sessions = pinnedList))
    }

    val remaining = if (pinnedList.isNotEmpty()) {
        sessions.filterNot { pinnedIds.contains(it.id) }
    } else {
        sessions
    }
    if (remaining.isEmpty()) return groups

    val calNow = Calendar.getInstance()
    val startOfToday = (calNow.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val startOfYesterday = startOfToday - 24L * 60L * 60L * 1000L
    val startOf7DaysAgo = startOfToday - 7L * 24L * 60L * 1000L

    val todayList = mutableListOf<FirestoreChatSession>()
    val yesterdayList = mutableListOf<FirestoreChatSession>()
    val prev7DaysList = mutableListOf<FirestoreChatSession>()
    val monthBuckets = linkedMapOf<String, MutableList<FirestoreChatSession>>()
    val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

    for (session in remaining) {
        val ts = (session.updatedAt ?: session.createdAt)?.toDate()?.time ?: System.currentTimeMillis()
        when {
            ts >= startOfToday -> todayList.add(session)
            ts >= startOfYesterday -> yesterdayList.add(session)
            ts >= startOf7DaysAgo -> prev7DaysList.add(session)
            else -> {
                val monthLabel = monthFmt.format(Date(ts))
                monthBuckets.getOrPut(monthLabel) { mutableListOf() }.add(session)
            }
        }
    }

    if (todayList.isNotEmpty()) {
        groups.add(ChatDateGroup(key = "today", label = "Today", sessions = todayList))
    }
    if (yesterdayList.isNotEmpty()) {
        groups.add(ChatDateGroup(key = "yesterday", label = "Yesterday", sessions = yesterdayList))
    }
    if (prev7DaysList.isNotEmpty()) {
        groups.add(ChatDateGroup(key = "prev_7_days", label = "Previous 7 days", sessions = prev7DaysList))
    }
    for ((monthLabel, monthSessions) in monthBuckets) {
        groups.add(
            ChatDateGroup(
                key = "month_$monthLabel",
                label = monthLabel,
                sessions = monthSessions
            )
        )
    }

    return groups
}

private fun cleanDisplayTitle(raw: String): String {
    return raw
        .replace(Regex("^(?i)(quick|title|topic)\\s*:\\s*"), "")
        .replace(Regex("[\"'`*#]+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun highlightQueryText(
    text: String,
    query: String,
    highlightColor: Color
): AnnotatedString {
    if (query.isBlank() || text.isEmpty()) {
        return AnnotatedString(text)
    }
    return buildAnnotatedString {
        append(text)
        val lowerText = text.lowercase(Locale.getDefault())
        val lowerQuery = query.lowercase(Locale.getDefault())
        var startIndex = 0
        while (startIndex < lowerText.length) {
            val found = lowerText.indexOf(lowerQuery, startIndex)
            if (found < 0) break
            val end = (found + lowerQuery.length).coerceAtMost(text.length)
            addStyle(
                style = SpanStyle(
                    color = highlightColor,
                    fontWeight = FontWeight.SemiBold,
                    background = highlightColor.copy(alpha = 0.14f)
                ),
                start = found,
                end = end
            )
            startIndex = end
        }
    }
}

fun formatSidebarRelativeTime(timestampMillis: Long): String {
    val now = System.currentTimeMillis()
    val diffMs = (now - timestampMillis).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    val days = diffMs / 86_400_000L

    return when {
        minutes < 2L -> "Now"
        minutes < 60L -> "${minutes}m"
        hours < 24L -> "${hours}h"
        days < 7L -> "${days}d"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMillis))
    }
}

/** One animation source for the drawer, Chat surface and menu icon. */
@androidx.compose.runtime.Stable
class SparkDrawerMotion(initiallyOpen: Boolean) {
    internal val slide = Animatable(if (initiallyOpen) 1f else 0f)
    internal val back = mutableFloatStateOf(0f)
    internal val fraction: () -> Float = {
        (slide.value * (1f - back.floatValue * 0.35f)).coerceIn(0f, 1f)
    }
}
