package com.example.ui.screens.main.output

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.chat.output.SparkWebViewGuard
import com.example.ui.theme.InterFont
import org.json.JSONObject
import java.io.ByteArrayInputStream

internal const val STRICT_SANDBOX_CSP =
    """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; connect-src 'none'; frame-src 'none'; object-src 'none'; form-action 'none'; img-src data:; style-src 'unsafe-inline'; script-src 'unsafe-inline'; font-src data:"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">"""

private const val SANDBOX_TIMER_GUARD_SCRIPT =
    """<script>(function(){var c=0,max=240,si=window.setInterval,st=window.setTimeout;window.setInterval=function(fn,ms){if(++c>max)return 0;return si.call(window,fn,Math.max(ms||0,32));};window.setTimeout=function(fn,ms){if(++c>max)return 0;return st.call(window,fn,Math.max(ms||0,0));};})();</script>"""

/**
 * Pure sandbox policy helpers — independently unit-tested with Robolectric.
 */
object SparkUiSandboxPolicy {
    fun isRequestAllowedBySandbox(uriString: String?): Boolean {
        val raw = uriString?.trim()?.lowercase().orEmpty()
        if (raw.isEmpty() || raw == "about:blank") return true
        return raw.startsWith("data:")
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySandboxSettings(webView: WebView) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            blockNetworkImage = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            saveFormData = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
        }
        try {
            CookieManager.getInstance().setAcceptCookie(false)
        } catch (_: Exception) {
        }
    }

    fun buildSandboxedWebViewClient(
        onPageReady: (WebView?) -> Unit = {}
    ): WebViewClient {
        return object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return true
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val urlStr = request?.url?.toString()
                if (isRequestAllowedBySandbox(urlStr)) {
                    return null
                }
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Blocked by Spark Sandbox",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0))
                )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                onPageReady(view)
            }
        }
    }
}

/**
 * Bounded LRU cache of downsampled static UI preview snapshots (max 4 entries).
 * Idle inline previews display lightweight [Bitmap] images instead of retaining live WebViews.
 */
object SparkUiSnapshotCache {
    private const val MAX_ENTRIES = 4
    private val cache = object : LruCache<String, Bitmap>(MAX_ENTRIES) {}

    fun snapshotKey(previewKey: String, htmlHash: Int, isDark: Boolean): String =
        "${previewKey}_${htmlHash}_${if (isDark) "d" else "l"}"

    fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun captureFromWebView(key: String, webView: WebView, maxWidthPx: Int = 540): Bitmap? {
        val w = webView.width
        val h = webView.height
        if (w <= 0 || h <= 0) return null
        return runCatching {
            val scale = (maxWidthPx.toFloat() / w.toFloat()).coerceIn(0.25f, 1f)
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            webView.draw(canvas)
            put(key, bmp)
            bmp
        }.getOrNull()
    }

    fun size(): Int = cache.size()

    fun clear() {
        cache.evictAll()
    }
}

/**
 * Pool of reusable sandboxed WebViews (hard limit = [SparkWebViewGuard.MAX_ACTIVE_WEBVIEWS] = 2).
 * Uses [MutableContextWrapper] backed by applicationContext so pooled WebViews never pin an Activity.
 */
object SparkWebViewPool {
    private const val MAX_POOL_SIZE = 2
    private val pool = ArrayDeque<WebView>(MAX_POOL_SIZE)
    private val lock = Any()

    fun acquire(context: Context): WebView? {
        if (!SparkWebViewGuard.tryAcquire()) return null
        synchronized(lock) {
            val reused = if (pool.isNotEmpty()) pool.removeLast() else null
            if (reused != null) {
                (reused.context as? MutableContextWrapper)?.baseContext = context.applicationContext
                SparkUiSandboxPolicy.applySandboxSettings(reused)
                return reused
            }
        }
        return runCatching {
            val wrapped = MutableContextWrapper(context.applicationContext)
            WebView(wrapped).apply {
                SparkUiSandboxPolicy.applySandboxSettings(this)
            }
        }.getOrElse {
            SparkWebViewGuard.release()
            null
        }
    }

    fun release(webView: WebView?) {
        if (webView == null) return
        try {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.clearHistory()
            webView.removeAllViews()
            webView.tag = null
            (webView.context as? MutableContextWrapper)?.let { wrapper ->
                wrapper.baseContext = wrapper.applicationContext
            }
            var destroyOverflow = false
            synchronized(lock) {
                if (pool.size < MAX_POOL_SIZE) {
                    pool.addLast(webView)
                } else {
                    destroyOverflow = true
                }
            }
            if (destroyOverflow) {
                webView.destroy()
            }
        } catch (_: Exception) {
            runCatching { webView.destroy() }
        } finally {
            SparkWebViewGuard.release()
        }
    }

    fun pooledCount(): Int = synchronized(lock) { pool.size }

    fun clearAll() {
        val toDestroy = synchronized(lock) {
            pool.toList().also { pool.clear() }
        }
        toDestroy.forEach { wv ->
            runCatching {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.removeAllViews()
                wv.destroy()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SandboxedUiWebView(
    html: String,
    isDark: Boolean,
    overrides: Map<String, String>,
    onWebViewReady: (WebView) -> Unit,
    snapshotKey: String? = null,
    onSnapshotCaptured: ((Bitmap) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val webView = remember(context) { SparkWebViewPool.acquire(context) }
    var activeRef by remember { mutableStateOf(webView) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(webView) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            SparkWebViewPool.release(activeRef)
            activeRef = null
        }
    }

    if (webView == null) {
        Box(
            modifier = modifier
                .background(if (isDark) Color(0xFF0E0F14) else Color(0xFFF5F6FA))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Tap Interact to load this preview",
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
            )
        }
        return
    }

    AndroidView(
        factory = { _ ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.apply {
                SparkUiSandboxPolicy.applySandboxSettings(this)
                webViewClient = SparkUiSandboxPolicy.buildSandboxedWebViewClient(
                    onPageReady = { finishedView ->
                        if (snapshotKey != null && onSnapshotCaptured != null && finishedView != null) {
                            mainHandler.postDelayed({
                                if (finishedView.isAttachedToWindow) {
                                    SparkUiSnapshotCache.captureFromWebView(snapshotKey, finishedView)?.let { bmp ->
                                        onSnapshotCaptured(bmp)
                                    }
                                }
                            }, 240L)
                        }
                    }
                )
                tag = html
                loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
                activeRef = this
                onWebViewReady(this)
            }
        },
        update = { wv ->
            val currentTag = wv.tag as? String
            if (currentTag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
            }
            val sb = StringBuilder()
            sb.append("try{document.documentElement.setAttribute('data-theme',")
                .append(JSONObject.quote(if (isDark) "dark" else "light"))
                .append(");")
            overrides.forEach { (k, v) ->
                sb.append("document.documentElement.style.setProperty(")
                    .append(JSONObject.quote(k)).append(",")
                    .append(JSONObject.quote(v)).append(");")
            }
            sb.append("}catch(e){}")
            wv.evaluateJavascript(sb.toString(), null)
        },
        modifier = modifier
    )
}

internal fun injectStrictCspIntoHtml(rawHtml: String, isDark: Boolean): String {
    val themeAttr = if (isDark) "dark" else "light"
    val trimmed = rawHtml.trim()
    val headInjection = "$STRICT_SANDBOX_CSP$SANDBOX_TIMER_GUARD_SCRIPT"
    val hasHead = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
    return if (hasHead) {
        trimmed.replaceFirst(
            Regex("<head([^>]*)>", RegexOption.IGNORE_CASE),
            "<head$1>$headInjection"
        )
    } else if (Regex("<html[^>]*>", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
        trimmed.replaceFirst(
            Regex("<html([^>]*)>", RegexOption.IGNORE_CASE),
            "<html$1 data-theme=\"$themeAttr\"><head>$headInjection</head>"
        )
    } else {
        """<!DOCTYPE html><html data-theme="$themeAttr"><head>$headInjection<style>body{margin:0;font-family:-apple-system,system-ui,sans-serif;}</style></head><body>$trimmed</body></html>"""
    }
}
