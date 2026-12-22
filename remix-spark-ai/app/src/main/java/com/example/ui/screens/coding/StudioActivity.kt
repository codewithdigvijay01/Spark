package com.example.ui.screens.coding

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.data.taskspine.SparkTaskEventRecord
import com.example.ui.theme.InterFont
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun StudioActivity(state: StudioWorkspace, actions: StudioActions, flight: PromptFlight) {
    val task = state.task
    val project = state.local
    val motion = studioMotion
    if (project != null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Text("On this device", color = ink.text, fontSize = 20.sp, fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
            HelpText("${project.files.size} files · ${project.checkpoints.size} checkpoints\n${project.description}")
            StudioProjectLine("Browse files", "Read and edit source", Icons.Outlined.FolderOpen) { state.tab = CodingWorkspaceTab.FILES }
            if ("index.html" in project.files) StudioProjectLine("Open preview", "Local web project", Icons.Outlined.Language) {
                state.tab = CodingWorkspaceTab.PREVIEW
            }
            StudioProjectLine("Checkpoints", "Save or restore a version", Icons.Outlined.History) { state.sheet = StudioSheet.CHECKPOINTS }
            StudioButton("Download project ZIP", action = actions.download)
        }
        return
    }
    if (task == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!state.reconnecting && state.message == null) CircularProgressIndicator(color = ink.text)
                HelpText(if (state.reconnecting) "Reconnecting to your workspace…" else "Opening workspace…")
                StudioPill("Reload") { state.retry++ }
            }
        }
        return
    }
    val rows = remember(state.timeline) { state.timeline.events.filterNot { it.eventType == "log.output" }.asReversed() }
    val scroll = rememberLazyListState()
    val instruction = rows.firstOrNull { it.eventType == "task.instructions_queued" }
    LaunchedEffect(state.flight) { if (state.flight > 0) scroll.scrollToItem(0) }
    DisposableEffect(state.taskId) { onDispose { flight.destination = androidx.compose.ui.geometry.Rect.Zero } }
    LazyColumn(Modifier.fillMaxSize().testTag("studio_activity"), state = scroll,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)) {
        item("request") {
            val latest = instruction?.let { JSONObject(it.payloadJson).optionalText("instruction") }.orEmpty()
            var expanded by remember(task.id, latest) { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.End) {
                Text(latest.ifBlank { task.prompt }, color = ink.text, fontFamily = InterFont, fontSize = 14.sp, lineHeight = 20.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(.9f).wrapContentWidth(Alignment.End)
                        .onGloballyPositioned { flight.destination = it.boundsInRoot() }
                        .alpha(if (flight.flying) 0f else 1f)
                        .clip(RoundedCornerShape(19.dp)).background(ink.iosSecondarySurface).clickable { expanded = !expanded }
                        .padding(horizontal = 15.dp, vertical = 11.dp))
            }
        }
        item("progress") { TaskProgress(state, task) }
        if (task.status == "waiting_approval" && task.approval != null) item("approval") {
            StudioApproval(task.approval, state.busy) { action, body -> state.control(action, body) }
        }
        if (task.finished && task.pendingChecks.isNotEmpty()) item("gate") {
            Column(Modifier.fillMaxWidth().padding(top = 15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Still to verify", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, color = ink.text)
                task.pendingChecks.forEach { HelpText("• $it") }
            }
        }
        if (task.finished || task.status == "paused") item("controls") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (task.status in setOf("failed","blocked") && (task.deadline <= 0 || task.deadline > System.currentTimeMillis()))
                    StudioPill("Retry stage", strong = true, enabled = !state.busy) { state.control("retry") }
                if (task.hasPreview || "index.html" in state.repository.files)
                    StudioPill("Preview") { state.tab = CodingWorkspaceTab.PREVIEW }
                if (task.filesCount > 0) StudioPill("Download", action = actions.download)
                if (task.snapshots.isNotEmpty()) StudioPill("Rollback") { state.sheet = StudioSheet.CHECKPOINTS }
            }
        }
        if (task.steps.isNotEmpty()) item("graph") {
            var showAll by remember { mutableStateOf(false) }
            val visible = if (showAll) task.steps else task.steps.filter { it.key in task.active }.ifEmpty {
                task.steps.filter { it.status != "done" }.take(1).ifEmpty { task.steps.takeLast(1) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Task graph", modifier = Modifier.weight(1f), fontFamily = InterFont, fontWeight = FontWeight.SemiBold, color = ink.text)
                TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Collapse" else "All ${task.steps.size}", color = ink.secondary) }
                TextButton(onClick = { state.sheet = StudioSheet.PLAN }) { Text("Plan", color = ink.text) }
            }
            visible.forEach { node ->
                val active = node.key in task.active && task.status == "running"
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    if (active) StudioMark(Modifier.size(22.dp), true)
                    else Icon(if (node.status == "done") Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        node.status, tint = if (node.status == "done") ink.text else ink.tertiary, modifier = Modifier.size(20.dp))
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(node.title, color = ink.text, fontFamily = InterFont, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        HelpText(node.role + (if (node.paths.isEmpty()) "" else " · " + node.paths.joinToString()))
                    }
                }
            }
        }
        if (task.checks.isNotEmpty()) item("checks") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp))
                .background(ink.paper).clickable { state.tab = CodingWorkspaceTab.LOGS }.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                task.checks.forEach { check ->
                    Row(Modifier.fillMaxWidth()) {
                        HelpText(check.action.removePrefix("run_").humanize(), Modifier.weight(1f))
                        val label = if (check.action == "run_tests" && check.exit == 0 && !check.skipped && task.finished) {
                            task.passedTests?.let { "$it passed" } ?: "Count unavailable"
                        } else check.label
                        Text(label, fontSize = 13.sp,
                            color = if (!check.skipped && check.exit != 0) ink.danger else ink.text)
                    }
                }
            }
        }
        item("events") {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Activity", color = ink.text, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                HelpText("Newest first")
            }
        }
        items(rows, key = { it.eventId }) { event ->
            EventLine(event, if (motion) Modifier.animateItem() else Modifier)
        }
        if (state.timeline.sequence > 1000) item("more") {
            HelpText("Showing the latest 1,000 events. Full history is retained on the server.")
        }
    }
}

@Composable
private fun TaskProgress(state: StudioWorkspace, task: StudioTask) {
    val running = task.status == "running"
    val progress = task.progress
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(ink.paper)
        .border(1.dp, ink.iosBorders, RoundedCornerShape(21.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (running) {
                StudioMark(Modifier.size(24.dp), active = true)
                Spacer(Modifier.width(9.dp))
            }
            Text((if (running) task.recent.stage else task.status).humanize(), fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = ink.text, modifier = Modifier.weight(1f))
            ElapsedTime(task)
        }
        if (progress != null) {
            val animated by animateFloatAsState(progress, if (studioMotion) tween(330) else snap(), label = "Weighted work")
            LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = ink.text, trackColor = ink.iosSecondarySurface)
            HelpText("${task.done} of ${task.steps.size} planned tasks complete · ${if (running) task.active.size else 0} active")
        } else if (running || task.status == "queued") {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp), color = ink.text, trackColor = ink.iosSecondarySurface)
            HelpText("Scope pending · ${task.filesCount} files")
        }
        if (running || task.status == "queued") {
            HelpText(when (task.activeWorkers) {
                0 -> "Waiting for a worker"
                1 -> "1 worker assigned"
                else -> "${task.activeWorkers} workers assigned"
            })
        }
        if (task.changes.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().clickable { state.tab = CodingWorkspaceTab.FILES }, verticalAlignment = Alignment.CenterVertically) {
                val count = task.changes.size
                HelpText(if (count == 1) "1 file changed" else "$count files changed", Modifier.weight(1f))
                Icon(Icons.Outlined.ChevronRight, "Inspect changes", tint = ink.secondary, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun ElapsedTime(task: StudioTask) {
    var now by remember(task.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(task.runningSince) {
        while (task.runningSince > 0 && !task.finished) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    HelpText(studioDuration(task.duration(now)))
}

@Composable
private fun EventLine(event: SparkTaskEventRecord, modifier: Modifier) {
    var expanded by remember(event.eventId) { mutableStateOf(false) }
    val caution = event.eventType in setOf("qa.finding", "diagnostic.recorded") || event.eventType.endsWith(".failed")
    val whenText = remember(event.createdAtMs) { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.createdAtMs)) }
    val motion = studioMotion
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable { expanded = !expanded }
        .then(if (motion) Modifier.animateContentSize(tween(180)) else Modifier).padding(vertical = 10.dp, horizontal = 3.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(when {
                caution -> Icons.Outlined.ErrorOutline
                event.eventType == "artifact.created" -> Icons.Outlined.FileDownload
                event.actor == "Meta QA" -> Icons.Outlined.VerifiedUser
                event.eventType.startsWith("file.") -> Icons.Outlined.Description
                event.eventType.endsWith(".completed") -> Icons.Outlined.CheckCircle
                event.eventType.startsWith("tool.") -> Icons.Outlined.Terminal
                else -> Icons.Outlined.Circle
            }, null, tint = if (caution) ink.danger else ink.secondary, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(event.eventType.humanize(), color = if (caution) ink.danger else ink.text, fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp)
                Text(event.message, fontFamily = InterFont, color = ink.secondary, fontSize = 13.sp,
                    lineHeight = 18.sp, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                if (expanded) {
                    HelpText("${event.actor} · $whenText · #${event.sequence}")
                    val payload = remember(event.payloadJson) { JSONObject(event.payloadJson) }
                    SelectionContainer {
                        Column {
                            payload.keys().asSequence().filterNot { it == "message" }.forEach { field ->
                                val value = payload.optString(field)
                                if (value.isNotBlank()) HelpText(field.humanize() + " · " + value)
                            }
                        }
                    }
                }
            }
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                if (expanded) "Collapse event" else "Expand event", tint = ink.secondary, modifier = Modifier.size(19.dp))
        }
    }
}
