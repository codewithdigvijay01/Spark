package com.example.ui.screens.coding

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.vibe.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.UUID

private enum class PreviewSource(val title: String) { DEVICE("Device"), BEFORE("Before"), AFTER("Worker") }
private enum class Viewport(val title: String, val width: Int) { FIT("Fit", 0), PHONE("Phone", 390), TABLET("Tablet", 768), DESKTOP("Desktop", 1280) }

@Composable
internal fun StudioPreview(state: StudioWorkspace, actions: StudioActions) {
    if (FileLoading(state)) return
    val task = state.task
    val canWeb = "index.html" in state.repository.files
    val hasAfter = task?.hasPreview == true
    var fullscreen by remember { mutableStateOf(false) }
    var localConsent by remember(state.repository.sequence) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var source by remember(hasAfter) { mutableStateOf(if (hasAfter) PreviewSource.AFTER else PreviewSource.DEVICE) }
    var viewport by remember { mutableStateOf(Viewport.FIT) }
    val choices = buildList {
        if (canWeb) add(PreviewSource.DEVICE)
        if (task?.hasBefore == true) add(PreviewSource.BEFORE)
        if (hasAfter) add(PreviewSource.AFTER)
    }
    if (choices.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text("No rendered preview", color = ink.text, fontSize = 18.sp)
            HelpText("Open a web project with index.html or wait for a supported worker capture. Native Android screens require an Android rendering environment.")
            if ("app/build.gradle.kts" in state.repository.files || "app/build.gradle" in state.repository.files) {
                StudioButton("GitHub & APK builds") { state.sheet = StudioSheet.GITHUB }
            }
            if (state.taskId != null) StudioButton("Refresh files") { state.fileRefresh++ }
        }
        return
    }
    val selected = if (source in choices) source else choices.first()
    val content = @Composable {
        var menu by remember { mutableStateOf(false) }
        var web by remember { mutableStateOf<WebView?>(null) }
        var photo by remember(selected, refresh) { mutableStateOf<Bitmap?>(null) }
        var loadError by remember(selected, refresh) { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(selected, refresh) {
            if (selected == PreviewSource.DEVICE || task == null) return@LaunchedEffect
            try {
                photo = withContext(Dispatchers.IO) {
                    val bytes = state.client.studioBytes(state.uid, "tasks/${task.id}/preview?version=${selected.name.lowercase()}")
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
                loadError = photo == null
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { loadError = true }
        }
        Column(Modifier.fillMaxSize().background(ink.iosBackground).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    StudioPill(if (selected == PreviewSource.DEVICE) viewport.title else selected.title, chevron = true) { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = ink.paper) {
                        if (canWeb) Viewport.entries.forEach { size ->
                            DropdownMenuItem(text = { Text(size.title, color = ink.text) },
                                onClick = { viewport = size; source = PreviewSource.DEVICE; menu = false })
                        }
                        choices.filterNot { it == PreviewSource.DEVICE }.forEach { version ->
                            DropdownMenuItem(text = { Text(version.title + " capture", color = ink.text) },
                                onClick = { source = version; menu = false })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { refresh++; if (state.taskId != null) state.fileRefresh++ }) {
                    Icon(Icons.Outlined.Refresh, "Refresh preview", tint = ink.text)
                }
                val captureEnabled = photo != null || (web != null && selected == PreviewSource.DEVICE)
                IconButton(enabled = captureEnabled, onClick = {
                    scope.launch {
                        val captured = photo ?: web?.let { captureSafeWebViewBitmap(it) }
                        if (captured != null) actions.capture(captured) else state.message = "Capture unavailable."
                    }
                }) { Icon(Icons.Outlined.PhotoCamera, "Save screenshot", tint = if (captureEnabled) ink.text else ink.tertiary) }
                IconButton(onClick = { fullscreen = !fullscreen }) {
                    Icon(if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        if (fullscreen) "Exit fullscreen" else "Open fullscreen", tint = ink.text)
                }
            }
            if (!fullscreen) {
                val review = task?.reports?.lastOrNull { it.optString("phase") == "final" }
                val text = review?.optionalText("visualSummary").orEmpty()
                HelpText(text.ifBlank {
                    if (hasAfter) "Worker capture available. Visual acceptance has not been confirmed."
                    else "Local preview · External network requests blocked"
                })
            }
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(ink.paper),
                contentAlignment = Alignment.Center) {
                when {
                    selected != PreviewSource.DEVICE -> {
                        val image = photo
                        if (image != null) Image(image.asImageBitmap(), "Worker screenshot", Modifier.fillMaxSize())
                        else if (loadError) HelpText("Could not load the worker screenshot.")
                        else CircularProgressIndicator(color = ink.text)
                    }
                    !localConsent -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        HelpText("This runs the project’s JavaScript in a restricted WebView. Open only files you trust. External packages and network requests are blocked.")
                        StudioButton("Open local preview") { localConsent = true }
                    }
                    else -> key(refresh, state.repository.sequence) {
                        StudioWebView(state, viewport) { web = it }
                    }
                }
            }
        }
    }
    if (fullscreen) {
        Dialog(onDismissRequest = { fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) { content() }
        }
    } else content()
}

@Composable
private fun StudioWebView(state: StudioWorkspace, viewport: Viewport, onView: (WebView?) -> Unit) {
    val files = state.repository.files
    val context = state.context
    val origin = remember { "https://${UUID.randomUUID()}.invalid/" }
    val project = state.selectedProject
    var problem by remember { mutableStateOf(false) }
    val bundle by produceState<VibePreviewBundle?>(null, files) {
        value = withContext(Dispatchers.Default) {
            runCatching { VibeLocalBundler.bundleProject(context, project, files, isOnline = false) }.getOrNull()
        }
        if (value == null) problem = true
    }
    val data = bundle
    if (data == null) {
        if (problem) HelpText("Unable to prepare the local preview.")
        else CircularProgressIndicator(color = ink.text)
        return
    }
    val browser = rememberPooledVibeWebView(isolated = true) { entry ->
        state.console = (state.console + entry.copy(message = entry.message.take(2500))).takeLast(400)
    }
    DisposableEffect(browser) { onDispose { onView(null) } }
    AndroidView(factory = {
        browser.apply {
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    !request.url.toString().startsWith(origin)
                override fun onPageFinished(view: WebView, url: String?) {
                    if (url?.startsWith(origin) == true) onView(view)
                }
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val url = request.url.toString()
                    fun denied() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                    if (request.method != "GET" || !url.startsWith(origin)) return denied()
                    val path = request.url.path.orEmpty().removePrefix("/").ifBlank { "index.html" }
                    if (path.contains("..") || path.contains('\\')) return denied()
                    val response = VibeTieredSandbox.interceptRequest(context, project,
                        "${VibeSandboxOrigin.BASE_ORIGIN}/p/$project/$path", data) ?: return denied()
                    response.responseHeaders = mapOf("Cache-Control" to "no-store", "Referrer-Policy" to "no-referrer",
                        "Content-Security-Policy" to "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'none'; object-src 'none'; form-action 'none'; frame-src 'none'; base-uri 'none'; worker-src 'none'")
                    return response
                }
            }
            loadUrl(origin + "index.html")
        }
    }, modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
        val width = constraints.maxWidth.coerceAtLeast(1)
        val height = constraints.maxHeight.coerceAtLeast(1)
        val target = if (viewport.width == 0) width else viewport.width.dp.roundToPx().coerceAtMost(5000)
        val scale = (width.toFloat() / target).coerceAtMost(1f)
        val targetH = (height / scale).toInt().coerceIn(1, 7000)
        val placeable = measurable.measure(Constraints.fixed(target, targetH))
        layout(width, height) {
            placeable.placeWithLayer((width - target) / 2, (height - targetH) / 2) { scaleX = scale; scaleY = scale }
        }
    })
}
