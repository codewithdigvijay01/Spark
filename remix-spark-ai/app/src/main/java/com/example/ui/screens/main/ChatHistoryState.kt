package com.example.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

@Composable
internal fun ConversationSkeleton(top: Dp) {
    val t = LocalSparkTokens.current
    Column(Modifier.fillMaxSize().padding(top = top, start = 21.dp, end = 21.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; contentDescription = "Loading conversation" }
        .testTag("chat_loading"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            Spacer(Modifier.align(Alignment.End).fillMaxWidth(if (it == 0) .55f else .4f)
                .height(46.dp).background(t.iosSecondarySurface, SparkStyle.panel))
            Spacer(Modifier.height(5.dp))
            listOf(.93f, .78f, .42f).forEach { fraction ->
                Spacer(Modifier.fillMaxWidth(fraction).height(12.dp)
                    .background(t.iosBorders.copy(alpha = .65f), RoundedCornerShape(8.dp)))
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
internal fun ConversationUnavailable(message: String, onRetry: () -> Unit, onNewChat: () -> Unit) {
    val t = LocalSparkTokens.current
    Column(Modifier.fillMaxSize().padding(horizontal = 26.dp).testTag("chat_history_error"),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Conversation unavailable", style = SparkStyle.title, textAlign = TextAlign.Center, color = t.iosPrimaryText)
        Spacer(Modifier.height(7.dp))
        Text(message, style = SparkStyle.row, color = t.iosSecondaryText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onNewChat) { Text("New chat", color = t.iosPrimaryText) }
            OutlinedButton(onRetry, modifier = Modifier.testTag("chat_history_retry")) { Text("Retry", color = t.accentInk) }
        }
    }
}
