package com.example.ui.screens.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import kotlin.math.abs

@Stable
internal class NewChatPull {
    var progress by mutableFloatStateOf(0f)
        private set
    val armed get() = progress >= 1f
    fun update(distance: Float, threshold: Float) {
        progress = if (threshold > 0) (distance / threshold).coerceIn(0f, 1f) else 0f
    }
    fun release(): Boolean = armed.also { cancel() }
    fun cancel() { progress = 0f }
}

/**
 * A gesture must BEGIN at rest at the end of the list. A fast fling that
 * happens to reach the end, horizontal gestures, edge/back swipes, multiple
 * fingers and long presses for text selection cannot start a new chat.
 */
@Composable
internal fun Modifier.newChatPull(
    state: NewChatPull, list: LazyListState, enabled: Boolean, onNewChat: () -> Unit
): Modifier {
    val latest by rememberUpdatedState(onNewChat)
    val feedback = LocalHapticFeedback.current
    return pointerInput(list, enabled, state) {
        if (!enabled) return@pointerInput
        val threshold = 106.dp.toPx()
        val edge = 24.dp.toPx()
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.isConsumed || list.canScrollForward || list.isScrollInProgress ||
                    down.position.x !in edge..(size.width - edge) || down.position.y > size.height - edge)
                    return@awaitEachGesture
                var engaged = false
                var signalled = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || list.canScrollForward) break
                        val up = down.position.y - change.position.y
                        val sideways = abs(change.position.x - down.position.x)
                        if (!change.pressed) {
                            if (engaged) {
                                change.consume()
                                state.update(up, threshold)
                                if (state.release()) latest()
                            }
                            break
                        }
                        if (!engaged) {
                            if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis ||
                                up < -viewConfiguration.touchSlop || sideways > viewConfiguration.touchSlop && sideways >= up) break
                            if (up <= viewConfiguration.touchSlop || up < sideways * 1.4f) continue
                            engaged = true
                        }
                        change.consume()
                        state.update(up, threshold)
                        if (state.armed && !signalled) {
                            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            signalled = true
                        }
                    }
                } finally { state.cancel() }
            }
        } finally { state.cancel() }
    }
}

@Composable
internal fun NewChatPullHint(pull: NewChatPull, reduceMotion: Boolean, modifier: Modifier) {
    val t = LocalSparkTokens.current
    val duration = if (reduceMotion) 0 else 135
    val show by remember(pull) { derivedStateOf { pull.progress > 0f } }
    val armed by remember(pull) { derivedStateOf { pull.armed } }
    AnimatedVisibility(show, modifier, enter = fadeIn(tween(duration)) + expandVertically(tween(duration), Alignment.Bottom),
        exit = fadeOut(tween(duration)) + shrinkVertically(tween(duration), Alignment.Bottom)) {
        Row(Modifier.background(t.iosInputBackground, SparkStyle.pill).border(1.dp, t.iosBorders, SparkStyle.pill)
            .padding(horizontal = 15.dp, vertical = 10.dp).testTag("pull_new_chat")
            .semantics { liveRegion = LiveRegionMode.Polite; stateDescription = if (armed) "Release to start" else "Pull up" },
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Crossfade(armed, animationSpec = tween(duration), label = "new_chat_ready") { ready ->
                if (ready) Icon(Icons.Outlined.Check, "Ready", Modifier.size(20.dp), tint = t.accentInk)
                else CircularProgressIndicator(progress = { pull.progress }, modifier = Modifier.size(20.dp),
                    color = t.accentInk, strokeWidth = 2.dp, trackColor = t.iosSecondarySurface)
            }
            Text("New chat", style = SparkStyle.row, color = t.iosPrimaryText)
        }
    }
}
