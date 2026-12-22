package com.example.ui.screens.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.account.AccountDailyUsageSnapshot
import com.example.data.account.AccountUsageRepository
import com.example.data.repository.FirestoreChatSession
import com.example.data.workspace.HomeLayoutConfig
import com.example.data.workspace.HomeSectionId
import com.example.data.workspace.SearchHitKind
import com.example.data.workspace.SparkHomeWorkspaceStore
import com.example.data.workspace.SparkPromptItem
import com.example.data.workspace.SparkSavedSnippet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkEmptyStateView
import com.example.ui.theme.SparkRadius
import com.example.ui.theme.SparkSpacing
import com.example.ui.theme.SparkTypographyScale
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.sparkPressScale
import com.example.util.SparkHaptics
import com.example.util.UiPrefs

enum class SparkWorkspaceHubTab(val label: String) {
    SEARCH("Search"),
    PROMPTS("Prompts"),
    SNIPPETS("Snippets"),
    USAGE("Usage")
}

/**
 * Tracks which recent chat session has already been surfaced in the transient Home
 * notification pill so the same session does not repeatedly pop up.
 */
object SparkRecentChatNotificationTracker {
    @Volatile
    private var lastShownSessionId: String? = null

    fun shouldShowFor(sessionId: String?): Boolean {
        if (sessionId.isNullOrBlank()) return false
        return lastShownSessionId != sessionId
    }

    fun markShown(sessionId: String) {
        if (sessionId.isNotBlank()) {
            lastShownSessionId = sessionId
        }
    }

    fun resetForTest() {
        lastShownSessionId = null
    }
}

/**
 * Compact, auto-dismissing animated Recent Chat shortcut notification positioned directly
 * below the Home header. Tapping opens the conversation; dismissing never deletes sidebar history.
 */
@Composable
fun SparkRecentChatNotificationPill(
    latestSession: FirestoreChatSession?,
    isEnabled: Boolean,
    reduceMotion: Boolean,
    onResumeSession: (FirestoreChatSession) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    var isVisible by remember { mutableStateOf(false) }
    val sessionId = latestSession?.id

    LaunchedEffect(sessionId, isEnabled) {
        if (isEnabled && latestSession != null && SparkRecentChatNotificationTracker.shouldShowFor(sessionId)) {
            SparkRecentChatNotificationTracker.markShown(latestSession.id)
            isVisible = true
            kotlinx.coroutines.delay(5200L)
            isVisible = false
        } else if (!isEnabled || latestSession == null) {
            isVisible = false
        }
    }

    val pillBg = if (tokens.isDark) Color(0xFF17181E) else Color(0xFFF6F5F2)
    val pillBorder = if (tokens.isDark) Color.White.copy(alpha = 0.11f) else Color(0xFFE4E2DC)
    val primaryText = if (tokens.isDark) Color(0xFFF2F3F7) else Color(0xFF252525)
    val secondaryText = if (tokens.isDark) Color(0xFF9498A6) else Color(0xFF707070)
    val pillShape = RoundedCornerShape(999.dp)

    androidx.compose.animation.AnimatedVisibility(
        visible = isVisible && latestSession != null,
        enter = if (reduceMotion) {
            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120))
        } else {
            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.slideInVertically(
                    initialOffsetY = { -it / 2 },
                    animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.84f, stiffness = 340f)
                )
        },
        exit = if (reduceMotion) {
            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(100))
        } else {
            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) +
                androidx.compose.animation.slideOutVertically(
                    targetOffsetY = { -it / 2 },
                    animationSpec = androidx.compose.animation.core.tween(200)
                )
        },
        modifier = modifier
    ) {
        if (latestSession != null) {
            Row(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(pillShape)
                    .background(pillBg)
                    .border(0.8.dp, pillBorder, pillShape)
                    .sparkPressScale(
                        onClick = {
                            isVisible = false
                            onResumeSession(latestSession)
                        }
                    )
                    .padding(start = 11.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("home_recent_chat_notification_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = "Recent chat",
                    tint = if (tokens.isDark) Color(0xFFA78BFA) else Color(0xFF6D28D9),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Recent",
                    style = SparkTypographyScale.caption.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = secondaryText,
                    maxLines = 1
                )
                Text(
                    text = latestSession.title.ifBlank { "Continue chat" },
                    style = SparkTypographyScale.caption.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp
                    ),
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(14.dp)
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .sparkPressScale(onClick = { isVisible = false })
                        .testTag("home_recent_chat_dismiss"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss recent chat shortcut",
                        tint = secondaryText,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact lower Home strip rendering Pinned Chats and the subtle 3D-perspective horizontal
 * Quick Actions shelf with soft edge fading. (Recent Chat shortcut is surfaced via the
 * auto-dismissing top notification pill below the Home header.)
 */
@Composable
fun SparkHomeLowerWorkspaceStrip(
    layoutConfig: HomeLayoutConfig,
    latestSession: FirestoreChatSession?,
    pinnedSessions: List<FirestoreChatSession>,
    isOffline: Boolean,
    onResumeSession: (FirestoreChatSession) -> Unit,
    onQuickActionWrite: () -> Unit,
    onQuickActionExplain: () -> Unit,
    onQuickActionCode: () -> Unit,
    onQuickActionResearch: () -> Unit,
    onQuickActionCreateImage: () -> Unit,
    onOpenWorkspaceHub: (SparkWorkspaceHubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val surfaceBg = if (tokens.isDark) Color(0xFF17171B) else Color(0xFFF3F2EF)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.085f) else Color(0xFFE4E2DC)
    val primaryText = if (tokens.isDark) Color(0xFFF0F1F5) else Color(0xFF252525)
    val secondaryText = if (tokens.isDark) Color(0xFF9196A4) else Color(0xFF707070)
    val edgeFadeColor = if (tokens.isDark) Color(0xFF000000) else Color(0xFFFFFFFF)

    val orderedLowerSections = remember(layoutConfig) {
        layoutConfig.orderedSections.filter {
            it != HomeSectionId.SUGGESTIONS &&
                it != HomeSectionId.CONTINUE_CHAT &&
                layoutConfig.isVisible(it)
        }
    }

    if (orderedLowerSections.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_lower_workspace_strip"),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        horizontalAlignment = Alignment.Start
    ) {
        orderedLowerSections.forEach { section ->
            when (section) {
                HomeSectionId.CONTINUE_CHAT -> Unit

                HomeSectionId.PINNED_CHATS -> {
                    if (pinnedSessions.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("home_pinned_chats_row"),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            pinnedSessions.take(6).forEach { session ->
                                val chipShape = RoundedCornerShape(SparkRadius.pill)
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 34.dp)
                                        .clip(chipShape)
                                        .background(surfaceBg)
                                        .border(0.75.dp, borderColor, chipShape)
                                        .sparkPressScale(onClick = { onResumeSession(session) })
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("home_pinned_chip_${session.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PushPin,
                                        contentDescription = "Pinned",
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = session.title.ifBlank { "Pinned chat" },
                                        style = SparkTypographyScale.caption.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp
                                        ),
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                HomeSectionId.QUICK_ACTIONS -> {
                    val actions = remember(isOffline) {
                        listOf(
                            Triple("write", "Write", Icons.Outlined.Edit),
                            Triple("explain", "Explain", Icons.Outlined.Lightbulb),
                            Triple("code", "Code", Icons.Outlined.Code),
                            Triple("research", "Research", Icons.Outlined.TravelExplore),
                            Triple("create_image", "Create Image", Icons.Outlined.Image),
                            Triple("library", "Library", Icons.Outlined.BookmarkBorder)
                        )
                    }
                    val shelfScrollState = rememberScrollState()
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(shelfScrollState)
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                                .testTag("home_smart_quick_actions_row"),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val maxScroll = shelfScrollState.maxValue.coerceAtLeast(1)
                            val scrollFraction = (shelfScrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                            actions.forEachIndexed { index, (id, label, icon) ->
                                val itemPosition = index.toFloat() / (actions.lastIndex.coerceAtLeast(1)).toFloat()
                                val distanceFromFocus = (itemPosition - scrollFraction).coerceIn(-1f, 1f)
                                val absDist = kotlin.math.abs(distanceFromFocus)
                                val perspectiveScale = 1f - (absDist * 0.035f)
                                val subtleTiltY = distanceFromFocus * -4.5f

                                val chipShape = RoundedCornerShape(SparkRadius.pill)
                                val accentTint = when (id) {
                                    "write" -> Color(0xFFFDBA8C)
                                    "explain" -> Color(0xFFA78BFA)
                                    "code" -> Color(0xFF7DD3E8)
                                    "research" -> Color(0xFF60A5FA)
                                    "create_image" -> Color(0xFFF4A5C8)
                                    else -> secondaryText
                                }
                                Row(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = perspectiveScale
                                            scaleY = perspectiveScale
                                            rotationY = subtleTiltY
                                            cameraDistance = 12f * density
                                        }
                                        .defaultMinSize(minHeight = 35.dp)
                                        .clip(chipShape)
                                        .background(surfaceBg)
                                        .border(0.75.dp, borderColor, chipShape)
                                        .sparkPressScale(
                                            onClick = {
                                                when (id) {
                                                    "write" -> onQuickActionWrite()
                                                    "explain" -> onQuickActionExplain()
                                                    "code" -> onQuickActionCode()
                                                    "research" -> onQuickActionResearch()
                                                    "create_image" -> onQuickActionCreateImage()
                                                    else -> onOpenWorkspaceHub(SparkWorkspaceHubTab.PROMPTS)
                                                }
                                            }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("quick_action_$id"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = accentTint,
                                        modifier = Modifier.size(13.5.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = SparkTypographyScale.caption.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp
                                        ),
                                        color = primaryText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Soft horizontal edge masks for refined perspective shelf framing
                        if (shelfScrollState.value > 4) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(18.dp)
                                    .height(38.dp)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            colors = listOf(edgeFadeColor.copy(alpha = 0.85f), Color.Transparent)
                                        )
                                    )
                            )
                        }
                        if (shelfScrollState.value < shelfScrollState.maxValue - 4) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(22.dp)
                                    .height(38.dp)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, edgeFadeColor.copy(alpha = 0.90f))
                                        )
                                    )
                            )
                        }
                    }
                }

                HomeSectionId.SUGGESTIONS -> Unit
            }
        }
    }
}

/**
 * Compact Workspace Hub sheet housing Universal Search, Prompt Library, Saved Snippets,
 * and reliable Usage & Limits Preview without cluttering the Home canvas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkWorkspaceHubSheet(
    initialTab: SparkWorkspaceHubTab,
    sessions: List<FirestoreChatSession>,
    selectedModelLabel: String,
    isOffline: Boolean,
    onDismiss: () -> Unit,
    onOpenChatSession: (String) -> Unit,
    onInsertPromptIntoComposer: (String) -> Unit,
    onShowUndo: (message: String, onUndo: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingPrompt by remember { mutableStateOf<SparkPromptItem?>(null) }
    var showCreatePromptDialog by remember { mutableStateOf(false) }

    val prompts by SparkHomeWorkspaceStore.prompts.collectAsState()
    val snippets by SparkHomeWorkspaceStore.snippets.collectAsState()
    val pinnedIds by SparkHomeWorkspaceStore.pinnedChatIds.collectAsState()
    val usageSnapshot by AccountUsageRepository.snapshot.collectAsState()

    LaunchedEffect(Unit) {
        SparkHomeWorkspaceStore.init(context)
        runCatching { AccountUsageRepository.refreshSnapshot(context) }
    }

    val sheetBg = if (tokens.isDark) Color(0xFF101116) else Color(0xFFFAFAFC)
    val cardBg = if (tokens.isDark) Color(0xFF171922) else Color(0xFFFFFFFF)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE5E7EF)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F8) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9399A8) else Color(0xFF636875)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = SparkRadius.sheet, topEnd = SparkRadius.sheet)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = SparkSpacing.md)
                .padding(bottom = SparkSpacing.md)
                .testTag("workspace_hub_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Workspace Hub",
                        style = SparkTypographyScale.headline,
                        color = primaryText
                    )
                    Text(
                        text = if (isOffline) "Offline workspace ready" else "Search, prompts, snippets & live usage",
                        style = SparkTypographyScale.caption,
                        color = secondaryText
                    )
                }
                if (activeTab == SparkWorkspaceHubTab.PROMPTS) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(SparkRadius.pill))
                            .background(if (tokens.isDark) Color(0xFF252836) else Color(0xFF111216))
                            .sparkPressScale(onClick = {
                                editingPrompt = null
                                showCreatePromptDialog = true
                            })
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("prompt_library_new_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text("New", style = SparkTypographyScale.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4-way segmented tab bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SparkRadius.chip))
                    .background(if (tokens.isDark) Color(0xFF171922) else Color(0xFFEDEEF3))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SparkWorkspaceHubTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    if (tokens.isDark) Color(0xFF282B38) else Color.White
                                } else Color.Transparent
                            )
                            .sparkPressScale(onClick = { activeTab = tab })
                            .padding(vertical = 8.dp)
                            .testTag("workspace_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            style = SparkTypographyScale.caption.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) primaryText else secondaryText,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (activeTab) {
                SparkWorkspaceHubTab.SEARCH -> {
                    HubSearchBar(
                        query = searchQuery,
                        placeholder = "Search chats, pinned, prompts, snippets...",
                        onQueryChange = { searchQuery = it },
                        cardBg = cardBg,
                        borderColor = borderColor,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val hits = remember(searchQuery, sessions, prompts, snippets, pinnedIds) {
                        SparkHomeWorkspaceStore.universalSearch(
                            query = searchQuery,
                            sessions = sessions,
                            prompts = prompts,
                            snippets = snippets,
                            pinnedIds = pinnedIds.toSet()
                        )
                    }
                    if (hits.isEmpty()) {
                        SparkEmptyStateView(
                            icon = Icons.Default.Search,
                            title = "No matches found",
                            subtitle = "Try another keyword across your chats, prompts, or saved snippets."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(hits, key = { it.id }) { hit ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(SparkRadius.chip))
                                        .background(cardBg)
                                        .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                                        .sparkPressScale(
                                            onClick = {
                                                when (hit.kind) {
                                                    SearchHitKind.PINNED_CHAT,
                                                    SearchHitKind.CHAT_HISTORY -> {
                                                        onOpenChatSession(hit.payload)
                                                        onDismiss()
                                                    }
                                                    SearchHitKind.PROMPT,
                                                    SearchHitKind.SNIPPET -> {
                                                        onInsertPromptIntoComposer(hit.payload)
                                                        onDismiss()
                                                    }
                                                }
                                            }
                                        )
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val badgeColor = when (hit.kind) {
                                        SearchHitKind.PINNED_CHAT -> Color(0xFFF59E0B)
                                        SearchHitKind.PROMPT -> Color(0xFFA78BFA)
                                        SearchHitKind.SNIPPET -> Color(0xFF7DD3E8)
                                        SearchHitKind.CHAT_HISTORY -> secondaryText
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(badgeColor.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = hit.kind.label,
                                            style = SparkTypographyScale.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                                            color = badgeColor
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = hit.title,
                                            style = SparkTypographyScale.label,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = hit.subtitle,
                                            style = SparkTypographyScale.caption,
                                            color = secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SparkWorkspaceHubTab.PROMPTS -> {
                    HubSearchBar(
                        query = searchQuery,
                        placeholder = "Filter prompt library...",
                        onQueryChange = { searchQuery = it },
                        cardBg = cardBg,
                        borderColor = borderColor,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SparkHomeWorkspaceStore.promptCategories.forEach { cat ->
                            val selected = cat == selectedCategory
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(SparkRadius.pill))
                                    .background(
                                        if (selected) {
                                            if (tokens.isDark) Color(0xFF2B2E3D) else Color(0xFF111216)
                                        } else cardBg
                                    )
                                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.pill))
                                    .sparkPressScale(onClick = { selectedCategory = cat })
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cat,
                                    style = SparkTypographyScale.caption.copy(fontWeight = FontWeight.Medium),
                                    color = if (selected) Color.White else secondaryText
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    val filteredPrompts = remember(prompts, selectedCategory, searchQuery) {
                        val q = searchQuery.trim().lowercase()
                        prompts
                            .filter { p ->
                                (selectedCategory == "All" || p.category.equals(selectedCategory, ignoreCase = true)) &&
                                    (q.isBlank() || p.title.lowercase().contains(q) || p.body.lowercase().contains(q))
                            }
                            .sortedByDescending { it.isFavorite }
                    }

                    if (filteredPrompts.isEmpty()) {
                        SparkEmptyStateView(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "No prompts here yet",
                            subtitle = "Save reusable prompts for fast 1-tap workflows, even offline.",
                            actionLabel = "Create prompt",
                            onActionClick = {
                                editingPrompt = null
                                showCreatePromptDialog = true
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredPrompts, key = { it.id }) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(SparkRadius.chip))
                                        .background(cardBg)
                                        .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                                        .sparkPressScale(
                                            onClick = {
                                                onInsertPromptIntoComposer(item.body)
                                                onDismiss()
                                            }
                                        )
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = SparkTypographyScale.label.copy(fontWeight = FontWeight.SemiBold),
                                                color = primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.category,
                                                style = SparkTypographyScale.caption,
                                                color = Color(0xFFA78BFA)
                                            )
                                        }
                                        IconButton(
                                            onClick = { SparkHomeWorkspaceStore.togglePromptFavorite(context, item.id) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                                contentDescription = "Favorite prompt",
                                                tint = if (item.isFavorite) Color(0xFFFACC15) else secondaryText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingPrompt = item
                                                showCreatePromptDialog = true
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Edit prompt",
                                                tint = secondaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val removed = SparkHomeWorkspaceStore.deletePrompt(context, item.id)
                                                if (removed != null) {
                                                    onShowUndo("Prompt removed") {
                                                        SparkHomeWorkspaceStore.restorePrompt(context, removed)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete prompt",
                                                tint = secondaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = item.body,
                                        style = SparkTypographyScale.caption,
                                        color = secondaryText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                SparkWorkspaceHubTab.SNIPPETS -> {
                    if (snippets.isEmpty()) {
                        SparkEmptyStateView(
                            icon = Icons.Outlined.BookmarkBorder,
                            title = "No saved snippets yet",
                            subtitle = "Tap Save Snippet on any Spark AI response to keep key answers ready offline."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(snippets, key = { it.id }) { snippet ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(SparkRadius.chip))
                                        .background(cardBg)
                                        .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = snippet.title,
                                            style = SparkTypographyScale.label.copy(fontWeight = FontWeight.SemiBold),
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Spark Snippet", snippet.content))
                                                SparkHaptics.tick(context)
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy snippet", tint = secondaryText, modifier = Modifier.size(17.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                onInsertPromptIntoComposer(snippet.content)
                                                onDismiss()
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Reuse snippet", tint = Color(0xFF7DD3E8), modifier = Modifier.size(17.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                val removed = SparkHomeWorkspaceStore.deleteSnippet(context, snippet.id)
                                                if (removed != null) {
                                                    onShowUndo("Snippet deleted") {
                                                        SparkHomeWorkspaceStore.restoreSnippet(context, removed)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete snippet", tint = secondaryText, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = snippet.content,
                                        style = SparkTypographyScale.caption,
                                        color = secondaryText,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                SparkWorkspaceHubTab.USAGE -> {
                    UsageAndLimitsPreviewContent(
                        snapshot = usageSnapshot,
                        selectedModelLabel = selectedModelLabel,
                        isOffline = isOffline,
                        cardBg = cardBg,
                        borderColor = borderColor,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    )
                }
            }
        }
    }

    if (showCreatePromptDialog) {
        var titleInput by remember(editingPrompt) { mutableStateOf(editingPrompt?.title.orEmpty()) }
        var bodyInput by remember(editingPrompt) { mutableStateOf(editingPrompt?.body.orEmpty()) }
        var categoryInput by remember(editingPrompt) { mutableStateOf(editingPrompt?.category ?: "Writing") }

        AlertDialog(
            onDismissRequest = { showCreatePromptDialog = false },
            title = { Text(if (editingPrompt == null) "New Prompt" else "Edit Prompt") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bodyInput,
                        onValueChange = { bodyInput = it },
                        label = { Text("Prompt text") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SparkHomeWorkspaceStore.promptCategories.filter { it != "All" }.forEach { cat ->
                            val selected = cat == categoryInput
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(SparkRadius.pill))
                                    .background(if (selected) Color(0xFF6D28D9) else cardBg)
                                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.pill))
                                    .sparkPressScale(onClick = { categoryInput = cat })
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = cat,
                                    style = SparkTypographyScale.caption,
                                    color = if (selected) Color.White else secondaryText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = bodyInput.isNotBlank(),
                    onClick = {
                        SparkHomeWorkspaceStore.upsertPrompt(
                            context = context,
                            title = titleInput,
                            body = bodyInput,
                            category = categoryInput,
                            existingId = editingPrompt?.id
                        )
                        showCreatePromptDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePromptDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun UsageAndLimitsPreviewContent(
    snapshot: AccountDailyUsageSnapshot,
    selectedModelLabel: String,
    isOffline: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("usage_limits_preview_content"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active model & availability card (grounded in real state — zero fabricated caps)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SparkRadius.card))
                .background(cardBg)
                .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.card))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = Color(0xFFA78BFA),
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = selectedModelLabel.ifBlank { "Spark Pro" },
                        style = SparkTypographyScale.title,
                        color = primaryText
                    )
                    Text(
                        text = if (isOffline) "Offline · Network needed for live generation" else "Available · ${snapshot.resetsLabel}",
                        style = SparkTypographyScale.caption,
                        color = secondaryText
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isOffline) Color(0xFFEF7A6D) else Color(0xFF22C55E))
            )
        }

        // Verified local daily metrics
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UsageMetricTile("Messages today", snapshot.messagesToday.toString(), cardBg, borderColor, primaryText, secondaryText, Modifier.weight(1f))
            UsageMetricTile("Images today", snapshot.imagesGeneratedToday.toString(), cardBg, borderColor, primaryText, secondaryText, Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UsageMetricTile("Voice time", snapshot.voiceDisplayValue, cardBg, borderColor, primaryText, secondaryText, Modifier.weight(1f))
            UsageMetricTile("Tool actions", snapshot.pluginActionsToday.toString(), cardBg, borderColor, primaryText, secondaryText, Modifier.weight(1f))
        }

        // Only show enforced task quota when genuinely reported by ScheduleRepository
        val quota = snapshot.enforcedTaskQuota
        if (quota != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SparkRadius.chip))
                    .background(cardBg)
                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                    .padding(12.dp)
            ) {
                Text(
                    text = "Scheduled task quota",
                    style = SparkTypographyScale.label.copy(fontWeight = FontWeight.SemiBold),
                    color = primaryText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Active tasks: ${quota.activeTaskCount}/${quota.maxActiveTasks} · Runs today: ${quota.todayExecutionsCount}/${quota.maxDailyExecutions}",
                    style = SparkTypographyScale.caption,
                    color = secondaryText
                )
            }
        } else {
            Text(
                text = "Backend quota caps are only displayed when explicitly enforced by your account plan. Counters above reflect verified local activity today.",
                style = SparkTypographyScale.caption,
                color = secondaryText,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun UsageMetricTile(
    label: String,
    value: String,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(SparkRadius.chip))
            .background(cardBg)
            .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
            .padding(12.dp)
    ) {
        Text(text = value, style = SparkTypographyScale.headline, color = primaryText)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, style = SparkTypographyScale.caption, color = secondaryText)
    }
}

@Composable
private fun HubSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(SparkRadius.chip))
            .background(cardBg)
            .border(0.85.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.Search, contentDescription = null, tint = secondaryText, modifier = Modifier.size(18.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(text = placeholder, style = SparkTypographyScale.label, color = secondaryText)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = SparkTypographyScale.label.copy(color = primaryText),
                cursorBrush = SolidColor(primaryText),
                modifier = Modifier.fillMaxWidth().testTag("workspace_hub_search_input")
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = secondaryText, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Quick Personalization & Customizable Home Layout bottom sheet:
 * - Theme (Light / Dark / System)
 * - Haptics, Home Suggestions, Default Composer Size
 * - Reorder / show-hide Home sections + Reset to default
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkHomeCustomizeSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val themeMode by UiPrefs.themeModeFlow.collectAsState()
    val uiPrefsState by UiPrefs.stateFlow.collectAsState()
    val layoutConfig by SparkHomeWorkspaceStore.layoutConfig.collectAsState()

    val sheetBg = if (tokens.isDark) Color(0xFF101116) else Color(0xFFFAFAFC)
    val cardBg = if (tokens.isDark) Color(0xFF171922) else Color(0xFFFFFFFF)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE5E7EF)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F8) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9399A8) else Color(0xFF636875)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = SparkRadius.sheet, topEnd = SparkRadius.sheet)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = SparkSpacing.md)
                .padding(bottom = SparkSpacing.lg)
                .testTag("home_customize_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(20.dp))
                    Text("Personalize Home", style = SparkTypographyScale.headline, color = primaryText)
                }
                TextButton(
                    onClick = {
                        SparkHomeWorkspaceStore.resetHomeLayoutToDefault(context)
                        UiPrefs.setHomepageSuggestionsEnabled(context, true)
                        SparkHaptics.tick(context)
                    },
                    modifier = Modifier.testTag("home_layout_reset_button")
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset")
                }
            }

            // Quick Theme Switcher
            Text("APPEARANCE", style = SparkTypographyScale.sectionHeader, color = secondaryText)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SparkRadius.chip))
                    .background(cardBg)
                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val selected = mode == themeMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    if (tokens.isDark) Color(0xFF282B38) else Color(0xFF111216)
                                } else Color.Transparent
                            )
                            .sparkPressScale(onClick = { UiPrefs.setThemeMode(context, mode) })
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = SparkTypographyScale.label,
                            color = if (selected) Color.White else secondaryText
                        )
                    }
                }
            }

            // Quick Preferences
            Text("EXPERIENCE", style = SparkTypographyScale.sectionHeader, color = secondaryText)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SparkRadius.card))
                    .background(cardBg)
                    .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.card))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                CustomizeToggleRow(
                    title = "Haptic feedback",
                    subtitle = "Subtle tactile confirmation on key actions",
                    checked = uiPrefsState.haptics,
                    onCheckedChange = { UiPrefs.setHaptics(context, it) },
                    primaryText = primaryText,
                    secondaryText = secondaryText
                )
                CustomizeToggleRow(
                    title = "Home suggestions",
                    subtitle = "Show contextual pills above the composer",
                    checked = uiPrefsState.homepageSuggestionsEnabled,
                    onCheckedChange = { UiPrefs.setHomepageSuggestionsEnabled(context, it) },
                    primaryText = primaryText,
                    secondaryText = secondaryText
                )
                CustomizeToggleRow(
                    title = "Expanded composer by default",
                    subtitle = "Start with extra vertical room for longer prompts",
                    checked = layoutConfig.expandComposerByDefault,
                    onCheckedChange = { SparkHomeWorkspaceStore.setExpandComposerByDefault(context, it) },
                    primaryText = primaryText,
                    secondaryText = secondaryText
                )
            }

            // Customizable Home Sections (reorder + visibility)
            Text("HOME LAYOUT SECTIONS", style = SparkTypographyScale.sectionHeader, color = secondaryText)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                layoutConfig.orderedSections.forEachIndexed { index, section ->
                    val visible = layoutConfig.isVisible(section)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(SparkRadius.chip))
                            .background(cardBg)
                            .border(0.8.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(section.displayLabel, style = SparkTypographyScale.label, color = primaryText)
                            Text(section.subtitle, style = SparkTypographyScale.caption, color = secondaryText)
                        }
                        IconButton(
                            enabled = index > 0,
                            onClick = { SparkHomeWorkspaceStore.moveSection(context, section, moveUp = true) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move up", tint = if (index > 0) primaryText else secondaryText.copy(alpha = 0.35f))
                        }
                        IconButton(
                            enabled = index < layoutConfig.orderedSections.lastIndex,
                            onClick = { SparkHomeWorkspaceStore.moveSection(context, section, moveUp = false) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Move down", tint = if (index < layoutConfig.orderedSections.lastIndex) primaryText else secondaryText.copy(alpha = 0.35f))
                        }
                        Switch(
                            checked = visible,
                            onCheckedChange = { SparkHomeWorkspaceStore.setSectionVisible(context, section, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomizeToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    primaryText: Color,
    secondaryText: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = SparkTypographyScale.label, color = primaryText)
            Text(subtitle, style = SparkTypographyScale.caption, color = secondaryText)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
