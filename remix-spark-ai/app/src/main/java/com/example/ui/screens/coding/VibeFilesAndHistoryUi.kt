package com.example.ui.screens.coding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.agent.FileIntelligenceEngine
import com.example.data.vibe.VibeBuildWorkspaceProject
import com.example.data.vibe.VibeCheckpointItem
import com.example.ui.components.SparkDesignTokens2
import com.example.ui.screens.main.SparkCodeHighlightCache
import com.example.ui.screens.main.SparkFullscreenCodeViewerDialog
import com.example.ui.screens.main.output.SparkCodeBlockUiState
import com.example.ui.screens.main.output.SparkRichBlockUiStateStore
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import kotlinx.coroutines.delay

/**
 * Files & Editor tab reusing Prompt 3's SparkCodeHighlightCache, persistent wrap/line-number state,
 * SparkFullscreenCodeViewerDialog, plus debounced autosave & versioned file writes.
 */
@Composable
fun VibeFilesWorkspacePane(
    project: VibeBuildWorkspaceProject,
    selectedPath: String?,
    onSelectPath: (String) -> Unit,
    onSaveFile: (String, String) -> Unit,
    onCreateFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    tokens: SparkTokens,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val surface = SparkDesignTokens2.elevated(isDark)
    val subtle = SparkDesignTokens2.subtle(isDark)
    val border = SparkDesignTokens2.border(isDark)
    val accent = LocalSparkAccent.current
    val accentFill = accent.fillColor(isDark)
    val onAccent = accent.onFillColor(isDark)

    val sortedPaths = remember(project.files) { project.files.keys.sorted() }
    val activePath = selectedPath?.takeIf { project.files.containsKey(it) } ?: sortedPaths.firstOrNull()
    val diskContent = activePath?.let { project.files[it] }.orEmpty()

    var editorText by remember(activePath, project.version) { mutableStateOf(diskContent) }
    var isEditingMode by remember(activePath) { mutableStateOf(false) }
    var showFullscreenViewer by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val uiStateStore = remember { SparkRichBlockUiStateStore() }
    val codeKey = remember(project.projectId, activePath) { "${project.projectId}:${activePath.orEmpty()}" }
    val codeUiState = uiStateStore.getCodeState(codeKey)

    // Debounced autosave when editing
    LaunchedEffect(activePath, editorText, isEditingMode) {
        if (isEditingMode && activePath != null && editorText != diskContent) {
            delay(380L)
            onSaveFile(activePath, editorText)
        }
    }

    var highlighted by remember(editorText, isDark) {
        mutableStateOf(
            SparkCodeHighlightCache.get(editorText, !isDark) ?: AnnotatedString(editorText)
        )
    }
    LaunchedEffect(editorText, isDark) {
        highlighted = SparkCodeHighlightCache.highlightAsync(
            code = editorText,
            baseColor = tokens.text,
            isLightTheme = !isDark,
            isStreaming = false
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // File strip + New file
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sortedPaths.forEach { path ->
                    val selected = path == activePath
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) accentFill.copy(alpha = 0.14f) else surface)
                            .border(0.75.dp, if (selected) accentFill else border, RoundedCornerShape(10.dp))
                            .clickable { onSelectPath(path) }
                            .padding(horizontal = 11.dp, vertical = 8.dp)
                            .testTag("vibe_file_chip_$path"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = path,
                            style = typo.uiLabel.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            color = if (selected) accentFill else tokens.text
                        )
                    }
                }
            }
            IconButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier.testTag("vibe_new_file_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "New file", tint = tokens.text)
            }
        }

        if (activePath == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No files yet. Describe an app in Build or tap + to add a file.", style = typo.uiSecondary, color = tokens.secondary)
            }
        } else {
            // File Toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$activePath · ${editorText.lines().size} lines",
                    style = typo.uiSecondary.copy(fontSize = 12.sp),
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            uiStateStore.updateCodeState(codeKey) { it.copy(wrapLines = !it.wrapLines) }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WrapText,
                            contentDescription = "Toggle wrap",
                            tint = if (codeUiState.wrapLines) accentFill else tokens.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { showFullscreenViewer = true }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fullscreen,
                            contentDescription = "Fullscreen code viewer",
                            tint = tokens.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete file",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isEditingMode) accentFill else subtle)
                            .clickable {
                                if (isEditingMode) {
                                    onSaveFile(activePath, editorText)
                                }
                                isEditingMode = !isEditingMode
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("vibe_file_edit_save_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isEditingMode) Icons.Outlined.Save else Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = if (isEditingMode) onAccent else tokens.text,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isEditingMode) "Done" else "Edit",
                            style = typo.uiLabel,
                            color = if (isEditingMode) onAccent else tokens.text
                        )
                    }
                }
            }

            // Syntax-highlighted viewer OR editable source pane
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(surface)
                    .border(0.75.dp, border, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                val verticalScroll = rememberScrollState()
                val horizontalScroll = rememberScrollState()
                val contentMod = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    .let { if (codeUiState.wrapLines) it else it.horizontalScroll(horizontalScroll) }

                if (isEditingMode) {
                    BasicTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        textStyle = typo.codeBlock.copy(color = tokens.text, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(accentFill),
                        modifier = contentMod.testTag("vibe_file_editor_field")
                    )
                } else {
                    Text(
                        text = highlighted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        softWrap = codeUiState.wrapLines,
                        modifier = contentMod.testTag("vibe_file_highlighted_view")
                    )
                }
            }
        }
    }

    if (showFullscreenViewer && activePath != null) {
        SparkFullscreenCodeViewerDialog(
            language = activePath.substringAfterLast('.', "txt"),
            code = editorText,
            isLightTheme = !isDark,
            uiState = codeUiState,
            onUpdateUiState = { updater -> uiStateStore.updateCodeState(codeKey, updater) },
            onDismiss = { showFullscreenViewer = false }
        )
    }

    if (showCreateDialog) {
        var newPath by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create File") },
            text = {
                OutlinedTextField(
                    value = newPath,
                    onValueChange = { newPath = it },
                    label = { Text("Path (e.g. src/components/Card.tsx)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val p = newPath.trim()
                    if (p.isNotBlank()) onCreateFile(p)
                    showCreateDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm && activePath != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete $activePath?") },
            text = { Text("Previous checkpoints remain restorable.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteFile(activePath)
                    showDeleteConfirm = false
                }) { Text("Delete", color = Color(0xFFEF4444)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun VibeHistoryCheckpointsPane(
    project: VibeBuildWorkspaceProject,
    onRestoreCheckpoint: (String) -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    tokens: SparkTokens,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val isDark = tokens.isDark
    val surface = SparkDesignTokens2.elevated(isDark)
    val subtle = SparkDesignTokens2.subtle(isDark)
    val border = SparkDesignTokens2.border(isDark)
    val accent = LocalSparkAccent.current
    val accentFill = accent.fillColor(isDark)
    val onAccent = accent.onFillColor(isDark)

    var expandedDiffCheckpointId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentFill)
                        .clickable(onClick = onExportZip)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("vibe_history_export_zip"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = onAccent, modifier = Modifier.size(16.dp))
                    Text("  Export ZIP", style = typo.uiLabel, color = onAccent)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(surface)
                        .border(0.75.dp, border, RoundedCornerShape(12.dp))
                        .clickable(onClick = onImportZip)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("vibe_history_import_zip"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, tint = tokens.text, modifier = Modifier.size(16.dp))
                    Text("  Import ZIP", style = typo.uiLabel, color = tokens.text)
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "CHECKPOINTS (${project.checkpoints.size})",
                style = typo.sectionLabel,
                color = tokens.secondary
            )
        }

        if (project.checkpoints.isEmpty()) {
            item {
                Text(
                    text = "Checkpoints are saved automatically after every completed build.",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            }
        } else {
            items(project.checkpoints, key = { it.checkpointId }) { ckpt ->
                val isExpanded = expandedDiffCheckpointId == ckpt.checkpointId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(surface)
                        .border(0.75.dp, border, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ckpt.label, style = typo.uiLabel, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "v${ckpt.version} · ${ckpt.filesChangedCount} changed · +${ckpt.addedLines} −${ckpt.removedLines}",
                                style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                                color = tokens.secondary
                            )
                        }
                        Text(
                            text = if (isExpanded) "Hide" else "Diff",
                            style = typo.uiLabel,
                            color = tokens.secondary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(subtle)
                                .clickable {
                                    expandedDiffCheckpointId = if (isExpanded) null else ckpt.checkpointId
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Restore",
                            style = typo.uiLabel,
                            color = accentFill,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentFill.copy(alpha = 0.14f))
                                .clickable { onRestoreCheckpoint(ckpt.checkpointId) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("vibe_restore_ckpt_${ckpt.checkpointId}")
                        )
                    }

                    if (isExpanded) {
                        val diffs = remember(ckpt.checkpointId, project.files) {
                            val all = (ckpt.filesSnapshot.keys + project.files.keys).sorted()
                            all.mapNotNull { path ->
                                val snap = ckpt.filesSnapshot[path].orEmpty()
                                val cur = project.files[path].orEmpty()
                                if (snap == cur) null
                                else path to FileIntelligenceEngine.computeUnifiedDiffLines(snap, cur, maxLines = 25)
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = border)
                        if (diffs.isEmpty()) {
                            Text("Current files match this checkpoint.", style = typo.uiSecondary, color = tokens.secondary)
                        } else {
                            diffs.take(5).forEach { (path, lines) ->
                                Text(path, style = typo.uiLabel.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp), color = tokens.text)
                                Text(
                                    text = lines.take(10).joinToString("\n"),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = tokens.secondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
