package com.example.ui.screens.coding

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.vibe.VibeBuildAgent
import com.example.data.vibe.VibeConsoleEntry
import com.example.data.vibe.VibeConsoleLevel
import com.example.data.vibe.VibePreviewBundle
import com.example.data.vibe.VibeTieredSandbox
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkDesignTokens2
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class VibePreviewViewport(val label: String) {
    MOBILE("Mobile"),
    TABLET("Tablet"),
    FULL("Full")
}

enum class VibeConsoleFilter(val label: String) {
    ALL("All"),
    ERRORS("Errors"),
    LOGS("Logs")
}

/**
 * Single pooled sandboxed WebView holder for the Build workspace.
 * - Reused across tab switches & reloads (never re-allocated per recomposition)
 * - Cleans up JS interfaces, history, views, and calls WebView.destroy() on dispose
 * - Serves multi-file HTML/CSS/TSX/Pyodide on a local virtual origin via shouldInterceptRequest
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun rememberPooledVibeWebView(
    isolated: Boolean = false,
    onConsole: (VibeConsoleEntry) -> Unit
): WebView {
    val context = LocalContext.current
    val webView = remember(context, isolated) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = !isolated
            settings.databaseEnabled = !isolated
            if (isolated) {
                settings.blockNetworkLoads = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportMultipleWindows(false)
                settings.setGeolocationEnabled(false)
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.mediaPlaybackRequiresUserGesture = true
                settings.allowFileAccessFromFileURLs = false
                settings.allowUniversalAccessFromFileURLs = false
            }
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = if (isolated) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                    if (cm != null) {
                        val level = when (cm.messageLevel()) {
                            ConsoleMessage.MessageLevel.ERROR -> VibeConsoleLevel.ERROR
                            ConsoleMessage.MessageLevel.WARNING -> VibeConsoleLevel.WARN
                            else -> VibeConsoleLevel.LOG
                        }
                        onConsole(
                            VibeConsoleEntry(
                                level = level,
                                message = cm.message().orEmpty(),
                                source = cm.sourceId().orEmpty(),
                                line = cm.lineNumber()
                            )
                        )
                    }
                    return true
                }
            }
            if (!isolated) addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onConsole(level: String, message: String, source: String, line: Int) {
                        val mapped = when (level.uppercase()) {
                            "ERROR" -> VibeConsoleLevel.ERROR
                            "WARN" -> VibeConsoleLevel.WARN
                            "INFO" -> VibeConsoleLevel.INFO
                            else -> VibeConsoleLevel.LOG
                        }
                        onConsole(
                            VibeConsoleEntry(
                                level = mapped,
                                message = message,
                                source = source,
                                line = line
                            )
                        )
                    }

                    @JavascriptInterface
                    fun onPreviewReady(childCount: Int, textLen: Int) {
                        if (childCount == 0 && textLen == 0) {
                            onConsole(
                                VibeConsoleEntry(
                                    level = VibeConsoleLevel.WARN,
                                    message = "Preview rendered empty root container.",
                                    source = "index.html",
                                    line = 1
                                )
                            )
                        }
                    }
                },
                "SparkSandboxBridge"
            )
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeJavascriptInterface("SparkSandboxBridge")
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    return webView
}

suspend fun captureSafeWebViewBitmap(webView: WebView): Bitmap? = withContext(Dispatchers.Main) {
    runCatching {
        val rawW = webView.width.takeIf { it > 0 } ?: return@withContext null
        val rawH = webView.height.takeIf { it > 0 } ?: return@withContext null
        val scale = minOf(1440f / rawW, 2160f / rawH, 1f)
        val targetW = (rawW * scale).toInt().coerceAtLeast(1)
        val targetH = (rawH * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        webView.draw(canvas)
        bmp
    }.getOrNull()
}

@Composable
fun VibeLivePreviewPane(
    bundle: VibePreviewBundle?,
    reloadNonce: Int,
    consoleEntries: List<VibeConsoleEntry>,
    tokens: SparkTokens,
    onReload: () -> Unit,
    onClearConsole: () -> Unit,
    onFixWithSpark: (String) -> Unit,
    modifier: Modifier = Modifier,
    isFullscreenModal: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val isDark = tokens.isDark
    val surfaceColor = SparkDesignTokens2.elevated(isDark)
    val subtleColor = SparkDesignTokens2.subtle(isDark)
    val borderColor = SparkDesignTokens2.border(isDark)
    val accentColor = accent.fillColor(isDark)

    var viewport by remember { mutableStateOf(VibePreviewViewport.MOBILE) }
    var showConsole by remember { mutableStateOf(false) }
    var consoleFilter by remember { mutableStateOf(VibeConsoleFilter.ALL) }
    var localReloadCounter by remember { mutableStateOf(0) }
    var lastLoadedKey by remember { mutableStateOf("") }

    val pooledWebView = rememberPooledVibeWebView { entry ->
        VibeBuildAgent.pushConsoleEntry(entry)
    }

    LaunchedEffect(pooledWebView) {
        VibeBuildAgent.attachPreviewBridge(
            consoleProvider = { VibeBuildAgent.state.value.consoleEntries },
            screenshotProvider = { captureSafeWebViewBitmap(pooledWebView) }
        )
    }

    val errorEntries = remember(consoleEntries) {
        consoleEntries.filter { it.level == VibeConsoleLevel.ERROR }
    }
    val filteredConsole = remember(consoleEntries, consoleFilter) {
        when (consoleFilter) {
            VibeConsoleFilter.ALL -> consoleEntries
            VibeConsoleFilter.ERRORS -> consoleEntries.filter { it.level == VibeConsoleLevel.ERROR }
            VibeConsoleFilter.LOGS -> consoleEntries.filter { it.level != VibeConsoleLevel.ERROR }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Preview Toolbar (Mobile / Tablet / Full, Reload, Console, Fullscreen)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(surfaceColor)
                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { viewport = VibePreviewViewport.MOBILE },
                    modifier = Modifier.testTag("vibe_viewport_mobile")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhoneAndroid,
                        contentDescription = "Mobile viewport",
                        tint = if (viewport == VibePreviewViewport.MOBILE) accentColor else tokens.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { viewport = VibePreviewViewport.TABLET },
                    modifier = Modifier.testTag("vibe_viewport_tablet")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TabletAndroid,
                        contentDescription = "Tablet viewport",
                        tint = if (viewport == VibePreviewViewport.TABLET) accentColor else tokens.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = bundle?.engineUsed ?: "Local Sandbox",
                    style = typo.uiSecondary.copy(fontSize = 11.5.sp),
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showConsole = !showConsole },
                    modifier = Modifier.testTag("vibe_console_toggle_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = "Toggle console",
                            tint = if (errorEntries.isNotEmpty()) Color(0xFFEF4444) else if (showConsole) accentColor else tokens.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        if (errorEntries.isNotEmpty()) {
                            Text(
                                text = " ${errorEntries.size}",
                                style = typo.uiLabel.copy(fontSize = 11.sp),
                                color = Color(0xFFEF4444)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        localReloadCounter++
                        lastLoadedKey = ""
                        onReload()
                    },
                    modifier = Modifier.testTag("vibe_preview_reload_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Reload preview",
                        tint = tokens.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (onToggleFullscreen != null) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.testTag("vibe_preview_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreenModal) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                            contentDescription = if (isFullscreenModal) "Exit fullscreen" else "Fullscreen preview",
                            tint = tokens.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Error Banner with 1-tap "Fix with Spark"
        AnimatedVisibility(
            visible = errorEntries.isNotEmpty() || (bundle?.staticErrors?.isNotEmpty() == true),
            enter = fadeIn(SparkChatMotion.entranceSpec(SparkChatMotion.POPUP_ENTER_MS)),
            exit = fadeOut(SparkChatMotion.microSpec(SparkChatMotion.POPUP_EXIT_MS))
        ) {
            val firstError = errorEntries.firstOrNull()?.message
                ?: bundle?.staticErrors?.firstOrNull()
                ?: "Runtime error detected"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEF4444).copy(alpha = 0.12f))
                    .border(0.75.dp, Color(0xFFEF4444).copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = firstError,
                    style = typo.uiSecondary.copy(fontSize = 12.sp),
                    color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFEF4444))
                        .clickable { onFixWithSpark(firstError) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("vibe_fix_with_spark_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text("Fix with Spark", style = typo.uiLabel.copy(fontSize = 11.5.sp), color = Color.White)
                }
            }
        }

        // Sandboxed WebView container
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val viewportFraction = when (viewport) {
                VibePreviewViewport.MOBILE -> 0.88f
                VibePreviewViewport.TABLET -> 0.96f
                VibePreviewViewport.FULL -> 1.0f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(viewportFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(surfaceColor)
                    .border(0.8.dp, borderColor, RoundedCornerShape(16.dp))
            ) {
                if (bundle == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Describe an app in Build to see a live preview.",
                            style = typo.uiSecondary,
                            color = tokens.secondary
                        )
                    }
                } else {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("vibe_preview_webview"),
                        factory = { pooledWebView },
                        update = { wv ->
                            wv.webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val url = request?.url?.toString().orEmpty()
                                    return VibeTieredSandbox.interceptRequest(
                                        context = context,
                                        projectId = bundle.projectId,
                                        url = url,
                                        bundle = bundle
                                    )
                                }
                            }
                            val loadKey = "${bundle.projectId}_${bundle.originUrl}_${reloadNonce}_$localReloadCounter"
                            if (lastLoadedKey != loadKey) {
                                lastLoadedKey = loadKey
                                wv.loadUrl(bundle.originUrl)
                            }
                        }
                    )
                }
            }
        }

        // Collapsible Console Drawer
        if (showConsole) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Color(0xFF0A0C10) else Color(0xFF141820))
                    .border(0.8.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(10.dp)
                    .testTag("vibe_console_panel"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VibeConsoleFilter.entries.forEach { f ->
                            val selected = consoleFilter == f
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Color(0xFF2563EB) else Color(0xFF1F2430))
                                    .clickable { consoleFilter = f }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = f.label,
                                    style = typo.uiLabel.copy(fontSize = 11.sp),
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Text(
                        text = "Clear",
                        style = typo.uiLabel.copy(fontSize = 11.5.sp),
                        color = Color(0xFF93C5FD),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onClearConsole)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filteredConsole.isEmpty()) {
                        item {
                            Text(
                                text = "Console: 0 messages",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                color = Color(0xFF9CA3AF)
                            )
                        }
                    } else {
                        items(filteredConsole, key = { it.id }) { item ->
                            val c = when (item.level) {
                                VibeConsoleLevel.ERROR -> Color(0xFFFCA5A5)
                                VibeConsoleLevel.WARN -> Color(0xFFFCD34D)
                                VibeConsoleLevel.INFO -> Color(0xFF93C5FD)
                                VibeConsoleLevel.LOG -> Color(0xFFE5E7EB)
                            }
                            Text(
                                text = "[${item.level.name}] ${item.message}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                color = c
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VibePreviewFullscreenDialog(
    bundle: VibePreviewBundle?,
    reloadNonce: Int,
    consoleEntries: List<VibeConsoleEntry>,
    tokens: SparkTokens,
    onReload: () -> Unit,
    onClearConsole: () -> Unit,
    onFixWithSpark: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val bg = SparkDesignTokens2.canvas(tokens.isDark)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Preview",
                    style = LocalSparkTypography.current.subHeading.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.text
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close preview", tint = tokens.text)
                }
            }
            HorizontalDivider(thickness = 0.6.dp, color = SparkDesignTokens2.border(tokens.isDark))
            Spacer(modifier = Modifier.height(8.dp))
            VibeLivePreviewPane(
                bundle = bundle,
                reloadNonce = reloadNonce,
                consoleEntries = consoleEntries,
                tokens = tokens,
                onReload = onReload,
                onClearConsole = onClearConsole,
                onFixWithSpark = { err ->
                    onDismiss()
                    onFixWithSpark(err)
                },
                isFullscreenModal = true,
                onToggleFullscreen = onDismiss,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
