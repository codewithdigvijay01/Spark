package com.example.ui.screens.main

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.SavedStateHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged

/** Session-scoped anchors. Keep offsets only, never conversation text or attachments. */
internal class ScrollAnchors(private val saved: SavedStateHandle) {
    private val anchors = linkedMapOf<String, Pair<Int, Int>>()
    init {
        saved.get<ArrayList<String>>("spark.scroll")?.forEach { record ->
            val fields = record.split(':', limit = 3)
            val index = fields.getOrNull(0)?.toIntOrNull() ?: return@forEach
            val offset = fields.getOrNull(1)?.toIntOrNull() ?: return@forEach
            if (index >= 0 && offset >= 0 && fields.size == 3) anchors[fields.last()] = index to offset
        }
    }
    fun save(id: String, index: Int, offset: Int) {
        if (id.isBlank() || id.length > 256 || index < 0 || offset < 0) return
        anchors.remove(id)
        anchors[id] = index to offset
        while (anchors.size > 32) anchors.remove(anchors.keys.first())
        saved["spark.scroll"] = ArrayList(anchors.map { (key, pos) -> "${pos.first}:${pos.second}:$key" })
    }
    fun read(id: String?) = anchors[id]
    fun clear() { anchors.clear(); saved.remove<ArrayList<String>>("spark.scroll") }
}

@Stable
internal class ChatScrollState(val listState: LazyListState, thresholdPx: Float) {
    var autoScrollLocked by mutableStateOf(true)
    var isProgrammaticScroll by mutableStateOf(false)

    val isAtBottom by derivedStateOf {
        val layout = listState.layoutInfo
        val last = layout.visibleItemsInfo.lastOrNull()
        layout.totalItemsCount == 0 || last == null ||
            (last.index == layout.totalItemsCount - 1 && last.offset + last.size <= layout.viewportEndOffset + 96)
    }

    val isScrolledFarFromBottom by derivedStateOf {
        val layout = listState.layoutInfo
        val last = layout.visibleItemsInfo.lastOrNull()
        layout.totalItemsCount > 1 && last != null &&
            (last.index < layout.totalItemsCount - 1 || last.offset + last.size > layout.viewportEndOffset + thresholdPx)
    }
}

@Composable
internal fun rememberChatScrollState(
    anchors: ScrollAnchors,
    messages: List<ChatMessage>,
    currentSessionId: String?,
    highlightedMessageId: String?,
    isChatTabActive: Boolean,
    onScrollDirectionChanged: (Boolean) -> Unit
): ChatScrollState {
    val density = LocalDensity.current
    val restored = remember(anchors, currentSessionId) { anchors.read(currentSessionId) }
    val listState = remember(anchors, currentSessionId) {
        LazyListState(restored?.first ?: 0, restored?.second ?: 0)
    }
    if (currentSessionId != null && messages.isNotEmpty()) {
        DisposableEffect(listState, currentSessionId) {
            onDispose {
                if (listState.layoutInfo.totalItemsCount > 0)
                    anchors.save(currentSessionId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
        LaunchedEffect(listState, currentSessionId) {
            snapshotFlow { listState.isScrollInProgress }.collect { busy ->
                if (!busy && listState.layoutInfo.totalItemsCount > 0)
                    anchors.save(currentSessionId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }
    val thresholdPx = with(density) { 300.dp.toPx() }
    val scroll = remember(listState, thresholdPx) {
        ChatScrollState(listState, thresholdPx).apply { autoScrollLocked = restored == null }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                // Break auto-scroll lock whenever the user manually scrolls; NEVER auto-relock when scrolling stops.
                // Only sending a new message or tapping the scroll-to-bottom pill re-enables scroll.autoScrollLocked.
                if (scrolling && !scroll.isProgrammaticScroll) {
                    scroll.autoScrollLocked = false
                }
            }
    }

    val hideThresholdPx = with(density) { 12.dp.toPx() }
    val showThresholdPx = with(density) { 8.dp.toPx() }
    var isScrollingDown by remember { mutableStateOf(false) }
    LaunchedEffect(listState, hideThresholdPx, showThresholdPx) {
        var previousFirstVisibleIndex = 0
        var anchorScrollOffset = 0
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().collect { (currentIndex, currentOffset) ->
            if (currentIndex == 0 && currentOffset < 24) {
                isScrollingDown = false
                previousFirstVisibleIndex = currentIndex
                anchorScrollOffset = currentOffset
            } else if (currentIndex > previousFirstVisibleIndex) {
                isScrollingDown = true
                previousFirstVisibleIndex = currentIndex
                anchorScrollOffset = currentOffset
            } else if (currentIndex < previousFirstVisibleIndex) {
                isScrollingDown = false
                previousFirstVisibleIndex = currentIndex
                anchorScrollOffset = currentOffset
            } else {
                val delta = currentOffset - anchorScrollOffset
                if (delta > hideThresholdPx) {
                    isScrollingDown = true
                    anchorScrollOffset = currentOffset
                } else if (delta < -showThresholdPx) {
                    isScrollingDown = false
                    anchorScrollOffset = currentOffset
                }
            }
        }
    }

    // Report conversation scroll direction to the intelligent floating navigation controller
    LaunchedEffect(isScrollingDown, messages.isEmpty(), isChatTabActive) {
        if (!isChatTabActive) return@LaunchedEffect
        if (messages.isEmpty()) {
            onScrollDirectionChanged(false)
        } else {
            onScrollDirectionChanged(isScrollingDown)
        }
    }

    // Phase 5: Anchor the latest sent user message cleanly near the top of the viewport once,
    // so execution activity and streaming AI output unfold below it without jumping to bottom or overriding user scroll.
    var lastAnchoredUserMsgId by remember(currentSessionId) { mutableStateOf<String?>(null) }
    val latestUserMsgId = remember(messages) { messages.lastOrNull { it.isUser }?.id }
    LaunchedEffect(latestUserMsgId, currentSessionId) {
        if (messages.isEmpty()) {
            lastAnchoredUserMsgId = null
            return@LaunchedEffect
        }
        val targetUserId = latestUserMsgId ?: return@LaunchedEffect
        if (targetUserId != lastAnchoredUserMsgId && scroll.autoScrollLocked && !listState.isScrollInProgress) {
            val userIdx = messages.indexOfLast { it.id == targetUserId }
            if (userIdx >= 0) {
                lastAnchoredUserMsgId = targetUserId
                scroll.isProgrammaticScroll = true
                try {
                    listState.scrollToItem(index = userIdx, scrollOffset = 0)
                } finally {
                    scroll.isProgrammaticScroll = false
                }
            }
        }
    }
    LaunchedEffect(listState, highlightedMessageId, messages.size) {
        val targetId = highlightedMessageId ?: return@LaunchedEffect
        val idx = messages.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    return scroll
}
