package com.example.ui.screens.coding

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import com.example.data.vibe.VibeConsoleLevel

internal enum class LogLevel { ALL, ERROR, WARN, INFO }
internal data class LogRow(val text: String, val level: LogLevel)
private val errorLine = Regex("""(?i)\b(\w*error|failed|\w*exception|fatal|failure)\b|^e:|^✖""")
private val warningLine = Regex("""(?i)\b(warning|warn|deprecated)\b|^w:""")
internal fun classifyOutput(line: String): LogLevel = when {
    errorLine.containsMatchIn(line) -> LogLevel.ERROR
    warningLine.containsMatchIn(line) -> LogLevel.WARN
    else -> LogLevel.INFO
}

@Composable
internal fun StudioLogs(state: StudioWorkspace, actions: StudioActions) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(LogLevel.ALL) }
    var follow by remember { mutableStateOf(true) }
    val clipboard = LocalClipboardManager.current
    val scroll = rememberLazyListState()
    val logs = remember(state.timeline, state.console) {
        buildList {
            state.timeline.events.filter { it.eventType == "log.output" && it.actor == "sandbox" }.forEach { event ->
                event.message.lineSequence().forEach { line ->
                    if (line.isNotEmpty()) add(LogRow(line, classifyOutput(line)))
                }
            }
            state.console.forEach { entry ->
                val severity = when (entry.level) {
                    VibeConsoleLevel.ERROR -> LogLevel.ERROR
                    VibeConsoleLevel.WARN -> LogLevel.WARN
                    else -> LogLevel.INFO
                }
                add(LogRow("[Device preview] " + entry.message, severity))
            }
        }
    }
    val visible = remember(logs, query, filter) {
        logs.filter { (filter == LogLevel.ALL || it.level == filter) && it.text.contains(query, ignoreCase = true) }
    }
    LaunchedEffect(visible, follow) { if (follow && visible.isNotEmpty()) scroll.scrollToItem(visible.lastIndex) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        StudioField(query, "Search output") { query = it }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LogLevel.entries.forEach { level ->
                StudioPill(level.name.lowercase().humanize(), strong = filter == level) { filter = level }
            }
            IconButton(onClick = { follow = !follow }) {
                Icon(if (follow) Icons.Outlined.Pause else Icons.Outlined.VerticalAlignBottom,
                    if (follow) "Pause auto-scroll" else "Follow logs", tint = ink.text)
            }
            IconButton(enabled = visible.isNotEmpty(), onClick = {
                clipboard.setText(AnnotatedString(visible.joinToString("\n") { it.text }.takeLast(160000)))
                state.message = "Copied the latest matching output."
            }) { Icon(Icons.Outlined.ContentCopy, "Copy matching logs", tint = ink.text) }
            IconButton(enabled = logs.isNotEmpty(), onClick = { actions.logs(logs.joinToString("\n") { it.text }) }) {
                Icon(Icons.Outlined.FileDownload, "Download logs", tint = ink.text)
            }
        }
        if (state.timeline.sequence > 1000) HelpText("Latest events shown. Download for the complete server log.")
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HelpText(if (logs.isEmpty()) "No terminal or preview output yet." else "No matching lines.")
            }
        } else SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(ink.paper),
                state = scroll, contentPadding = PaddingValues(11.dp)) {
                itemsIndexed(visible) { _, row ->
                    Text(row.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                        lineHeight = 18.sp, color = when (row.level) {
                            LogLevel.ERROR -> ink.danger
                            LogLevel.WARN -> ink.tintIcon
                            else -> ink.text
                        })
                }
            }
        }
    }
}
