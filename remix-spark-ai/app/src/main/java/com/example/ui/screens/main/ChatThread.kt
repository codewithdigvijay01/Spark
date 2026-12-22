package com.example.ui.screens.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.SparkBlockParser
import com.example.data.memory.SparkMemoryEngine
import com.example.data.workspace.SparkHomeWorkspaceStore
import com.example.ui.components.SparkSendFlightController
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.sparkLayeredShadow
import com.example.ui.theme.surface
import com.example.util.SavedBookmarkItem
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.VoicePlayerState
import kotlinx.coroutines.launch

@Stable
internal class ChatThreadMeasurements {
    var lastUserBubbleHeightPx by mutableIntStateOf(0)
    var lastAssistantHeightPx by mutableIntStateOf(0)

    fun reset() {
        lastUserBubbleHeightPx = 0
        lastAssistantHeightPx = 0
    }
}

@Composable
internal fun BoxScope.ChatThread(
    chatViewModel: ChatViewModel,
    messages: List<ChatMessage>,
    messageRows: androidx.compose.runtime.State<List<ChatMessage>>,
    scroll: ChatScrollState,
    dialogs: ChatMessageDialogState,
    measurements: ChatThreadMeasurements,
    chatViewportHeightPx: Int,
    queryBoxHeightPx: Int,
    queryBoxHeightDp: Dp,
    bottomNavClearanceDp: Dp,
    statusBarTopDp: Dp,
    chatRootWindowTopLeft: Offset,
    chatTier: ResolvedMotionTier,
    reduceMotion: Boolean,
    hasSentInCurrentView: Boolean,
    sendFlightController: SparkSendFlightController,
    selectionClearNonce: Int,
    voicePlayerState: VoicePlayerState,
    onOpenCodingWorkspace: (String) -> Unit,
    onInputTextChange: (String) -> Unit,
    onInsertDraft: (String) -> Unit,
    onFocusComposer: () -> Unit,
    onNewChat: () -> Unit,
    pullEnabled: Boolean,
    showUndoToast: (String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val tokens = LocalSparkTokens.current
    val listState = scroll.listState
    val chatColorTokens = remember(tokens.isDark) {
        com.example.ui.components.SparkChatColorTokens.resolve(tokens.isDark)
    }
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val isGenerating by chatViewModel.isGenerating.collectAsState()
    val selectedTool by chatViewModel.selectedTool.collectAsState()
    val currentSessionId by chatViewModel.currentSessionId.collectAsState()
    val currentSessionTitle by chatViewModel.currentSessionTitle.collectAsState()
    val responsePlansByMessageId by chatViewModel.responsePlansByMessageId.collectAsState()
    val highlightedMessageId by chatViewModel.highlightedMessageId.collectAsState()
    val memorySuggestionsByMessageId by chatViewModel.memorySuggestionsByMessageId.collectAsState()
    val savedBookmarks by UiPrefs.bookmarksFlow.collectAsState()
    val bookmarkedIds = remember(savedBookmarks) {
        savedBookmarks.mapTo(mutableSetOf()) { it.messageId }
    }
    val isCurrentlyStreaming = messages.lastOrNull()?.isStreaming == true
    val hasUnreadWhileScrolledUp = scroll.isScrolledFarFromBottom && (isGenerating || isCurrentlyStreaming)
    val lastUserPrompt = remember(messages) { messages.lastOrNull { it.isUser }?.text.orEmpty() }
    val renderMessages = remember(messages) {
        messages.distinctBy { it.id }
    }
    val lastUserMessageId = remember(renderMessages) {
        renderMessages.lastOrNull { it.isUser }?.id
    }
    val livePluginCardStates by com.example.data.plugins.PluginAgentBridge.liveCardStatesByTaskId.collectAsState()
    val allSavedMemories by SparkMemoryEngine.memories.collectAsState()
    val activeMemoryIds = remember(allSavedMemories) {
        allSavedMemories.asSequence().filter { it.isActive }.map { it.id }.toSet()
    }

    val lastAiMessageId = remember(renderMessages) {
        renderMessages.lastOrNull { !it.isUser }?.id
    }
    val runwaySpacerHeightPx = com.example.ui.components.SparkRunwaySpacerCalculator.computeRunwayHeightPx(
        viewportHeightPx = chatViewportHeightPx,
        topClearancePx = with(density) { (statusBarTopDp + 56.dp).roundToPx() },
        dockHeightPx = queryBoxHeightPx + with(density) { (bottomNavClearanceDp + 24.dp).roundToPx() },
        lastUserBubbleHeightPx = measurements.lastUserBubbleHeightPx,
        lastAssistantHeightPx = measurements.lastAssistantHeightPx,
        isTurnActive = hasSentInCurrentView || isGenerating
    )

    val pull = remember(listState) { NewChatPull() }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .newChatPull(pull, listState, pullEnabled && !isGenerating && !isCurrentlyStreaming, onNewChat)
            .testTag("chat_message_list"),
        contentPadding = PaddingValues(
            top = statusBarTopDp + 56.dp,
            bottom = queryBoxHeightDp + bottomNavClearanceDp + 24.dp
        )
    ) {
        itemsIndexed(
            items = renderMessages,
            key = { _, msg -> msg.id },
            contentType = { _, msg ->
                when {
                    msg.messageType == "linked_reference" -> "linked_ref"
                    msg.isUser -> "user_msg"
                    else -> "ai_msg"
                }
            }
        ) { index, item ->
            val message = item.liveRow(messageRows)
            val topSpacing = if (index == 0) 0.dp else if (renderMessages[index].isUser == renderMessages[index - 1].isUser) 12.dp else 22.dp
            Column(modifier = Modifier.padding(top = topSpacing)) {
                ChatMessageRow(
                    message = message,
                    isLatestMessage = index == renderMessages.lastIndex,
                    isLastUserMessage = message.isUser && message.id == lastUserMessageId,
                    isLastAiMessage = !message.isUser && message.id == lastAiMessageId,
                    isHighlighted = highlightedMessageId == message.id,
                    seenMessageIds = chatViewModel.seenMessageIds,
                    markdownRevealState = chatViewModel.markdownRevealState,
                    rootWindowTopLeft = chatRootWindowTopLeft,
                    voicePlayerState = voicePlayerState,
                    bubbleChatTier = chatTier,
                    uiPrefsState = uiPrefs,
                    pluginCardState = message.researchTaskId?.let { livePluginCardStates[it] },
                    activeMemoryIds = activeMemoryIds,
                    sendFlightController = sendFlightController,
                    onOpenBuildWorkspace = onOpenCodingWorkspace,
                    allowCodeToggleInUiPreview = responsePlansByMessageId[message.id]?.allowCode ?: true,
                    onLastUserHeightMeasured = { h ->
                        if (message.isUser && message.id == lastUserMessageId && h > 0) {
                            measurements.lastUserBubbleHeightPx = h
                        }
                    },
                    onLastAssistantHeightMeasured = { h ->
                        if (!message.isUser && message.id == lastAiMessageId && h > 0) {
                            measurements.lastAssistantHeightPx = h
                        }
                    },
                    onCopy = { text ->
                        SparkHaptics.tick(context)
                        copyToClipboard(context, text)
                        chatViewModel.showStatusMessage("Copied to clipboard")
                    },
                    onShare = { text ->
                        SparkHaptics.tick(context)
                        shareText(context, text)
                    },
                    onSpeak = { msg ->
                        SparkHaptics.tick(context)
                        val ttsText = SparkBlockParser.stripBlocksForTts(msg.text)
                        chatViewModel.speakMessage(context, msg.id, ttsText)
                    },
                    onLike = { msg ->
                        SparkHaptics.tick(context)
                        val nextRating = if (msg.rating == "up") null else "up"
                        chatViewModel.rateMessage(msg.id, nextRating, null, context)
                    },
                    isBookmarked = message.id in bookmarkedIds,
                    onToggleBookmark = { msg ->
                        SparkHaptics.tick(context)
                        val nowSaved = UiPrefs.toggleBookmark(
                            context = context,
                            item = SavedBookmarkItem(
                                messageId = msg.id,
                                sessionId = currentSessionId ?: "",
                                sessionTitle = currentSessionTitle,
                                text = msg.text
                            )
                        )
                        if (nowSaved && msg.text.isNotBlank()) {
                            val savedSnippet = SparkHomeWorkspaceStore.saveSnippet(
                                context = context,
                                content = msg.text,
                                title = currentSessionTitle.ifBlank { null },
                                sourceChatId = currentSessionId
                            )
                            showUndoToast("Saved to Bookmarks & Snippets") {
                                SparkHomeWorkspaceStore.deleteSnippet(context, savedSnippet.id)
                            }
                        } else {
                            chatViewModel.showStatusMessage("Removed from Bookmarks")
                        }
                    },
                    onDislike = { msg ->
                        SparkHaptics.tick(context)
                        if (msg.rating == "down") {
                            chatViewModel.rateMessage(msg.id, null, null, context)
                        } else {
                            dialogs.dislikeModalTargetMessage = msg
                        }
                    },
                    onContinueInNewChat = { msg ->
                        SparkHaptics.tick(context)
                        chatViewModel.continueInNewChat(msg, context)
                    },
                    onExport = { msg ->
                        SparkHaptics.tick(context)
                        dialogs.exportDialogTargetMessage = msg
                    },
                    onRetry = {
                        SparkHaptics.tick(context)
                        scroll.autoScrollLocked = true
                        val targetAiId = if (!message.isUser) {
                            message.id
                        } else {
                            messages.lastOrNull { !it.isUser }?.id
                        }
                        if (targetAiId != null) {
                            chatViewModel.regenerateMessage(targetAiId, context)
                        }
                    },
                    onRelay = { chatViewModel.regenerateMessage(message.id, context, confirmedRelay = true) },
                    onRetryQueuedUserMessage = { queuedUserMsg ->
                        SparkHaptics.tick(context)
                        scroll.autoScrollLocked = true
                        chatViewModel.retryQueuedUserMessage(queuedUserMsg.id, context)
                    },
                    onLinkedCardClick = { linkedMsg ->
                        dialogs.previewLinkedMessage = linkedMsg
                    },
                    onFollowUpChipClick = { followUpText ->
                        SparkHaptics.tick(context)
                        scroll.autoScrollLocked = true
                        onInputTextChange("")
                        chatViewModel.sendMessage(followUpText, context)
                    },
                    onAskQuotedSelection = { selectedQuote ->
                        val quotedPrefix = "> ${selectedQuote.trim().replace("\n", "\n> ")}\n\n"
                        onInputTextChange(quotedPrefix)
                        onFocusComposer()
                    },
                    onOpenAttachmentFullscreen = { inlineAtt ->
                        dialogs.fullScreenPreviewAttachment = inlineAtt
                    },
                    onLongPressMessage = { targetMsg ->
                        SparkHaptics.contextClick(view, context)
                        dialogs.longPressMenuTargetMessage = targetMsg
                    },
                    memoryAndPersonasEnabled = uiPrefs.memoryEnabled,
                    suggestedMemoryFact = memorySuggestionsByMessageId[message.id],
                    onOpenMemoryUsed = { usedIds ->
                        SparkHaptics.tick(context)
                        dialogs.memoryUsedSheetIds = usedIds
                    },
                    onAcceptMemorySuggestion = { fact ->
                        SparkHaptics.success(context)
                        chatViewModel.acceptMemorySuggestion(message.id, fact, context)
                        chatViewModel.showStatusMessage("Saved to Spark Memory")
                    },
                    onDismissMemorySuggestion = {
                        SparkHaptics.tick(context)
                        chatViewModel.dismissMemorySuggestion(message.id)
                    },
                    isResumeToolActive = selectedTool?.id == "builtin_resume_cover_letter",
                    onAuthorizePluginFromChat = { taskId, pluginId, accountEmail, launchBrowser, selectedScopes ->
                        chatViewModel.authorizePluginInChatAndResume(
                            taskId = taskId,
                            pluginId = pluginId,
                            accountEmail = accountEmail,
                            launchBrowser = launchBrowser,
                            context = context,
                            selectedScopes = selectedScopes
                        )
                    },
                    onGrantMissingPluginScope = { card ->
                        chatViewModel.grantMissingScopeInChat(card, context)
                    },
                    selectionClearNonce = selectionClearNonce,
                    isUserTyping = false,
                    lastUserPrompt = lastUserPrompt,
                    onSendStructuredReply = { _, wire ->
                        SparkHaptics.tick(context)
                        scroll.autoScrollLocked = true
                        chatViewModel.sendMessage(wire, context)
                    },
                    onFocusComposerWithPrompt = { starter ->
                        onInsertDraft(starter)
                        onFocusComposer()
                    },
                    onToast = { toastMsg ->
                        chatViewModel.showStatusMessage(toastMsg)
                    }
                )
            }
        }
        if (runwaySpacerHeightPx > 0) {
            item(key = "chat_runway_spacer", contentType = "runway_spacer") {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { runwaySpacerHeightPx.toDp() })
                        .testTag("chat_runway_spacer")
                )
            }
        }
    }

    NewChatPullHint(pull, reduceMotion, Modifier.align(Alignment.BottomCenter)
        .padding(bottom = queryBoxHeightDp + bottomNavClearanceDp + 20.dp))

    // Phase 1.4: Scroll-to-bottom pill pinned cleanly above the composer dock fade (~150ms fade + scale)
    androidx.compose.animation.AnimatedVisibility(
        visible = scroll.isScrolledFarFromBottom && messages.size > 1,
        enter = fadeIn(com.example.ui.components.SparkChatMotion.microSpec(com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion)) +
            scaleIn(initialScale = 0.88f, animationSpec = com.example.ui.components.SparkChatMotion.microSpec(com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion)),
        exit = fadeOut(com.example.ui.components.SparkChatMotion.microSpec(com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion)) +
            scaleOut(targetScale = 0.88f, animationSpec = com.example.ui.components.SparkChatMotion.microSpec(com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion)),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(
                end = 16.dp,
                bottom = queryBoxHeightDp + bottomNavClearanceDp + 16.dp
            )
    ) {
        PressScaleBox(
            onClick = {
                SparkHaptics.tick(context)
                scroll.autoScrollLocked = true
                coroutineScope.launch {
                    scroll.isProgrammaticScroll = true
                    try {
                        listState.animateScrollToItem(messages.lastIndex)
                    } finally {
                        scroll.isProgrammaticScroll = false
                    }
                }
            },
            shape = CircleShape,
            modifier = Modifier.testTag("scroll_to_bottom_fab")
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .widthIn(min = 40.dp)
                        .sparkLayeredShadow(shape = CircleShape, isDark = tokens.isDark)
                        .clip(CircleShape)
                        .background(chatColorTokens.surface)
                        .border(1.dp, chatColorTokens.composerBorder, CircleShape)
                        .padding(horizontal = if (hasUnreadWhileScrolledUp) 12.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hasUnreadWhileScrolledUp) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A84FF))
                                .testTag("scroll_to_bottom_unread_dot")
                        )
                        Text(
                            text = "New",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = tokens.text
                        )
                    }
                    Icon(
                        imageVector = SfChatIcons.ArrowDown,
                        contentDescription = "Scroll to bottom",
                        tint = tokens.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
