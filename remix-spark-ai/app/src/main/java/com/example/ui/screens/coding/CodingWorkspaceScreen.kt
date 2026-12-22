package com.example.ui.screens.coding

import android.animation.ValueAnimator
import com.example.ui.components.SparkCircleAction
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.components.SparkDesignTokens2
import com.example.ui.components.SparkSidebarMenuButton
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import com.example.util.UiPrefs
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal val SparkTokens.paper get() = SparkDesignTokens2.elevated(isDark)
internal val LocalStudioMotion = staticCompositionLocalOf { true }
internal val studioMotion: Boolean @Composable get() = LocalStudioMotion.current
internal val ink: SparkTokens @Composable get() = LocalSparkTokens.current

@Composable
fun CodingWorkspaceScreen(
    onBack: () -> Unit,
    initialPrompt: String = "",
    tokens: SparkTokens = LocalSparkTokens.current,
    isEmbeddedTab: Boolean = false,
    onOpenSidebar: (() -> Unit)? = null,
    bottomNavClearanceDp: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val auth = remember { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
    var uid by remember { mutableStateOf(auth?.currentUser?.takeUnless { it.isAnonymous }?.uid.orEmpty()) }
    DisposableEffect(auth) {
        val observer = FirebaseAuth.AuthStateListener { session ->
            uid = session.currentUser?.takeUnless { it.isAnonymous }?.uid.orEmpty()
        }
        auth?.addAuthStateListener(observer)
        onDispose { auth?.removeAuthStateListener(observer) }
    }
    val reduce by UiPrefs.reduceMotionFlow.collectAsState()
    val motion = !reduce && ValueAnimator.areAnimatorsEnabled()
    CompositionLocalProvider(LocalSparkTokens provides tokens, LocalStudioMotion provides motion) {
        key(uid) {
            val context = LocalContext.current.applicationContext
            val scope = rememberCoroutineScope()
            val state = remember(context, uid) { StudioWorkspace(context, uid, scope) }
            var resumeId by rememberSaveable(uid) { mutableStateOf<String?>(null) }
            var handoff by rememberSaveable(uid) { mutableStateOf("") }
            val draft = if (isEmbeddedTab) LocalStudioDraft.current else null
            DisposableEffect(state, draft) {
                onDispose {
                    if (draft != null && state.local == null) {
                        draft.owner = uid
                        draft.task = state.taskId
                        draft.prompt = state.prompt
                    }
                }
            }
            val actions = rememberStudioActions(state)
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            LaunchedEffect(state) {
                if (initialPrompt.isBlank() || initialPrompt == handoff) {
                    resumeId?.let { state.openCloud(it) }
                    if (draft != null && draft.owner == uid && draft.task == state.taskId) state.prompt = draft.prompt
                }
                state.localProjects()
            }
            LaunchedEffect(initialPrompt) {
                if (initialPrompt.isNotBlank() && initialPrompt != handoff) {
                    handoff = initialPrompt
                    state.prompt = initialPrompt.trim().take(16000)
                }
            }
            LaunchedEffect(state.taskId, state.retry, lifecycle) {
                val id = state.taskId
                resumeId = id
                if (id != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { state.observe(id) }
            }
            LaunchedEffect(state, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        state.discover()
                        delay(90000L)
                    }
                }
            }
            val filesNeeded = state.tab == CodingWorkspaceTab.PREVIEW || state.tab == CodingWorkspaceTab.FILES || state.task?.finished == true
            LaunchedEffect(state.taskId, filesNeeded, state.timeline.lastEdit, state.fileRefresh, state.task?.finished) {
                val id = state.taskId ?: return@LaunchedEffect
                if (filesNeeded) {
                    if (state.timeline.lastEdit > 0 && state.task?.finished != true) delay(400)
                    state.loadFiles(id)
                }
            }
            BackHandler(enabled = !state.home || !isEmbeddedTab) {
                if (!state.busy) {
                    if (state.home) onBack() else state.homeScreen()
                }
            }
            StudioSurface(state, actions, onBack, onOpenSidebar, isEmbeddedTab, bottomNavClearanceDp, modifier)
        }
    }
}

// Kept only in process. Never serialize prompts into the Activity saved-state bundle.
internal class StudioDraft {
    var owner: String? = null
    var task: String? = null
    var prompt = ""
}
internal val LocalStudioDraft = staticCompositionLocalOf<StudioDraft?> { null }

@Stable
internal class PromptFlight {
    var origin by mutableStateOf(Rect.Zero)
    var destination by mutableStateOf(Rect.Zero)
    var offset by mutableStateOf(Offset.Zero)
    var flying by mutableStateOf(false)
    var text by mutableStateOf("")
    val progress = Animatable(1f)
}

@Composable
internal fun StudioSurface(
    state: StudioWorkspace, actions: StudioActions, onBack: () -> Unit, onOpenSidebar: (() -> Unit)?,
    embedded: Boolean, clearance: Dp, modifier: Modifier
) {
    val motion = studioMotion
    val focus = LocalFocusManager.current
    val flight = remember(state) { PromptFlight() }
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density) > 0
    LaunchedEffect(state.flight) {
        if (state.flight == 0 || !motion || flight.origin == Rect.Zero || state.home) return@LaunchedEffect
        focus.clearFocus()
        val from = flight.origin
        flight.text = state.sentPrompt
        flight.progress.snapTo(0f)
        flight.flying = true
        try {
            val target = withTimeoutOrNull(550) {
                snapshotFlow { flight.destination }.firstNonEmptyRect()
            } ?: return@LaunchedEffect
            flight.origin = from
            flight.destination = target
            flight.progress.animateTo(1f, tween(385, easing = FastOutSlowInEasing))
        } finally { flight.flying = false }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) { delay(8000); state.message = null }
    }
    Box(modifier.fillMaxSize().background(ink.iosBackground).testTag("studio_screen")
        .onGloballyPositioned { flight.offset = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()
            .navigationBarsPadding()
            .padding(bottom = clearance),
            horizontalAlignment = Alignment.CenterHorizontally) {
            StudioHeader(state, actions, onBack, onOpenSidebar)
            Box(Modifier.weight(1f).widthIn(max = 840.dp).fillMaxWidth()) {
                if (state.home) {
                    StudioHome(state, actions)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        StudioTabs(state)
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            AnimatedContent(
                                targetState = state.tab,
                                transitionSpec = {
                                    if (motion) (fadeIn(tween(165)) + slideInVertically(tween(180)) { it / 30 }) togetherWith fadeOut(tween(90))
                                    else EnterTransition.None togetherWith ExitTransition.None
                                }, label = "Workspace view"
                            ) { tab ->
                                when (tab) {
                                    CodingWorkspaceTab.ACTIVITY -> StudioActivity(state, actions, flight)
                                    CodingWorkspaceTab.PREVIEW -> StudioPreview(state, actions)
                                    CodingWorkspaceTab.FILES -> StudioFileBrowser(state, actions)
                                    CodingWorkspaceTab.LOGS -> StudioLogs(state, actions)
                                }
                            }
                        }
                    }
                }
            }
            state.message?.let {
                Surface(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("studio_notice")
                    .widthIn(max = 600.dp).clickable { state.message = null }, shape = RoundedCornerShape(16.dp),
                    color = ink.text, contentColor = ink.iosBackground, shadowElevation = 4.dp) {
                    Text(it, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(12.dp))
                }
            }
            if (state.taskId == null || state.task != null) {
                StudioComposer(state, actions, flight)
            }
        }
        if (flight.flying) {
            val start = flight.origin
            val end = flight.destination
            Box(Modifier.width(with(density) { start.width.coerceAtLeast(1f).toDp() })
                .graphicsLayer {
                    val t = flight.progress.value
                    translationX = start.left + (end.left - start.left) * t - flight.offset.x
                    translationY = start.top + (end.top - start.top) * t - flight.offset.y
                    alpha = if (t < .84f) 1f else (1f - t) / .16f
                    scaleX = 1f - .04f * t
                    scaleY = scaleX
                }.clip(RoundedCornerShape(14.dp)).background(ink.paper).padding(8.dp)) {
                Text(flight.text, color = ink.text, fontFamily = InterFont, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }

    }
    StudioOverlays(state, actions)
}

private suspend fun kotlinx.coroutines.flow.Flow<Rect>.firstNonEmptyRect(): Rect =
    first { it.width > 0 && it.height > 0 }

@Composable
private fun StudioHeader(state: StudioWorkspace, actions: StudioActions, back: () -> Unit, sidebar: (() -> Unit)?) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (state.home && sidebar != null) {
            SparkSidebarMenuButton(ink.isDark, sidebar, reduceMotion = !studioMotion)
        } else {
            IconButton(onClick = { if (state.home) back() else state.homeScreen() }, enabled = !state.busy) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Go back", tint = ink.text)
            }
        }
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !state.busy) { if (state.home) menu = true else state.sheet = StudioSheet.PROJECTS }
            .padding(horizontal = 9.dp, vertical = 4.dp).testTag("studio_project_selector"), horizontalAlignment = if (state.home) Alignment.CenterHorizontally else Alignment.Start) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.home) "Spark Code" else state.currentName, color = ink.text,
                    fontFamily = InterFont, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Outlined.ExpandMore, "Choose workspace", tint = ink.secondary, modifier = Modifier.size(18.dp))
            }
            val subtitle = when {
                state.home -> "Development workspace"
                state.local != null -> "On device · ${state.repository.files.size} files"
                state.reconnecting -> "Reconnecting…"
                state.task != null -> (developmentModels[state.task?.recent?.model] ?: "Primary") + if (state.task?.qaEnabled == true) "  ·  Meta QA" else "  ·  QA off"
                else -> "Loading workspace…"
            }
            if (!state.home) Text(subtitle, color = ink.secondary, fontFamily = InterFont, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            SparkCircleAction(if (state.home) Icons.Outlined.GraphicEq else Icons.Outlined.MoreHoriz,
                if (state.home) "Dictate instructions" else "Workspace options",
                Modifier.testTag(if (state.home) "studio_voice" else "studio_menu"), enabled = !state.busy) {
                if (state.home) actions.voice() else menu = true
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = ink.paper) {
                @Composable fun option(name: String, action: () -> Unit) {
                    DropdownMenuItem(text = { Text(name, color = ink.text) }, onClick = { menu = false; action() })
                }
                if (!state.home) option("New workspace") { state.homeScreen() }
                if (state.home) option("Workspaces") { state.sheet = StudioSheet.PROJECTS }
                if (state.home) option("New local project", actions.blankProject)
                if (state.home) option("Import repository") { state.sheet = StudioSheet.IMPORT }
                option("GitHub & APK builds") { state.sheet = StudioSheet.GITHUB }
                if (!state.home && (state.task != null || state.local != null)) {
                    option("Checkpoints") { state.sheet = StudioSheet.CHECKPOINTS }
                    option("Download project ZIP", actions.download)
                }
                option("Dictate instructions", actions.voice)
                option("Design rules") { state.sheet = StudioSheet.RULES }
                if (state.task?.plan != null) option("Project plan") { state.sheet = StudioSheet.PLAN }
                option("Server & usage") { state.sheet = StudioSheet.STATUS }
                if (state.home && sidebar != null) option("Back to chat", back)
            }
        }
    }
}

@Composable
private fun StudioTabs(state: StudioWorkspace) {
    val selected = state.tab
    Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(17.dp)).background(ink.iosSecondarySurface).padding(4.dp)) {
        CodingWorkspaceTab.entries.forEach { tab ->
            val active = selected == tab
            val surface by animateColorAsState(if (active) ink.paper else androidx.compose.ui.graphics.Color.Transparent,
                if (studioMotion) tween(160) else snap(), label = "Tab")
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(surface)
                .clickable { state.tab = tab }.heightIn(min = 40.dp).testTag("studio_tab_${tab.name}"),
                contentAlignment = Alignment.Center) {
                Text(tab.label, fontFamily = InterFont, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) ink.text else ink.secondary, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}
