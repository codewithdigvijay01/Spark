package com.example.ui.screens.main.output

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.FileChangeAction
import com.example.data.chat.output.SparkFileTreePayload
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics

/**
 * F6 — Interactive File Roadmap / FileTree Block (`chat_output_v1`):
 * - Collapsible phases (first 2 open by default), file-type icons, `NEW`/`EDIT`/`DELETE` badges,
 *   1-line note, interactive checkboxes, tap = copy full path, long-press = copy filename,
 *   optional expandable starter code, and Copy menu (`Tree` / `Paths` / `Checklist`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkFileTreeBlock(
    payload: SparkFileTreePayload,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current

    val expandedPhases = remember(payload) {
        mutableStateMapOf<Int, Boolean>().apply {
            payload.phases.indices.forEach { idx -> put(idx, idx < 2) } // first 2 levels open
        }
    }
    val checkedPaths = remember(payload) { mutableStateMapOf<String, Boolean>() }
    val expandedCodePaths = remember(payload) { mutableStateMapOf<String, Boolean>() }
    var showCopyMenu by remember { mutableStateOf(false) }

    LaunchedEffect(payload) {
        SparkOutputAnalytics.log("block_rendered", "type" to "filetree", "phases" to payload.phases.size.toString())
    }

    val cardBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF16161C) else Color(0xFFF6F7FA)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    val allFiles = remember(payload) { payload.phases.flatMap { it.items } }
    val completedCount = checkedPaths.values.count { it }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("spark_filetree_block"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Copy sheet dropdown (Tree / Paths / Checklist)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = payload.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = primaryText
                )
                Text(
                    text = "${allFiles.size} files · $completedCount/${allFiles.size} checked · Tap to copy path",
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = secondaryText
                )
            }

            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(subBg)
                        .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                        .clickable { showCopyMenu = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy roadmap", tint = primaryText, modifier = Modifier.size(13.dp))
                    Text("Copy", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = primaryText)
                }

                DropdownMenu(expanded = showCopyMenu, onDismissRequest = { showCopyMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Copy Tree", fontFamily = InterFont, fontSize = 13.sp) },
                        onClick = {
                            showCopyMenu = false
                            val tree = buildString {
                                payload.phases.forEach { p ->
                                    appendLine(p.name)
                                    p.items.forEachIndexed { i, it ->
                                        val branch = if (i == p.items.lastIndex) "└── " else "├── "
                                        appendLine("$branch[${it.action.badge}] ${it.path}${if (it.note.isNotBlank()) " — ${it.note}" else ""}")
                                    }
                                }
                            }.trim()
                            SparkMediaExportUtil.copyPlainText(context, tree, "File Tree")
                            onToast("Copied ASCII file tree")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy Paths", fontFamily = InterFont, fontSize = 13.sp) },
                        onClick = {
                            showCopyMenu = false
                            val paths = allFiles.joinToString("\n") { it.path }
                            SparkMediaExportUtil.copyPlainText(context, paths, "File Paths")
                            onToast("Copied ${allFiles.size} paths")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy Checklist", fontFamily = InterFont, fontSize = 13.sp) },
                        onClick = {
                            showCopyMenu = false
                            val checklist = buildString {
                                payload.phases.forEach { p ->
                                    appendLine("## ${p.name}")
                                    p.items.forEach { it ->
                                        val mark = if (checkedPaths[it.path] == true) "x" else " "
                                        appendLine("- [$mark] `${it.path}` (${it.action.badge}) ${it.note}".trim())
                                    }
                                }
                            }.trim()
                            SparkMediaExportUtil.copyPlainText(context, checklist, "Checklist")
                            onToast("Copied Markdown checklist")
                        }
                    )
                }
            }
        }

        // Phase accordion sections
        payload.phases.forEachIndexed { pIdx, phase ->
            val isOpen = expandedPhases[pIdx] == true
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(subBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            SparkHaptics.tick(context)
                            expandedPhases[pIdx] = !isOpen
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isOpen) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${phase.name} (${phase.items.size})",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (isOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (isOpen) "Collapse phase" else "Expand phase",
                        tint = secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = isOpen) {
                    Column {
                        phase.items.forEachIndexed { itemIdx, entry ->
                            HorizontalDivider(color = borderColor, thickness = 0.6.dp)
                            val isChecked = checkedPaths[entry.path] == true
                            val isCodeOpen = expandedCodePaths[entry.path] == true
                            val fileName = entry.path.substringAfterLast('/')
                            val isCodeFile = fileName.substringAfterLast('.', "").lowercase() in setOf(
                                "kt", "java", "ts", "tsx", "js", "jsx", "py", "dart", "swift", "rs", "go", "json", "xml", "gradle", "kts"
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            SparkMediaExportUtil.copyPlainText(context, entry.path, "File Path")
                                            onToast("Copied path: $fileName")
                                        },
                                        onLongClick = {
                                            SparkHaptics.tick(context)
                                            SparkMediaExportUtil.copyPlainText(context, fileName, "Filename")
                                            onToast("Copied name: $fileName")
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clickable {
                                                SparkHaptics.tick(context)
                                                checkedPaths[entry.path] = !isChecked
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isChecked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                            contentDescription = "Toggle done",
                                            tint = if (isChecked) Color(0xFF10B981) else secondaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Icon(
                                        imageVector = if (isCodeFile) Icons.Outlined.Code else Icons.Outlined.Description,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(15.dp)
                                    )

                                    Text(
                                        text = entry.path,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        color = if (isChecked) secondaryText else primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    FileActionBadge(action = entry.action)
                                }

                                if (entry.note.isNotBlank() || !entry.starterCode.isNullOrBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 36.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        if (entry.note.isNotBlank()) {
                                            Text(
                                                text = entry.note,
                                                fontFamily = InterFont,
                                                fontSize = 12.sp,
                                                color = secondaryText,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (!entry.starterCode.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isCodeOpen) "Hide code" else "Starter code",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.5.sp,
                                                color = accentBlue,
                                                modifier = Modifier.clickable {
                                                    expandedCodePaths[entry.path] = !isCodeOpen
                                                }
                                            )
                                        }
                                    }
                                }

                                if (isCodeOpen && !entry.starterCode.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 36.dp, top = 4.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cardBg)
                                            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = entry.starterCode,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 17.5.sp,
                                            color = primaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileActionBadge(action: FileChangeAction) {
    val color = when (action) {
        FileChangeAction.NEW -> Color(0xFF10B981)
        FileChangeAction.EDIT -> Color(0xFFF59E0B)
        FileChangeAction.DELETE -> Color(0xFFEF4444)
        FileChangeAction.INFO -> Color(0xFF6B7280)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = action.badge,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = color
        )
    }
}
