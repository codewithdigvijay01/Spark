package com.example.ui.screens.coding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.screens.main.SparkCodeHighlightCache

internal data class FileTreeRow(val path: String, val folder: Boolean, val depth: Int)
internal fun fileTree(paths: Set<String>, expanded: Set<String>): List<FileTreeRow> {
    val rows = linkedMapOf<String, FileTreeRow>()
    paths.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { path ->
        val pieces = path.split("/")
        var prefix = ""
        for ((i, piece) in pieces.withIndex()) {
            prefix = if (i == 0) piece else "$prefix/$piece"
            val folder = i != pieces.lastIndex
            rows[prefix] = FileTreeRow(prefix, folder, i)
            if (folder && prefix !in expanded) break
        }
    }
    return rows.values.toList()
}

@Composable
internal fun FileLoading(state: StudioWorkspace): Boolean {
    if (state.taskId != null && state.repository.sequence < 0L) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.fileError != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HelpText(state.fileError.orEmpty())
                    StudioPill("Reload files") { state.fileRefresh++ }
                }
            } else CircularProgressIndicator(color = ink.text)
        }
        return true
    }
    return false
}

@Composable
internal fun StudioFileBrowser(state: StudioWorkspace, actions: StudioActions) {
    if (FileLoading(state)) return
    val files = state.repository
    val editable = !state.busy && !state.filesLoading && (state.local != null || state.task?.finished == true)
    var expanded by remember(state.selectedProject) { mutableStateOf(setOf<String>()) }
    var changedOnly by remember(state.selectedProject) { mutableStateOf(false) }
    var editing by remember(state.selectedProject) { mutableStateOf<String?>(null) }
    val keys = remember(files, changedOnly) { if (changedOnly) files.changes.keys else files.files.keys + files.changes.keys }
    val rows = remember(keys, expanded) { fileTree(keys, expanded) }
    val selected = state.selectedPath?.takeIf { it in files.files || it in files.changes }
    BackHandler(enabled = selected != null && editing == null) { state.selectedPath = null }
    editing?.let { path ->
        StudioEditor(path, files, { editing = null }) { target, source, revision ->
            editing = null
            state.save(target, source, revision)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) IconButton(onClick = { state.selectedPath = null }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Show file tree", tint = ink.text)
            }
            Text(selected ?: "${files.files.size} files", color = ink.text,
                fontFamily = if (selected == null) FontFamily.Default else FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (editable && (selected == null || selected in files.files)) IconButton(onClick = { editing = selected.orEmpty() }) {
                Icon(if (selected == null) Icons.AutoMirrored.Outlined.NoteAdd else Icons.Outlined.Edit,
                    if (selected == null) "Create file" else "Edit file", tint = ink.text)
            }
            if (state.local != null && selected != null) IconButton(onClick = {
                state.ask("Delete this file?", "A checkpoint will be saved before removing $selected.", "Delete") {
                    state.save(selected, null, files.sequence)
                }
            }) { Icon(Icons.Outlined.DeleteOutline, "Delete file", tint = ink.danger) }
            if (state.taskId != null) IconButton(onClick = { state.fileRefresh++ }, enabled = !state.filesLoading) {
                Icon(Icons.Outlined.Refresh, "Refresh files", tint = ink.text)
            }
            IconButton(onClick = actions.download, enabled = files.files.isNotEmpty() && !state.busy) {
                Icon(Icons.Outlined.FileDownload, "Download source ZIP", tint = ink.text)
            }
        }
        if (state.fileError != null) HelpText(state.fileError.orEmpty())
        if (selected != null) {
            FileDetail(selected, files)
        } else {
            if (files.changes.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioPill("All files", strong = !changedOnly) { changedOnly = false }
                    StudioPill("Changes · ${files.changes.size}", strong = changedOnly) { changedOnly = true }
                }
            }
            if (rows.isEmpty()) HelpText(if (editable) "Choose the new file icon to create your first file." else "No source files yet.")
            LazyColumn(Modifier.fillMaxSize().testTag("studio_tree")) {
                items(rows, key = { it.path }) { row ->
                    val change = files.changes[row.path]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).clickable {
                        if (row.folder) expanded = if (row.path in expanded) expanded - row.path else expanded + row.path
                        else state.selectedPath = row.path
                    }.padding(start = (row.depth.coerceAtMost(8) * 13).dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(when {
                            !row.folder -> Icons.Outlined.Description
                            row.path in expanded -> Icons.Outlined.FolderOpen
                            else -> Icons.Outlined.Folder
                        }, null, tint = ink.secondary, modifier = Modifier.size(19.dp))
                        Text(row.path.substringAfterLast('/'), fontSize = 13.sp, color = ink.text, maxLines = 1,
                            fontFamily = FontFamily.Monospace, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 9.dp))
                        if (change != null) {
                            Text("${change.kind.take(1).uppercase()}  +${change.added} −${change.removed}",
                                fontSize = 12.sp, color = if (change.kind == "deleted") ink.danger else ink.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileDetail(path: String, data: StudioFiles) {
    val change = data.changes[path]
    var diff by remember(path) { mutableStateOf(path !in data.files) }
    val code = if (diff) change?.patch.orEmpty() else data.files[path].orEmpty()
    if (change != null && path in data.files) {
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioPill("Source", strong = !diff) { diff = false }
            StudioPill("Diff  +${change.added} −${change.removed}", strong = diff) { diff = true }
        }
    }
    StudioSource(code, diff)
}

@Composable
internal fun StudioSource(code: String, diff: Boolean) {
    val theme = ink
    val styled by produceState(AnnotatedString(code), code, diff, theme) {
        value = if (diff) buildAnnotatedString {
            code.lineSequence().forEach { line ->
                val tint = when (line.firstOrNull()) {
                    '-' -> theme.danger
                    '+' -> theme.tintIcon
                    '@' -> theme.secondary
                    else -> theme.text
                }
                withStyle(SpanStyle(color = tint)) { append(line); append('\n') }
            }
        } else if (code.length < 80000) SparkCodeHighlightCache.highlightAsync(
            code = code, baseColor = theme.text, isLightTheme = !theme.isDark, isStreaming = false)
        else AnnotatedString(code)
    }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp)).background(ink.paper).padding(12.dp)) {
        SelectionContainer {
            Text(styled, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp,
                color = ink.text, softWrap = true, modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
        }
    }
}

@Composable
private fun StudioEditor(path: String, files: StudioFiles, dismiss: () -> Unit, save: (String, String, Long) -> Unit) {
    var name by remember { mutableStateOf(path) }
    val revision = remember { files.sequence }
    val original = remember { files.files[path].orEmpty() }
    var text by remember { mutableStateOf(original) }
    var confirm by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val close = { if (text != original) discard = true else dismiss() }
    val valid = remember(name, files) {
        runCatching { validateStudioPath(name) }.isSuccess && (path.isNotEmpty() || files.files.keys.none {
            name.equals(it, ignoreCase = true) || name.startsWith("$it/", ignoreCase = true) ||
                it.startsWith("$name/", ignoreCase = true)
        })
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(ink.iosBackground).systemBarsPadding().imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close editor", tint = ink.text) }
                Text(if (path.isEmpty()) "Create file" else path, color = ink.text, maxLines = 2,
                    modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                StudioPill("Save", strong = true, enabled = valid && text.length <= 320000 && files.sequence == revision) { confirm = true }
            }
            if (path.isEmpty()) StudioField(name, "Relative path") { name = it }
            if (!valid && name.isNotEmpty()) HelpText("Use a unique relative file path.")
            if (files.sequence != revision) HelpText("Files changed. Close and reopen this file before saving.")
            if (text.length > 320000) HelpText("File exceeds the 320,000 character editing limit.")
            BasicTextField(value = text, onValueChange = { text = it },
                modifier = Modifier.weight(1f).fillMaxWidth().background(ink.paper, RoundedCornerShape(16.dp)).padding(14.dp),
                cursorBrush = SolidColor(ink.text), textStyle = TextStyle(color = ink.text,
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp))
        }
        if (confirm || discard) AlertDialog(
            onDismissRequest = { confirm = false; discard = false },
            title = { Text(if (discard) "Discard edits?" else "Save $name?") },
            text = { Text(if (discard) "Your unsaved edits will be lost." else "A checkpoint will preserve the previous version.") },
            confirmButton = { TextButton(onClick = { if (discard) dismiss() else save(name, text, revision) }) {
                Text(if (discard) "Discard" else "Save")
            } },
            dismissButton = { TextButton(onClick = { discard = false; confirm = false }) { Text("Keep editing") } }
        )
    }
}
