package com.example.ui.screens.main

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.RawSourceInput
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.chat.output.SparkStructuredReplyCodec
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.plugins.AutonomousExecutionCardState
import com.example.ui.components.ChatGenerationStatus
import com.example.ui.components.SparkSendFlightController
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquirclePill
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.VoicePlayerState
import kotlinx.coroutines.launch

@Composable
internal fun ChatMessageRow(
    message: ChatMessage,
    isLatestMessage: Boolean,
    isLastUserMessage: Boolean,
    isLastAiMessage: Boolean = false,
    isHighlighted: Boolean,
    seenMessageIds: MutableSet<String>,
    markdownRevealState: SparkMarkdownRevealState? = null,
    rootWindowTopLeft: Offset = Offset.Zero,
    voicePlayerState: VoicePlayerState,
    bubbleChatTier: ResolvedMotionTier,
    sendFlightController: SparkSendFlightController? = null,
    onLastUserHeightMeasured: (Int) -> Unit = {},
    onLastAssistantHeightMeasured: (Int) -> Unit = {},
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onSpeak: (ChatMessage) -> Unit,
    onLike: (ChatMessage) -> Unit,
    onDislike: (ChatMessage) -> Unit,
    onContinueInNewChat: (ChatMessage) -> Unit,
    onExport: (ChatMessage) -> Unit,
    onRetry: () -> Unit,
    onLinkedCardClick: (ChatMessage) -> Unit,
    onFollowUpChipClick: (String) -> Unit,
    onAskQuotedSelection: (String) -> Unit,
    onOpenAttachmentFullscreen: (ResolvedInlineAttachment) -> Unit,
    onLongPressMessage: (ChatMessage) -> Unit,
    isBookmarked: Boolean = false,
    onToggleBookmark: (ChatMessage) -> Unit = {},
    onRetryQueuedUserMessage: (ChatMessage) -> Unit = {},
    memoryAndPersonasEnabled: Boolean = true,
    suggestedMemoryFact: String? = null,
    onOpenMemoryUsed: (List<String>) -> Unit = {},
    onAcceptMemorySuggestion: (String) -> Unit = {},
    onDismissMemorySuggestion: () -> Unit = {},
    isResumeToolActive: Boolean = false,
    onAuthorizePluginFromChat: (taskId: String, pluginId: String, accountEmail: String, launchBrowser: Boolean, selectedScopes: List<String>) -> Unit = { _, _, _, _, _ -> },
    onGrantMissingPluginScope: (AutonomousExecutionCardState) -> Unit = {},
    selectionClearNonce: Int = 0,
    isUserTyping: Boolean = false,
    lastUserPrompt: String = "",
    onSendStructuredReply: (visible: String, wire: String) -> Unit = { _, _ -> },
    onFocusComposerWithPrompt: (String) -> Unit = {},
    onToast: (String) -> Unit = {},
    uiPrefsState: UiPrefsState = UiPrefs.stateFlow.value,
    pluginCardState: AutonomousExecutionCardState? = null,
    activeMemoryIds: Set<String> = emptySet(),
    onOpenBuildWorkspace: (String) -> Unit = {},
    allowCodeToggleInUiPreview: Boolean = true,
    onRelay: () -> Unit = {}
) {
    // Skip row entrance animation for user messages handled by Send-Flight (zero double-fade)
    // and remember seen IDs cleanly in session-scoped ViewModel set.
    val visibleUserText = remember(message.text, message.isUser) {
        if (message.isUser) SparkStructuredReplyCodec.stripHiddenTagsForDisplay(message.text) else ""
    }
    val handledBySendFlight = message.isUser && sendFlightController != null && (
        sendFlightController.shouldHideRealBubble(message.id, visibleUserText, isLastUserMessage) ||
            (sendFlightController.activeFlight != null && isLastUserMessage)
        )
    val isNewMessage = remember(message.id, handledBySendFlight) {
        if (handledBySendFlight) {
            seenMessageIds.add(message.id)
            false
        } else if (seenMessageIds.contains(message.id)) {
            false
        } else {
            seenMessageIds.add(message.id)
            true
        }
    }

    val entranceAnimY = remember(message.id) { Animatable(if (isNewMessage) 12f else 0f) }
    val entranceAlpha = remember(message.id) { Animatable(if (isNewMessage) 0f else 1f) }

    LaunchedEffect(message.id) {
        if (isNewMessage && !handledBySendFlight) {
            launch {
                entranceAnimY.animateTo(
                    0f,
                    spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                entranceAlpha.animateTo(
                    1f,
                    spring(stiffness = Spring.StiffnessMediumLow)
                )
            }
        }
    }

    if (message.messageType == "linked_reference") {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            LinkedMessageCard(
                message = message,
                onClick = { onLinkedCardClick(message) }
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = entranceAnimY.value.dp.toPx()
                alpha = entranceAlpha.value
            }
    ) {
        if (message.isUser) {
            ChatMessageUserBubble(
                message = message,
                visibleUserText = visibleUserText,
                isHighlighted = isHighlighted,
                isLastUserMessage = isLastUserMessage,
                rootWindowTopLeft = rootWindowTopLeft,
                sendFlightController = sendFlightController,
                onLastUserHeightMeasured = onLastUserHeightMeasured,
                onOpenAttachmentFullscreen = onOpenAttachmentFullscreen,
                onFollowUpChipClick = onFollowUpChipClick,
                onLongPressMessage = onLongPressMessage,
                onRetryQueuedUserMessage = onRetryQueuedUserMessage
            )
        } else {
            // AI Assistant Response Row: SINGLE authoritative generation status (no overlapping/duplicate thinking indicators)
            val generationStatus = remember(
                message.isStreaming,
                message.isSearchingWeb,
                message.thinkingStageText,
                message.activityEvents,
                message.errorText,
                message.status,
                message.text.isNotBlank()
            ) {
                com.example.ui.components.resolveAuthoritativeGenerationStatus(message)
            }
            val uiPrefs = uiPrefsState
            val isThinkingState = generationStatus is ChatGenerationStatus.Preparing ||
                generationStatus is ChatGenerationStatus.Searching ||
                generationStatus is ChatGenerationStatus.ReadingPages ||
                generationStatus is ChatGenerationStatus.ToolExecution
            val hasActivityToShow = (message.isStreaming && message.text.isBlank()) ||
                message.isSearchingWeb ||
                message.usedWebSearch ||
                message.activityEvents.isNotEmpty() ||
                message.groundingSources.isNotEmpty() ||
                message.webSearchQueries.isNotEmpty() ||
                message.persistedActivitySummary?.hasMeaningfulWork == true ||
                message.status == "interrupted"
            val tokens = LocalSparkTokens.current
            // Long presses must use the latest streamed text without restarting an active gesture.
            val latestLongPress by rememberUpdatedState { onLongPressMessage(message) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (isLastAiMessage) onLastAssistantHeightMeasured(size.height)
                    }
                    .pointerInput(message.id) {
                        detectTapGestures(
                            onLongPress = { latestLongPress() }
                        )
                    }
                    .testTag("ai_message_container")
            ) {
                // Phase 1.5: Single unified Activity Timeline (ZERO Spark avatar/logo, ZERO "Spark" label, ZERO "Preparing...")
                val activityOpenContext = LocalContext.current
                if (hasActivityToShow && message.messageType != "generated_image") {
                    com.example.ui.components.SparkChatActivityTimeline(
                        message = message,
                        isDark = tokens.isDark,
                        reduceMotion = uiPrefs.reduceMotion,
                        onOpenUrl = { url ->
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                activityOpenContext.startActivity(intent)
                            }
                        },
                        onRetrySearch = onRetry,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                    )
                }

                ChatMessagePluginCard(
                    pluginCardState = pluginCardState,
                    bubbleChatTier = bubbleChatTier,
                    onAuthorizePluginFromChat = onAuthorizePluginFromChat,
                    onGrantMissingPluginScope = onGrantMissingPluginScope,
                    onFollowUpChipClick = onFollowUpChipClick
                )

                // Image generation shimmer card only (no duplicate four-dot fallback indicator)
                if (isThinkingState && message.errorText == null && message.messageType == "generated_image") {
                    com.example.ui.screens.imagegen.ImagineGenerationShimmerCard(
                        aspectRatio = "1:1",
                        onCancel = onRetry,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                    )
                }

                val cleanedSourcesResult = remember(message.groundingSources) {
                    SparkSourceFilter.cleanAndDedupeWithHidden(
                        message.groundingSources.map { src ->
                            RawSourceInput(
                                title = src.title.ifBlank { src.domain },
                                url = src.uri,
                                snippet = src.snippet
                            )
                        }
                    )
                }
                ChatMessageResponse(
                    message = message,
                    isLatestMessage = isLatestMessage,
                    isThinkingState = isThinkingState,
                    bubbleChatTier = bubbleChatTier,
                    uiPrefs = uiPrefs,
                    cleanedSourcesResult = cleanedSourcesResult,
                    markdownRevealState = markdownRevealState,
                    selectionClearNonce = selectionClearNonce,
                    isUserTyping = isUserTyping,
                    lastUserPrompt = lastUserPrompt,
                    allowCodeToggleInUiPreview = allowCodeToggleInUiPreview,
                    onAskQuotedSelection = onAskQuotedSelection,
                    onSendStructuredReply = onSendStructuredReply,
                    onFocusComposerWithPrompt = onFocusComposerWithPrompt,
                    onOpenBuildWorkspace = onOpenBuildWorkspace,
                    onFollowUpChipClick = onFollowUpChipClick,
                    onRetry = onRetry,
                    onRelay = onRelay,
                    onToast = onToast
                )

                if (!uiPrefs.chatOutputV1Enabled && message.groundingSources.isNotEmpty() && !message.isStreaming) {
                    LegacySourceChips(message)
                }
                if (memoryAndPersonasEnabled && !message.isStreaming && message.errorText == null) {
                    MessageMemoryChips(
                        message = message,
                        activeMemoryIds = activeMemoryIds,
                        suggestedMemoryFact = suggestedMemoryFact,
                        onOpenMemoryUsed = onOpenMemoryUsed,
                        onAcceptMemorySuggestion = onAcceptMemorySuggestion,
                        onDismissMemorySuggestion = onDismissMemorySuggestion
                    )
                }

                if (message.errorText == null && (message.text.isNotBlank() || message.isStreaming)) {
                    val cleanedSources = cleanedSourcesResult.cleaned
                    ChatMessageToolbar(
                        message = message,
                        isLatestMessage = isLatestMessage,
                        isBookmarked = isBookmarked,
                        isResumeToolActive = isResumeToolActive,
                        reduceMotion = uiPrefs.reduceMotion,
                        voicePlayerState = voicePlayerState,
                        lastUserPrompt = lastUserPrompt,
                        cleanedSources = cleanedSources,
                        onCopy = onCopy,
                        onShare = onShare,
                        onSpeak = onSpeak,
                        onLike = onLike,
                        onDislike = onDislike,
                        onContinueInNewChat = onContinueInNewChat,
                        onExport = onExport,
                        onRetry = onRetry,
                        onToggleBookmark = onToggleBookmark,
                        onFollowUpChipClick = onFollowUpChipClick,
                        onToast = onToast
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessagePluginCard(
    pluginCardState: AutonomousExecutionCardState?,
    bubbleChatTier: ResolvedMotionTier,
    onAuthorizePluginFromChat: (taskId: String, pluginId: String, accountEmail: String, launchBrowser: Boolean, selectedScopes: List<String>) -> Unit,
    onGrantMissingPluginScope: (AutonomousExecutionCardState) -> Unit,
    onFollowUpChipClick: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var activePermissionSheetCard by remember {
        mutableStateOf<AutonomousExecutionCardState?>(null)
    }
    var activeDraftInspectorId by remember {
        mutableStateOf<String?>(null)
    }
    val pluginActionContext = LocalContext.current

    if (pluginCardState != null) {
        var pluginRowVisible by remember(pluginCardState.taskId) { mutableStateOf(false) }
        LaunchedEffect(pluginCardState.taskId) { pluginRowVisible = true }
        val pluginSlideProgress by animateFloatAsState(
            targetValue = if (pluginRowVisible) 1f else 0f,
            animationSpec = com.example.ui.screens.customize.CustomizeMotionSpec.softSpring(bubbleChatTier),
            label = "plugin_status_row_slide"
        )
        AutonomousPluginExecutionCard(
            cardState = pluginCardState,
            onConnectAccountClick = { card ->
                activePermissionSheetCard = card
            },
            onGrantMissingScopeClick = { card ->
                onGrantMissingPluginScope(card)
            },
            onConfirmActionClick = { confirmPrompt ->
                onFollowUpChipClick(confirmPrompt)
            },
            onInspectDraftClick = { draftId ->
                activeDraftInspectorId = draftId
            },
            onRetryClick = { retryPrompt ->
                onFollowUpChipClick(retryPrompt)
            },
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                .graphicsLayer {
                    val p = pluginSlideProgress.coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * 12.dp.toPx()
                }
        )
    }

    activePermissionSheetCard?.let { permCard ->
        InChatPluginPermissionSheet(
            cardState = permCard,
            onDismiss = { activePermissionSheetCard = null },
            onAuthorizeAndResume = { taskId, pluginId, accountEmail, launchBrowser, selectedScopes ->
                activePermissionSheetCard = null
                if (com.example.data.plugins.GooglePluginAuthManager.isGooglePlugin(pluginId)) {
                    onAuthorizePluginFromChat(taskId, pluginId, accountEmail, false, selectedScopes)
                } else {
                    coroutineScope.launch {
                        val appCtx = pluginActionContext.applicationContext ?: pluginActionContext
                        val currentOwnerId = try {
                            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                                ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                        } catch (_: Exception) {
                            com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                        }
                        val spec = com.example.data.plugins.PluginRegistry.catalog.firstOrNull {
                            it.pluginId == pluginId
                        } ?: return@launch
                        val depId = spec.connectorDependencies.firstOrNull()
                        val scopes = selectedScopes.ifEmpty { spec.security.scopedPermissions }

                        if (depId != null) {
                            val (authUrl, _) = com.example.data.plugins.PluginOAuthManager.buildAndRecordPkceAuthorizationUrl(
                                context = appCtx,
                                integrationId = depId,
                                providerName = spec.name,
                                requestedScopes = scopes,
                                loginHintEmail = accountEmail.takeIf { it.contains("@") }
                            )
                            if (launchBrowser && !authUrl.isNullOrBlank()) {
                                com.example.data.plugins.PluginOAuthManager.launchBrowserOAuth(appCtx, authUrl)
                                return@launch
                            }
                        }
                        val repo = com.example.data.plugins.PluginRepository(appCtx)
                        repo.authorizeConnectorsAndInstallPlugin(
                            ownerId = currentOwnerId,
                            pluginId = pluginId,
                            accountEmail = accountEmail,
                            authMethod = "OAuth 2.0 + PKCE (S256)"
                        )
                        val resumePrompt = permCard.primaryActivity?.pendingUserPrompt.orEmpty()
                        com.example.data.plugins.PluginAgentBridge.markTaskAuthenticatedAndResuming(
                            taskId = taskId,
                            accountEmail = accountEmail
                        )
                        if (resumePrompt.isNotBlank()) {
                            onFollowUpChipClick(resumePrompt)
                        }
                    }
                }
            }
        )
    }

    activeDraftInspectorId?.let { draftId ->
        InChatGmailDraftInspectorSheet(
            draftId = draftId,
            onDismiss = { activeDraftInspectorId = null },
            onRequestSendConfirmation = { sendPrompt ->
                activeDraftInspectorId = null
                onFollowUpChipClick(sendPrompt)
            }
        )
    }
}

@Composable
private fun LegacySourceChips(
    message: ChatMessage
) {
    val tokens = LocalSparkTokens.current
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val context = LocalContext.current
        message.groundingSources.forEach { source ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color.White)
                    .border(1.dp, if (tokens.isDark) tokens.hairline else Color(0xFFE5E7EB), RoundedCornerShape(999.dp))
                    .clickable {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.uri)))
                        } catch (_: Exception) {
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.Globe,
                    contentDescription = null,
                    tint = Color(0xFF3978F6),
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = source.title.ifBlank { source.domain },
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = if (tokens.isDark) tokens.tintIcon else Color(0xFF171A35),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp)
                )
            }
        }
    }
}

@Composable
private fun MessageMemoryChips(
    message: ChatMessage,
    activeMemoryIds: Set<String>,
    suggestedMemoryFact: String?,
    onOpenMemoryUsed: (List<String>) -> Unit,
    onAcceptMemorySuggestion: (String) -> Unit,
    onDismissMemorySuggestion: () -> Unit
) {
    val tokens = LocalSparkTokens.current
    val activeUsedIds = remember(message.usedMemoryIds, activeMemoryIds) {
        message.usedMemoryIds.filter { activeMemoryIds.contains(it) }
    }
    if (activeUsedIds.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .height(26.dp)
                .surface(
                    shape = SquirclePill,
                    fill = if (tokens.isDark) Color(0xFF141417) else Color.White.copy(alpha = 0.94f),
                    border = BorderStroke(0.8.dp, tokens.hairline),
                    shadowElevation = 1.dp
                )
                .clickable { onOpenMemoryUsed(activeUsedIds) }
                .padding(horizontal = 10.dp)
                .testTag("memory_used_chip_${message.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = "Memory used",
                tint = tokens.accentStart,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Memory used (${activeUsedIds.size})",
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                color = tokens.secondary
            )
        }
    }

    if (!suggestedMemoryFact.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .surface(
                    shape = SquircleShape(14.dp),
                    fill = if (tokens.isDark) Color(0xFF131D33) else Color.White.copy(alpha = 0.96f),
                    border = BorderStroke(0.8.dp, tokens.hairline),
                    shadowElevation = 2.dp
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("memory_suggestion_chip_${message.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Save to memory?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = tokens.accentStart
                )
                Text(
                    text = suggestedMemoryFact,
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = tokens.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .surface(
                            shape = SquirclePill,
                            fill = tokens.accentStart
                        )
                        .clickable { onAcceptMemorySuggestion(suggestedMemoryFact) }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("save_memory_suggestion_button")
                ) {
                    Text(
                        text = "Save",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { onDismissMemorySuggestion() }
                        .testTag("dismiss_memory_suggestion_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss memory suggestion",
                        tint = tokens.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
