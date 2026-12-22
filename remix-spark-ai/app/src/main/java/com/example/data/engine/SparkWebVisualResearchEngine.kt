package com.example.data.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.chat.output.SparkPageMediaCache
import com.example.data.gemini.GeminiConstants
import com.example.data.taskspine.SparkArtifactKind
import com.example.data.taskspine.SparkTaskSpine
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.auth.FirebaseAuth
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Truthful status of the remote headless browser screenshot worker.
 */
enum class CloudBrowserStatus {
    CONFIGURED,
    UNAVAILABLE
}

data class CloudBrowserStatusReport(
    val status: CloudBrowserStatus,
    val endpointHost: String? = null,
    val notice: String
)

data class VisualResearchBundle(
    val evidence: List<ResearchVisualEvidence>,
    val capabilityNotice: String?,
    val analyzedCount: Int,
    val promptBlock: String
)

/**
 * Phase D — Advanced Web Research Visual Capture, Multimodal Visual Analysis & Grounded Synthesis.
 *
 * Design principles:
 * 1. ZERO fake screenshots, ZERO fabricated URLs, ZERO mock multimodal descriptions.
 * 2. Strict SSRF & public-HTTPS validation on every remote screenshot or page image request.
 * 3. Every downloaded or rendered image is validated via real magic bytes (JPEG/PNG/WebP),
 *    downscaled safely, persisted to local disk with a SHA-256 checksum, and mirrored to
 *    [SparkTaskSpine] as [SparkArtifactKind.SCREENSHOT_IMAGE].
 * 4. Truthfully distinguishes [ResearchVisualCaptureKind.CLOUD_BROWSER_SCREENSHOT],
 *    [ResearchVisualCaptureKind.ON_DEVICE_WEBVIEW_SCREENSHOT], and
 *    [ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA].
 */
object SparkWebVisualResearchEngine {

    private const val VISUAL_CACHE_DIR = "spark_research_visuals"
    private const val PREFS_NAME = "spark_web_research_browser"
    private const val KEY_BROWSER_ENDPOINT = "browser_screenshot_endpoint"
    private const val MAX_IMAGE_BYTES = 4L * 1024L * 1024L // 4 MB strict per-image cap
    private const val MAX_VISUAL_DIMENSION = 1280
    private const val MAX_EVIDENCE_PER_TASK = 4
    private const val MAX_ANALYZED_VISUALS = 3
    private const val WEBVIEW_WIDTH_PX = 720
    private const val WEBVIEW_HEIGHT_PX = 960
    private const val WEBVIEW_TIMEOUT_MS = 7_500L
    private const val PRIMARY_VISION_TIMEOUT_MS = 25_000L
    private const val FALLBACK_VISION_TIMEOUT_MS = 35_000L

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val primaryVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 1024
                responseMimeType = "application/json"
            }
        )
    }

    private val fallbackVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 1024
                responseMimeType = "application/json"
            }
        )
    }

    /**
     * Strict public-HTTPS + SSRF check used before any screenshot or source-image request.
     * Rejects http://, localhost, loopback, link-local metadata IPs, RFC1918 ranges, `.local`,
     * `data:`, `javascript:`, and `file:` URIs.
     */
    fun isSafeVisualUrl(rawUrl: String?, resolveDns: Boolean = false): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (!clean.startsWith("https://", ignoreCase = true) || clean.length <= 10) return false
        if (clean.substringBefore('?').endsWith(".svg", ignoreCase = true)) return false
        if (!SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(clean)) return false
        return SandboxSecurityValidator.validateExternalUrl(clean, resolveDns = resolveDns).isSafe
    }

    fun getConfiguredBrowserEndpoint(context: Context): String? {
        val dedicated = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BROWSER_ENDPOINT, null)
            ?.trim()
            .orEmpty()
        if (SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(dedicated)) {
            return dedicated.trimEnd('/')
        }
        return SparkCloudCodingWorkspaceClient.getConfiguredEndpoint(context)
    }

    fun setConfiguredBrowserEndpoint(context: Context, endpointUrl: String?): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val clean = endpointUrl?.trim().orEmpty()
        return if (SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(clean)) {
            prefs.edit().putString(KEY_BROWSER_ENDPOINT, clean.trimEnd('/')).apply()
            true
        } else {
            prefs.edit().remove(KEY_BROWSER_ENDPOINT).apply()
            clean.isEmpty()
        }
    }

    fun inspectCloudBrowserStatus(context: Context): CloudBrowserStatusReport {
        val endpoint = getConfiguredBrowserEndpoint(context)
        return if (endpoint != null) {
            val host = runCatching { URI(endpoint).host }.getOrNull() ?: endpoint
            CloudBrowserStatusReport(
                status = CloudBrowserStatus.CONFIGURED,
                endpointHost = host,
                notice = "Cloud browser screenshot worker connected ($host)."
            )
        } else {
            CloudBrowserStatusReport(
                status = CloudBrowserStatus.UNAVAILABLE,
                endpointHost = null,
                notice = "Cloud headless browser screenshots are not configured in this build; Spark uses real on-device capture and verified page visuals when available."
            )
        }
    }

    /**
     * End-to-end Phase D visual research pipeline:
     * 1. Inspects cloud browser availability (truthfully recording notice if unconfigured).
     * 2. Captures real rendered screenshots (Cloud Browser -> On-Device WebView fallback) and/or
     *    downloads verified page visuals from [SparkPageMediaCache] for top opened pages.
     * 3. Runs Gemini multimodal visual analysis on captured visuals when enabled.
     * 4. Records real [SparkArtifactKind.SCREENSHOT_IMAGE] and [SparkArtifactKind.WEB_CITATION]
     *    artifacts to [SparkTaskSpine].
     * 5. Builds the grounded `[VISUAL EVIDENCE & MULTIMODAL GROUNDING]` prompt block.
     */
    suspend fun gatherAndAnalyzeVisualEvidence(
        context: Context,
        conversationId: String,
        researchTaskId: String,
        userQuery: String,
        openedPages: List<WebPageExtract>,
        citations: List<StructuredCitation>,
        enableWebViewScreenshot: Boolean = true,
        enableMultimodalAnalysis: Boolean = true,
        maxEvidence: Int = MAX_EVIDENCE_PER_TASK
    ): VisualResearchBundle {
        val browserStatus = inspectCloudBrowserStatus(context)
        val capabilityNotice = if (browserStatus.status == CloudBrowserStatus.UNAVAILABLE) {
            browserStatus.notice
        } else {
            null
        }

        val captured = mutableListOf<ResearchVisualEvidence>()
        val targetPages = openedPages
            .filter { it.inspectionSucceeded && isSafeVisualUrl(it.finalUrl.ifBlank { it.url }) }
            .distinctBy { it.finalUrl.ifBlank { it.url } }
            .take(maxEvidence.coerceIn(1, MAX_EVIDENCE_PER_TASK))

        for (page in targetPages) {
            currentCoroutineContext().ensureActive()
            if (captured.size >= maxEvidence) break
            val targetUrl = page.finalUrl.ifBlank { page.url }

            // Path 1: Real Cloud Headless Browser Screenshot (only when endpoint configured)
            val cloudShot = if (browserStatus.status == CloudBrowserStatus.CONFIGURED) {
                captureViaCloudBrowser(
                    context = context,
                    pageUrl = targetUrl,
                    domain = page.domain,
                    pageTitle = page.title
                )
            } else {
                null
            }

            if (cloudShot != null) {
                captured.add(cloudShot)
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisualResearchEngine",
                    toolName = "browser_screenshot",
                    operation = "Captured webpage screenshot from ${page.domain}",
                    status = ExecutionStatus.COMPLETED,
                    metadata = mapOf(
                        "url" to targetUrl,
                        "captureKind" to cloudShot.captureKind.wireKey,
                        "sha256" to cloudShot.sha256
                    )
                )
                continue
            }

            // Path 2: Real Verified Page Media harvested from the already-opened HTML page
            val mediaEvidence = fetchVerifiedPageVisualForPage(
                context = context,
                page = page
            )
            if (mediaEvidence != null) {
                captured.add(mediaEvidence)
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisualResearchEngine",
                    toolName = "page_visual_capture",
                    operation = "Captured verified visual from ${page.domain}",
                    status = ExecutionStatus.COMPLETED,
                    metadata = mapOf(
                        "url" to targetUrl,
                        "captureKind" to mediaEvidence.captureKind.wireKey,
                        "sha256" to mediaEvidence.sha256
                    )
                )
                continue
            }

            // Path 3: Real On-Device Offscreen Android WebView Screenshot (bounded timeout)
            if (enableWebViewScreenshot) {
                val webViewShot = captureViaOnDeviceWebView(
                    context = context,
                    pageUrl = targetUrl,
                    domain = page.domain,
                    pageTitle = page.title
                )
                if (webViewShot != null) {
                    captured.add(webViewShot)
                    ActivityEventEngine.recordEvent(
                        conversationId = conversationId,
                        researchTaskId = researchTaskId,
                        agentName = "VisualResearchEngine",
                        toolName = "webview_screenshot",
                        operation = "Captured live page view from ${page.domain}",
                        status = ExecutionStatus.COMPLETED,
                        metadata = mapOf(
                            "url" to targetUrl,
                            "captureKind" to webViewShot.captureKind.wireKey,
                            "sha256" to webViewShot.sha256
                        )
                    )
                }
            }
        }

        // Multimodal Gemini Visual Analysis (never mocks findings if model unavailable)
        val analyzedEvidence = if (enableMultimodalAnalysis && captured.isNotEmpty()) {
            val analyzed = analyzeVisualEvidenceWithGemini(
                userQuery = userQuery,
                evidenceList = captured
            )
            val analyzedWithFindings = analyzed.count { it.visualSummary.isNotBlank() || it.extractedFacts.isNotEmpty() }
            if (analyzedWithFindings > 0) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisualResearchEngine",
                    toolName = "visual_analysis",
                    operation = "Analyzed $analyzedWithFindings visual source${if (analyzedWithFindings == 1) "" else "s"}",
                    status = ExecutionStatus.COMPLETED,
                    metadata = mapOf("analyzedCount" to analyzedWithFindings.toString())
                )
            }
            analyzed
        } else {
            captured
        }

        // Persist real artifacts to SparkTaskSpine
        recordResearchArtifactsToTaskSpine(
            context = context,
            taskId = researchTaskId,
            citations = citations,
            visualEvidence = analyzedEvidence
        )

        val analyzedCount = analyzedEvidence.count { it.visualSummary.isNotBlank() || it.extractedFacts.isNotEmpty() }
        val promptBlock = buildVisualEvidencePromptBlock(
            visualEvidence = analyzedEvidence,
            capabilityNotice = capabilityNotice
        )

        return VisualResearchBundle(
            evidence = analyzedEvidence,
            capabilityNotice = capabilityNotice,
            analyzedCount = analyzedCount,
            promptBlock = promptBlock
        )
    }

    /**
     * Real Cloud Browser Screenshot worker request (`POST <endpoint>/v1/research/screenshot`).
     * Returns null when unconfigured or if the worker fails; never synthesizes a fake image.
     */
    suspend fun captureViaCloudBrowser(
        context: Context,
        pageUrl: String,
        domain: String,
        pageTitle: String
    ): ResearchVisualEvidence? = withContext(Dispatchers.IO) {
        val endpoint = getConfiguredBrowserEndpoint(context) ?: return@withContext null
        if (!isSafeVisualUrl(pageUrl, resolveDns = true)) return@withContext null

        val idToken = runCatching {
            val user = FirebaseAuth.getInstance().currentUser ?: return@runCatching null
            Tasks.await(user.getIdToken(false), 4, TimeUnit.SECONDS)?.token
        }.getOrNull()

        val bodyJson = JSONObject().apply {
            put("url", pageUrl)
            put("viewportWidth", 1280)
            put("viewportHeight", 800)
            put("format", "jpeg")
            put("fullPage", false)
        }.toString()

        val reqBuilder = Request.Builder()
            .url("$endpoint/v1/research/screenshot")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
        if (!idToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $idToken")
        }

        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val json = JSONObject(raw)
                val base64Image = json.optString("imageBase64").trim()
                    .ifBlank { json.optString("screenshotBase64").trim() }
                if (base64Image.isBlank()) return@use null
                val bytes = Base64.decode(base64Image, Base64.DEFAULT)
                validateAndCacheImageBytes(
                    context = context,
                    rawBytes = bytes,
                    sourceUrl = pageUrl,
                    domain = domain,
                    pageTitle = pageTitle.ifBlank { json.optString("title").ifBlank { domain } },
                    captureKind = ResearchVisualCaptureKind.CLOUD_BROWSER_SCREENSHOT,
                    remoteImageUrl = json.optString("imageUrl").takeIf { isSafeVisualUrl(it) },
                    altText = "Rendered webpage screenshot of $domain"
                )
            }
        }.getOrNull()
    }

    /**
     * Fetches the top verified image harvested from an already-opened HTML page via [SparkPageMediaCache].
     */
    suspend fun fetchVerifiedPageVisualForPage(
        context: Context,
        page: WebPageExtract
    ): ResearchVisualEvidence? = withContext(Dispatchers.IO) {
        val pageUrl = page.finalUrl.ifBlank { page.url }
        val harvested = SparkPageMediaCache.getByUrl(pageUrl)
            ?: SparkPageMediaCache.getByUrl(page.url)
            ?: SparkPageMediaCache.getByDomain(page.domain)
            ?: return@withContext null

        val candidates = buildList {
            harvested.ogImageUrl?.let { add(it to page.title) }
            harvested.images
                .sortedByDescending { (if (it.isOgImage) 2000 else 0) + maxOf(it.width, it.height) }
                .forEach { img -> add(img.url to img.alt.ifBlank { img.pageTitle }) }
        }.distinctBy { it.first }.take(3)

        for ((imgUrl, alt) in candidates) {
            currentCoroutineContext().ensureActive()
            if (!isSafeVisualUrl(imgUrl, resolveDns = true)) continue
            val bytes = downloadBoundedImageBytes(imgUrl) ?: continue
            val cached = validateAndCacheImageBytes(
                context = context,
                rawBytes = bytes,
                sourceUrl = pageUrl,
                domain = page.domain,
                pageTitle = page.title,
                captureKind = ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA,
                remoteImageUrl = imgUrl,
                altText = alt
            )
            if (cached != null) return@withContext cached
        }
        null
    }

    /**
     * Real on-device offscreen Android WebView screenshot capture for public HTTPS URLs.
     * Runs safely on Main thread with file/content access disabled and strict SSRF redirect guard.
     * Returns null gracefully in headless/unit-test environments or on timeout.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun captureViaOnDeviceWebView(
        context: Context,
        pageUrl: String,
        domain: String,
        pageTitle: String
    ): ResearchVisualEvidence? {
        if (!isSafeVisualUrl(pageUrl, resolveDns = false)) return null
        val pngBytes = withTimeoutOrNull(WEBVIEW_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                var webView: WebView? = null
                try {
                    val pageReady = CompletableDeferred<Boolean>()
                    val wv = WebView(context.applicationContext)
                    webView = wv
                    wv.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        loadsImagesAutomatically = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val nextUrl = request?.url?.toString().orEmpty()
                            return !isSafeVisualUrl(nextUrl, resolveDns = false)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!pageReady.isCompleted) pageReady.complete(true)
                        }
                    }
                    val widthSpec = View.MeasureSpec.makeMeasureSpec(WEBVIEW_WIDTH_PX, View.MeasureSpec.EXACTLY)
                    val heightSpec = View.MeasureSpec.makeMeasureSpec(WEBVIEW_HEIGHT_PX, View.MeasureSpec.EXACTLY)
                    wv.measure(widthSpec, heightSpec)
                    wv.layout(0, 0, WEBVIEW_WIDTH_PX, WEBVIEW_HEIGHT_PX)
                    wv.loadUrl(pageUrl)

                    val loaded = withTimeoutOrNull(WEBVIEW_TIMEOUT_MS - 1_500L) { pageReady.await() } == true
                    if (!loaded) return@withContext null

                    val bitmap = Bitmap.createBitmap(WEBVIEW_WIDTH_PX, WEBVIEW_HEIGHT_PX, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    wv.draw(canvas)
                    if (isBitmapUniformBlank(bitmap)) {
                        bitmap.recycle()
                        return@withContext null
                    }
                    val baos = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    bitmap.recycle()
                    baos.toByteArray()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching {
                        webView?.stopLoading()
                        webView?.destroy()
                    }
                }
            }
        } ?: return null

        return withContext(Dispatchers.IO) {
            validateAndCacheImageBytes(
                context = context,
                rawBytes = pngBytes,
                sourceUrl = pageUrl,
                domain = domain,
                pageTitle = pageTitle,
                captureKind = ResearchVisualCaptureKind.ON_DEVICE_WEBVIEW_SCREENSHOT,
                remoteImageUrl = null,
                altText = "Live page capture of $domain"
            )
        }
    }

    /**
     * Validates raw image bytes via magic-byte header inspection (JPEG/PNG/WebP), enforces the
     * 4 MB limit, safely decodes/downscales to <= 1280px JPEG when Android Bitmap decoding is
     * available, and writes the file deterministically to `filesDir/spark_research_visuals/`.
     * Rejects HTML, text, SVG, empty, or corrupted payloads.
     */
    fun validateAndCacheImageBytes(
        context: Context,
        rawBytes: ByteArray,
        sourceUrl: String,
        domain: String,
        pageTitle: String,
        captureKind: ResearchVisualCaptureKind,
        remoteImageUrl: String? = null,
        altText: String = ""
    ): ResearchVisualEvidence? {
        if (rawBytes.isEmpty() || rawBytes.size.toLong() > MAX_IMAGE_BYTES) return null
        if (!isSafeVisualUrl(sourceUrl, resolveDns = false)) return null
        if (remoteImageUrl != null && !isSafeVisualUrl(remoteImageUrl, resolveDns = false)) return null

        val detectedMime = VisionService.detectImageMimeTypeFromMagicBytes(rawBytes) ?: return null
        if (detectedMime !in setOf("image/jpeg", "image/png", "image/webp")) return null

        var finalBytes = rawBytes
        var finalMime = detectedMime
        var width = 0
        var height = 0

        val decoded = runCatching {
            decodeScaledBitmapSafely(rawBytes, maxDimension = MAX_VISUAL_DIMENSION)
        }.getOrNull()

        if (decoded != null && decoded.width > 0 && decoded.height > 0) {
            width = decoded.width
            height = decoded.height
            val transcoded = runCatching {
                val out = ByteArrayOutputStream()
                decoded.compress(Bitmap.CompressFormat.JPEG, 84, out)
                out.toByteArray()
            }.getOrNull()
            decoded.recycle()
            if (transcoded != null && transcoded.isNotEmpty() &&
                VisionService.detectImageMimeTypeFromMagicBytes(transcoded) == "image/jpeg"
            ) {
                finalBytes = transcoded
                finalMime = "image/jpeg"
            }
        }

        val sha256 = sha256Hex(finalBytes)
        val ext = when (finalMime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val cacheDir = File(context.applicationContext.filesDir, VISUAL_CACHE_DIR).apply { mkdirs() }
        val outFile = File(cacheDir, "${sha256.take(24)}.$ext")
        runCatching {
            if (!outFile.exists() || outFile.length() != finalBytes.size.toLong()) {
                outFile.writeBytes(finalBytes)
            }
        }.onFailure {
            return null
        }

        return ResearchVisualEvidence(
            sourceUrl = sourceUrl,
            domain = domain.ifBlank { runCatching { URI(sourceUrl).host?.removePrefix("www.") }.getOrNull().orEmpty() },
            pageTitle = pageTitle.ifBlank { domain },
            captureKind = captureKind,
            localFilePath = outFile.absolutePath,
            remoteImageUrl = remoteImageUrl,
            mimeType = finalMime,
            sha256 = sha256,
            byteSize = finalBytes.size.toLong(),
            width = width,
            height = height,
            altText = altText.take(180)
        )
    }

    /**
     * Real Gemini multimodal visual analysis via Firebase AI Logic with automatic flash-lite failover.
     * Inspects up to [MAX_ANALYZED_VISUALS] locally cached visual files alongside the user's question.
     * NEVER fabricates findings if the model call fails or times out.
     */
    suspend fun analyzeVisualEvidenceWithGemini(
        userQuery: String,
        evidenceList: List<ResearchVisualEvidence>
    ): List<ResearchVisualEvidence> = withContext(Dispatchers.IO) {
        if (evidenceList.isEmpty()) return@withContext emptyList()
        val toAnalyze = evidenceList.take(MAX_ANALYZED_VISUALS)
        val validFiles = toAnalyze.mapNotNull { ev ->
            val file = File(ev.localFilePath)
            if (!file.exists() || file.length() <= 0L || file.length() > MAX_IMAGE_BYTES) null
            else ev to file.readBytes()
        }
        if (validFiles.isEmpty()) return@withContext evidenceList

        val prompt = buildString {
            appendLine("You are Spark's visual research verifier. Inspect ONLY what is genuinely visible in the attached web research images.")
            appendLine("User query: ${userQuery.take(300)}")
            appendLine("Attached images (in order):")
            validFiles.forEachIndexed { idx, (ev, _) ->
                appendLine("Image ${idx + 1}: domain=${ev.domain} | title=${ev.pageTitle.take(100)} | kind=${ev.captureKind.wireKey}")
            }
            appendLine(
                """
                Return strictly a JSON array of objects with schema:
                [{"index": 1, "summary": "one concise sentence of visible visual content", "facts": ["concrete visible metric, chart value, UI detail, or price"]}]
                Rules:
                - Describe ONLY what is directly readable/visible in the image. Never guess unseen text or invent URLs.
                - Keep each summary under 160 characters and at most 3 short facts per image.
                """.trimIndent()
            )
        }

        val requestContent = content("user") {
            validFiles.forEach { (ev, bytes) ->
                val bmp = runCatching { decodeScaledBitmapSafely(bytes, maxDimension = MAX_VISUAL_DIMENSION) }.getOrNull()
                if (bmp != null) {
                    image(bmp)
                } else {
                    inlineData(bytes, ev.mimeType)
                }
            }
            text(prompt)
        }

        val rawResponse = try {
            withTimeout(PRIMARY_VISION_TIMEOUT_MS) {
                primaryVisionModel.generateContent(requestContent).text
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            try {
                withTimeout(FALLBACK_VISION_TIMEOUT_MS) {
                    fallbackVisionModel.generateContent(requestContent).text
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }

        if (rawResponse.isNullOrBlank()) {
            return@withContext evidenceList
        }

        val parsedFindings = parseVisualAnalysisJson(rawResponse)
        if (parsedFindings.isEmpty()) return@withContext evidenceList

        val analyzedById = validFiles.mapIndexedNotNull { idx, (ev, _) ->
            val finding = parsedFindings[idx + 1] ?: return@mapIndexedNotNull null
            ev.id to ev.copy(
                visualSummary = finding.first,
                extractedFacts = finding.second
            )
        }.toMap()

        evidenceList.map { ev -> analyzedById[ev.id] ?: ev }
    }

    internal fun parseVisualAnalysisJson(raw: String): Map<Int, Pair<String, List<String>>> {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val arrayStart = trimmed.indexOf('[')
        val arrayEnd = trimmed.lastIndexOf(']')
        if (arrayStart < 0 || arrayEnd <= arrayStart) return emptyMap()
        val jsonSlice = trimmed.substring(arrayStart, arrayEnd + 1)

        return runCatching {
            val arr = JSONArray(jsonSlice)
            val result = LinkedHashMap<Int, Pair<String, List<String>>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val idx = obj.optInt("index", i + 1)
                val summary = obj.optString("summary").trim().take(200)
                val factsArr = obj.optJSONArray("facts")
                val facts = buildList {
                    if (factsArr != null) {
                        for (j in 0 until minOf(factsArr.length(), 4)) {
                            val f = factsArr.optString(j).trim().take(140)
                            if (f.isNotBlank()) add(f)
                        }
                    }
                }
                if (summary.isNotBlank() || facts.isNotEmpty()) {
                    result[idx] = summary to facts
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    /**
     * Builds the grounded prompt injection block so the final answer integrates real visual
     * findings and cites exact source URLs without ever inventing screenshots.
     */
    fun buildVisualEvidencePromptBlock(
        visualEvidence: List<ResearchVisualEvidence>,
        capabilityNotice: String?
    ): String {
        if (visualEvidence.isEmpty() && capabilityNotice.isNullOrBlank()) return ""
        return buildString {
            appendLine("[VISUAL EVIDENCE & MULTIMODAL GROUNDING]")
            if (!capabilityNotice.isNullOrBlank()) {
                appendLine("Visual Capture Capability Note: $capabilityNotice")
            }
            if (visualEvidence.isNotEmpty()) {
                appendLine("Verified visual artifacts captured (${visualEvidence.size}):")
                visualEvidence.forEachIndexed { idx, ev ->
                    appendLine(
                        "- [Visual ${idx + 1}] (${ev.captureKind.badgeLabel}) ${ev.pageTitle} — ${ev.domain} (${ev.sourceUrl})"
                    )
                    if (ev.visualSummary.isNotBlank()) {
                        appendLine("  Visual Analysis: ${ev.visualSummary}")
                    } else if (ev.altText.isNotBlank()) {
                        appendLine("  Verified Image Context: ${ev.altText}")
                    }
                    if (ev.extractedFacts.isNotEmpty()) {
                        appendLine("  Visible Visual Facts: ${ev.extractedFacts.joinToString(" | ")}")
                    }
                }
                appendLine("Ground any visual references strictly in the verified visual artifacts above and never claim to have seen uncaptured pages.")
            }
            appendLine("[/VISUAL EVIDENCE & MULTIMODAL GROUNDING]")
        }
    }

    /**
     * Mirrors real opened citations and captured visual files to [SparkTaskSpine] so task history
     * and artifact audit logs remain durable and inspectable.
     */
    suspend fun recordResearchArtifactsToTaskSpine(
        context: Context,
        taskId: String,
        citations: List<StructuredCitation>,
        visualEvidence: List<ResearchVisualEvidence>
    ) {
        citations.take(12).forEach { citation ->
            runCatching {
                SparkTaskSpine.recordArtifact(
                    context = context,
                    taskId = taskId,
                    kind = SparkArtifactKind.WEB_CITATION,
                    title = citation.title.ifBlank { citation.domain },
                    pathOrUrl = citation.url,
                    mimeType = "text/html",
                    metadataJson = JSONObject().apply {
                        put("domain", citation.domain)
                        put("index", citation.index)
                        citation.publishedDate?.let { put("publishedDate", it) }
                    }.toString()
                )
            }
        }

        visualEvidence.forEach { visual ->
            runCatching {
                SparkTaskSpine.recordArtifact(
                    context = context,
                    taskId = taskId,
                    kind = SparkArtifactKind.SCREENSHOT_IMAGE,
                    title = "${visual.captureKind.badgeLabel}: ${visual.domain}",
                    pathOrUrl = visual.localFilePath,
                    mimeType = visual.mimeType,
                    explicitChecksum = visual.sha256,
                    byteSize = visual.byteSize,
                    metadataJson = JSONObject().apply {
                        put("sourceUrl", visual.sourceUrl)
                        put("domain", visual.domain)
                        put("captureKind", visual.captureKind.wireKey)
                        if (visual.visualSummary.isNotBlank()) put("visualSummary", visual.visualSummary)
                    }.toString()
                )
            }
        }
    }

    private fun downloadBoundedImageBytes(url: String): ByteArray? {
        if (!isSafeVisualUrl(url, resolveDns = true)) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36")
                .header("Accept", "image/webp,image/jpeg,image/png,*/*;q=0.5")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val finalUrl = resp.request.url.toString()
                if (!isSafeVisualUrl(finalUrl, resolveDns = false)) return@use null
                val contentLength = resp.body?.contentLength() ?: -1L
                if (contentLength > MAX_IMAGE_BYTES) return@use null
                val stream = resp.body?.byteStream() ?: return@use null
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES) return@use null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        }.getOrNull()
    }

    private fun isBitmapUniformBlank(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return true
        val sampleCols = 6
        val sampleRows = 6
        val firstPixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        for (x in 0 until sampleCols) {
            for (y in 0 until sampleRows) {
                val px = ((x + 0.5f) / sampleCols * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                val py = ((y + 0.5f) / sampleRows * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                if (bitmap.getPixel(px, py) != firstPixel) return false
            }
        }
        return true
    }

    private fun decodeScaledBitmapSafely(rawBytes: ByteArray, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while ((rawW / sampleSize) > maxDimension * 2 || (rawH / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val largest = maxOf(decoded.width, decoded.height)
        if (largest <= maxDimension) return decoded

        val scale = maxDimension.toFloat() / largest.toFloat()
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> String.format(Locale.US, "%02x", b) }
    }
}
