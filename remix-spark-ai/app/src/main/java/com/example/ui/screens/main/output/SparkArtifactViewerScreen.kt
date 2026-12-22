package com.example.ui.screens.main.output

import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.WebAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.chat.output.SparkArtifactKind
import com.example.data.chat.output.SparkArtifactLibrary
import com.example.data.chat.output.SparkArtifactRecord
import com.example.data.chat.output.SparkArtifactVersion
import com.example.data.chat.output.SparkBlockParser
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkContentSegment
import com.example.data.chat.output.SparkFileTreePayload
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkImagesPayload
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.data.chat.output.SparkStructuredReplyCodec
import com.example.data.chat.output.SparkUiPreviewPayload
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ArtifactDeviceViewport(val label: String) {
    FULL("Full screen"),
    PHONE("Phone (390×844)"),
    TABLET("Tablet")
}

private data class ArtifactUiThemePreset(
    val name: String,
    val accent: String,
    val bg: String,
    val surface: String,
    val text: String
)

private val ARTIFACT_UI_PRESETS = listOf(
    ArtifactUiThemePreset("Ocean", "#007AFF", "#F5F8FF", "#FFFFFF", "#0F172A"),
    ArtifactUiThemePreset("Sunset", "#F97316", "#FFF7ED", "#FFFFFF", "#1C1917"),
    ArtifactUiThemePreset("Mono", "#111216", "#F7F7F8", "#FFFFFF", "#111216"),
    ArtifactUiThemePreset("Glass Dark", "#5AC8FA", "#090B12", "#131722", "#F8FAFC")
)

/**
 * §6 A3–A5 — Full-Screen Edge-to-Edge Artifact Viewer for Live UI Previews.
 *
 * - Edge-to-edge WebView behind status/nav bars with injected safe-area CSS + strict CSP.
 * - Floating translucent top bar auto-hiding after 2.5s (tap top reveal handle to show).
 * - Controls: ✕ Back · Title · Light/Dark (live `setProperty` without reload) · Customize
 *   (live sliders + presets + Undo/Redo) · Versions (`v1..vn`) · `⋯` (Code, Export HTML, Share,
 *   Save to Library, Device viewport: Full / Phone 390×844 / Tablet).
 * - Floating bottom pill `"Ask Spark to change…"` → modal sheet with quick chips + custom prompt,
 *   sending hidden `[ui_edit]` with inline update progress indicator.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkUiFullscreenArtifactDialog(
    payload: SparkUiPreviewPayload,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
    onSendStructuredReply: ((visible: String, wire: String) -> Unit)? = null,
    allowCodeToggle: Boolean = true
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val libraryRecords by SparkArtifactLibrary.artifacts.collectAsState()
    val libraryRecord = remember(libraryRecords, payload.id) {
        libraryRecords.firstOrNull { it.id == payload.id }
    }
    val versions: List<SparkArtifactVersion> = remember(libraryRecord, payload.html, payload.version) {
        val fromLib = libraryRecord?.versions.orEmpty()
        if (fromLib.isNotEmpty()) fromLib
        else listOf(
            SparkArtifactVersion(
                version = payload.version,
                payloadJson = JSONObject().apply {
                    put("id", payload.id)
                    put("title", payload.title)
                    put("html", payload.html)
                    put("version", payload.version)
                    put("note", payload.note)
                }.toString()
            )
        )
    }

    var selectedVersionIdx by remember(versions.size) { mutableIntStateOf((versions.size - 1).coerceAtLeast(0)) }
    val activeRawHtml = remember(versions, selectedVersionIdx, payload.html) {
        val vJson = versions.getOrNull(selectedVersionIdx)?.payloadJson
        runCatching { JSONObject(vJson.orEmpty()).optString("html") }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: payload.html
    }

    var isPreviewDark by remember(payload.id) { mutableStateOf(tokens.isDark) }
    var viewportMode by remember(payload.id) { mutableStateOf(ArtifactDeviceViewport.FULL) }
    var showCodeView by remember(payload.id) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showVersionsMenu by remember { mutableStateOf(false) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var showAskEditSheet by remember { mutableStateOf(false) }
    var isApplyingRemoteEdit by remember { mutableStateOf(false) }

    // Floating top bar auto-hide after 2.5s
    var chromeVisible by remember { mutableStateOf(true) }
    var chromePing by remember { mutableIntStateOf(0) }

    LaunchedEffect(chromePing, showOverflowMenu, showVersionsMenu, showCustomizeSheet, showAskEditSheet, showCodeView) {
        chromeVisible = true
        if (!showOverflowMenu && !showVersionsMenu && !showCustomizeSheet && !showAskEditSheet && !showCodeView) {
            delay(2500L)
            chromeVisible = false
        }
    }

    // Clear remote-edit progress automatically when a new version lands
    LaunchedEffect(versions.size, payload.html) {
        if (isApplyingRemoteEdit) isApplyingRemoteEdit = false
    }

    var preparedHtml by remember(payload.id, activeRawHtml) {
        mutableStateOf(injectStrictCspIntoHtml(activeRawHtml, isPreviewDark))
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val tokenOverrides = remember(payload.id) { mutableStateListOf<Map<String, String>>(emptyMap()) }
    var historyPointer by remember(payload.id) { mutableIntStateOf(0) }
    var radiusPx by remember(payload.id) { mutableFloatStateOf(16f) }
    var blurPx by remember(payload.id) { mutableFloatStateOf(14f) }
    var glassOpacity by remember(payload.id) { mutableFloatStateOf(0.84f) }
    var fontScale by remember(payload.id) { mutableFloatStateOf(1.0f) }
    var askEditDraft by remember(payload.id) { mutableStateOf("") }

    // Zero-key `<img data-spark-img="...">` resolution (T1..T4 + procedural SVG fallback)
    LaunchedEffect(payload.id, activeRawHtml) {
        val imgRegex = Regex("""(<img\b[^>]*?)\bdata-spark-img\s*=\s*"([^"]+)"([^>]*>)""", RegexOption.IGNORE_CASE)
        val matches = imgRegex.findAll(activeRawHtml).toList()
        if (matches.isNotEmpty()) {
            var updated = activeRawHtml
            for (m in matches.take(8)) {
                val query = m.groupValues[2].trim()
                val dataUri = SparkImageServiceClient.resolveQueryToDataUri(query, context)
                val replacement = """${m.groupValues[1]}src="$dataUri" data-spark-img="$query"${m.groupValues[3]}"""
                updated = updated.replace(m.value, replacement)
            }
            preparedHtml = injectStrictCspIntoHtml(updated, isPreviewDark)
        }
    }

    fun applyCssOverrides(overrides: Map<String, String>, dark: Boolean) {
        val wv = webViewRef ?: return
        val sb = StringBuilder()
        sb.append("try{document.documentElement.setAttribute('data-theme',")
            .append(JSONObject.quote(if (dark) "dark" else "light"))
            .append(");")
        overrides.forEach { (k, v) ->
            sb.append("document.documentElement.style.setProperty(")
                .append(JSONObject.quote(k)).append(",")
                .append(JSONObject.quote(v)).append(");")
        }
        sb.append("}catch(e){}")
        wv.evaluateJavascript(sb.toString(), null)
    }

    fun pushOverride(updates: Map<String, String>) {
        val current = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
        val next = current + updates
        while (tokenOverrides.size > historyPointer + 1) {
            tokenOverrides.removeAt(tokenOverrides.lastIndex)
        }
        tokenOverrides.add(next)
        historyPointer = tokenOverrides.lastIndex
        applyCssOverrides(next, isPreviewDark)
        SparkOutputAnalytics.log("ui_customized", "id" to payload.id, "keys" to updates.keys.joinToString(","))
    }

    LaunchedEffect(isPreviewDark) {
        applyCssOverrides(tokenOverrides.getOrElse(historyPointer) { emptyMap() }, isPreviewDark)
    }

    val sheetBg = if (tokens.isDark) Color(0xFF101116) else Color(0xFFFFFFFF)
    val sheetSubBg = if (tokens.isDark) Color(0xFF1A1C24) else Color(0xFFF3F5F8)
    val sheetBorder = if (tokens.isDark) Color(0xFF282B36) else Color(0xFFE3E6ED)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)
    val glassBarBg = if (tokens.isDark) Color(0xD912141C) else Color(0xE6FFFFFF)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isPreviewDark) Color(0xFF090A0E) else Color(0xFFF5F6FA))
                .testTag("spark_artifact_fullscreen_viewer")
        ) {
            // Main Viewport Content (Edge-to-Edge Fullscreen / Phone Frame / Tablet / Code)
            if (showCodeView) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (tokens.isDark) Color(0xFF0C0D12) else Color(0xFFF8F9FC))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 64.dp, bottom = 74.dp, start = 14.dp, end = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(sheetBg)
                            .border(1.dp, sheetBorder, RoundedCornerShape(16.dp))
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Text(
                            text = activeRawHtml,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = primaryText
                        )
                    }
                }
            } else {
                when (viewportMode) {
                    ArtifactDeviceViewport.FULL -> {
                        SandboxedUiWebView(
                            html = preparedHtml,
                            isDark = isPreviewDark,
                            overrides = tokenOverrides.getOrElse(historyPointer) { emptyMap() },
                            onWebViewReady = { webViewRef = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    ArtifactDeviceViewport.PHONE -> {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(top = 60.dp, bottom = 72.dp, start = 16.dp, end = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val targetRatio = 390f / 844f
                            val w = minOf(maxWidth, maxHeight * targetRatio).coerceAtMost(390.dp)
                            val h = (w / targetRatio).coerceAtMost(maxHeight)
                            Box(
                                modifier = Modifier
                                    .width(w)
                                    .height(h)
                                    .clip(RoundedCornerShape(34.dp))
                                    .background(if (isPreviewDark) Color(0xFF090A0E) else Color.White)
                                    .border(2.dp, sheetBorder, RoundedCornerShape(34.dp))
                            ) {
                                SandboxedUiWebView(
                                    html = preparedHtml,
                                    isDark = isPreviewDark,
                                    overrides = tokenOverrides.getOrElse(historyPointer) { emptyMap() },
                                    onWebViewReady = { webViewRef = it },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    ArtifactDeviceViewport.TABLET -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(top = 60.dp, bottom = 72.dp, start = 18.dp, end = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isPreviewDark) Color(0xFF090A0E) else Color.White)
                                    .border(1.5.dp, sheetBorder, RoundedCornerShape(24.dp))
                            ) {
                                SandboxedUiWebView(
                                    html = preparedHtml,
                                    isDark = isPreviewDark,
                                    overrides = tokenOverrides.getOrElse(historyPointer) { emptyMap() },
                                    onWebViewReady = { webViewRef = it },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            // Subtle tap handle at top edge to reveal floating bar when auto-hidden
            if (!chromeVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(34.dp)
                        .clickable { chromePing += 1 },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.55f))
                            .border(0.5.dp, Color.Black.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                    )
                }
            }

            // Floating Translucent Top Bar (Auto-hides after 2.5s)
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    (if (tokens.isDark) Color.Black else Color.White).copy(alpha = 0.65f),
                                    Color.Transparent
                                )
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(glassBarBg)
                            .border(0.8.dp, sheetBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onDismiss()
                                }
                                .testTag("artifact_viewer_close_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Back to chat", tint = primaryText, modifier = Modifier.size(20.dp))
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { chromePing += 1 }
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = payload.title,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (showCodeView) "HTML Source" else "${viewportMode.label} · Sandboxed",
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Version pill switcher
                        Box {
                            val activeVer = versions.getOrNull(selectedVersionIdx)?.version ?: payload.version
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accentBlue.copy(alpha = 0.14f))
                                    .clickable {
                                        chromePing += 1
                                        showVersionsMenu = true
                                    }
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "v${activeVer + historyPointer}",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = accentBlue
                                )
                            }
                            DropdownMenu(expanded = showVersionsMenu, onDismissRequest = { showVersionsMenu = false }) {
                                versions.forEachIndexed { idx, v ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "v${v.version}${if (idx == selectedVersionIdx) " (active)" else ""}",
                                                fontFamily = InterFont,
                                                fontWeight = if (idx == selectedVersionIdx) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 13.sp
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Outlined.History, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            showVersionsMenu = false
                                            selectedVersionIdx = idx
                                            chromePing += 1
                                        }
                                    )
                                }
                            }
                        }

                        // Light / Dark live toggle (NO reload)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    isPreviewDark = !isPreviewDark
                                    chromePing += 1
                                }
                                .testTag("artifact_viewer_theme_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPreviewDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                contentDescription = "Toggle Light or Dark preview",
                                tint = primaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Customize live CSS tokens
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    chromePing += 1
                                    showCustomizeSheet = true
                                }
                                .testTag("artifact_viewer_customize_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Palette, contentDescription = "Customize UI", tint = accentBlue, modifier = Modifier.size(18.dp))
                        }

                        // Overflow menu
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        chromePing += 1
                                        showOverflowMenu = true
                                    }
                                    .testTag("artifact_viewer_more_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.MoreHoriz, contentDescription = "More artifact options", tint = primaryText, modifier = Modifier.size(19.dp))
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                if (allowCodeToggle) {
                                    DropdownMenuItem(
                                        text = { Text(if (showCodeView) "Show Live Preview" else "View HTML Code", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Code, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showCodeView = !showCodeView
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Device: Full screen${if (viewportMode == ArtifactDeviceViewport.FULL) " ✓" else ""}", fontFamily = InterFont, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Outlined.WebAsset, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showCodeView = false
                                        viewportMode = ArtifactDeviceViewport.FULL
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Device: Phone (390×844)${if (viewportMode == ArtifactDeviceViewport.PHONE) " ✓" else ""}", fontFamily = InterFont, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showCodeView = false
                                        viewportMode = ArtifactDeviceViewport.PHONE
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Device: Tablet${if (viewportMode == ArtifactDeviceViewport.TABLET) " ✓" else ""}", fontFamily = InterFont, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Outlined.TabletAndroid, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showCodeView = false
                                        viewportMode = ArtifactDeviceViewport.TABLET
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Save to Library", fontFamily = InterFont, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Outlined.BookmarkAdded, null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        SparkArtifactLibrary.upsertUiArtifact(context, payload.copy(html = activeRawHtml))
                                        onToast("Saved to Artifacts Library")
                                    }
                                )
                                if (allowCodeToggle) {
                                    DropdownMenuItem(
                                        text = { Text("Export .html", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            showOverflowMenu = false
                                            scope.launch {
                                                val r = SparkMediaExportUtil.saveTextFileToDownloads(
                                                    context = context,
                                                    content = activeRawHtml,
                                                    fileName = "${payload.title.lowercase().replace(' ', '_')}.html"
                                                )
                                                onToast(if (r.isSuccess) "Exported to Downloads/SparkAI" else "Export failed")
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copy HTML", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            showOverflowMenu = false
                                            SparkMediaExportUtil.copyPlainText(context, activeRawHtml, "UI HTML")
                                            onToast("Copied HTML")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share HTML", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            showOverflowMenu = false
                                            SparkMediaExportUtil.sharePlainText(context, activeRawHtml, "Share UI Artifact")
                                        }
                                    )
                                }
                            }
                        }
                    }
                    if (isApplyingRemoteEdit) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = accentBlue,
                            trackColor = accentBlue.copy(alpha = 0.2f)
                        )
                    }
                }
            }

            // Floating Bottom Pill: "Ask Spark to change…" (§6 A5)
            if (onSendStructuredReply != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(glassBarBg)
                            .border(1.dp, sheetBorder, RoundedCornerShape(999.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                chromePing += 1
                                showAskEditSheet = true
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("artifact_ask_spark_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isApplyingRemoteEdit) "Updating UI…" else "Ask Spark to change…",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = primaryText
                        )
                    }
                }
            }
        }
    }

    // Customize Tokens Sheet (Live CSS variables + Undo/Redo)
    if (showCustomizeSheet) {
        ModalBottomSheet(onDismissRequest = { showCustomizeSheet = false }, containerColor = sheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Customize UI", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(sheetSubBg)
                                .clickable(enabled = historyPointer > 0) {
                                    historyPointer -= 1
                                    applyCssOverrides(tokenOverrides[historyPointer], isPreviewDark)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Undo,
                                contentDescription = "Undo",
                                tint = if (historyPointer > 0) primaryText else secondaryText.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(sheetSubBg)
                                .clickable(enabled = historyPointer < tokenOverrides.lastIndex) {
                                    historyPointer += 1
                                    applyCssOverrides(tokenOverrides[historyPointer], isPreviewDark)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Redo,
                                contentDescription = "Redo",
                                tint = if (historyPointer < tokenOverrides.lastIndex) primaryText else secondaryText.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ARTIFACT_UI_PRESETS.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(sheetSubBg)
                                .border(1.dp, sheetBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    pushOverride(
                                        mapOf(
                                            "--accent" to preset.accent,
                                            "--primary" to preset.accent,
                                            "--bg" to preset.bg,
                                            "--surface" to preset.surface,
                                            "--text" to preset.text
                                        )
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(preset.name, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText)
                        }
                    }
                }

                Text("Corner Radius (${radiusPx.toInt()}px)", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(value = radiusPx, onValueChange = { radiusPx = it; pushOverride(mapOf("--radius" to "${it.toInt()}px")) }, valueRange = 4f..32f)

                Text("Glass Blur (${blurPx.toInt()}px)", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(value = blurPx, onValueChange = { blurPx = it; pushOverride(mapOf("--blur" to "${it.toInt()}px")) }, valueRange = 0f..28f)

                Text("Glass Opacity (${(glassOpacity * 100).toInt()}%)", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(value = glassOpacity, onValueChange = { glassOpacity = it; pushOverride(mapOf("--glass-opacity" to String.format(Locale.US, "%.2f", it))) }, valueRange = 0.25f..1.0f)

                Text("Font Scale (${String.format(Locale.US, "%.2fx", fontScale)})", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(value = fontScale, onValueChange = { fontScale = it; pushOverride(mapOf("--font-scale" to String.format(Locale.US, "%.2f", it))) }, valueRange = 0.85f..1.25f)
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // "Ask Spark to change…" Modal Sheet (§6 A5)
    if (showAskEditSheet && onSendStructuredReply != null) {
        ModalBottomSheet(onDismissRequest = { showAskEditSheet = false }, containerColor = sheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Ask Spark to change", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("More glass", "Darker", "Bigger text", "Add search bar").forEach { chip ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(sheetSubBg)
                                .border(0.75.dp, sheetBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    val tokSummary = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
                                        .entries.joinToString(",") { "${it.key}=${it.value}" }
                                    val (vis, wire) = SparkStructuredReplyCodec.buildUiEditReply(payload.id, chip, tokSummary)
                                    isApplyingRemoteEdit = true
                                    showAskEditSheet = false
                                    onSendStructuredReply(vis, wire)
                                }
                                .padding(horizontal = 13.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(chip, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = askEditDraft,
                        onValueChange = { askEditDraft = it },
                        textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = primaryText),
                        cursorBrush = SolidColor(accentBlue),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(sheetSubBg)
                                    .border(1.dp, sheetBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (askEditDraft.isEmpty()) {
                                    Text("Describe what to change…", fontFamily = InterFont, fontSize = 13.5.sp, color = secondaryText)
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (askEditDraft.isNotBlank()) accentBlue else sheetSubBg)
                            .clickable(enabled = askEditDraft.isNotBlank()) {
                                SparkHaptics.tick(context)
                                val tokSummary = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
                                    .entries.joinToString(",") { "${it.key}=${it.value}" }
                                val (vis, wire) = SparkStructuredReplyCodec.buildUiEditReply(payload.id, askEditDraft.trim(), tokSummary)
                                askEditDraft = ""
                                isApplyingRemoteEdit = true
                                showAskEditSheet = false
                                onSendStructuredReply(vis, wire)
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Send",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (askEditDraft.isNotBlank()) Color.White else secondaryText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

/**
 * §7 N2 — Artifacts Library Sheet.
 * Search, filter by type (All · UI · Chart · Roadmap · Gallery), rename, duplicate, delete,
 * and tap any item to re-open full-screen immediately.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkArtifactLibrarySheet(
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onSendStructuredReply: ((visible: String, wire: String) -> Unit)?,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    LaunchedEffect(Unit) { SparkArtifactLibrary.ensureLoaded(context) }

    val allRecords by SparkArtifactLibrary.artifacts.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf<SparkArtifactKind?>(null) }
    var renamingRecord by remember { mutableStateOf<SparkArtifactRecord?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var activeOpenedRecord by remember { mutableStateOf<SparkArtifactRecord?>(null) }

    val filtered = remember(allRecords, searchQuery, selectedKind) {
        val q = searchQuery.trim().lowercase()
        allRecords.filter { rec ->
            (selectedKind == null || rec.kind == selectedKind) &&
                (q.isEmpty() || rec.title.lowercase().contains(q) || rec.kind.label.lowercase().contains(q))
        }
    }

    val sheetBg = if (tokens.isDark) Color(0xFF0E0E12) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF17171E) else Color(0xFFF4F6FA)
    val borderColor = if (tokens.isDark) Color(0xFF262630) else Color(0xFFE4E7EE)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = sheetBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 640.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Artifacts Library (${allRecords.size})",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = primaryText
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(subBg)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close library", tint = primaryText, modifier = Modifier.size(18.dp))
                }
            }

            // Search box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(subBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = secondaryText, modifier = Modifier.size(18.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = primaryText),
                    cursorBrush = SolidColor(accentBlue),
                    singleLine = true,
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (searchQuery.isEmpty()) {
                                Text("Search UI, charts, roadmaps…", fontFamily = InterFont, fontSize = 13.5.sp, color = secondaryText)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val filterOptions: List<Pair<SparkArtifactKind?, String>> = listOf(
                    null to "All",
                    SparkArtifactKind.UI to "UI",
                    SparkArtifactKind.CHART to "Chart",
                    SparkArtifactKind.FILETREE to "Roadmap",
                    SparkArtifactKind.IMAGES to "Gallery"
                )
                filterOptions.forEach { (kind, label) ->
                    val sel = selectedKind == kind
                    Box(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) accentBlue else subBg)
                            .border(0.75.dp, if (sel) accentBlue else borderColor, RoundedCornerShape(999.dp))
                            .clickable { selectedKind = kind }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (sel) Color.White else primaryText
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (allRecords.isEmpty()) "Artifacts you create (UI previews, charts, roadmaps) will appear here."
                        else "No matching artifacts found.",
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        color = secondaryText
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { rec ->
                        var rowMenuExpanded by remember { mutableStateOf(false) }
                        val icon = when (rec.kind) {
                            SparkArtifactKind.UI -> Icons.Outlined.WebAsset
                            SparkArtifactKind.CHART -> Icons.Outlined.BarChart
                            SparkArtifactKind.FILETREE -> Icons.Outlined.AccountTree
                            SparkArtifactKind.IMAGES -> Icons.Outlined.Image
                            SparkArtifactKind.COMPARE -> Icons.Outlined.FolderCopy
                        }
                        val formattedDate = remember(rec.updatedAt) {
                            SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(Date(rec.updatedAt))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(subBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    activeOpenedRecord = rec
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accentBlue.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = rec.kind.label, tint = accentBlue, modifier = Modifier.size(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = rec.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${rec.kind.label} · v${rec.latestVersionNumber} · $formattedDate",
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable { rowMenuExpanded = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.MoreHoriz, contentDescription = "Artifact actions", tint = secondaryText, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = rowMenuExpanded, onDismissRequest = { rowMenuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Rename", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            rowMenuExpanded = false
                                            renameDraft = rec.title
                                            renamingRecord = rec
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Duplicate", fontFamily = InterFont, fontSize = 13.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            rowMenuExpanded = false
                                            SparkArtifactLibrary.duplicateArtifact(context, rec.id)
                                            onToast("Duplicated \"${rec.title}\"")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", fontFamily = InterFont, fontSize = 13.sp, color = Color(0xFFEF4444)) },
                                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp)) },
                                        onClick = {
                                            rowMenuExpanded = false
                                            SparkArtifactLibrary.deleteArtifact(context, rec.id)
                                            onToast("Deleted \"${rec.title}\"")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    // Rename dialog
    renamingRecord?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingRecord = null },
            title = { Text("Rename artifact", fontFamily = InterFont, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    SparkArtifactLibrary.renameArtifact(context, target.id, renameDraft)
                    renamingRecord = null
                    onToast("Renamed artifact")
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingRecord = null }) { Text("Cancel") }
            }
        )
    }

    // Re-open any saved artifact full-screen
    activeOpenedRecord?.let { rec ->
        val parsed = remember(rec.id, rec.payloadJson) {
            SparkBlockParser.parse(
                "<spark-block type=\"${rec.kind.wireName}\">${rec.payloadJson}</spark-block>",
                isStreaming = false
            ).filterIsInstance<SparkContentSegment.RenderedBlock>().firstOrNull()?.payload
        }
        when (parsed) {
            is SparkUiPreviewPayload -> {
                SparkUiFullscreenArtifactDialog(
                    payload = parsed,
                    onDismiss = { activeOpenedRecord = null },
                    onToast = onToast,
                    onSendStructuredReply = onSendStructuredReply
                )
            }

            is SparkChartPayload, is SparkFileTreePayload, is SparkImagesPayload -> {
                Dialog(
                    onDismissRequest = { activeOpenedRecord = null },
                    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(sheetBg)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(subBg)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rec.title,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(sheetBg)
                                    .clickable { activeOpenedRecord = null },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = primaryText, modifier = Modifier.size(18.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        ) {
                            when (parsed) {
                                is SparkChartPayload -> SparkChartBlock(
                                    payload = parsed,
                                    onToast = onToast,
                                    onSendStructuredReply = onSendStructuredReply
                                )

                                is SparkFileTreePayload -> SparkFileTreeBlock(
                                    payload = parsed,
                                    onToast = onToast
                                )

                                is SparkImagesPayload -> SparkImagesBlock(
                                    payload = parsed,
                                    onOpenUrl = onOpenUrl,
                                    onAskPrompt = { q -> onSendStructuredReply?.invoke(q, q) },
                                    onToast = onToast
                                )

                                else -> Unit
                            }
                        }
                    }
                }
            }

            else -> {
                activeOpenedRecord = null
                onToast("Could not open artifact")
            }
        }
    }
}
