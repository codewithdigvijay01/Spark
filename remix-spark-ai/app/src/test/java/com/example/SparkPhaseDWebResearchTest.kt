package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.engine.ActivityEvent
import com.example.data.engine.CloudBrowserStatus
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.ResearchVisualCaptureKind
import com.example.data.engine.ResearchVisualEvidence
import com.example.data.engine.SparkResultVerifier
import com.example.data.engine.SparkWebVisualResearchEngine
import com.example.data.engine.StructuredCitation
import com.example.data.gemini.WebSourceChip
import com.example.data.taskspine.SparkArtifactKind
import com.example.data.taskspine.SparkTaskSpine
import com.example.data.taskspine.SparkTaskType
import com.example.ui.components.SparkUnifiedResearchPresenter
import com.example.ui.screens.main.ChatMessage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SparkPhaseDWebResearchTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkWebVisualResearchEngine.setConfiguredBrowserEndpoint(context, null)
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
    }

    @After
    fun tearDown() {
        SparkWebVisualResearchEngine.setConfiguredBrowserEndpoint(context, null)
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
    }

    @Test
    fun ssrfAndPublicHttpsValidation_blocksPrivateAndNonHttpsUrls() {
        val blockedUrls = listOf(
            "",
            "http://example.com/photo.jpg",
            "https://localhost/image.png",
            "https://127.0.0.1/secret.png",
            "https://169.254.169.254/latest/meta-data",
            "https://10.0.0.5/internal.jpg",
            "https://192.168.1.10/cam.jpg",
            "https://printer.local/status.png",
            "file:///etc/passwd",
            "data:image/png;base64,AAAA",
            "javascript:alert(1)",
            "https://example.com/vector.svg"
        )
        blockedUrls.forEach { url ->
            assertFalse("Expected URL to be blocked: $url", SparkWebVisualResearchEngine.isSafeVisualUrl(url))
        }

        assertTrue(SparkWebVisualResearchEngine.isSafeVisualUrl("https://developer.android.com/static/images/hero.png"))
        assertTrue(SparkWebVisualResearchEngine.isSafeVisualUrl("https://en.wikipedia.org/wiki/Kotlin"))
    }

    @Test
    fun cloudBrowserStatus_isTruthfullyUnavailableWhenUnconfigured_andNeverFabricatesScreenshot() = runBlocking {
        val status = SparkWebVisualResearchEngine.inspectCloudBrowserStatus(context)
        assertEquals(CloudBrowserStatus.UNAVAILABLE, status.status)
        assertNull(status.endpointHost)
        assertTrue(status.notice.contains("not configured", ignoreCase = true))

        val shot = SparkWebVisualResearchEngine.captureViaCloudBrowser(
            context = context,
            pageUrl = "https://developer.android.com",
            domain = "developer.android.com",
            pageTitle = "Android Developers"
        )
        assertNull(shot)

        assertFalse(SparkWebVisualResearchEngine.setConfiguredBrowserEndpoint(context, "http://127.0.0.1:8080"))
        assertTrue(SparkWebVisualResearchEngine.setConfiguredBrowserEndpoint(context, "https://browser.spark-cloud.dev"))
        val configured = SparkWebVisualResearchEngine.inspectCloudBrowserStatus(context)
        assertEquals(CloudBrowserStatus.CONFIGURED, configured.status)
        assertEquals("browser.spark-cloud.dev", configured.endpointHost)
    }

    @Test
    fun validateAndCacheImageBytes_validatesMagicBytes_rejectsHtml_andPersistsWithSha256() {
        val htmlBytes = "<html><body>Access Denied</body></html>".toByteArray(Charsets.UTF_8)
        assertNull(
            SparkWebVisualResearchEngine.validateAndCacheImageBytes(
                context = context,
                rawBytes = htmlBytes,
                sourceUrl = "https://developer.android.com/releases",
                domain = "developer.android.com",
                pageTitle = "Releases",
                captureKind = ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA
            )
        )

        // Minimal valid PNG header + payload bytes
        val pngHeaderBytes = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        )
        val cached = SparkWebVisualResearchEngine.validateAndCacheImageBytes(
            context = context,
            rawBytes = pngHeaderBytes,
            sourceUrl = "https://developer.android.com/releases",
            domain = "developer.android.com",
            pageTitle = "Android Releases",
            captureKind = ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA,
            remoteImageUrl = "https://developer.android.com/img/release-chart.png",
            altText = "Release chart"
        )
        assertNotNull(cached)
        val evidence = cached!!
        assertEquals("image/png", evidence.mimeType)
        assertEquals(ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA, evidence.captureKind)
        assertEquals(SparkWebVisualResearchEngine.sha256Hex(pngHeaderBytes), evidence.sha256)
        val persistedFile = File(evidence.localFilePath)
        assertTrue(persistedFile.exists())
        assertEquals(pngHeaderBytes.size.toLong(), persistedFile.length())

        // Unsafe source URL must be rejected even with valid image bytes
        assertNull(
            SparkWebVisualResearchEngine.validateAndCacheImageBytes(
                context = context,
                rawBytes = pngHeaderBytes,
                sourceUrl = "https://127.0.0.1/private",
                domain = "127.0.0.1",
                pageTitle = "Private",
                captureKind = ResearchVisualCaptureKind.CLOUD_BROWSER_SCREENSHOT
            )
        )
    }

    @Test
    fun parseVisualAnalysisJson_extractsSummariesAndFacts_andHandlesMalformedSafely() {
        val fencedJson = """
            ```json
            [
              {
                "index": 1,
                "summary": "Benchmark bar chart showing Kotlin 2.1 compile speedup across 4 modules.",
                "facts": ["Incremental build time: 1.8s", "K2 compiler enabled"]
              },
              {
                "index": 2,
                "summary": "Pricing comparison table listing Pro tier at $19/month.",
                "facts": ["Pro tier: $19/month"]
              }
            ]
            ```
        """.trimIndent()

        val parsed = SparkWebVisualResearchEngine.parseVisualAnalysisJson(fencedJson)
        assertEquals(2, parsed.size)
        assertTrue(parsed[1]!!.first.contains("Kotlin 2.1"))
        assertEquals(2, parsed[1]!!.second.size)
        assertEquals("Pro tier: $19/month", parsed[2]!!.second.first())

        assertTrue(SparkWebVisualResearchEngine.parseVisualAnalysisJson("not valid json at all").isEmpty())
    }

    @Test
    fun groundedPromptBlockAndResultVerifier_enforceRealCitationsAndVisualAttribution() {
        val visual = ResearchVisualEvidence(
            sourceUrl = "https://kotlinlang.org/docs/whatsnew.html",
            domain = "kotlinlang.org",
            pageTitle = "What's New in Kotlin",
            captureKind = ResearchVisualCaptureKind.CLOUD_BROWSER_SCREENSHOT,
            localFilePath = "/tmp/fake_shot.jpg",
            sha256 = "abc123",
            visualSummary = "Official release banner highlighting Kotlin compiler performance gains.",
            extractedFacts = listOf("K2 compiler default", "2x faster compilation")
        )

        val block = SparkWebVisualResearchEngine.buildVisualEvidencePromptBlock(
            visualEvidence = listOf(visual),
            capabilityNotice = "Cloud headless browser screenshots are not configured in this build."
        )
        assertTrue(block.contains("[VISUAL EVIDENCE & MULTIMODAL GROUNDING]"))
        assertTrue(block.contains("Page Screenshot"))
        assertTrue(block.contains("kotlinlang.org"))
        assertTrue(block.contains("K2 compiler default"))
        assertTrue(block.contains("not configured"))

        val verifiedSources = listOf(
            WebSourceChip(
                title = "What's New in Kotlin",
                uri = "https://kotlinlang.org/docs/whatsnew.html",
                domain = "kotlinlang.org"
            )
        )
        val groundedReport = SparkResultVerifier.verify(
            responseText = "According to https://kotlinlang.org/docs/whatsnew.html, K2 is enabled by default.",
            activityEvents = emptyList(),
            verifiedSources = verifiedSources,
            webSearchAllowed = true
        )
        assertTrue(groundedReport.passed)

        val ungroundedReport = SparkResultVerifier.verify(
            responseText = "See https://fabricated-source.example/fake-report for details.",
            activityEvents = emptyList(),
            verifiedSources = verifiedSources,
            webSearchAllowed = true
        )
        assertFalse(ungroundedReport.passed)
        assertTrue(ungroundedReport.unverifiedClaimedUrls.contains("https://fabricated-source.example/fake-report"))
    }

    @Test
    fun recordResearchArtifactsToTaskSpine_persistsCitationsAndVisualArtifacts() = runBlocking {
        val taskId = "phase_d_task_${System.currentTimeMillis()}"
        SparkTaskSpine.createOrResumeTask(
            context = context,
            taskId = taskId,
            conversationId = "conv_phase_d",
            type = SparkTaskType.WEB_RESEARCH,
            title = "Research Kotlin Multiplatform"
        )

        val citation = StructuredCitation(
            index = 1,
            title = "Kotlin Multiplatform Docs",
            url = "https://kotlinlang.org/docs/multiplatform.html",
            domain = "kotlinlang.org",
            publishedDate = "2026-04-01"
        )
        val visual = ResearchVisualEvidence(
            sourceUrl = citation.url,
            domain = citation.domain,
            pageTitle = citation.title,
            captureKind = ResearchVisualCaptureKind.VERIFIED_PAGE_MEDIA,
            localFilePath = File(context.filesDir, "spark_research_visuals/sample.jpg").absolutePath,
            sha256 = "deadbeef0123456789",
            byteSize = 2048L,
            visualSummary = "Architecture diagram showing shared Kotlin core."
        )

        SparkWebVisualResearchEngine.recordResearchArtifactsToTaskSpine(
            context = context,
            taskId = taskId,
            citations = listOf(citation),
            visualEvidence = listOf(visual)
        )

        val snapshot = SparkTaskSpine.loadSnapshot(context, taskId)
        assertNotNull(snapshot)
        val artifacts = snapshot!!.artifacts
        assertTrue(artifacts.any { it.kind == SparkArtifactKind.WEB_CITATION && it.pathOrUrl == citation.url })
        assertTrue(
            artifacts.any {
                it.kind == SparkArtifactKind.SCREENSHOT_IMAGE &&
                    it.sha256Checksum == "deadbeef0123456789" &&
                    it.byteSize == 2048L
            }
        )
    }

    @Test
    fun unifiedResearchPresenter_surfacesVisualCountsCapabilityNoticeAndErrors() {
        val visualA = ResearchVisualEvidence(
            id = "v1",
            sourceUrl = "https://developer.android.com",
            domain = "developer.android.com",
            pageTitle = "Android Developers",
            captureKind = ResearchVisualCaptureKind.ON_DEVICE_WEBVIEW_SCREENSHOT,
            localFilePath = "/tmp/v1.jpg",
            sha256 = "hash_v1",
            visualSummary = "Android release timeline diagram."
        )
        val duplicateVisualA = visualA.copy(id = "v1_dup")

        val message = ChatMessage(
            id = "msg_phase_d",
            isUser = false,
            text = "Summary",
            webSearchQueries = listOf("android release timeline", "android release timeline"),
            groundingSources = listOf(
                WebSourceChip("Android Developers", "https://developer.android.com", "developer.android.com")
            ),
            activityEvents = listOf(
                ActivityEvent(
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "BrowserAgent",
                    toolName = "browser_inspect",
                    operation = "Failed to open paywalled site",
                    status = ExecutionStatus.FAILED
                )
            ),
            visualEvidence = listOf(visualA, duplicateVisualA),
            visualCapabilityNotice = "Cloud headless browser screenshots are not configured in this build."
        )

        val model = SparkUnifiedResearchPresenter.buildModel(
            message = message,
            isLiveGenerating = false,
            elapsedMs = 4_200L
        )
        assertEquals("Searched 1 source", model.headline)
        assertEquals(1, model.visualEvidence.size)
        assertEquals(1, model.analyzedVisualCount)
        assertEquals(1, model.unreachableCount)
        assertTrue(model.subtitle.contains("4s"))
        assertTrue(model.subtitle.contains("1 query"))
        assertTrue(model.subtitle.contains("1 screenshot"))
        assertTrue(model.subtitle.contains("1 unreachable"))
        assertNotNull(model.visualCapabilityNotice)
    }
}
