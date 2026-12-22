package com.example.ui.screens.builder

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Share
import com.example.data.builder.BuilderFileOp
import com.example.data.builder.DiffLine
import com.example.data.builder.DiffLineType
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.builder.BuilderConfig
import com.example.data.builder.BuilderFileNode
import com.example.data.builder.BuilderFileType
import com.example.data.builder.BuilderProject
import com.example.data.builder.BuilderStack
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkBuilderMark
import com.example.ui.components.SparkPremiumIcon
import com.example.ui.components.SparkPremiumIconType
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics
import java.io.ByteArrayInputStream

// Shared Light Tokens (PART A of Spark Builder)
internal val BuilderBg = Color(0xFFFAFAFB)
internal val BuilderSurface = Color(0xFFFFFFFF)
internal val BuilderCardBg = Color(0xFFFFFFFF)
internal val BuilderBorder = Color(0xFFECEEF3)
internal val BuilderTextPrimary = Color(0xFF0B0B0F)
internal val BuilderTextSecondary = Color(0xFF6B7280)
internal val BuilderAccentBlue = Color(0xFF3B82F6)
internal val BuilderAccentViolet = Color(0xFF8B5CF6)
internal val BuilderSuccess = Color(0xFF16A34A)
internal val BuilderWarning = Color(0xFFF59E0B)
internal val BuilderDanger = Color(0xFFEF4444)
internal val BuilderShadowColor = Color(0x0F141828)

internal val BuilderAccentGradient = Brush.horizontalGradient(
    listOf(BuilderAccentBlue, BuilderAccentViolet)
)

// ============================================================================
// PART D: FILES PAGE + CODE VIEWER + GLASS CONTEXT MENU
// (Preview page has been rebuilt as full-screen SparkPreviewScreen in SparkPreviewScreen.kt)
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkBuilderFilesPage(
    projectName: String,
    fileTree: List<BuilderFileNode>,
    expandedFolders: Set<String>,
    searchQuery: String,
    openedCodeFile: OpenedCodeFile?,
    latestRunFileActivities: Map<String, BuilderFileOp> = emptyMap(),
    allFileContents: Map<String, String> = emptyMap(),
    projectPrimaryColorHex: Long = 0xFF3B82F6,
    onSelectProjectPrimaryColor: (Long) -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onToggleFolder: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onCloseFileViewer: () -> Unit,
    onSaveEditedFile: (String, String) -> Unit = { _, _ -> },
    onRenameFile: (String, String) -> Unit = { _, _ -> },
    onAskSparkToChangeFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onDownloadZip: () -> Unit,
    onShareProject: () -> Unit = {},
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var longPressedNode by remember { mutableStateOf<BuilderFileNode?>(null) }
    var longPressedBounds by remember { mutableStateOf<IntRect?>(null) }
    var renamingNode by remember { mutableStateOf<BuilderFileNode?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deletingNode by remember { mutableStateOf<BuilderFileNode?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BuilderBg)
            .testTag("builder_files_page")
    ) {
        if (openedCodeFile != null) {
            SparkBuilderCodeViewer(
                codeFile = openedCodeFile,
                projectPrimaryColorHex = projectPrimaryColorHex,
                onSelectProjectPrimaryColor = onSelectProjectPrimaryColor,
                onSaveFile = onSaveEditedFile,
                onBack = onCloseFileViewer,
                onAskSparkToChange = {
                    onCloseFileViewer()
                    onAskSparkToChangeFile(openedCodeFile.path)
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                // Top Row: Breadcrumb on the left + Download project (.zip) & Share buttons at top right (PART A)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("files_breadcrumb_row")
                    ) {
                        SparkPremiumIcon(
                            type = SparkPremiumIconType.FOLDER,
                            size = 16.dp,
                            primaryColor = BuilderAccentBlue
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$projectName / root",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = BuilderTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Share project button (PART A)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(BuilderSurface)
                                .border(1.dp, BuilderBorder, CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "$projectName Project Files")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "$projectName — ${fileTree.size} root items. Exported via Spark Builder."
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share $projectName"))
                                    onShareProject()
                                }
                                .testTag("files_share_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share project",
                                tint = BuilderTextPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        // Download project (.zip) button at top right (PART A)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(BuilderSurface)
                                .border(1.dp, BuilderBorder, CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onDownloadZip()
                                }
                                .testTag("files_download_zip_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = "Download project as .zip",
                                tint = BuilderTextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search field: Searches BOTH filename and file content (PART A)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(13.dp))
                        .padding(horizontal = 12.dp)
                        .testTag("files_search_bar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SparkPremiumIcon(
                        type = SparkPremiumIconType.SEARCH,
                        size = 16.dp,
                        primaryColor = BuilderTextSecondary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search filename and content...",
                                fontFamily = PlusJakartaSans,
                                fontSize = 13.5.sp,
                                color = BuilderTextSecondary
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                                color = BuilderTextPrimary
                            ),
                            cursorBrush = SolidColor(BuilderAccentBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("files_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = BuilderTextSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onSearchQueryChange("") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Flatten visible tree rows with filename & content matches highlighted (PART A)
                val visibleRows = remember(fileTree, expandedFolders, searchQuery, allFileContents) {
                    flattenVisibleFileNodes(
                        nodes = fileTree,
                        expandedFolders = expandedFolders,
                        searchQuery = searchQuery.trim().lowercase(),
                        allFileContents = allFileContents
                    )
                }

                if (visibleRows.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(BuilderSurface)
                                    .border(1.dp, BuilderBorder, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                SparkPremiumIcon(
                                    type = SparkPremiumIconType.SEARCH,
                                    size = 24.dp,
                                    primaryColor = BuilderTextSecondary
                                )
                            }
                            Text(
                                text = if (searchQuery.isNotBlank()) "No files match \"$searchQuery\"" else "No files in workspace",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = BuilderTextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "Try searching for a different component or clear filter." else "Files generated by Spark will appear here.",
                                fontFamily = PlusJakartaSans,
                                fontSize = 13.sp,
                                color = BuilderTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (searchQuery.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(BuilderAccentBlue.copy(alpha = 0.12f))
                                        .clickable { onSearchQueryChange("") }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("clear_files_search_button")
                                ) {
                                    Text(
                                        text = "Clear filter",
                                        fontFamily = PlusJakartaSans,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = BuilderAccentBlue
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("files_tree_list")
                    ) {
                        items(
                            items = visibleRows,
                            key = { it.node.path }
                        ) { rowItem ->
                        val node = rowItem.node
                        val isExpanded = expandedFolders.contains(node.path)
                        val op = latestRunFileActivities[node.path]

                        var rowBounds by remember { mutableStateOf<IntRect?>(null) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (rowItem.depth.coerceAtMost(3) * 14).dp)
                                .onGloballyPositioned { coords ->
                                    rowBounds = coords.boundsInWindow().roundToIntRect()
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(BuilderCardBg)
                                .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = {
                                        SparkHaptics.tick(context)
                                        if (node.isDirectory) {
                                            onToggleFolder(node.path)
                                        } else {
                                            onOpenFile(node.path)
                                        }
                                    },
                                    onLongClick = {
                                        SparkHaptics.tick(context)
                                        longPressedBounds = rowBounds
                                        longPressedNode = node
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("file_row_${node.path}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (node.isDirectory) {
                                    Icon(
                                        imageVector = if (isExpanded) {
                                            Icons.Default.KeyboardArrowDown
                                        } else {
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                                        },
                                        contentDescription = null,
                                        tint = BuilderTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    SparkPremiumIcon(
                                        type = SparkPremiumIconType.FOLDER,
                                        size = 20.dp,
                                        primaryColor = BuilderAccentBlue
                                    )
                                } else {
                                    FileTypeBadgeIcon(fileType = node.fileType)
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                // Filename with highlighted search query if matched
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isNotEmpty() && node.name.contains(searchQuery, ignoreCase = true)) {
                                        Text(
                                            text = buildHighlightedSearchText(node.name, searchQuery),
                                            fontFamily = PlusJakartaSans,
                                            fontWeight = if (node.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        Text(
                                            text = node.name,
                                            fontFamily = PlusJakartaSans,
                                            fontWeight = if (node.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                                            fontSize = 13.5.sp,
                                            color = BuilderTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Status dots: New (green), Modified (amber) based on latest run (PART A)
                                if (!node.isDirectory && op != null) {
                                    val (dotColor, dotLabel) = when (op) {
                                        BuilderFileOp.CREATED -> Color(0xFF10B981) to "New"
                                        BuilderFileOp.EDITED -> Color(0xFFF59E0B) to "Modified"
                                        BuilderFileOp.DELETED -> Color(0xFFEF4444) to "Deleted"
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(dotColor.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("file_status_dot_${node.path}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = dotLabel,
                                            fontFamily = PlusJakartaSans,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            color = dotColor
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                }

                                Text(
                                    text = formatByteSize(node.sizeBytes),
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 11.5.sp,
                                    color = BuilderTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Content search snippet with highlighted matches (PART A)
                            if (rowItem.isContentMatch && rowItem.matchingSnippet != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BuilderSurface)
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "L${rowItem.matchingLineNumber ?: 1}: ",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BuilderAccentBlue
                                    )
                                    Text(
                                        text = buildHighlightedSearchText(rowItem.matchingSnippet, searchQuery),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // Long-press GlassContextMenu: Copy path, Open in Builder, Rename, Delete (PART A)
        longPressedNode?.let { targetNode ->
            GlassContextMenuDialog(
                node = targetNode,
                anchorBounds = longPressedBounds,
                onDismiss = { longPressedNode = null },
                onCopyPath = {
                    clipboardManager.setText(AnnotatedString(targetNode.path))
                    longPressedNode = null
                    onShowToast("Copied path: ${targetNode.path}")
                },
                onOpenInBuilder = {
                    longPressedNode = null
                    onAskSparkToChangeFile(targetNode.path)
                },
                onRename = {
                    longPressedNode = null
                    renameDraft = targetNode.name
                    renamingNode = targetNode
                },
                onDelete = {
                    longPressedNode = null
                    deletingNode = targetNode
                }
            )
        }

        // Rename Dialog
        renamingNode?.let { targetNode ->
            GlassSheet(
                visible = true,
                onDismiss = { renamingNode = null },
                isLightTheme = true,
                testTag = "file_rename_dialog"
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = "Rename File",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = BuilderTextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Current path: ${targetNode.path}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = BuilderTextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BuilderSurface)
                            .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        BasicTextField(
                            value = renameDraft,
                            onValueChange = { renameDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = BuilderTextPrimary
                            ),
                            cursorBrush = SolidColor(BuilderAccentBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BuilderSurface)
                                .clickable { renamingNode = null }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = BuilderTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet))
                                )
                                .clickable {
                                    val trimmed = renameDraft.trim()
                                    if (trimmed.isNotEmpty() && trimmed != targetNode.name) {
                                        val parent = targetNode.path.substringBeforeLast('/', "")
                                        val newPath = if (parent.isEmpty()) trimmed else "$parent/$trimmed"
                                        onRenameFile(targetNode.path, newPath)
                                    }
                                    renamingNode = null
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Rename",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Delete Confirmation Dialog
        deletingNode?.let { targetNode ->
            GlassSheet(
                visible = true,
                onDismiss = { deletingNode = null },
                isLightTheme = true,
                testTag = "file_delete_confirm_dialog"
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = "Delete File?",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = BuilderDanger
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Are you sure you want to permanently delete \"${targetNode.name}\"? This action cannot be undone.",
                        fontFamily = PlusJakartaSans,
                        fontSize = 13.5.sp,
                        color = BuilderTextSecondary,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BuilderSurface)
                                .clickable { deletingNode = null }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = BuilderTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BuilderDanger)
                                .clickable {
                                    val pathToDelete = targetNode.path
                                    deletingNode = null
                                    onDeleteFile(pathToDelete)
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Delete",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class FlattenedFileRow(
    val node: BuilderFileNode,
    val depth: Int,
    val isContentMatch: Boolean = false,
    val matchingLineNumber: Int? = null,
    val matchingSnippet: String? = null
)

private fun flattenVisibleFileNodes(
    nodes: List<BuilderFileNode>,
    expandedFolders: Set<String>,
    searchQuery: String,
    allFileContents: Map<String, String> = emptyMap(),
    depth: Int = 0
): List<FlattenedFileRow> {
    val result = mutableListOf<FlattenedFileRow>()
    for (node in nodes) {
        if (searchQuery.isNotEmpty()) {
            if (!node.isDirectory) {
                val nameMatches = node.name.lowercase().contains(searchQuery)
                val content = allFileContents[node.path].orEmpty()
                val contentMatches = content.lowercase().contains(searchQuery)
                if (nameMatches || contentMatches) {
                    val lines = content.replace("\r\n", "\n").lines()
                    val matchIdx = lines.indexOfFirst { it.lowercase().contains(searchQuery) }
                    val snippet = if (matchIdx >= 0) lines[matchIdx].trim() else null
                    val lineNum = if (matchIdx >= 0) matchIdx + 1 else null
                    result.add(
                        FlattenedFileRow(
                            node = node,
                            depth = 0,
                            isContentMatch = !nameMatches && contentMatches,
                            matchingLineNumber = lineNum,
                            matchingSnippet = snippet
                        )
                    )
                }
            } else {
                result.addAll(
                    flattenVisibleFileNodes(
                        nodes = node.children,
                        expandedFolders = expandedFolders,
                        searchQuery = searchQuery,
                        allFileContents = allFileContents,
                        depth = 0
                    )
                )
            }
        } else {
            result.add(FlattenedFileRow(node = node, depth = depth))
            if (node.isDirectory && expandedFolders.contains(node.path)) {
                result.addAll(
                    flattenVisibleFileNodes(
                        nodes = node.children,
                        expandedFolders = expandedFolders,
                        searchQuery = searchQuery,
                        allFileContents = allFileContents,
                        depth = depth + 1
                    )
                )
            }
        }
    }
    return result
}

private fun buildHighlightedSearchText(text: String, query: String): AnnotatedString {
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase().trim()
    if (lowerQuery.isEmpty()) return AnnotatedString(text)
    val startIdx = lowerText.indexOf(lowerQuery)
    if (startIdx < 0) return AnnotatedString(text)
    val endIdx = (startIdx + lowerQuery.length).coerceAtMost(text.length)
    return buildAnnotatedString {
        append(text.substring(0, startIdx))
        withStyle(SpanStyle(background = Color(0xFFFEF08A), color = Color(0xFF854D0E), fontWeight = FontWeight.Bold)) {
            append(text.substring(startIdx, endIdx))
        }
        append(text.substring(endIdx))
    }
}

@Composable
private fun FileTypeBadgeIcon(fileType: BuilderFileType) {
    val (label, bgColor, fgColor) = when (fileType) {
        BuilderFileType.TSX -> Triple("TSX", Color(0xFFEFF6FF), Color(0xFF2563EB))
        BuilderFileType.TS -> Triple("TS", Color(0xFFEEF2FF), Color(0xFF4F46E5))
        BuilderFileType.CSS -> Triple("CSS", Color(0xFFF5F3FF), Color(0xFF7C3AED))
        BuilderFileType.JSON -> Triple("{ }", Color(0xFFFEF3C7), Color(0xFFD97706))
        BuilderFileType.MD -> Triple("MD", Color(0xFFECFDF5), Color(0xFF059669))
        BuilderFileType.PNG -> Triple("PNG", Color(0xFFFDF2F8), Color(0xFFDB2777))
        BuilderFileType.HTML -> Triple("HTML", Color(0xFFFFF7ED), Color(0xFFEA580C))
        BuilderFileType.OTHER -> Triple("FILE", Color(0xFFF3F4F6), Color(0xFF4B5563))
    }

    Box(
        modifier = Modifier
            .height(22.dp)
            .widthIn(min = 32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 9.5.sp,
            color = fgColor
        )
    }
}

private fun formatByteSize(bytes: Int): String {
    return if (bytes < 1024) {
        "$bytes B"
    } else {
        String.format(java.util.Locale.US, "%.1f KB", bytes / 1024f)
    }
}

private data class ProjectThemeSwatch(
    val name: String,
    val colorHex: Long
)

private val PROJECT_THEME_SWATCHES = listOf(
    ProjectThemeSwatch("Ocean Blue", 0xFF3B82F6),
    ProjectThemeSwatch("Royal Violet", 0xFF8B5CF6),
    ProjectThemeSwatch("Emerald", 0xFF10B981),
    ProjectThemeSwatch("Rose", 0xFFF43F5E),
    ProjectThemeSwatch("Amber", 0xFFF59E0B),
    ProjectThemeSwatch("Cyan", 0xFF06B6D4)
)

private data class SyntaxThemePalette(
    val themeName: String,
    val primaryAccent: Color,
    val keywordColor: Color,
    val typeAndInterfaceColor: Color,
    val tagAndSelectorColor: Color,
    val propertyAndAttrColor: Color,
    val stringAndValueColor: Color,
    val numberAndUnitColor: Color,
    val commentColor: Color,
    val gutterTint: Color,
    val headerTintBg: Color
)

private fun deriveSyntaxThemePalette(primaryColorHex: Long): SyntaxThemePalette {
    val primary = Color(primaryColorHex)
    return when (primaryColorHex) {
        0xFF8B5CF6L -> SyntaxThemePalette(
            themeName = "Violet Prism",
            primaryAccent = primary,
            keywordColor = Color(0xFF7C3AED),
            typeAndInterfaceColor = Color(0xFF2563EB),
            tagAndSelectorColor = Color(0xFF6D28D9),
            propertyAndAttrColor = Color(0xFF0284C7),
            stringAndValueColor = Color(0xFF059669),
            numberAndUnitColor = Color(0xFFD97706),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFF8B5CF6).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFF5F3FF)
        )
        0xFF10B981L -> SyntaxThemePalette(
            themeName = "Emerald Forest",
            primaryAccent = primary,
            keywordColor = Color(0xFF047857),
            typeAndInterfaceColor = Color(0xFF0284C7),
            tagAndSelectorColor = Color(0xFF0F766E),
            propertyAndAttrColor = Color(0xFF4F46E5),
            stringAndValueColor = Color(0xFFB45309),
            numberAndUnitColor = Color(0xFF7C3AED),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFF10B981).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFECFDF5)
        )
        0xFFF43F5EL -> SyntaxThemePalette(
            themeName = "Crimson Pulse",
            primaryAccent = primary,
            keywordColor = Color(0xFFE11D48),
            typeAndInterfaceColor = Color(0xFF7C3AED),
            tagAndSelectorColor = Color(0xFFBE123C),
            propertyAndAttrColor = Color(0xFF2563EB),
            stringAndValueColor = Color(0xFF0D9488),
            numberAndUnitColor = Color(0xFFD97706),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFFF43F5E).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFFFF1F2)
        )
        0xFFF59E0BL -> SyntaxThemePalette(
            themeName = "Amber Solar",
            primaryAccent = primary,
            keywordColor = Color(0xFFB45309),
            typeAndInterfaceColor = Color(0xFF2563EB),
            tagAndSelectorColor = Color(0xFFC2410C),
            propertyAndAttrColor = Color(0xFF7C3AED),
            stringAndValueColor = Color(0xFF059669),
            numberAndUnitColor = Color(0xFF0284C7),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFFF59E0B).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFFFFBEB)
        )
        0xFF06B6D4L -> SyntaxThemePalette(
            themeName = "Nordic Cyan",
            primaryAccent = primary,
            keywordColor = Color(0xFF0E7490),
            typeAndInterfaceColor = Color(0xFF6366F1),
            tagAndSelectorColor = Color(0xFF0284C7),
            propertyAndAttrColor = Color(0xFF7C3AED),
            stringAndValueColor = Color(0xFF059669),
            numberAndUnitColor = Color(0xFFD97706),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFF06B6D4).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFECFEFF)
        )
        else -> SyntaxThemePalette(
            themeName = "Cobalt TypeScript",
            primaryAccent = primary,
            keywordColor = Color(0xFF2563EB),
            typeAndInterfaceColor = Color(0xFF7C3AED),
            tagAndSelectorColor = Color(0xFF1D4ED8),
            propertyAndAttrColor = Color(0xFF0891B2),
            stringAndValueColor = Color(0xFF059669),
            numberAndUnitColor = Color(0xFFD97706),
            commentColor = Color(0xFF94A3B8),
            gutterTint = Color(0xFF3B82F6).copy(alpha = 0.06f),
            headerTintBg = Color(0xFFEFF6FF)
        )
    }
}

@Composable
private fun SparkBuilderCodeViewer(
    codeFile: OpenedCodeFile,
    projectPrimaryColorHex: Long,
    onSelectProjectPrimaryColor: (Long) -> Unit,
    onSaveFile: (String, String) -> Unit,
    onBack: () -> Unit,
    onAskSparkToChange: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var fontSizeSp by remember { mutableFloatStateOf(13f) }
    var copied by remember { mutableStateOf(false) }

    // Mode toggles: View vs Edit vs Diff (PART B)
    var isEditMode by remember { mutableStateOf(false) }
    var isDiffMode by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    // Draft content & undo/redo stacks (PART B)
    var draftText by remember(codeFile.path, codeFile.content) { mutableStateOf(codeFile.content) }
    val undoStack = remember(codeFile.path) { mutableStateListOf<String>() }
    val redoStack = remember(codeFile.path) { mutableStateListOf<String>() }
    val isDirty = draftText != codeFile.content

    // Unsaved changes guard with BackHandler (PART B)
    BackHandler(enabled = isDirty) {
        showDiscardDialog = true
    }

    val syntaxPalette = remember(projectPrimaryColorHex) {
        deriveSyntaxThemePalette(projectPrimaryColorHex)
    }

    // Large file (>300KB) check for paged read-only mode (PART B)
    val isLargeFile = remember(codeFile.content) {
        codeFile.content.length > 300 * 1024 || codeFile.content.lines().size > 2500
    }
    val allLines = remember(draftText) {
        draftText.replace("\r\n", "\n").lines()
    }
    val pageSize = 150
    val totalPages = remember(allLines.size) {
        ((allLines.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    }
    var currentPage by remember { mutableIntStateOf(0) }

    val displayedLines = remember(allLines, isLargeFile, currentPage) {
        if (isLargeFile) {
            allLines.drop(currentPage * pageSize).take(pageSize)
        } else {
            allLines
        }
    }
    val startLineNumber = if (isLargeFile) currentPage * pageSize + 1 else 1

    // Inline diff lines calculation (PART B)
    val inlineDiffLines = remember(codeFile.content, codeFile.previousContent) {
        if (!codeFile.previousContent.isNullOrBlank()) {
            computeInlineDiff(codeFile.previousContent, codeFile.content)
        } else {
            emptyList()
        }
    }
    val hasDiffAvailable = inlineDiffLines.isNotEmpty() || codeFile.op != null
    val expandedDiffGroups = remember { mutableStateMapOf<String, Boolean>() }

    val highlightedAnnotated = remember(draftText, codeFile.fileType, syntaxPalette) {
        highlightCodeSyntax(draftText, codeFile.fileType, syntaxPalette)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BuilderBg)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        fontSizeSp = (fontSizeSp * zoom).coerceIn(10f, 22f)
                    }
                }
            }
            .testTag("builder_code_viewer")
    ) {
        // Code Viewer Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(syntaxPalette.headerTintBg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(BuilderCardBg)
                        .border(1.dp, BuilderBorder, CircleShape)
                        .clickable {
                            SparkHaptics.tick(context)
                            if (isDirty) {
                                showDiscardDialog = true
                            } else {
                                onBack()
                            }
                        }
                        .testTag("code_viewer_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to files",
                        tint = BuilderTextPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = codeFile.name,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = BuilderTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isDirty) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(BuilderAccentBlue)
                            )
                        }
                    }
                    Text(
                        text = "${codeFile.path} • ${syntaxPalette.themeName}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = syntaxPalette.primaryAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Diff toggle button (PART B)
                if (hasDiffAvailable && !isLargeFile) {
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDiffMode) BuilderAccentBlue.copy(alpha = 0.14f) else BuilderCardBg)
                            .border(
                                1.dp,
                                if (isDiffMode) BuilderAccentBlue else BuilderBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                isDiffMode = !isDiffMode
                                if (isDiffMode) isEditMode = false
                            }
                            .padding(horizontal = 8.dp)
                            .testTag("code_viewer_diff_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                imageVector = Icons.Default.Difference,
                                contentDescription = "Toggle Diff",
                                tint = if (isDiffMode) BuilderAccentBlue else BuilderTextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Diff",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = if (isDiffMode) BuilderAccentBlue else BuilderTextPrimary
                            )
                        }
                    }
                }

                // Edit mode toggle (Pencil icon) (PART B)
                if (!isLargeFile) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isEditMode) BuilderAccentBlue.copy(alpha = 0.14f) else BuilderCardBg)
                            .border(
                                1.dp,
                                if (isEditMode) BuilderAccentBlue else BuilderBorder,
                                CircleShape
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                isEditMode = !isEditMode
                                if (isEditMode) isDiffMode = false
                            }
                            .testTag("code_viewer_edit_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Default.Code else Icons.Default.Edit,
                            contentDescription = if (isEditMode) "View mode" else "Edit mode",
                            tint = if (isEditMode) BuilderAccentBlue else BuilderTextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Undo / Redo in edit mode (PART B)
                if (isEditMode) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(BuilderCardBg)
                            .border(1.dp, BuilderBorder, CircleShape)
                            .clickable(enabled = undoStack.isNotEmpty()) {
                                if (undoStack.isNotEmpty()) {
                                    SparkHaptics.tick(context)
                                    val last = undoStack.removeAt(undoStack.lastIndex)
                                    redoStack.add(draftText)
                                    draftText = last
                                }
                            }
                            .testTag("code_viewer_undo_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Undo,
                            contentDescription = "Undo",
                            tint = if (undoStack.isNotEmpty()) BuilderTextPrimary else BuilderTextSecondary.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(BuilderCardBg)
                            .border(1.dp, BuilderBorder, CircleShape)
                            .clickable(enabled = redoStack.isNotEmpty()) {
                                if (redoStack.isNotEmpty()) {
                                    SparkHaptics.tick(context)
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    undoStack.add(draftText)
                                    draftText = next
                                }
                            }
                            .testTag("code_viewer_redo_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Redo,
                            contentDescription = "Redo",
                            tint = if (redoStack.isNotEmpty()) BuilderTextPrimary else BuilderTextSecondary.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Save button (PART B)
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDirty) BuilderAccentBlue else BuilderSurface)
                            .border(
                                1.dp,
                                if (isDirty) BuilderAccentBlue else BuilderBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = isDirty) {
                                SparkHaptics.tick(context)
                                onSaveFile(codeFile.path, draftText)
                                isEditMode = false
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("code_viewer_save_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = "Save file",
                                tint = if (isDirty) Color.White else BuilderTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Save",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isDirty) Color.White else BuilderTextSecondary
                            )
                        }
                    }
                }

                // Copy button
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(BuilderCardBg)
                        .border(1.dp, BuilderBorder, CircleShape)
                        .clickable {
                            SparkHaptics.tick(context)
                            clipboardManager.setText(AnnotatedString(draftText))
                            copied = true
                        }
                        .testTag("code_viewer_copy_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "Copy file content",
                        tint = if (copied) BuilderSuccess else BuilderTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Share button
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(BuilderCardBg)
                        .border(1.dp, BuilderBorder, CircleShape)
                        .clickable {
                            SparkHaptics.tick(context)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, codeFile.path)
                                putExtra(Intent.EXTRA_TEXT, draftText)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share ${codeFile.name}"))
                        }
                        .testTag("code_viewer_share_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share file",
                        tint = BuilderTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Large file (>300KB) warning banner (PART B)
        if (isLargeFile) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFEF3C7))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .testTag("code_viewer_large_file_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Large file (${formatByteSize(codeFile.content.length)}) • Paged read-only mode",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF92400E)
                    )
                }

                // Page navigation
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${currentPage + 1}/$totalPages",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFF92400E)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFFDE68A))
                            .clickable(enabled = currentPage > 0) {
                                if (currentPage > 0) currentPage--
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text("‹ Prev", fontFamily = PlusJakartaSans, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF78350F))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFFDE68A))
                            .clickable(enabled = currentPage < totalPages - 1) {
                                if (currentPage < totalPages - 1) currentPage++
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text("Next ›", fontFamily = PlusJakartaSans, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF78350F))
                    }
                }
            }
        }

        // Dynamic Syntax Theme Selector Bar (synced with project's primary color)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BuilderSurface)
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag("code_viewer_syntax_theme_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FileTypeBadgeIcon(fileType = codeFile.fileType)
                Text(
                    text = if (isDiffMode) "Diff mode (inline)" else if (isEditMode) "Edit mode (auto-indent)" else "Syntax Theme:",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = BuilderTextSecondary
                )
                if (!isDiffMode && !isEditMode) {
                    Text(
                        text = syntaxPalette.themeName,
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = syntaxPalette.primaryAccent
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                PROJECT_THEME_SWATCHES.forEach { swatch ->
                    val isSelected = swatch.colorHex == projectPrimaryColorHex
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 20.dp else 16.dp)
                            .clip(CircleShape)
                            .background(Color(swatch.colorHex))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) BuilderTextPrimary else Color.White.copy(alpha = 0.7f),
                                shape = CircleShape
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                onSelectProjectPrimaryColor(swatch.colorHex)
                            }
                            .testTag("syntax_theme_swatch_${swatch.name.lowercase().replace(' ', '_')}")
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = BuilderBorder)

        // Main Viewer / Editor / Diff Area
        val verticalScroll = rememberScrollState()
        val horizontalScroll = rememberScrollState()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(verticalScroll)
                .padding(vertical = 12.dp)
        ) {
            when {
                // PART B: Inline Diff Mode (+ green, - red, collapsed unchanged lines)
                isDiffMode && hasDiffAvailable -> {
                    val diffGroups = remember(inlineDiffLines) { groupDiffLines(inlineDiffLines) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(horizontalScroll)
                            .padding(bottom = 80.dp)
                            .testTag("code_viewer_diff_container")
                    ) {
                        diffGroups.forEach { group ->
                            if (group.isUnchanged && group.lines.size > 3) {
                                val isGroupExpanded = expandedDiffGroups[group.id] ?: false
                                if (!isGroupExpanded) {
                                    // Collapsed unchanged lines pill (PART B)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(BuilderSurface)
                                            .clickable {
                                                SparkHaptics.tick(context)
                                                expandedDiffGroups[group.id] = true
                                            }
                                            .padding(horizontal = 14.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "⋯ ${group.lines.size} unchanged lines (tap to expand)",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = fontSizeSp.sp,
                                            color = BuilderTextSecondary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                } else {
                                    group.lines.forEach { diffLine ->
                                        DiffLineRow(diffLine = diffLine, fontSizeSp = fontSizeSp)
                                    }
                                }
                            } else {
                                group.lines.forEach { diffLine ->
                                    DiffLineRow(diffLine = diffLine, fontSizeSp = fontSizeSp)
                                }
                            }
                        }
                    }
                }

                // PART B: Editable Text Mode with Auto-Indent & Bracket Pairing
                isEditMode && !isLargeFile -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 80.dp)) {
                        // Monospace Line Numbers
                        Column(
                            modifier = Modifier
                                .background(syntaxPalette.gutterTint)
                                .padding(start = 12.dp, end = 10.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            allLines.forEachIndexed { idx, _ ->
                                Text(
                                    text = "${idx + 1}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.5f).sp,
                                    color = syntaxPalette.primaryAccent.copy(alpha = 0.65f)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(BuilderBorder)
                        )

                        // BasicTextField with auto-indent on newline & bracket pairing (PART B)
                        BasicTextField(
                            value = draftText,
                            onValueChange = { newVal ->
                                val oldVal = draftText
                                var processed = newVal

                                // Detect bracket pairing insertion
                                if (newVal.length == oldVal.length + 1) {
                                    val addedChar = newVal.lastOrNull()
                                    processed = when (addedChar) {
                                        '{' -> newVal + "}"
                                        '(' -> newVal + ")"
                                        '[' -> newVal + "]"
                                        '"' -> newVal + "\""
                                        '\'' -> newVal + "'"
                                        else -> newVal
                                    }
                                }

                                // Detect newline insertion for auto-indent
                                if (newVal.length > oldVal.length && newVal.contains('\n')) {
                                    val oldLinesCount = oldVal.count { it == '\n' }
                                    val newLinesCount = newVal.count { it == '\n' }
                                    if (newLinesCount > oldLinesCount) {
                                        val prevLine = oldVal.lines().lastOrNull().orEmpty()
                                        val leadingSpaces = prevLine.takeWhile { it == ' ' || it == '\t' }
                                        val extraIndent = if (prevLine.trimEnd().endsWith('{') || prevLine.trimEnd().endsWith('(') || prevLine.trimEnd().endsWith('[')) "  " else ""
                                        if (newVal.endsWith('\n')) {
                                            processed = newVal + leadingSpaces + extraIndent
                                        }
                                    }
                                }

                                undoStack.add(draftText)
                                draftText = processed
                                redoStack.clear()
                            },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.5f).sp,
                                color = BuilderTextPrimary
                            ),
                            cursorBrush = SolidColor(syntaxPalette.primaryAccent),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalScroll)
                                .padding(horizontal = 12.dp)
                                .testTag("code_viewer_editor_input")
                        )
                    }
                }

                // Default: Read-Only Syntax-Colored Monospace Viewer (with pinch zoom & paged mode)
                else -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 80.dp)) {
                        // Line numbers column
                        Column(
                            modifier = Modifier
                                .background(syntaxPalette.gutterTint)
                                .padding(start = 12.dp, end = 10.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            displayedLines.forEachIndexed { idx, _ ->
                                Text(
                                    text = "${startLineNumber + idx}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.5f).sp,
                                    color = syntaxPalette.primaryAccent.copy(alpha = 0.65f)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(BuilderBorder)
                        )

                        // Read-only syntax-colored code
                        SelectionContainer(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalScroll)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = highlightedAnnotated,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.5f).sp
                            )
                        }
                    }
                }
            }
        }

        // Bottom Action: "Ask Spark to change this" adds the file as a context chip in Builder
        if (!isEditMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BuilderCardBg)
                    .border(1.dp, BuilderBorder)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .padding(bottom = 76.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(syntaxPalette.primaryAccent, BuilderAccentViolet)
                            )
                        )
                        .clickable {
                            SparkHaptics.tick(context)
                            onAskSparkToChange()
                        }
                        .padding(vertical = 13.dp)
                        .testTag("ask_spark_to_change_this_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Ask Spark to change this",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
        }

        // Unsaved changes alert dialog (PART B)
        if (showDiscardDialog) {
            GlassSheet(
                visible = true,
                onDismiss = { showDiscardDialog = false },
                isLightTheme = true,
                testTag = "unsaved_changes_dialog"
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = "Discard Unsaved Edits?",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = BuilderTextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "You have unsaved changes in \"${codeFile.name}\". If you leave now, these edits will be lost.",
                        fontFamily = PlusJakartaSans,
                        fontSize = 13.5.sp,
                        color = BuilderTextSecondary,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BuilderSurface)
                                .clickable { showDiscardDialog = false }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Keep Editing",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = BuilderTextPrimary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BuilderDanger)
                                .clickable {
                                    showDiscardDialog = false
                                    onBack()
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Discard",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffLineRow(diffLine: DiffLine, fontSizeSp: Float) {
    val (bgColor, prefix, textColor) = when (diffLine.type) {
        DiffLineType.ADDED -> Triple(Color(0xFFDCFCE7), "+", Color(0xFF15803D))
        DiffLineType.DELETED -> Triple(Color(0xFFFEE2E2), "-", Color(0xFFB91C1C))
        DiffLineType.UNCHANGED -> Triple(Color.Transparent, " ", BuilderTextPrimary)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .padding(vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Line number / Gutter
        Text(
            text = (diffLine.newLineNumber ?: diffLine.oldLineNumber)?.toString()?.padStart(4, ' ') ?: "    ",
            fontFamily = FontFamily.Monospace,
            fontSize = (fontSizeSp - 1f).sp,
            color = BuilderTextSecondary.copy(alpha = 0.6f),
            modifier = Modifier.width(38.dp)
        )
        Text(
            text = " $prefix ",
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
        Text(
            text = diffLine.text,
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            color = textColor
        )
    }
}

private data class DiffGroup(
    val id: String,
    val isUnchanged: Boolean,
    val lines: List<DiffLine>
)

private fun groupDiffLines(lines: List<DiffLine>): List<DiffGroup> {
    val groups = mutableListOf<DiffGroup>()
    var currentUnchanged = mutableListOf<DiffLine>()
    var groupId = 0

    fun flushUnchanged() {
        if (currentUnchanged.isNotEmpty()) {
            groups.add(DiffGroup("group_${groupId++}", isUnchanged = true, lines = currentUnchanged.toList()))
            currentUnchanged.clear()
        }
    }

    for (line in lines) {
        if (line.type == DiffLineType.UNCHANGED) {
            currentUnchanged.add(line)
        } else {
            flushUnchanged()
            groups.add(DiffGroup("group_${groupId++}", isUnchanged = false, lines = listOf(line)))
        }
    }
    flushUnchanged()
    return groups
}

internal fun computeInlineDiff(oldText: String, newText: String): List<DiffLine> {
    if (oldText.isBlank()) {
        return newText.replace("\r\n", "\n").lines().mapIndexed { i, l ->
            DiffLine(DiffLineType.ADDED, l, null, i + 1)
        }
    }
    val oldLines = oldText.replace("\r\n", "\n").lines()
    val newLines = newText.replace("\r\n", "\n").lines()

    val n = oldLines.size
    val m = newLines.size
    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            dp[i][j] = if (oldLines[i] == newLines[j]) {
                1 + dp[i + 1][j + 1]
            } else {
                maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
    }
    val result = mutableListOf<DiffLine>()
    var i = 0
    var j = 0
    while (i < n && j < m) {
        if (oldLines[i] == newLines[j]) {
            result.add(DiffLine(DiffLineType.UNCHANGED, oldLines[i], i + 1, j + 1))
            i++
            j++
        } else if (dp[i + 1][j] >= dp[i][j + 1]) {
            result.add(DiffLine(DiffLineType.DELETED, oldLines[i], i + 1, null))
            i++
        } else {
            result.add(DiffLine(DiffLineType.ADDED, newLines[j], null, j + 1))
            j++
        }
    }
    while (i < n) {
        result.add(DiffLine(DiffLineType.DELETED, oldLines[i], i + 1, null))
        i++
    }
    while (j < m) {
        result.add(DiffLine(DiffLineType.ADDED, newLines[j], null, j + 1))
        j++
    }
    return result
}

private fun highlightCodeSyntax(
    code: String,
    fileType: BuilderFileType,
    palette: SyntaxThemePalette
): AnnotatedString {
    val tsKeywordRegex = Regex(
        "\\b(import|from|export|default|const|let|var|function|return|interface|type|extends|implements|if|else|for|while|switch|case|break|true|false|null|undefined|async|await|new|typeof|keyof|readonly)\\b"
    )
    val tsTypeRegex = Regex(
        "\\b(string|number|boolean|void|any|never|unknown|React|FC|useState|useEffect|useMemo|useCallback|Record|Array|Promise|[A-Z][A-Za-z0-9_]*Props)\\b"
    )
    val jsxTagRegex = Regex("(</?[A-Za-z][A-Za-z0-9_.]*|/?>)")
    val attrNameRegex = Regex("\\b([a-zA-Z_][a-zA-Z0-9_-]*)(?=\\s*=)")
    val cssDirectiveAndSelectorRegex = Regex("(@tailwind|@layer|@media|@keyframes|\\.[a-zA-Z0-9_-]+|#[a-zA-Z0-9_-]+|:root|\\b(body|html|header|section|button|nav|main|footer)\\b)")
    val cssPropertyRegex = Regex("\\b([a-z-]+)(?=\\s*:)")
    val cssUnitAndNumberRegex = Regex("\\b(\\d+(?:\\.\\d+)?(?:px|rem|em|vh|vw|%|s|ms|deg)?)\\b")
    val stringRegex = Regex("('[^']*'|\"[^\"]*\"|`[^`]*`)")
    val commentRegex = Regex("(//.*$|/\\*[\\s\\S]*?\\*/)", RegexOption.MULTILINE)

    return buildAnnotatedString {
        withStyle(SpanStyle(color = BuilderTextPrimary)) {
            append(code)
        }

        when (fileType) {
            BuilderFileType.TSX, BuilderFileType.TS, BuilderFileType.HTML -> {
                for (match in jsxTagRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.tagAndSelectorColor, fontWeight = FontWeight.SemiBold),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in attrNameRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.propertyAndAttrColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in tsTypeRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.typeAndInterfaceColor, fontWeight = FontWeight.Medium),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in tsKeywordRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.keywordColor, fontWeight = FontWeight.SemiBold),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in cssUnitAndNumberRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.numberAndUnitColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in stringRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.stringAndValueColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in commentRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.commentColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
            }

            BuilderFileType.CSS -> {
                for (match in cssDirectiveAndSelectorRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.tagAndSelectorColor, fontWeight = FontWeight.SemiBold),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in cssPropertyRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.propertyAndAttrColor, fontWeight = FontWeight.Medium),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in cssUnitAndNumberRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.numberAndUnitColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in stringRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.stringAndValueColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in commentRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.commentColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
            }

            BuilderFileType.JSON, BuilderFileType.MD, BuilderFileType.OTHER, BuilderFileType.PNG -> {
                for (match in cssPropertyRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.keywordColor, fontWeight = FontWeight.SemiBold),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in cssUnitAndNumberRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.numberAndUnitColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in stringRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.stringAndValueColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
                for (match in commentRegex.findAll(code)) {
                    addStyle(
                        SpanStyle(color = palette.commentColor),
                        match.range.first,
                        match.range.last + 1
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassContextMenuDialog(
    node: BuilderFileNode,
    anchorBounds: IntRect?,
    onDismiss: () -> Unit,
    onCopyPath: () -> Unit,
    onOpenInBuilder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    GlassPopover(
        visible = true,
        onDismiss = onDismiss,
        anchorBounds = anchorBounds,
        width = 240.dp,
        shape = RoundedCornerShape(22.dp),
        isLightTheme = true,
        testTag = "files_glass_context_menu"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Text(
                text = node.path,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = BuilderTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            HorizontalDivider(thickness = 1.dp, color = BuilderBorder)

            ContextMenuRow(
                icon = Icons.Default.ContentCopy,
                label = "Copy path",
                tint = BuilderTextPrimary,
                onClick = {
                    SparkHaptics.tick(context)
                    onCopyPath()
                },
                testTag = "context_menu_copy_path"
            )
            ContextMenuRow(
                icon = Icons.Default.Add,
                label = "Open in Builder",
                tint = BuilderAccentBlue,
                onClick = {
                    SparkHaptics.tick(context)
                    onOpenInBuilder()
                },
                testTag = "context_menu_open_in_builder"
            )
            ContextMenuRow(
                icon = Icons.Default.Edit,
                label = "Rename",
                tint = BuilderTextPrimary,
                onClick = {
                    SparkHaptics.tick(context)
                    onRename()
                },
                testTag = "context_menu_rename"
            )
            ContextMenuRow(
                icon = Icons.Default.DeleteOutline,
                label = "Delete",
                tint = BuilderDanger,
                onClick = {
                    SparkHaptics.tick(context)
                    onDelete()
                },
                testTag = "context_menu_delete"
            )
        }
    }
}

@Composable
private fun ContextMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            color = tint
        )
    }
}

// ============================================================================
// SHEETS: PROJECT SHEET (My projects, New project, Rename) & STACK SHEET
// ============================================================================

@Composable
fun BuilderProjectSheet(
    projects: List<BuilderProject>,
    currentProject: BuilderProject,
    onSelectProject: (String) -> Unit,
    onCreateProject: (String, BuilderStack) -> Unit,
    onRenameProject: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("list") } // "list", "new", "rename"
    var inputName by remember { mutableStateOf(currentProject.name) }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = true,
        testTag = "builder_project_sheet"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BuilderBorder)
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Mode Tabs: My projects | New project | Rename
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "list" to "My projects",
                    "new" to "New project",
                    "rename" to "Rename"
                ).forEach { (key, label) ->
                    val selected = mode == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) BuilderAccentBlue.copy(alpha = 0.12f) else BuilderSurface)
                            .border(
                                1.dp,
                                if (selected) BuilderAccentBlue else BuilderBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                mode = key
                                inputName = if (key == "new") "" else currentProject.name
                            }
                            .padding(vertical = 9.dp)
                            .testTag("project_sheet_tab_$key"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = PlusJakartaSans,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = if (selected) BuilderAccentBlue else BuilderTextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (mode) {
                "list" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        projects.forEach { proj ->
                            val isCurrent = proj.id == currentProject.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isCurrent) Color(0xFFEFF6FF) else BuilderSurface)
                                    .border(
                                        1.dp,
                                        if (isCurrent) BuilderAccentBlue else BuilderBorder,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        onSelectProject(proj.id)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = proj.name,
                                        fontFamily = PlusJakartaSans,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = BuilderTextPrimary
                                    )
                                    Text(
                                        text = proj.stack.chipLabel,
                                        fontFamily = PlusJakartaSans,
                                        fontSize = 12.sp,
                                        color = BuilderTextSecondary
                                    )
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Active",
                                        tint = BuilderAccentBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                "new", "rename" -> {
                    Text(
                        text = if (mode == "new") "Project name" else "Rename project",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(BuilderSurface)
                            .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (inputName.isEmpty()) {
                            Text(
                                text = "e.g. Acme SaaS Dashboard",
                                fontFamily = PlusJakartaSans,
                                fontSize = 14.5.sp,
                                color = BuilderTextSecondary
                            )
                        }
                        BasicTextField(
                            value = inputName,
                            onValueChange = { inputName = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.5.sp,
                                color = BuilderTextPrimary
                            ),
                            cursorBrush = SolidColor(BuilderAccentBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet))
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                if (mode == "new") {
                                    onCreateProject(inputName, currentProject.stack)
                                } else {
                                    onRenameProject(inputName)
                                }
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (mode == "new") "Create Project" else "Save Name",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BuilderStackPickerSheet(
    selectedStack: BuilderStack,
    onSelectStack: (BuilderStack) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = true,
        testTag = "builder_stack_sheet"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BuilderBorder)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Choose TypeScript Stack",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = BuilderTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "All Spark Builder projects use strict TypeScript and Tailwind CSS.",
                fontFamily = PlusJakartaSans,
                fontSize = 13.sp,
                color = BuilderTextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))

            BuilderStack.entries.forEach { stack ->
                val isSelected = stack == selectedStack
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) Color(0xFFEFF6FF) else BuilderSurface)
                        .border(
                            1.dp,
                            if (isSelected) BuilderAccentBlue else BuilderBorder,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable {
                            SparkHaptics.tick(context)
                            onSelectStack(stack)
                            onDismiss()
                        }
                        .padding(14.dp)
                        .testTag("stack_option_${stack.id}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stack.title,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = BuilderTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stack.subtitle,
                            fontFamily = PlusJakartaSans,
                            fontSize = 12.5.sp,
                            color = BuilderTextSecondary
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = BuilderAccentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
