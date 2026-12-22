package com.example.ui.screens.builder

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LockPerson
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.builder.BuildStepState
import com.example.data.builder.BuilderConfig
import com.example.data.builder.PreviewIssueKind
import com.example.data.builder.PreviewIssueSeverity
import com.example.data.builder.RunTaskUiState
import com.example.data.builder.isDeviceOnline
import com.example.ui.components.SparkBuilderMark
import com.example.ui.components.SparkPremiumIcon
import com.example.ui.components.SparkPremiumIconType
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlinx.coroutines.delay

private const val MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SparkPreviewScreen(
    viewModel: BuilderViewModel,
    isPreviewPageActive: Boolean,
    onNavigateToBuilderPage: () -> Unit,
    onNavigateToFilesPage: () -> Unit,
    onAskSparkToExplainError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val view = LocalView.current
    val reduceMotion = rememberIsReduceMotion()

    val currentProject by viewModel.currentProject.collectAsState()
    val previewState by viewModel.previewState.collectAsState()
    val activeRunState by viewModel.activeRunState.collectAsState()
    val dockPositionPref by viewModel.dockPositionPref.collectAsState()
    val isDesktopSite by viewModel.isDesktopSite.collectAsState()
    val isImmersiveMode by viewModel.isImmersiveMode.collectAsState()
    val isRotateUnlocked by viewModel.isRotateUnlocked.collectAsState()
    val isTapToEditActive by viewModel.isTapToEditActive.collectAsState()
    val pickedDomElement by viewModel.pickedDomElement.collectAsState()
    val previewIssues by viewModel.previewIssues.collectAsState()
    val consoleEntries by viewModel.consoleEntries.collectAsState()
    val networkEntries by viewModel.networkEntries.collectAsState()
    val healthReport by viewModel.healthReport.collectAsState()
    val isErrorBannerDismissed by viewModel.isErrorBannerDismissed.collectAsState()
    val sslErrorMessage by viewModel.sslErrorMessage.collectAsState()
    val isFixingInProgress by viewModel.isFixingInProgress.collectAsState()
    val activeFixProgressState by viewModel.activeFixProgressState.collectAsState()
    val unfixableIssueCardState by viewModel.unfixableIssueCardState.collectAsState()
    val fixedToastWithUndo by viewModel.fixedToastWithUndo.collectAsState()
    val publishResult by viewModel.publishResult.collectAsState()
    val isPublishing by viewModel.isPublishing.collectAsState()
    val sessionHistory by viewModel.sessionHistory.collectAsState()
    val isTimeTravelScrubberOpen by viewModel.isTimeTravelScrubberOpen.collectAsState()
    val scrubbedVersionIndex by viewModel.scrubbedVersionIndex.collectAsState()
    val isViewingHistoricalVersion by viewModel.isViewingHistoricalVersion.collectAsState()
    val historicalPreviewHtml by viewModel.historicalPreviewHtml.collectAsState()
    val selectedHistoricalEntry by viewModel.selectedHistoricalEntry.collectAsState()
    val allFileContents by viewModel.allFileContents.collectAsState()

    var isDockExpanded by remember { mutableStateOf(false) }
    var isDockHiddenByScroll by remember { mutableStateOf(false) }
    var showConsoleDrawer by remember { mutableStateOf(false) }
    var consoleDrawerInitialTab by remember { mutableStateOf(ConsoleDrawerTab.CONSOLE) }
    var showPublishSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showVersionCompareSheet by remember { mutableStateOf(false) }

    // WebView reference, scroll restoration, hot-update snapshot crossfade, and render crash recovery
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewInstanceKey by remember { mutableIntStateOf(0) }
    var lastScrollY by remember { mutableIntStateOf(0) }
    var lastLoadedReloadToken by remember { mutableIntStateOf(-1) }
    var snapshotOverlayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSnapshotVisible by remember { mutableStateOf(false) }
    var showUpdatedToast by remember { mutableStateOf(false) }
    var isOfflineNow by remember { mutableStateOf(!isDeviceOnline(context)) }

    // Load bundled preview-agent.js from assets once
    val previewAgentScript = remember(context) {
        runCatching {
            context.assets.open("preview-agent.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    // Register downscaled JPEG (<800px) screenshot provider for Blank / Overflow Fix runs (PART F)
    DisposableEffect(webViewRef) {
        viewModel.registerWebViewScreenshotProvider {
            val wv = webViewRef ?: return@registerWebViewScreenshotProvider null
            captureWebViewDownscaledBase64(wv, maxDimensionPx = 760)
        }
        onDispose {
            viewModel.registerWebViewScreenshotProvider(null)
        }
    }

    // PART A: Immersive switch hides the system bars (sticky) so the site uses every pixel;
    // restores system bars when turned off or when leaving the Preview page.
    DisposableEffect(isPreviewPageActive, isImmersiveMode, view) {
        val window = (view.context as? Activity)?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        if (controller != null) {
            if (isPreviewPageActive && isImmersiveMode) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
        onDispose {
            if (controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // PART A: "Rotate" unlocks landscape for this page only and restores orientation when leaving
    DisposableEffect(isPreviewPageActive, isRotateUnlocked) {
        val activity = view.context as? Activity
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (activity != null) {
            if (isPreviewPageActive && isRotateUnlocked) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = originalOrientation
            }
        }
    }

    // Sync Tap-to-Edit mode into preview-agent.js inside the live WebView
    LaunchedEffect(isTapToEditActive, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val jsBool = if (isTapToEditActive) "true" else "false"
        wv.evaluateJavascript(
            "if (window.__sparkSetEditMode) { window.__sparkSetEditMode($jsBool); }",
            null
        )
    }

    // Auto-hide "Updated" toast after hot-update crossfade
    LaunchedEffect(showUpdatedToast) {
        if (showUpdatedToast) {
            delay(2000L)
            showUpdatedToast = false
        }
    }

    // PART A: System back on Preview page closes open sheets/dock/edit mode first, then returns to Builder page
    BackHandler(enabled = isPreviewPageActive) {
        when {
            showVersionCompareSheet -> showVersionCompareSheet = false
            showConsoleDrawer -> showConsoleDrawer = false
            showPublishSheet -> showPublishSheet = false
            showHistorySheet -> showHistorySheet = false
            isTimeTravelScrubberOpen -> viewModel.closeTimeTravelScrubber()
            isDockExpanded -> isDockExpanded = false
            isTapToEditActive -> viewModel.setTapToEditActive(false)
            else -> onNavigateToBuilderPage()
        }
    }

    // Compute Spark Dock status ring state (PART B)
    val errorIssues = remember(previewIssues) {
        previewIssues.filter { it.severity == PreviewIssueSeverity.ERROR }
    }
    val warningIssues = remember(previewIssues) {
        previewIssues.filter { it.severity == PreviewIssueSeverity.WARNING }
    }
    val totalErrorBadgeCount = remember(errorIssues) {
        errorIssues.sumOf { it.count }.coerceAtLeast(errorIssues.size)
    }
    val totalWarningCount = remember(warningIssues) {
        warningIssues.sumOf { it.count }.coerceAtLeast(warningIssues.size)
    }

    val dockRingState = when {
        isFixingInProgress -> SparkDockStatusRingState.FIXING_PURPLE_SPINNING
        previewState is PreviewUiState.Building || (activeRunState?.isRunning == true) ->
            SparkDockStatusRingState.BUILDING_BLUE_PULSING
        totalErrorBadgeCount > 0 || previewState is PreviewUiState.Error || sslErrorMessage != null ->
            SparkDockStatusRingState.ERRORS_RED
        totalWarningCount > 0 ->
            SparkDockStatusRingState.WARNINGS_AMBER
        else ->
            SparkDockStatusRingState.HEALTHY_GREEN
    }

    // Snapshot overlay alpha for hot-update crossfade (PART C)
    val snapshotAlpha by animateFloatAsState(
        targetValue = if (isSnapshotVisible && snapshotOverlayBitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 280, easing = FastOutSlowInEasing),
        finishedListener = { finalVal ->
            if (finalVal == 0f) {
                snapshotOverlayBitmap = null
            }
        },
        label = "hot_update_snapshot_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BuilderBg)
            .then(
                if (isImmersiveMode) {
                    Modifier
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.systemBars)
                }
            )
            .testTag("builder_preview_page")
    ) {
        when {
            // PART J: Offline full-screen state card
            isOfflineNow && previewState !is PreviewUiState.Ready -> {
                SparkPreviewOfflineStateCard(
                    onRetryClick = {
                        isOfflineNow = !isDeviceOnline(context)
                        if (!isOfflineNow) {
                            viewModel.reloadPreview()
                        }
                    },
                    onOpenBuilderClick = onNavigateToBuilderPage
                )
            }

            // PART C: SSL error full-screen card (cancelled load)
            sslErrorMessage != null -> {
                SparkPreviewSslErrorStateCard(
                    message = sslErrorMessage.orEmpty(),
                    onFixWithSpark = {
                        viewModel.triggerManualFixAll(context)
                    },
                    onOpenBuilder = onNavigateToBuilderPage
                )
            }

            // PART J: Empty state full-screen card
            previewState is PreviewUiState.Empty -> {
                SparkPreviewEmptyStateCard(
                    onOpenBuilderClick = onNavigateToBuilderPage
                )
            }

            // PART C & PART J: Building with no previewUrl -> full-screen wireframe "blueprint"
            // whose blocks (Navbar, Hero, Features, Pricing, Footer) pop in as plan tasks complete.
            previewState is PreviewUiState.Building -> {
                SparkPreviewWireframeBlueprint(
                    tasks = activeRunState?.tasks.orEmpty(),
                    headerStatus = activeRunState?.headerTitle ?: "Building website…",
                    onOpenBuilderClick = onNavigateToBuilderPage
                )
            }

            // PART J: Build Error full-screen card
            previewState is PreviewUiState.Error -> {
                val errState = previewState as PreviewUiState.Error
                SparkPreviewBuildErrorStateCard(
                    errorLog = errState.log,
                    onFixWithSpark = {
                        viewModel.triggerManualFixAll(context)
                    },
                    onOpenConsole = {
                        consoleDrawerInitialTab = ConsoleDrawerTab.CONSOLE
                        showConsoleDrawer = true
                    },
                    onOpenBuilder = onNavigateToBuilderPage
                )
            }

            // PART A, C, D: Full-screen WebView with zero device frame, hot-update snapshot crossfade,
            // and __sparkBridge instrumentation
            previewState is PreviewUiState.Ready -> {
                val readyState = previewState as PreviewUiState.Ready

                // Key by webViewInstanceKey so onRenderProcessGone cleanly recreates the WebView
                androidx.compose.runtime.key(webViewInstanceKey) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    @Suppress("DEPRECATION")
                                    allowFileAccessFromFileURLs = false
                                    @Suppress("DEPRECATION")
                                    allowUniversalAccessFromFileURLs = false
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        safeBrowsingEnabled = true
                                    }
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    userAgentString = if (isDesktopSite) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                                }

                                // PART D: Register WebViewCompat.addWebMessageListener("__sparkBridge")
                                // restricted strictly to the preview origin. NEVER use addJavascriptInterface.
                                val allowedOrigins = setOf("https://${BuilderConfig.PREVIEW_HOST}")
                                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                    runCatching {
                                        WebViewCompat.addWebMessageListener(
                                            this,
                                            "__sparkBridge",
                                            allowedOrigins
                                        ) { _, message, _, _, _ ->
                                            val data = message.data
                                            if (!data.isNullOrBlank()) {
                                                viewModel.onBridgeMessageReceived(
                                                    rawJson = data,
                                                    onScrollDelta = { dy, scrollY ->
                                                        lastScrollY = scrollY
                                                        if (dy > 10 && scrollY > 40) {
                                                            isDockHiddenByScroll = true
                                                        } else if (dy < -8 || scrollY <= 12) {
                                                            isDockHiddenByScroll = false
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                // PART D: Inject assets/preview-agent.js with WebViewCompat.addDocumentStartJavaScript
                                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                                    previewAgentScript.isNotBlank()
                                ) {
                                    runCatching {
                                        WebViewCompat.addDocumentStartJavaScript(
                                            this,
                                            previewAgentScript,
                                            allowedOrigins
                                        )
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        val msg = consoleMessage?.message() ?: return false
                                        // Fallback bridge channel if WebMessageListener isn't active on older WebView APK
                                        if (msg.startsWith("__SPARK_BRIDGE__:")) {
                                            val payload = msg.removePrefix("__SPARK_BRIDGE__:")
                                            viewModel.onBridgeMessageReceived(
                                                rawJson = payload,
                                                onScrollDelta = { dy, scrollY ->
                                                    lastScrollY = scrollY
                                                    if (dy > 10 && scrollY > 40) {
                                                        isDockHiddenByScroll = true
                                                    } else if (dy < -8 || scrollY <= 12) {
                                                        isDockHiddenByScroll = false
                                                    }
                                                }
                                            )
                                            return true
                                        }
                                        return super.onConsoleMessage(consoleMessage)
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val reqUri = request?.url ?: return false
                                        val host = reqUri.host.orEmpty()
                                        // PART C: Allow ONLY the preview host; external links open in Custom Tabs
                                        return if (host.equals(BuilderConfig.PREVIEW_HOST, ignoreCase = true)) {
                                            false
                                        } else {
                                            openExternalUrlInCustomTab(ctx, reqUri)
                                            true
                                        }
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUri = request?.url ?: return null
                                        if (reqUri.host.equals(BuilderConfig.PREVIEW_HOST, ignoreCase = true)) {
                                            val path = reqUri.path.orEmpty()
                                            // PART K: Handle /api/metrics simulated network endpoint for "Break network call"
                                            if (path.startsWith("/api/metrics")) {
                                                val latestReady = viewModel.previewState.value as? PreviewUiState.Ready
                                                val isHealed = latestReady?.bundledHtml?.contains(" SPARK_FIXED_STATE = true") == true
                                                val brokenParam = reqUri.getQueryParameter("broken") == "1"
                                                return if (brokenParam && !isHealed) {
                                                    WebResourceResponse(
                                                        "application/json",
                                                        "UTF-8",
                                                        500,
                                                        "Internal Server Error",
                                                        mapOf(
                                                            "Access-Control-Allow-Origin" to "*",
                                                            "Cache-Control" to "no-store"
                                                        ),
                                                        ByteArrayInputStream(
                                                            """{"error":"Metrics service 500 in PricingGrid.tsx:74"}""".toByteArray(Charsets.UTF_8)
                                                        )
                                                    )
                                                } else {
                                                    WebResourceResponse(
                                                        "application/json",
                                                        "UTF-8",
                                                        200,
                                                        "OK",
                                                        mapOf(
                                                            "Access-Control-Allow-Origin" to "*",
                                                            "Cache-Control" to "no-store"
                                                        ),
                                                        ByteArrayInputStream(
                                                            """{"status":"ok","mrr":48290}""".toByteArray(Charsets.UTF_8)
                                                        )
                                                    )
                                                }
                                            }

                                            // Serve historical HTML if viewing a historical snapshot, else bundled HTML
                                            val activeHtml = if (viewModel.isViewingHistoricalVersion.value &&
                                                !viewModel.historicalPreviewHtml.value.isNullOrBlank()
                                            ) {
                                                viewModel.historicalPreviewHtml.value.orEmpty()
                                            } else {
                                                (viewModel.previewState.value as? PreviewUiState.Ready)?.bundledHtml
                                                    ?: readyState.bundledHtml
                                            }
                                            val desktopMode = viewModel.isDesktopSite.value
                                            val viewportAdjustedHtml = if (desktopMode) {
                                                activeHtml.replace(
                                                    Regex("""<meta\s+name=["']viewport["'][^>]*>""", RegexOption.IGNORE_CASE),
                                                    """<meta name="viewport" content="width=1280, initial-scale=1.0" />"""
                                                )
                                            } else {
                                                activeHtml
                                            }

                                            // If DOCUMENT_START_SCRIPT is not supported by this WebView, inject preview-agent.js in <head>
                                            val finalHtml = if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                                                previewAgentScript.isNotBlank()
                                            ) {
                                                viewportAdjustedHtml.replaceFirst(
                                                    "<head>",
                                                    "<head><script>$previewAgentScript</script>"
                                                )
                                            } else {
                                                viewportAdjustedHtml
                                            }

                                            return WebResourceResponse(
                                                "text/html",
                                                "UTF-8",
                                                200,
                                                "OK",
                                                mapOf("Cache-Control" to "no-store"),
                                                ByteArrayInputStream(finalHtml.toByteArray(Charsets.UTF_8))
                                            )
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        val wv = view ?: return
                                        // Restore scrollY and sync Tap-to-Edit state on hot update
                                        val restoreY = lastScrollY
                                        val editFlag = if (viewModel.isTapToEditActive.value) "true" else "false"
                                        wv.evaluateJavascript(
                                            """
                                            (function() {
                                                if ($restoreY > 0) { window.scrollTo(0, $restoreY); }
                                                if (window.__sparkSetEditMode) { window.__sparkSetEditMode($editFlag); }
                                                if (window.__sparkRunHealthCheck) { window.__sparkRunHealthCheck(); }
                                            })();
                                            """.trimIndent(),
                                            null
                                        )
                                        // Fade out hot-update snapshot and show "Updated" toast
                                        if (isSnapshotVisible) {
                                            isSnapshotVisible = false
                                            showUpdatedToast = true
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (reqUrl.isNotEmpty() && !reqUrl.endsWith("favicon.ico")) {
                                            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                error?.errorCode ?: -1
                                            } else {
                                                -1
                                            }
                                            val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                error?.description?.toString().orEmpty()
                                            } else {
                                                "Resource load error"
                                            }
                                            viewModel.onWebViewResourceError(reqUrl, code, desc)
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?
                                    ) {
                                        super.onReceivedHttpError(view, request, errorResponse)
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        val status = errorResponse?.statusCode ?: 500
                                        val reason = errorResponse?.reasonPhrase.orEmpty()
                                        if (reqUrl.isNotEmpty() && !reqUrl.endsWith("favicon.ico") && status >= 400) {
                                            viewModel.onWebViewHttpError(reqUrl, status, reason)
                                        }
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?
                                    ) {
                                        // PART C: SSL errors cancel the load and show an SSL error card
                                        handler?.cancel()
                                        val primary = error?.primaryError?.toString() ?: "SSL_UNTRUSTED"
                                        val url = error?.url ?: BuilderConfig.PREVIEW_HOST
                                        viewModel.onWebViewSslError(primary, url)
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        // PART D: Recreate the WebView and reload on render process crash
                                        webViewRef = null
                                        webViewInstanceKey += 1
                                        return true
                                    }
                                }

                                lastLoadedReloadToken = readyState.reloadToken
                                tag = "${readyState.previewUrl}#${readyState.reloadToken}#$isDesktopSite"
                                loadUrl(readyState.previewUrl)
                            }
                        },
                        update = { webView ->
                            webViewRef = webView
                            val targetUa = if (isDesktopSite) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                            if (webView.settings.userAgentString != targetUa) {
                                webView.settings.userAgentString = targetUa
                            }

                            val desiredTag = if (isViewingHistoricalVersion) {
                                "hist#${scrubbedVersionIndex}#${selectedHistoricalEntry?.id}#$isDesktopSite"
                            } else {
                                "${readyState.previewUrl}#${readyState.reloadToken}#$isDesktopSite"
                            }
                            if (webView.tag != desiredTag) {
                                val isHotBuildReload = lastLoadedReloadToken != -1 &&
                                    readyState.reloadToken != lastLoadedReloadToken
                                if (isHotBuildReload) {
                                    // PART C: Take a Bitmap snapshot of the WebView, show it on top,
                                    // load the new build, restore scrollY, then fade snapshot out
                                    val snap = captureWebViewBitmap(webView)
                                    if (snap != null) {
                                        snapshotOverlayBitmap = snap
                                        isSnapshotVisible = true
                                    }
                                }
                                lastLoadedReloadToken = readyState.reloadToken
                                webView.tag = desiredTag
                                webView.loadUrl(readyState.previewUrl)
                            }
                        },
                        onRelease = { webView ->
                            webView.stopLoading()
                            webView.clearCache(true)
                            webView.removeAllViews()
                            webView.destroy()
                            webViewRef = null
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("builder_preview_webview")
                    )
                }

                // Hot-update Snapshot Crossfade Overlay (PART C)
                val currentSnap = snapshotOverlayBitmap
                if (currentSnap != null && snapshotAlpha > 0.01f) {
                    Image(
                        bitmap = currentSnap.asImageBitmap(),
                        contentDescription = "Updating preview snapshot",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = snapshotAlpha }
                            .testTag("preview_hot_update_snapshot")
                    )
                }
            }
        }

        // "Updated" pill toast after hot-update crossfade (PART C)
        AnimatedVisibility(
            visible = showUpdatedToast,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .shadow(10.dp, RoundedCornerShape(999.dp), ambientColor = Color.Black.copy(alpha = 0.12f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.95f))
                    .border(1.dp, BuilderSuccess.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .testTag("preview_updated_toast"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = BuilderSuccess,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Updated",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = BuilderTextPrimary
                )
            }
        }

        // PART C: Historical Version Banner (Read-only notice + "Back to latest" button)
        AnimatedVisibility(
            visible = isViewingHistoricalVersion,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp, start = 16.dp, end = 16.dp)
        ) {
            SparkHistoricalVersionTopBanner(
                entry = selectedHistoricalEntry,
                onExitHistorical = { viewModel.closeTimeTravelScrubber() }
            )
        }

        // PART B, E, F, G: Spark Dock + Above-Dock Stack (Error Banner, Fix Progress, Unfixable Card,
        // Fixed-with-Undo Toast, and Tap-to-Edit Mini Composer)
        val currentPreviewUrl = (previewState as? PreviewUiState.Ready)?.previewUrl
            ?: publishResult?.url
            ?: "https://${BuilderConfig.PREVIEW_HOST}/project/${currentProject.id}/index.html"

        SparkPreviewDockOverlay(
            ringState = dockRingState,
            errorCount = totalErrorBadgeCount,
            warningCount = totalWarningCount,
            dockPositionPref = dockPositionPref,
            isExpanded = isDockExpanded,
            isHiddenByScroll = isDockHiddenByScroll,
            isTapToEditActive = isTapToEditActive,
            isDesktopSite = isDesktopSite,
            isImmersiveMode = isImmersiveMode,
            isRotateUnlocked = isRotateUnlocked,
            onSaveDockPosition = { viewModel.saveDockPosition(it) },
            onSetExpanded = { isDockExpanded = it },
            onOpenBuilder = onNavigateToBuilderPage,
            onOpenFiles = onNavigateToFilesPage,
            onToggleTapToEdit = {
                val next = !isTapToEditActive
                viewModel.setTapToEditActive(next)
            },
            onOpenConsoleDrawer = { tab ->
                consoleDrawerInitialTab = tab
                showConsoleDrawer = true
            },
            onRefreshPreview = {
                isOfflineNow = !isDeviceOnline(context)
                viewModel.reloadPreview()
            },
            onOpenPublishSheet = {
                showPublishSheet = true
            },
            onToggleDesktopSite = {
                viewModel.toggleDesktopSite()
            },
            onToggleImmersiveMode = {
                viewModel.toggleImmersiveMode()
            },
            onToggleRotateUnlocked = {
                viewModel.toggleRotateUnlocked()
            },
            onOpenHistorySheet = {
                viewModel.openTimeTravelScrubber()
            },
            onShareLink = {
                val shareUrl = publishResult?.url ?: currentPreviewUrl
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "${currentProject.title} — $shareUrl")
                }
                context.startActivity(Intent.createChooser(sendIntent, "Share link"))
            },
            onCopyUrl = {
                val urlToCopy = publishResult?.url ?: currentPreviewUrl
                clipboard.setText(AnnotatedString(urlToCopy))
                viewModel.showToast("Copied preview URL")
            },
            onOpenInBrowser = {
                val targetUrl = publishResult?.url ?: "https://react.dev"
                openExternalUrlInCustomTab(context, Uri.parse(targetUrl))
            },
            aboveDockSlot = {
                // 1) Post-fix verified Toast with "Undo" (PART F)
                fixedToastWithUndo?.let { toastState ->
                    SparkFixedWithUndoBanner(
                        toastState = toastState,
                        onUndoClick = { viewModel.undoLastFix(context) },
                        onDismiss = { viewModel.dismissFixedUndoToast() }
                    )
                }

                // 2) Auto-Fix Live Progress Card ("Fixing Hero.tsx (1/2)") (PART F)
                activeFixProgressState?.let { progressState ->
                    SparkAutoFixProgressCard(progressState = progressState)
                }

                // 3) "Couldn't fix automatically" fallback card after attempt 2 (PART F)
                unfixableIssueCardState?.let { unfixableIssue ->
                    SparkCouldNotFixAutomaticallyCard(
                        issue = unfixableIssue,
                        onViewDetails = {
                            viewModel.dismissUnfixableCard()
                            consoleDrawerInitialTab = ConsoleDrawerTab.CONSOLE
                            showConsoleDrawer = true
                        },
                        onAskSparkToExplain = {
                            viewModel.dismissUnfixableCard()
                            onAskSparkToExplainError("${unfixableIssue.shortLocation}: ${unfixableIssue.message}")
                        },
                        onOpenInBuilder = {
                            viewModel.dismissUnfixableCard()
                            onNavigateToBuilderPage()
                        },
                        onDismiss = { viewModel.dismissUnfixableCard() }
                    )
                }

                // 4) Slim glass error banner above the dock (never at the top) (PART E)
                val showSlimErrorBanner = errorIssues.isNotEmpty() &&
                    !isErrorBannerDismissed &&
                    !isFixingInProgress &&
                    unfixableIssueCardState == null
                if (showSlimErrorBanner) {
                    SparkPreviewSlimErrorBanner(
                        issues = errorIssues,
                        onFixClick = {
                            SparkHaptics.tick(context)
                            viewModel.triggerManualFixAll(context)
                        },
                        onViewClick = {
                            SparkHaptics.tick(context)
                            consoleDrawerInitialTab = ConsoleDrawerTab.CONSOLE
                            showConsoleDrawer = true
                        },
                        onDismissClick = {
                            viewModel.dismissErrorBanner()
                        }
                    )
                }

                // 5) Tap-to-Edit Mini Light-Glass Composer (PART G)
                if (isTapToEditActive) {
                    SparkTapToEditMiniComposer(
                        pickedElement = pickedDomElement,
                        onTypingChanged = { viewModel.setTypingInEditComposer(it) },
                        onSubmitChange = { promptText ->
                            viewModel.submitTapToEditPrompt(promptText, context)
                        },
                        onExitEditMode = {
                            viewModel.setTapToEditActive(false)
                        }
                    )
                }
            }
        )

        // PART E: Console / Network / Health Smoke-Test Drawer (Half-sheet, light glass)
        SparkPreviewConsoleDrawerSheet(
            visible = showConsoleDrawer,
            initialTab = consoleDrawerInitialTab,
            consoleEntries = consoleEntries,
            networkEntries = networkEntries,
            issues = previewIssues,
            healthReport = healthReport,
            onClearConsole = { viewModel.clearConsoleEntries() },
            onClearNetwork = { viewModel.clearNetworkEntries() },
            onFixSpecificLine = { message, file, line ->
                val customIssue = com.example.data.builder.PreviewIssue(
                    kind = PreviewIssueKind.RUNTIME,
                    severity = PreviewIssueSeverity.ERROR,
                    message = message,
                    file = file,
                    line = line,
                    count = 1,
                    firstSeen = System.currentTimeMillis(),
                    signature = "MANUAL:$file:$line:${message.take(60)}",
                    isOwnCode = true
                )
                viewModel.triggerManualFixAll(context, specificIssue = customIssue)
            },
            onFixAllIssues = {
                if (previewIssues.isNotEmpty()) {
                    viewModel.triggerManualFixAll(context)
                } else {
                    val synthetic = com.example.data.builder.PreviewIssue(
                        kind = PreviewIssueKind.OVERFLOW,
                        severity = PreviewIssueSeverity.ERROR,
                        message = "Resolve health check warnings and layout overflow",
                        file = "src/components/Hero.tsx",
                        line = 42,
                        count = 1,
                        firstSeen = System.currentTimeMillis(),
                        signature = "HEALTH:src/components/Hero.tsx:42",
                        isOwnCode = true
                    )
                    viewModel.triggerManualFixAll(context, specificIssue = synthetic)
                }
            },
            onDismiss = { showConsoleDrawer = false }
        )

        // PART H: Publish & Share Sheet (GlassSheet, light)
        SparkPreviewPublishSheet(
            visible = showPublishSheet,
            projectName = currentProject.title,
            publishResult = publishResult,
            isPublishing = isPublishing,
            onPublish = { visibility ->
                viewModel.publishSite(visibility, context)
            },
            onOpenUrl = { url ->
                openExternalUrlInCustomTab(context, Uri.parse(url))
            },
            onDismiss = { showPublishSheet = false }
        )

        // History Sheet (accessible from Spark Dock "..." -> History)
        SparkPreviewHistorySheet(
            visible = showHistorySheet,
            historyEntries = sessionHistory,
            onRestoreSession = { sessionId ->
                viewModel.loadHistorySessionIntoThread(sessionId)
                onNavigateToBuilderPage()
            },
            onUndoToCheckpoint = {
                viewModel.undoToLastCheckpoint(context)
            },
            onOpenScrubber = {
                viewModel.openTimeTravelScrubber()
            },
            onDismiss = { showHistorySheet = false }
        )

        // PART C: Spark Time Travel Scrubber (bottom strip of thumbnails + slider + restore + compare)
        SparkPreviewTimeTravelScrubber(
            visible = isTimeTravelScrubberOpen,
            historyEntries = sessionHistory,
            selectedIndex = scrubbedVersionIndex,
            onScrubToIndex = { viewModel.scrubToVersion(it) },
            onRestoreCurrent = {
                val current = selectedHistoricalEntry ?: sessionHistory.getOrNull(scrubbedVersionIndex)
                if (current != null) {
                    viewModel.restoreVersion(current.id)
                }
            },
            onCompareClick = { showVersionCompareSheet = true },
            onClose = { viewModel.closeTimeTravelScrubber() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )

        // PART C: Version Diff Compare Sheet
        SparkVersionCompareSheet(
            visible = showVersionCompareSheet,
            historicalEntry = selectedHistoricalEntry ?: sessionHistory.getOrNull(scrubbedVersionIndex),
            allFileContents = allFileContents,
            onDismiss = { showVersionCompareSheet = false }
        )
    }
}

// ============================================================================
// PART C: FULL-SCREEN WIREFRAME "BLUEPRINT" WHILE BUILDING WITH NO PREVIEW URL
// Blocks (Navbar, Hero, Features, Pricing, Footer) pop in as plan tasks complete.
// ============================================================================

@Composable
private fun SparkPreviewWireframeBlueprint(
    tasks: List<RunTaskUiState>,
    headerStatus: String,
    onOpenBuilderClick: () -> Unit
) {
    val completedCount = tasks.count { it.state == BuildStepState.COMPLETED }
    val inProgressCount = tasks.count { it.state == BuildStepState.IN_PROGRESS }
    val activeProgressRank = completedCount + inProgressCount

    val showNavbar = activeProgressRank >= 1 || tasks.isEmpty()
    val showHero = activeProgressRank >= 2 || tasks.isEmpty()
    val showFeatures = activeProgressRank >= 3
    val showPricing = activeProgressRank >= 4
    val showFooter = activeProgressRank >= 5

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 120.dp)
            .testTag("preview_wireframe_blueprint"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Blueprint status header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .border(1.dp, BuilderAccentBlue.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                SparkBuilderMark(size = 20.dp)
                Column {
                    Text(
                        text = "Live Wireframe Blueprint",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                    Text(
                        text = "$headerStatus · Sections pop in as tasks complete",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.sp,
                        color = BuilderTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(BuilderAccentBlue.copy(alpha = 0.12f))
                    .clickable(onClick = onOpenBuilderClick)
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "View Steps",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = BuilderAccentBlue
                )
            }
        }

        // 1. NAVBAR BLOCK
        BlueprintSectionBlock(
            visible = showNavbar,
            tag = "Navbar.tsx",
            isDone = completedCount >= 1
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(BuilderAccentBlue.copy(alpha = 0.20f))
                    )
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(BuilderBorder)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(BuilderSurface)
                        )
                    }
                }
            }
        }

        // 2. HERO BLOCK
        BlueprintSectionBlock(
            visible = showHero,
            tag = "Hero.tsx",
            isDone = completedCount >= 2
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(BuilderAccentBlue.copy(alpha = 0.12f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BuilderBorder)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BuilderBorder)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BuilderAccentBlue.copy(alpha = 0.25f))
                    )
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BuilderSurface)
                    )
                }
            }
        }

        // 3. FEATURES BENTO BLOCK
        BlueprintSectionBlock(
            visible = showFeatures,
            tag = "Features.tsx",
            isDone = completedCount >= 3
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(3) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(BuilderSurface)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(BuilderAccentViolet.copy(alpha = 0.20f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(BuilderBorder)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(BuilderBorder.copy(alpha = 0.7f))
                        )
                    }
                }
            }
        }

        // 4. PRICING BLOCK
        BlueprintSectionBlock(
            visible = showPricing,
            tag = "PricingGrid.tsx",
            isDone = completedCount >= 4
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(2) { idx ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (idx == 1) BuilderAccentBlue.copy(alpha = 0.07f) else BuilderSurface)
                            .border(
                                1.dp,
                                if (idx == 1) BuilderAccentBlue.copy(alpha = 0.35f) else BuilderBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(56.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(BuilderBorder)
                        )
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(BuilderTextSecondary.copy(alpha = 0.25f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (idx == 1) BuilderAccentBlue.copy(alpha = 0.28f) else BuilderBorder
                                )
                        )
                    }
                }
            }
        }

        // 5. FOOTER BLOCK
        BlueprintSectionBlock(
            visible = showFooter,
            tag = "Footer.tsx",
            isDone = completedCount >= 5
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(BuilderBorder)
                )
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(BuilderBorder)
                )
            }
        }
    }
}

@Composable
private fun BlueprintSectionBlock(
    visible: Boolean,
    tag: String,
    isDone: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .border(
                    width = 1.dp,
                    color = if (isDone) BuilderSuccess.copy(alpha = 0.40f) else BuilderAccentBlue.copy(alpha = 0.32f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tag,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (isDone) BuilderSuccess else BuilderAccentBlue
                )
                Text(
                    text = if (isDone) "Compiled ✓" else "Streaming…",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    color = if (isDone) BuilderSuccess else BuilderAccentBlue
                )
            }
            content()
        }
    }
}

// ============================================================================
// PART J: DESIGNED FULL-SCREEN CARDS FOR EMPTY, ERROR, SSL ERROR, AND OFFLINE
// With buttons positioned cleanly above the Spark Dock.
// ============================================================================

@Composable
private fun SparkPreviewEmptyStateCard(
    onOpenBuilderClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 104.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black.copy(alpha = 0.06f))
                .clip(RoundedCornerShape(24.dp))
                .background(BuilderCardBg)
                .border(1.dp, BuilderBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                SparkPremiumIcon(
                    type = SparkPremiumIconType.PLAY,
                    size = 26.dp,
                    primaryColor = BuilderAccentBlue
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Nothing to preview yet",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = BuilderTextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("preview_empty_title")
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Describe what you want to build in Builder to launch a full-screen interactive preview.",
                fontFamily = PlusJakartaSans,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = BuilderTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet)))
                    .clickable(onClick = onOpenBuilderClick)
                    .padding(horizontal = 22.dp, vertical = 11.dp)
                    .testTag("preview_empty_go_to_builder_button")
            ) {
                Text(
                    text = "Open Builder",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun SparkPreviewBuildErrorStateCard(
    errorLog: String,
    onFixWithSpark: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenBuilder: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 104.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = BuilderDanger.copy(alpha = 0.12f))
                .clip(RoundedCornerShape(24.dp))
                .background(BuilderCardBg)
                .border(1.dp, BuilderDanger.copy(alpha = 0.32f), RoundedCornerShape(24.dp))
                .padding(20.dp)
                .testTag("preview_error_card")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Build Error",
                    tint = BuilderDanger,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Build failed",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = BuilderTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = errorLog,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = BuilderTextPrimary,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet)))
                        .clickable(onClick = onFixWithSpark)
                        .padding(vertical = 12.dp)
                        .testTag("preview_fix_with_spark_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Fix with Spark",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenConsole)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Console",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenBuilder)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Builder",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SparkPreviewSslErrorStateCard(
    message: String,
    onFixWithSpark: () -> Unit,
    onOpenBuilder: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 104.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = BuilderDanger.copy(alpha = 0.12f))
                .clip(RoundedCornerShape(24.dp))
                .background(BuilderCardBg)
                .border(1.dp, BuilderDanger.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(22.dp)
                .testTag("preview_ssl_error_card"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.LockPerson,
                contentDescription = "SSL Error",
                tint = BuilderDanger,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "SSL Certificate Error",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                color = BuilderTextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                fontFamily = PlusJakartaSans,
                fontSize = 12.5.sp,
                color = BuilderTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet)))
                        .clickable(onClick = onFixWithSpark)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Fix SSL config",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenBuilder)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Back to Builder",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SparkPreviewOfflineStateCard(
    onRetryClick: () -> Unit,
    onOpenBuilderClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 104.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black.copy(alpha = 0.08f))
                .clip(RoundedCornerShape(24.dp))
                .background(BuilderCardBg)
                .border(1.dp, BuilderBorder, RoundedCornerShape(24.dp))
                .padding(24.dp)
                .testTag("preview_offline_card"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = "Offline",
                tint = BuilderTextSecondary,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "You're offline",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                color = BuilderTextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Reconnect to the internet to load external preview resources or publish your site.",
                fontFamily = PlusJakartaSans,
                fontSize = 12.5.sp,
                color = BuilderTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BuilderAccentBlue)
                        .clickable(onClick = onRetryClick)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Retry",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenBuilderClick)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Open Builder",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }
            }
        }
    }
}

// ============================================================================
// WEBVIEW SNAPSHOT & CUSTOM TABS HELPERS
// ============================================================================

private fun captureWebViewBitmap(webView: WebView): Bitmap? {
    return runCatching {
        val w = webView.width.coerceAtLeast(1)
        val h = webView.height.coerceAtLeast(1)
        if (w <= 4 || h <= 4) return null
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        webView.draw(canvas)
        bitmap
    }.getOrNull()
}

private fun captureWebViewDownscaledBase64(webView: WebView, maxDimensionPx: Int = 760): String? {
    return runCatching {
        val raw = captureWebViewBitmap(webView) ?: return null
        val scale = min(
            maxDimensionPx.toFloat() / raw.width.toFloat().coerceAtLeast(1f),
            maxDimensionPx.toFloat() / raw.height.toFloat().coerceAtLeast(1f)
        ).coerceAtMost(1f)
        val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
        val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (targetW != raw.width || targetH != raw.height) {
            Bitmap.createScaledBitmap(raw, targetW, targetH, true)
        } else {
            raw
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}

private fun openExternalUrlInCustomTab(context: Context, uri: Uri) {
    try {
        val customTabs = CustomTabsIntent.Builder().setShowTitle(true).build()
        customTabs.launchUrl(context, uri)
    } catch (_: Exception) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
