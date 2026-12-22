package com.example.ui.screens.main.output

import android.graphics.Bitmap
import android.webkit.WebView
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.SparkArtifactLibrary
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.data.chat.output.SparkStructuredReplyCodec
import com.example.data.chat.output.SparkUiPreviewPayload
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class CssTokenVar(val name: String, val value: String, val isColor: Boolean)

private data class UiThemePreset(val name: String, val accent: String, val bg: String, val surface: String, val text: String)

private val UI_PRESETS = listOf(
    UiThemePreset("Ocean", "#007AFF", "#F5F8FF", "#FFFFFF", "#0F172A"),
    UiThemePreset("Sunset", "#F97316", "#FFF7ED", "#FFFFFF", "#1C1917"),
    UiThemePreset("Mono", "#111216", "#F7F7F8", "#FFFFFF", "#111216"),
    UiThemePreset("Neon", "#8B5CF6", "#09090F", "#161622", "#F8FAFC")
)

/**
 * Sandboxed Inline Interactive UI Preview Card.
 *
 * - Renders immediately in chat inside a phone-width container (`widthIn(max = 390.dp)`, ~460.dp viewport)
 *   as soon as `<spark-block type="ui">` closes.
 * - Uses [SparkWebViewPool] (max 2 pooled WebViews) and [SparkUiSnapshotCache] (max 4 static snapshots):
 *   when idle and a snapshot exists, displays a lightweight static [Image] and releases the WebView;
 *   tapping attaches the pooled interactive WebView.
 * - Strictly enforces `allowCodeToggle`: when `false` (`noCode` constraint), hides all HTML/CSS source
 *   tabs, buttons, and code copy/export affordances.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkLiveUiPreviewBlock(
    payload: SparkUiPreviewPayload,
    onToast: (String) -> Unit,
    onSendStructuredReply: ((visible: String, wire: String) -> Unit)? = null,
    isStreaming: Boolean = false,
    isUserTyping: Boolean = false,
    allowAutoOpen: Boolean = true,
    messageId: String = "",
    blockIndex: Int = 0,
    allowCodeToggle: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiStore = LocalSparkRichBlockUiStateStore.current
    val previewKey = remember(messageId, blockIndex, payload.id) {
        uiStore?.uiPreviewKey(messageId, blockIndex, payload.id) ?: "${messageId}_ui_${blockIndex}_${payload.id}"
    }
    val initialPersisted = remember(previewKey, tokens.isDark) {
        uiStore?.getUiPreviewState(previewKey, defaultDark = tokens.isDark)
            ?: SparkUiPreviewUiState(isDarkPreview = tokens.isDark)
    }

    var showFullscreen by remember(previewKey) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCodePanel by remember(previewKey) { mutableStateOf(initialPersisted.showCode && allowCodeToggle) }
    var showTokensPanel by remember(previewKey) { mutableStateOf(false) }
    var isPreviewDark by remember(previewKey) { mutableStateOf(initialPersisted.isPreviewDark) }
    var isInteractEnabled by remember(previewKey) { mutableStateOf(initialPersisted.isInteractEnabled) }
    var showCustomizeSheet by remember { mutableStateOf(false) }

    fun syncPersistedState() {
        uiStore?.updateUiPreviewState(previewKey) {
            it.copy(
                showCode = showCodePanel && allowCodeToggle,
                isDarkPreview = isPreviewDark,
                isInteractEnabled = isInteractEnabled
            )
        }
    }

    // Register artifact in local Artifact Library
    LaunchedEffect(payload.id, payload.html) {
        SparkOutputAnalytics.log("block_rendered", "type" to "ui", "version" to payload.version.toString())
        SparkArtifactLibrary.upsertUiArtifact(context, payload)
    }

    var preparedHtml by remember(payload.id, payload.html) {
        mutableStateOf(injectStrictCspIntoHtml(payload.html, isPreviewDark))
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val parsedCssTokens = remember(payload.html) { extractCssVariables(payload.html) }
    val tokenOverrides = remember(previewKey) { mutableStateListOf<Map<String, String>>(emptyMap()) }
    var historyPointer by remember(previewKey) { mutableIntStateOf(0) }
    var radiusPx by remember(previewKey) { mutableFloatStateOf(16f) }
    var blurPx by remember(previewKey) { mutableFloatStateOf(12f) }
    var glassOpacity by remember(previewKey) { mutableFloatStateOf(0.85f) }
    var fontScale by remember(previewKey) { mutableFloatStateOf(1.0f) }
    var askChangeDraft by remember(previewKey) { mutableStateOf("") }

    val snapshotKey = remember(previewKey, preparedHtml, isPreviewDark) {
        SparkUiSnapshotCache.snapshotKey(previewKey, preparedHtml.hashCode(), isPreviewDark)
    }
    var cachedSnapshot by remember(snapshotKey) { mutableStateOf<Bitmap?>(SparkUiSnapshotCache.get(snapshotKey)) }

    // Resolve any `<img data-spark-img="...">` placeholders safely into inline data URIs
    LaunchedEffect(payload.id, payload.html) {
        val imgRegex = Regex("""(<img\b[^>]*?)\bdata-spark-img\s*=\s*"([^"]+)"([^>]*>)""", RegexOption.IGNORE_CASE)
        val matches = imgRegex.findAll(payload.html).toList()
        if (matches.isNotEmpty()) {
            var updated = payload.html
            for (m in matches.take(6)) {
                val query = m.groupValues[2].trim()
                val dataUri = SparkImageServiceClient.resolveQueryToDataUri(query, context)
                val replacement = """${m.groupValues[1]}src="$dataUri" data-spark-img="$query"${m.groupValues[3]}"""
                updated = updated.replace(m.value, replacement)
            }
            preparedHtml = injectStrictCspIntoHtml(updated, isPreviewDark)
        }
    }

    fun applyCssOverridesToWebView(overrides: Map<String, String>, dark: Boolean) {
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
        isInteractEnabled = true
        syncPersistedState()
        applyCssOverridesToWebView(next, isPreviewDark)
        SparkOutputAnalytics.log("ui_customized", "id" to payload.id, "keys" to updates.keys.joinToString(","))
    }

    LaunchedEffect(isPreviewDark) {
        applyCssOverridesToWebView(tokenOverrides.getOrElse(historyPointer) { emptyMap() }, isPreviewDark)
    }

    val cardBg = if (tokens.isDark) Color(0xFF0F1016) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF171923) else Color(0xFFF3F5FA)
    val borderColor = if (tokens.isDark) Color(0xFF282B36) else Color(0xFFE3E6EE)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .testTag("spark_ui_preview_block_${payload.id}")
    ) {
        // Header: Title + Version + Dark/Light + Customize + Optional Show Code + Fullscreen + Overflow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(subBg)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = payload.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accentBlue.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "v${payload.version + historyPointer}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        color = accentBlue
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (historyPointer > 0) {
                    UiHeaderIconBtn(Icons.AutoMirrored.Outlined.Undo, "Undo style", secondaryText) {
                        historyPointer -= 1
                        applyCssOverridesToWebView(tokenOverrides[historyPointer], isPreviewDark)
                    }
                }
                if (historyPointer < tokenOverrides.lastIndex) {
                    UiHeaderIconBtn(Icons.AutoMirrored.Outlined.Redo, "Redo style", secondaryText) {
                        historyPointer += 1
                        applyCssOverridesToWebView(tokenOverrides[historyPointer], isPreviewDark)
                    }
                }
                UiHeaderIconBtn(
                    icon = if (isPreviewDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = "Toggle preview Light or Dark",
                    tint = primaryText
                ) {
                    SparkHaptics.tick(context)
                    isPreviewDark = !isPreviewDark
                    cachedSnapshot = SparkUiSnapshotCache.get(
                        SparkUiSnapshotCache.snapshotKey(previewKey, preparedHtml.hashCode(), isPreviewDark)
                    )
                    syncPersistedState()
                }
                UiHeaderIconBtn(Icons.Outlined.Palette, "Customize UI theme", accentBlue) {
                    SparkHaptics.tick(context)
                    showCustomizeSheet = true
                }
                if (allowCodeToggle) {
                    UiHeaderIconBtn(
                        icon = Icons.Outlined.Code,
                        contentDescription = if (showCodePanel) "Show preview" else "Show HTML code",
                        tint = if (showCodePanel) accentBlue else secondaryText
                    ) {
                        SparkHaptics.tick(context)
                        showCodePanel = !showCodePanel
                        showTokensPanel = false
                        syncPersistedState()
                    }
                }
                UiHeaderIconBtn(Icons.Outlined.OpenInFull, "Expand preview fullscreen", secondaryText) {
                    SparkHaptics.tick(context)
                    showFullscreen = true
                }
                if (allowCodeToggle) {
                    Box {
                        UiHeaderIconBtn(Icons.Outlined.MoreHoriz, "Export UI options", secondaryText) {
                            showOverflowMenu = true
                        }
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (showTokensPanel) "Show Preview" else "Design Tokens", fontFamily = InterFont, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.Palette, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showTokensPanel = !showTokensPanel
                                    showCodePanel = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy HTML", fontFamily = InterFont, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    SparkMediaExportUtil.copyPlainText(context, payload.html, "UI HTML")
                                    onToast("Copied standalone HTML")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Download .html", fontFamily = InterFont, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    scope.launch {
                                        val r = SparkMediaExportUtil.saveTextFileToDownloads(
                                            context = context,
                                            content = payload.html,
                                            fileName = "${payload.title.lowercase().replace(' ', '_')}.html"
                                        )
                                        onToast(if (r.isSuccess) "Saved HTML to Downloads/SparkAI" else "Download failed")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share HTML", fontFamily = InterFont, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    SparkMediaExportUtil.sharePlainText(context, payload.html, "Share HTML Mockup")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Save to Library", fontFamily = InterFont, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.BookmarkAdded, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    SparkArtifactLibrary.upsertUiArtifact(context, payload)
                                    onToast("Saved to Artifacts Library")
                                }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = borderColor, thickness = 0.75.dp)

        when {
            allowCodeToggle && showCodePanel -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 380.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                        .testTag("spark_ui_code_panel")
                ) {
                    Text(
                        text = payload.html,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = primaryText
                    )
                }
            }

            allowCodeToggle && showTokensPanel -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeOverrides = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
                    if (parsedCssTokens.isEmpty()) {
                        Text(
                            text = "No :root CSS variables detected. Tap the palette icon to apply quick presets.",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = secondaryText
                        )
                    } else {
                        parsedCssTokens.take(14).forEach { tok ->
                            val liveVal = activeOverrides[tok.name] ?: tok.value
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subBg)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(tok.name, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = primaryText)
                                Text(liveVal, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = accentBlue)
                            }
                        }
                    }
                }
            }

            else -> {
                // Centered phone-width inline interactive preview (max 390.dp, ~460.dp viewport)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 390.dp)
                            .height(460.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(if (isPreviewDark) Color(0xFF0A0A0D) else Color.White)
                            .border(1.5.dp, borderColor, RoundedCornerShape(28.dp))
                            .testTag("spark_ui_inline_phone_viewport")
                    ) {
                        val snap = cachedSnapshot
                        val shouldShowSnapshotOnly = !isInteractEnabled && snap != null && !snap.isRecycled

                        if (shouldShowSnapshotOnly && snap != null) {
                            Image(
                                bitmap = snap.asImageBitmap(),
                                contentDescription = "${payload.title} preview snapshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("spark_ui_snapshot_image")
                            )
                        } else {
                            SandboxedUiWebView(
                                html = preparedHtml,
                                isDark = isPreviewDark,
                                overrides = tokenOverrides.getOrElse(historyPointer) { emptyMap() },
                                onWebViewReady = { webViewRef = it },
                                snapshotKey = snapshotKey,
                                onSnapshotCaptured = { bmp ->
                                    cachedSnapshot = bmp
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (!isInteractEnabled) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        isInteractEnabled = true
                                        syncPersistedState()
                                    },
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(bottom = 14.dp)
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.78f))
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.TouchApp, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Tap to interact", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.White)
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .clickable {
                                        isInteractEnabled = false
                                        syncPersistedState()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("Lock scroll", fontFamily = InterFont, fontSize = 11.sp, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // Quick-edit pills & prompt input
        if (onSendStructuredReply != null) {
            HorizontalDivider(color = borderColor, thickness = 0.75.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Make cleaner", "More rounded", "Darker glass", "Add stats card").forEach { quickChip ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(subBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    val tokSummary = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
                                        .entries.joinToString(",") { "${it.key}=${it.value}" }
                                    val (vis, wire) = SparkStructuredReplyCodec.buildUiEditReply(payload.id, quickChip, tokSummary)
                                    onSendStructuredReply(vis, wire)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(quickChip, fontFamily = InterFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = primaryText)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = askChangeDraft,
                        onValueChange = { askChangeDraft = it },
                        textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.sp, color = primaryText),
                        cursorBrush = SolidColor(accentBlue),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subBg)
                                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                if (askChangeDraft.isEmpty()) {
                                    Text("Ask Spark to refine this UI…", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (askChangeDraft.isNotBlank()) accentBlue else subBg)
                            .clickable(enabled = askChangeDraft.isNotBlank()) {
                                val tokSummary = tokenOverrides.getOrElse(historyPointer) { emptyMap() }
                                    .entries.joinToString(",") { "${it.key}=${it.value}" }
                                val (vis, wire) = SparkStructuredReplyCodec.buildUiEditReply(payload.id, askChangeDraft, tokSummary)
                                askChangeDraft = ""
                                onSendStructuredReply(vis, wire)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Apply",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = if (askChangeDraft.isNotBlank()) Color.White else secondaryText
                        )
                    }
                }
            }
        }

        // Footer disclaimer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(subBg)
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = "${payload.note} · Sandboxed offline preview",
                fontFamily = InterFont,
                fontSize = 11.sp,
                color = secondaryText
            )
        }
    }

    // Live Customize Bottom Sheet
    if (showCustomizeSheet) {
        ModalBottomSheet(onDismissRequest = { showCustomizeSheet = false }, containerColor = cardBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Live Customize UI Tokens", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                Text("Color Presets", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UI_PRESETS.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(subBg)
                                .border(1.dp, borderColor, RoundedCornerShape(999.dp))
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
                Slider(
                    value = radiusPx,
                    onValueChange = {
                        radiusPx = it
                        pushOverride(mapOf("--radius" to "${it.toInt()}px"))
                    },
                    valueRange = 4f..32f
                )

                Text("Glass Blur (${blurPx.toInt()}px)", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(
                    value = blurPx,
                    onValueChange = {
                        blurPx = it
                        pushOverride(mapOf("--blur" to "${it.toInt()}px"))
                    },
                    valueRange = 0f..28f
                )

                Text("Glass Opacity (${(glassOpacity * 100).toInt()}%)", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(
                    value = glassOpacity,
                    onValueChange = {
                        glassOpacity = it
                        pushOverride(mapOf("--glass-opacity" to String.format("%.2f", it)))
                    },
                    valueRange = 0.25f..1.0f
                )

                Text("Font Scale (${String.format("%.2fx", fontScale)})", fontFamily = InterFont, fontSize = 12.5.sp, color = secondaryText)
                Slider(
                    value = fontScale,
                    onValueChange = {
                        fontScale = it
                        pushOverride(mapOf("--font-scale" to String.format("%.2f", it)))
                    },
                    valueRange = 0.85f..1.25f
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showFullscreen) {
        SparkUiFullscreenArtifactDialog(
            payload = payload,
            onDismiss = { showFullscreen = false },
            onToast = onToast,
            onSendStructuredReply = onSendStructuredReply,
            allowCodeToggle = allowCodeToggle
        )
    }
}

@Composable
private fun UiHeaderIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

private fun extractCssVariables(html: String): List<CssTokenVar> {
    val regex = Regex("""(--[a-zA-Z0-9_-]+)\s*:\s*([^;}\n]+)""")
    val seen = LinkedHashSet<String>()
    val out = mutableListOf<CssTokenVar>()
    regex.findAll(html).forEach { m ->
        val name = m.groupValues[1].trim()
        val value = m.groupValues[2].trim()
        if (seen.add(name)) {
            val isColor = value.startsWith("#") || value.startsWith("rgb") || value.startsWith("hsl")
            out.add(CssTokenVar(name, value, isColor))
        }
    }
    return out
}
