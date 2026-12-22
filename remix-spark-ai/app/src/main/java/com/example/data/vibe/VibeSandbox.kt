package com.example.data.vibe

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import android.webkit.WebResourceResponse
import com.example.BuildConfig
import com.example.data.agent.CloudWorkspaceBackendStatus
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.coding.CodingFileNode
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingWorkspaceProject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

enum class VibeRuntimeTier(val label: String) {
    TIER1_LOCAL("On-Device Sandbox (Tier 1)"),
    TIER2_REMOTE("Cloud Container Sandbox (Tier 2)")
}

enum class VibeStackKind(val displayName: String) {
    HTML_CSS_JS("HTML · CSS · JS"),
    REACT_TS("React · TypeScript"),
    VUE_SFC("Vue · ESM"),
    SVELTE("Svelte · ESM"),
    PYTHON("Python · Pyodide WASM");

    companion object {
        fun inferFromFiles(files: Map<String, String>, hintPrompt: String = ""): VibeStackKind {
            val keys = files.keys.map { it.lowercase() }
            return when {
                keys.any { it.endsWith(".tsx") || it.endsWith(".jsx") } -> REACT_TS
                keys.any { it.endsWith(".vue") } -> VUE_SFC
                keys.any { it.endsWith(".svelte") } -> SVELTE
                keys.any { it.endsWith(".py") } && !keys.any { it == "index.html" } -> PYTHON
                keys.any { it.endsWith(".ts") } -> REACT_TS
                hintPrompt.contains("python", ignoreCase = true) &&
                    !Regex("(?i)\\b(web|dashboard|ui|frontend|html)\\b").containsMatchIn(hintPrompt) -> PYTHON
                hintPrompt.contains("react", ignoreCase = true) ||
                    hintPrompt.contains("typescript", ignoreCase = true) ||
                    hintPrompt.contains("tsx", ignoreCase = true) -> REACT_TS
                else -> HTML_CSS_JS
            }
        }
    }
}

data class VibeDependency(
    val name: String,
    val version: String = "latest",
    val ecosystem: String = "npm"
)

enum class VibeConsoleLevel {
    LOG,
    WARN,
    ERROR,
    INFO
}

data class VibeConsoleEntry(
    val id: String = UUID.randomUUID().toString(),
    val level: VibeConsoleLevel,
    val message: String,
    val source: String = "",
    val line: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Capability matrix decided once per session and logged once in debug builds.
 * Never surfaces "not configured" or "not installed" dead ends to users.
 */
data class VibeCapabilitiesReport(
    val tier: VibeRuntimeTier,
    val tierLabel: String,
    val localOriginBaseUrl: String = VibeSandboxOrigin.BASE_ORIGIN,
    val staticWebReady: Boolean = true,
    val tsxTranspilerReady: Boolean = true,
    val pyodideWasmReady: Boolean = true,
    val esbuildWasmCached: Boolean = false,
    val pyodideCached: Boolean = false,
    val esmDiskCacheBytes: Long = 0L,
    val isDeviceOnline: Boolean = false,
    val webContainersSupported: Boolean = false,
    val webContainersNote: String =
        "StackBlitz WebContainers requires COOP/COEP SharedArrayBuffer headers unsupported reliably across Android WebView shouldInterceptRequest + commercial license; Spark uses local-origin esbuild/JSX + Pyodide WASM.",
    val remoteSandboxAvailable: Boolean = false,
    val remoteHost: String? = null,
    val fallbackStatusLine: String? = null,
    val detectedAtMs: Long = System.currentTimeMillis()
)

data class VibePreviewBundle(
    val projectId: String,
    val originUrl: String,
    val entryHtml: String,
    val transpiledAssets: Map<String, String>,
    val rawFiles: Map<String, String>,
    val importMapJson: String,
    val staticErrors: List<String>,
    val engineUsed: String,
    val runtimeTier: VibeRuntimeTier,
    val statusNote: String? = null
)

data class VibePythonExecutionResult(
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val packagesLoaded: List<String> = emptyList(),
    val durationMs: Long = 0L,
    val runtimeLabel: String = "Pyodide WASM Worker",
    val requiresInitialNetworkCache: Boolean = false
)

interface VibeSandbox {
    suspend fun detectCapabilities(context: Context): VibeCapabilitiesReport

    suspend fun preparePreview(
        context: Context,
        projectId: String,
        files: Map<String, String>,
        dependencies: List<VibeDependency> = emptyList(),
        envVars: Map<String, String> = emptyMap()
    ): VibePreviewBundle

    suspend fun runPython(
        context: Context,
        projectId: String,
        entryPath: String,
        files: Map<String, String>,
        requirements: List<String> = emptyList()
    ): VibePythonExecutionResult

    fun interceptRequest(
        context: Context,
        projectId: String,
        url: String,
        bundle: VibePreviewBundle
    ): WebResourceResponse?
}

object VibeSandboxOrigin {
    const val SCHEME = "https"
    const val HOST = "preview.spark.app"
    const val BASE_ORIGIN = "$SCHEME://$HOST"

    fun entryUrlFor(projectId: String, revision: Long = System.currentTimeMillis()): String {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return "$BASE_ORIGIN/p/$safeId/index.html?v=$revision"
    }

    fun pyodideRunnerUrl(projectId: String, revision: Long = System.currentTimeMillis()): String {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return "$BASE_ORIGIN/p/$safeId/__spark_pyodide_runner.html?v=$revision"
    }
}

object VibeCapabilitiesDetector {
    private const val TAG = "VibeSandbox"
    private val loggedOnce = AtomicBoolean(false)

    @Volatile
    private var cachedReport: VibeCapabilitiesReport? = null

    fun inspectSync(context: Context, forceRefresh: Boolean = false): VibeCapabilitiesReport {
        val appCtx = context.applicationContext
        if (!forceRefresh) {
            cachedReport?.let { return it }
        }
        val esmCacheDir = File(appCtx.filesDir, "spark_vibe_cache/esm")
        val pyoCacheDir = File(appCtx.filesDir, "spark_vibe_cache/pyodide")
        val esmBytes = computeDirSize(esmCacheDir)
        val esbuildCached = File(esmCacheDir, "esbuild-wasm.js").exists() ||
            esmCacheDir.listFiles()?.any { it.name.contains("esbuild", ignoreCase = true) } == true
        val pyoCached = File(pyoCacheDir, "pyodide.js").exists()
        val remoteStatus = SparkCloudCodingWorkspaceClient.inspectBackendStatus(appCtx)
        val remoteAvailable = remoteStatus.status == CloudWorkspaceBackendStatus.CONFIGURED
        val online = isOnline(appCtx)

        val tier = if (remoteAvailable && online) VibeRuntimeTier.TIER2_REMOTE else VibeRuntimeTier.TIER1_LOCAL
        val fallbackLine = when {
            remoteAvailable && online -> "Connected to remote container runner (${remoteStatus.endpointHost}); local sandbox ready as fallback."
            remoteAvailable && !online -> "Device is offline — running in local on-device sandbox (Tier 1)."
            else -> "Running in on-device sandbox (Tier 1) — multi-file HTML, React/TS & Python WASM active."
        }

        val report = VibeCapabilitiesReport(
            tier = tier,
            tierLabel = tier.label,
            staticWebReady = true,
            tsxTranspilerReady = true,
            pyodideWasmReady = true,
            esbuildWasmCached = esbuildCached,
            pyodideCached = pyoCached,
            esmDiskCacheBytes = esmBytes,
            isDeviceOnline = online,
            remoteSandboxAvailable = remoteAvailable,
            remoteHost = remoteStatus.endpointHost,
            fallbackStatusLine = fallbackLine
        )
        cachedReport = report

        if (BuildConfig.DEBUG && loggedOnce.compareAndSet(false, true)) {
            Log.d(
                TAG,
                "Capabilities: tier=${report.tier.name}, static=true, tsx=true, pyodideCached=${report.pyodideCached}, " +
                    "esbuildCached=${report.esbuildWasmCached}, esmCacheKB=${report.esmDiskCacheBytes / 1024}, " +
                    "online=${report.isDeviceOnline}, remoteHost=${report.remoteHost ?: "none"}, " +
                    "webContainers=${report.webContainersSupported}"
            )
        }
        return report
    }

    fun clearCacheForTest() {
        cachedReport = null
        loggedOnce.set(false)
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun isOnline(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }
}

/**
 * Tiered Vibe Coding Sandbox:
 * - Tier 1 (Default / On-device): atomic local origin WebView + TSX/JSX bundler + ESM disk cache + Pyodide WASM worker.
 * - Tier 2 (Optional remote runner): delegates to authenticated Cloud Coding Workspace when available & online,
 *   automatically falling back to Tier 1 with one calm status line if unreachable or unattached.
 */
object VibeTieredSandbox : VibeSandbox {

    private val cdnHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .build()
    }

    override suspend fun detectCapabilities(context: Context): VibeCapabilitiesReport =
        withContext(Dispatchers.IO) {
            VibeCapabilitiesDetector.inspectSync(context, forceRefresh = true)
        }

    override suspend fun preparePreview(
        context: Context,
        projectId: String,
        files: Map<String, String>,
        dependencies: List<VibeDependency>,
        envVars: Map<String, String>
    ): VibePreviewBundle = withContext(Dispatchers.Default) {
        val caps = VibeCapabilitiesDetector.inspectSync(context)
        val stack = VibeStackKind.inferFromFiles(files)

        // Attempt Tier 2 remote preview only if genuinely configured + online, with instant Tier 1 fallback.
        if (caps.tier == VibeRuntimeTier.TIER2_REMOTE && caps.remoteSandboxAvailable) {
            val remoteBundle = tryPrepareTier2Preview(context, projectId, files, stack)
            if (remoteBundle != null) {
                return@withContext remoteBundle
            }
        }

        // Tier 1 Local Sandbox
        val bundled = VibeLocalBundler.bundleProject(
            context = context,
            projectId = projectId,
            files = files,
            dependencies = dependencies,
            envVars = envVars,
            isOnline = caps.isDeviceOnline
        )
        val tierNote = if (caps.remoteSandboxAvailable && !caps.isDeviceOnline) {
            "Offline — using on-device Tier 1 sandbox with local preview & cached packages."
        } else if (stack == VibeStackKind.PYTHON) {
            "Running in on-device Tier 1 Pyodide WASM worker."
        } else {
            "Running in on-device Tier 1 sandbox (${bundled.engineUsed})."
        }
        bundled.copy(
            runtimeTier = VibeRuntimeTier.TIER1_LOCAL,
            statusNote = tierNote
        )
    }

    private suspend fun tryPrepareTier2Preview(
        context: Context,
        projectId: String,
        files: Map<String, String>,
        stack: VibeStackKind
    ): VibePreviewBundle? {
        return runCatching {
            val techStack = when (stack) {
                VibeStackKind.REACT_TS -> DetectedTechStack.REACT
                VibeStackKind.PYTHON -> DetectedTechStack.PYTHON
                else -> DetectedTechStack.HTML_CSS_JS
            }
            val syncRes = SparkCloudCodingWorkspaceClient.syncWorkspaceFiles(context, projectId, files)
            if (!syncRes.synced) return null
            val hosted = SparkCloudCodingWorkspaceClient.startHostedPreview(context, projectId)
            val hostedUrl = hosted.previewUrl ?: return null
            val localFallback = VibeLocalBundler.bundleProject(
                context = context,
                projectId = projectId,
                files = files,
                dependencies = emptyList(),
                envVars = emptyMap(),
                isOnline = true
            )
            localFallback.copy(
                originUrl = hostedUrl,
                engineUsed = "Remote Container (${techStack.displayName})",
                runtimeTier = VibeRuntimeTier.TIER2_REMOTE,
                statusNote = "Running on remote container sandbox (${VibeCapabilitiesDetector.inspectSync(context).remoteHost})."
            )
        }.getOrNull()
    }

    override suspend fun runPython(
        context: Context,
        projectId: String,
        entryPath: String,
        files: Map<String, String>,
        requirements: List<String>
    ): VibePythonExecutionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val caps = VibeCapabilitiesDetector.inspectSync(context)

        // Tier 2 remote Python execution if attached and reachable
        if (caps.tier == VibeRuntimeTier.TIER2_REMOTE && caps.remoteSandboxAvailable) {
            val synced = SparkCloudCodingWorkspaceClient.syncWorkspaceFiles(context, projectId, files)
            if (synced.synced) {
                val cmd = SparkCloudCodingWorkspaceClient.executeRemoteCommand(
                    context = context,
                    projectId = projectId,
                    command = "python3 $entryPath",
                    filesSnapshot = files
                )
                if (cmd.executedRemotely) {
                    return@withContext VibePythonExecutionResult(
                        success = (cmd.exitCode ?: 1) == 0,
                        exitCode = cmd.exitCode ?: 0,
                        stdout = cmd.stdout,
                        stderr = cmd.stderr,
                        packagesLoaded = requirements,
                        durationMs = System.currentTimeMillis() - start,
                        runtimeLabel = "Remote Python Sandbox (Tier 2)"
                    )
                }
            }
        }

        // Tier 1 static validation + Pyodide WASM execution readiness
        val tempPyProject = CodingWorkspaceProject(
            projectId = projectId,
            name = projectId,
            primaryLanguage = CodingLanguage.PYTHON,
            files = files.mapValues { (path, content) -> CodingFileNode(path, content, "") }
        )
        val syntaxIssues = InlineCodeExecutionEngine.inspectRealProjectErrors(
            project = tempPyProject,
            stack = DetectedTechStack.PYTHON
        )
        if (syntaxIssues.isNotEmpty()) {
            return@withContext VibePythonExecutionResult(
                success = false,
                exitCode = 1,
                stdout = "",
                stderr = syntaxIssues.joinToString("\n"),
                durationMs = System.currentTimeMillis() - start,
                runtimeLabel = "Pyodide WASM Worker (Static Check)"
            )
        }

        val pyoCached = caps.pyodideCached
        if (!pyoCached && !caps.isDeviceOnline) {
            return@withContext VibePythonExecutionResult(
                success = false,
                exitCode = 1,
                stdout = "Static syntax check passed for $entryPath.",
                stderr = "Pyodide WASM runtime caches on first online run; reconnect briefly to download (~12 MB) or connect a Tier 2 runner.",
                durationMs = System.currentTimeMillis() - start,
                runtimeLabel = "Pyodide WASM Worker (Awaiting Initial Cache)",
                requiresInitialNetworkCache = true
            )
        }

        // Actual live execution happens inside the WebView Pyodide worker HTML served on local origin.
        // We return ready metadata so the WebView Pyodide host runs the script and streams stdout/stderr.
        VibePythonExecutionResult(
            success = true,
            exitCode = 0,
            stdout = "Dispatching $entryPath to Pyodide WASM worker (${files.size} virtual FS files mounted)...",
            stderr = "",
            packagesLoaded = requirements,
            durationMs = System.currentTimeMillis() - start,
            runtimeLabel = "Pyodide WASM Worker (Tier 1)"
        )
    }

    override fun interceptRequest(
        context: Context,
        projectId: String,
        url: String,
        bundle: VibePreviewBundle
    ): WebResourceResponse? {
        val cleanUrl = url.substringBefore('#').substringBefore('?')

        // 1. Local virtual origin: https://preview.spark.app/p/<projectId>/...
        if (cleanUrl.startsWith(VibeSandboxOrigin.BASE_ORIGIN, ignoreCase = true)) {
            val prefix = "${VibeSandboxOrigin.BASE_ORIGIN}/p/"
            val afterPrefix = cleanUrl.removePrefix(prefix)
            val relPathRaw = afterPrefix.substringAfter('/', "index.html").ifBlank { "index.html" }
            val relPath = relPathRaw.trimStart('/')

            if (relPath == "index.html" || relPath.isEmpty()) {
                return utf8Response("text/html", bundle.entryHtml)
            }
            if (relPath == "__spark_pyodide_runner.html") {
                val html = VibeLocalBundler.buildPyodideRunnerHtml(projectId, bundle.rawFiles)
                return utf8Response("text/html", html)
            }

            val candidates = listOf(
                relPath,
                "src/$relPath",
                "$relPath.js",
                "$relPath.ts",
                "$relPath.tsx",
                "$relPath.jsx",
                "$relPath/index.js",
                "$relPath/index.tsx"
            )
            for (candidate in candidates) {
                bundle.transpiledAssets[candidate]?.let { code ->
                    return utf8Response(mimeTypeForPath(candidate), code)
                }
                bundle.rawFiles[candidate]?.let { raw ->
                    return utf8Response(mimeTypeForPath(candidate), raw)
                }
            }
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                mapOf("Access-Control-Allow-Origin" to "*"),
                ByteArrayInputStream("// Not found: $relPath".toByteArray(Charsets.UTF_8))
            )
        }

        // 2. Persistent disk cache for ESM CDN / Pyodide / esbuild-wasm assets
        if (cleanUrl.startsWith("https://esm.sh/", ignoreCase = true) ||
            cleanUrl.startsWith("https://cdn.jsdelivr.net/", ignoreCase = true)
        ) {
            val cacheFolder = if (cleanUrl.contains("pyodide", ignoreCase = true)) "pyodide" else "esm"
            VibeDiskAssetCache.readCachedBytes(context, cacheFolder, url)?.let { bytes ->
                return WebResourceResponse(
                    mimeTypeForUrl(cleanUrl),
                    "utf-8",
                    200,
                    "OK",
                    mapOf("Access-Control-Allow-Origin" to "*", "X-Spark-Cache" to "DISK-HIT"),
                    ByteArrayInputStream(bytes)
                )
            }
            // Fetch over HTTPS once and cache atomically to disk for offline reuse
            return runCatching {
                val req = Request.Builder().url(url).get().build()
                cdnHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val bytes = resp.body?.bytes() ?: return null
                    VibeDiskAssetCache.writeCachedBytes(context, cacheFolder, url, bytes)
                    WebResourceResponse(
                        resp.header("Content-Type")?.substringBefore(';') ?: mimeTypeForUrl(cleanUrl),
                        "utf-8",
                        200,
                        "OK",
                        mapOf("Access-Control-Allow-Origin" to "*", "X-Spark-Cache" to "DISK-MISS-STORED"),
                        ByteArrayInputStream(bytes)
                    )
                }
            }.getOrNull()
        }

        return null
    }

    private fun utf8Response(mimeType: String, content: String): WebResourceResponse {
        return WebResourceResponse(
            mimeType,
            "utf-8",
            200,
            "OK",
            mapOf(
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-store"
            ),
            ByteArrayInputStream(content.toByteArray(Charsets.UTF_8))
        )
    }

    private fun mimeTypeForPath(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs", "jsx", "ts", "tsx" -> "application/javascript"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "wasm" -> "application/wasm"
            "md", "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun mimeTypeForUrl(url: String): String {
        return when {
            url.endsWith(".wasm", ignoreCase = true) -> "application/wasm"
            url.endsWith(".css", ignoreCase = true) -> "text/css"
            url.endsWith(".json", ignoreCase = true) -> "application/json"
            else -> "application/javascript"
        }
    }
}
