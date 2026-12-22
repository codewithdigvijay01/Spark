package com.example.ui.screens.coding

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.example.ui.theme.InterFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioOverlays(state: StudioWorkspace, actions: StudioActions) {
    state.confirmation?.let { confirm ->
        AlertDialog(
            onDismissRequest = { state.confirmation = null },
            containerColor = ink.paper, titleContentColor = ink.text, textContentColor = ink.secondary,
            title = { Text(confirm.title, fontFamily = InterFont, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(confirm.description, fontFamily = InterFont, fontSize = 14.sp, lineHeight = 21.sp) },
            confirmButton = {
                TextButton(onClick = { state.confirmation = null; confirm.action() }) {
                    Text(confirm.confirm, color = ink.text, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { state.confirmation = null }) { Text("Cancel", color = ink.secondary) } }
        )
    }
    val sheet = state.sheet ?: return
    val close = { state.sheet = null }
    val modal = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = close, sheetState = modal, containerColor = ink.paper,
        contentColor = ink.text, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        key(sheet) {
            Column(Modifier.testTag("studio_sheet").fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp).padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when (sheet) {
                    StudioSheet.ANDROID -> "Build an app"
                    StudioSheet.GITHUB -> "GitHub & APK builds"
                    StudioSheet.IMPORT -> "Import repository"
                    StudioSheet.MODEL -> "Coding model"
                    StudioSheet.DEPTH -> "Build depth"
                    StudioSheet.PROJECTS -> "Workspaces"
                    StudioSheet.ATTACH -> "Add context"
                    StudioSheet.RULES -> "Design rules"
                    StudioSheet.STATUS -> "Server & usage"
                    StudioSheet.CHECKPOINTS -> "Checkpoints"
                    StudioSheet.PLAN -> "Project plan"
                    StudioSheet.START -> "Review task"
                    StudioSheet.REFERENCE -> "Screenshot reference"
                }, fontFamily = InterFont, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = ink.text)
                when (sheet) {
                    StudioSheet.ANDROID -> AndroidAppSheet(state)
                    StudioSheet.GITHUB -> GitHubSheet(state)
                    StudioSheet.IMPORT -> {
                        GitHubEntry(state)
                        StudioProjectLine("Open a ZIP", "Import source files from this device", Icons.Outlined.FolderZip) {
                            close()
                            actions.importProject()
                        }
                    }
                    StudioSheet.MODEL -> ModelSheet(state)
                    StudioSheet.DEPTH -> DepthSheet(state)
                    StudioSheet.PROJECTS -> ProjectSheet(state, actions)
                    StudioSheet.STATUS -> StatusSheet(state)
                    StudioSheet.CHECKPOINTS -> CheckpointSheet(state)
                    StudioSheet.PLAN -> PlanSheet(state)
                    StudioSheet.START -> StartSheet(state)
                    StudioSheet.REFERENCE -> Reference(state.reference)
                    StudioSheet.ATTACH -> {
                        GitHubEntry(state)
                        StudioProjectLine("Import repository", "Open a source ZIP on this device", Icons.Outlined.FolderZip) {
                            close(); actions.importProject()
                        }
                        StudioProjectLine("Choose workspace", "Continue from a saved project", Icons.Outlined.FolderOpen) {
                            state.sheet = StudioSheet.PROJECTS
                        }
                        StudioProjectLine("Attach source", "Add UTF-8 text files to this task", Icons.Outlined.Description) {
                            close(); actions.source()
                        }
                        if (state.useQa && state.canReviewImage) {
                            StudioProjectLine("Reference screenshot", "Image for Meta visual review", Icons.Outlined.Image) {
                                close(); actions.screenshot()
                            }
                        } else if (state.canReviewImage) {
                            StudioProjectLine("Review a screenshot", "Requires optional Meta QA", Icons.Outlined.Image) {
                                state.sheet = StudioSheet.MODEL
                            }
                        }
                        StudioProjectLine("Design rules", "Preserve navigation, colors, type and motion", Icons.Outlined.Tune) {
                            state.sheet = StudioSheet.RULES
                        }
                        HelpText("Shortcuts · /android App name, /github, /repo name, /apk, /fix-build")
                    }
                    StudioSheet.RULES -> {
                        var value by remember { mutableStateOf(state.rules) }
                        HelpText("Describe approved colors, typography, spacing, geometry, navigation and motion. These rules accompany this project’s next task.")
                        StudioField(value, "UI decisions", 4) { value = it.take(4000) }
                        StudioButton("Keep for next task") { state.rules = value; close() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HelpText(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, fontFamily = InterFont, color = ink.secondary, fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
internal fun StudioField(value: String, label: String, lines: Int = 1, onEdit: (String) -> Unit) {
    OutlinedTextField(value, onEdit, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        minLines = lines, maxLines = if (lines == 1) 1 else 10, singleLine = lines == 1,
        shape = RoundedCornerShape(15.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ink.text, unfocusedBorderColor = ink.iosBorders,
            focusedTextColor = ink.text, unfocusedTextColor = ink.text,
            focusedLabelColor = ink.text, unfocusedLabelColor = ink.secondary, cursorColor = ink.text))
}

@Composable
internal fun StudioButton(label: String, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ink.text, contentColor = ink.iosBackground,
            disabledContainerColor = ink.iosSecondarySurface, disabledContentColor = ink.secondary)) {
        Text(label, fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OptionRow(name: String, subtitle: String, selected: Boolean, enabled: Boolean = true, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
        .background(if (selected) ink.iosSecondarySurface else ink.paper)
        .clickable(enabled = enabled, onClick = choose).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = if (enabled) ink.text else ink.secondary, fontWeight = FontWeight.SemiBold,
                fontFamily = InterFont, fontSize = 15.sp)
            HelpText(subtitle)
        }
        AnimatedVisibility(visible = selected, enter = fadeIn(if (studioMotion) tween(160) else snap()),
            exit = fadeOut(if (studioMotion) tween(100) else snap())) {
            Icon(Icons.Outlined.Check, "Selected", tint = ink.text)
        }
    }
}

@Composable
private fun ModelSheet(state: StudioWorkspace) {
    HelpText("Choose one developer for planning, edits and repairs.")
    developmentModels.forEach { (id, label) ->
        val model = state.catalog.model(id)
        val enabled = state.catalog.ready(id)
        val why = when {
            model != null && !model.enabled -> model.reason
            !enabled -> state.cloudDescription
            else -> "Available · Free endpoint"
        }
        OptionRow(model?.name ?: "$label Free", why, enabled && state.model == id, enabled) {
            state.model = id
            state.sheet = null
        }
    }
    HorizontalDivider(color = ink.iosBorders)
    ReviewSetting(state)
    StudioButton("Server & usage") { state.sheet = StudioSheet.STATUS }
}

@Composable
private fun ReviewSetting(state: StudioWorkspace) {
    val qa = state.catalog.qa
    if (state.catalog.optionalQa) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Meta Muse Ember 1.1", color = ink.text, fontWeight = FontWeight.Medium)
                HelpText(if (qa?.enabled == true)
                    "Independent review · Paid, with separate approval"
                else qa?.reason ?: "Unavailable")
            }
            androidx.compose.material3.Switch(checked = state.requestQa, onCheckedChange = { state.requestQa = it },
                enabled = state.requestQa || qa?.enabled == true, modifier = Modifier.testTag("studio_qa"))
        }
        if (!state.useQa) HelpText("Build and test checks still run. Independent and visual reviews are off.")
    } else HelpText(qa?.let { if (it.enabled) "Meta QA is paid. Approval is requested per task." else "Meta QA · " + it.reason }
        ?: "Availability is verified on the server. Unavailable models stay disabled.")
}

@Composable
private fun DepthSheet(state: StudioWorkspace) {
    BuildDepth.entries.forEach { depth ->
        OptionRow(depth.label, "Up to ${studioDuration(depth.minutes * 60000L).removeSuffix(" 0s")} · ${depth.tokens / 1000}k tokens",
            depth == state.depth) { state.chooseDepth(depth) }
    }
    if (state.depth == BuildDepth.AUTONOMOUS) {
        HelpText("Execution window · ${state.minutes} minutes")
        Slider(state.minutes.toFloat(), { state.minutes = it.toInt() }, valueRange = 120f..240f, steps = 3,
            colors = SliderDefaults.colors(thumbColor = ink.text, activeTrackColor = ink.text))
        HelpText("Token ceiling · ${state.tokenLimit / 1000}k")
        Slider(state.tokenLimit.toFloat(), { state.tokenLimit = it.toInt() }, valueRange = 40000f..480000f, steps = 10,
            colors = SliderDefaults.colors(thumbColor = ink.text, activeTrackColor = ink.text))
    }
    HelpText("Budgets are limits. Workers stop when finished, when limits are reached or if a required service is unavailable.")
    StudioButton("Use ${state.depth.label}") { state.sheet = null }
}

@Composable
private fun ProjectSheet(state: StudioWorkspace, actions: StudioActions) {
    GitHubEntry(state)
    StudioProjectLine("New workspace", "Start with an idea", Icons.Outlined.Add) { state.homeScreen() }
    StudioProjectLine("New local project", "Create and edit files on this device", Icons.AutoMirrored.Outlined.NoteAdd) {
        state.sheet = null; actions.blankProject()
    }
    StudioProjectLine("Import repository", "Select a source ZIP", Icons.Outlined.FolderZip) {
        state.sheet = null; actions.importProject()
    }
    if (state.recent.isNotEmpty()) {
        HelpText("Cloud tasks")
        state.recent.forEach { row ->
            StudioProjectLine(row.name, "${row.status.humanize()} · ${relativeTime(row.updated)}", Icons.Outlined.CloudQueue) {
                state.openCloud(row.id)
            }
        }
    }
    if (state.projects.isNotEmpty()) {
        HelpText("On this device")
        state.projects.forEach { project ->
            StudioProjectLine(project.name, relativeTime(project.updatedAtMs), Icons.Outlined.FolderOpen) {
                state.openLocal(project, true)
            }
        }
    }
}

@Composable
private fun StatusSheet(state: StudioWorkspace) {
    Text(state.cloudDescription, color = ink.text, fontWeight = FontWeight.SemiBold, fontFamily = InterFont)
    HelpText(when {
        state.uid.isEmpty() -> "Sign in to Spark to open your cloud projects."
        state.endpoint == null -> state.client.setupIssue() + " Local projects remain available."
        state.connecting -> "Checking tasks and models…"
        state.problem == null && state.connectionChecks.isEmpty() -> "The API connection has not been checked."
        state.problem != null -> state.problem.orEmpty()
        else -> "Connected to " + URI(state.endpoint!!).host + ". The worker validates model endpoints and quotas before use."
    })
    if (state.uid.isNotEmpty() && state.endpoint != null) state.connectionChecks.forEach { HelpText(it) }
    state.catalog.models.forEach { model ->
        val allowance = model.balance?.let { " · USD " + "%.3f".format(Locale.ROOT, it) + " key balance" }.orEmpty()
        HelpText(model.name + " · " + model.reason + allowance)
    }
    state.task?.let { task ->
        HorizontalDivider(color = ink.iosBorders)
        HelpText("${task.used} / ${task.budget} tokens · ${task.calls} calls")
        if (task.qaEnabled) HelpText("Meta QA budget used · USD ${String.format(Locale.ROOT, "%.5f", task.spent)}") else HelpText("QA off for this task")
        if (task.deadline > 0) HelpText("Window closes " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(task.deadline)))
    }
    StudioButton(if (state.connecting) "Checking…" else "Refresh connection", !state.connecting) {
        state.scope.launch {
            state.discover()
            if (state.taskId != null) state.retry++
            if (state.endpoint == null) state.message = state.client.setupIssue()
        }
    }
}

@Composable
private fun CheckpointSheet(state: StudioWorkspace) {
    val restore = state.local != null || state.task?.finished == true || state.task?.status == "paused"
    if (!restore) HelpText("Pause the current task before restoring a checkpoint.")
    if (state.checkpoints.isEmpty()) HelpText("No saved checkpoints yet.")
    if (restore && state.task != null) {
        StudioButton("Save checkpoint", !state.busy) {
            state.sheet = null
            state.control("checkpoint", org.json.JSONObject().put("expectedSeq", state.task?.seq))
        }
    }
    state.local?.let { project ->
        StudioButton("Save checkpoint") {
            state.sheet = null
            state.perform("Saving checkpoint") {
                state.checkpointLocal(project, "Manual checkpoint")
                state.local = com.example.data.vibe.VibeProjectStore.loadProject(state.context, project.projectId, metadataOnly = true)
                state.message = "Checkpoint saved."
            }
        }
    }
    state.checkpoints.forEach { snapshot ->
        OptionRow(snapshot.label, relativeTime(snapshot.at), selected = false, enabled = restore) {
            state.sheet = null
            state.restore(snapshot)
        }
    }
}

@Composable
private fun PlanSheet(state: StudioWorkspace) {
    val task = state.task ?: return
    listOf("prd" to "Requirements", "architecture" to "Architecture", "risk" to "Risks", "acceptance" to "Acceptance criteria").forEach { (key, title) ->
        val text = task.plan?.optionalText(key).orEmpty()
        if (text.isNotBlank()) {
            Text(title, color = ink.text, fontWeight = FontWeight.SemiBold)
            HelpText(text)
        }
    }
    task.steps.forEachIndexed { i, step ->
        Text("${i + 1}. ${step.title}", color = ink.text, fontSize = 14.sp)
        if (step.acceptance.isNotBlank()) HelpText("Acceptance criteria · " + step.acceptance)
        HelpText(listOf(step.role, step.status.humanize(), step.paths.joinToString(),
            if (step.depends.isEmpty()) "" else "Depends on " + step.depends.joinToString()).filter(String::isNotEmpty).joinToString(" · "))
    }
}

@Composable
private fun StartSheet(state: StudioWorkspace) {
    var consent by remember(state.selectedProject, state.model, state.repository.sequence, state.attached, state.reference, state.useQa) {
        mutableStateOf(false)
    }
    var listFiles by remember { mutableStateOf(false) }
    val files = remember(state.repository, state.attached) { state.sourceFiles.keys.sorted() }
    StudioField(state.title, "Project name") { state.title = it.take(100) }
    HelpText(state.prompt.take(1000))
    HelpText("${state.selectedModel} · ${state.depth.label}\n${state.minutes} minutes maximum · ${state.tokenLimit / 1000}k tokens")
    if (files.isNotEmpty()) {
        StudioPill(if (listFiles) "Hide files" else "Review ${files.size} files", chevron = true) { listFiles = !listFiles }
        if (listFiles) HelpText(files.joinToString("\n"), Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()))
    }
    if (state.reference != null) Reference(state.reference)
    ReviewSetting(state)
    val recipients = if (state.useQa) "the developer and Meta QA" else "the selected developer"
    HelpText("The server stores this workspace and sends relevant project content to $recipients through OpenRouter. Exclude credentials, personal data and private screenshots.")
    if (state.useQa) HelpText("The developer uses a free endpoint. Meta QA requires separate approval up to USD ${state.catalog.qaLimit}.")
    Row(Modifier.fillMaxWidth().clickable { consent = !consent }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(consent, { consent = it }, colors = CheckboxDefaults.colors(checkedColor = ink.text, checkmarkColor = ink.iosBackground),
            modifier = Modifier.testTag("studio_share"))
        Text("I reviewed this project and allow sharing for this task.", color = ink.text,
            fontSize = 14.sp, lineHeight = 20.sp)
    }
    StudioButton("Start task", enabled = consent && state.title.isNotBlank() && state.ready && !state.busy && (state.reference == null || (state.useQa && state.canReviewImage))) {
        state.sheet = null
        state.start()
    }
}

@Composable
private fun Reference(value: String?) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, value) {
        this.value = withContext(Dispatchers.Default) {
            value?.let { Base64.decode(it, Base64.NO_WRAP) }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), "Visual QA reference", modifier = Modifier.fillMaxWidth().heightIn(max = 330.dp)) }
}
