package com.example.ui.screens.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember

/**
 * The reading pane keeps the same message IDs, ordering and list of neighbours
 * while one assistant response is streaming. Publish an immutable view with a
 * single changed row. Every update shares the original list, never a chain of
 * earlier token buffers. A structural edit or final result publishes a normal list.
 */
private class StreamingRows(
    val base: List<ChatMessage>,
    val position: Int,
    val current: ChatMessage
) : AbstractList<ChatMessage>(), RandomAccess {
    override val size get() = base.size
    override fun get(index: Int): ChatMessage = if (index == position) current else base[index]

    // StateFlow compares successive snapshots on every chunk.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is StreamingRows && base === other.base && position == other.position)
            return current == other.current
        return super.equals(other)
    }
    override fun hashCode() = super.hashCode()
}

internal fun List<ChatMessage>.withAssistantChange(
    id: String,
    update: (ChatMessage) -> ChatMessage
): List<ChatMessage> {
    val index = if (this is StreamingRows && current.id == id) position else indexOfLast { it.id == id }
    if (index < 0) return this
    val before = this[index]
    val after = update(before)
    if (before == after) return this
    if (before.isStreaming && after.isStreaming && !before.isUser && !after.isUser &&
        after.id == before.id && after.messageType == before.messageType) {
        if (this !is StreamingRows) return StreamingRows(this, index, after)
        if (position == index) return StreamingRows(base, index, after)
    }
    return toMutableList().also { it[index] = after }
}

/** Headers, composer and scroll effects observe only the shape of the conversation. */
@Composable
internal fun rememberThreadStructure(rows: State<List<ChatMessage>>): State<List<ChatMessage>> =
    remember(rows) {
        derivedStateOf(referentialEqualityPolicy()) {
            val snapshot = rows.value
            if (snapshot is StreamingRows) snapshot.base else snapshot
        }
    }

/** Only the in-flight row reads the fast-changing snapshot in its own lazy item scope. */
internal fun ChatMessage.liveRow(rows: State<List<ChatMessage>>): ChatMessage {
    if (!isStreaming || isUser) return this
    val snapshot = rows.value
    if (snapshot is StreamingRows && snapshot.current.id == id) return snapshot.current
    return snapshot.lastOrNull { it.id == id } ?: this
}
