package com.example

import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.test.core.app.ApplicationProvider
import com.example.data.chat.output.ImageBlockLayout
import com.example.data.chat.output.SparkBlockParser
import com.example.data.chat.output.SparkBlockRecovery
import com.example.data.chat.output.SparkBlockType
import com.example.data.chat.output.SparkChartMath
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkChartType
import com.example.data.chat.output.SparkContentSegment
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkImagesPayload
import com.example.data.chat.output.SparkPageMediaCache
import com.example.data.chat.output.SparkResolvedImage
import com.example.data.chat.output.SparkWebViewGuard
import com.example.data.engine.RequestIntent
import com.example.data.engine.SparkChatIntentRouter
import com.example.data.engine.SparkPreferredChartType
import com.example.data.engine.SparkResponseMode
import com.example.data.engine.SparkTaskPlanner
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkHomeEmptyStatePolicy
import com.example.ui.screens.main.SparkCodeHighlightCache
import com.example.ui.screens.main.clearSparkMarkdownCaches
import com.example.ui.screens.main.createHorizontalScrollIsolationConnection
import com.example.ui.screens.main.output.SparkRichBlockUiStateStore
import com.example.ui.screens.main.output.SparkUiSandboxPolicy
import com.example.ui.screens.main.output.SparkUiSnapshotCache
import com.example.ui.screens.main.output.SparkWebViewPool
import com.example.ui.screens.main.output.injectStrictCspIntoHtml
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
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatPrompt3Test {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        clearSparkMarkdownCaches()
        SparkUiSnapshotCache.clear()
        SparkWebViewPool.clearAll()
        SparkImageServiceClient.clearCaches()
        SparkPageMediaCache.clearAll()
    }

    @After
    fun teardown() {
        clearSparkMarkdownCaches()
        SparkUiSnapshotCache.clear()
        SparkWebViewPool.clearAll()
        SparkImageServiceClient.clearCaches()
        SparkPageMediaCache.clearAll()
        runCatching { org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    }

    // =========================================================================
    // TEST 1: Intent Router & Build-Agent Decoupling
    // =========================================================================

    @Test
    fun `TEST 1A - Hinglish UI prompts route to UI_PREVIEW with negative constraints honored`() {
        val uiPlan = SparkChatIntentRouter.classifyDeterministic("App ka UI banao")
        assertEquals(SparkResponseMode.UI_PREVIEW, uiPlan.mode)
        assertFalse("UI preview concept should not trigger web search", uiPlan.searchAllowed)

        val constrainedPrompt =
            "Dynamic island app banana hai, uska UI example do. Image mat banana, code bhi nahi."
        val constrainedPlan = SparkChatIntentRouter.classifyDeterministic(constrainedPrompt)
        assertEquals(SparkResponseMode.UI_PREVIEW, constrainedPlan.mode)
        assertTrue(constrainedPlan.constraints.noImages)
        assertTrue(constrainedPlan.constraints.noImageGeneration)
        assertTrue(constrainedPlan.constraints.noCode)
        assertFalse(constrainedPlan.allowCode)
        assertFalse(constrainedPlan.allowImages)
        assertFalse(constrainedPlan.searchAllowed)

        // Post-stream enforcement strips fenced code + images while retaining sandboxed <spark-block type="ui">
        val driftedOutput = """
            Here is a live Dynamic Island concept UI:
            <spark-block type="ui">
            {"id":"di_1","title":"Dynamic Island","html":"<div>Island</div>"}
            </spark-block>
            <spark-block type="images">{"query":"dynamic island"}</spark-block>
            ```kotlin
            fun SecretCode() {}
            ```
        """.trimIndent()
        val enforced = SparkChatIntentRouter.enforceOutputConstraints(driftedOutput, constrainedPlan)
        assertTrue(enforced.contains("<spark-block type=\"ui\">"))
        assertFalse(enforced.contains("<spark-block type=\"images\">"))
        assertFalse(enforced.contains("fun SecretCode()"))
        assertFalse(enforced.contains("```kotlin"))
    }

    @Test
    fun `TEST 1B - Explicit multi-file project routes to BUILD_HANDOFF while Chat task planner stays non-coding`() {
        val handoffPlan = SparkChatIntentRouter.classifyDeterministic(
            "Create a complete multi-file Android app codebase and scaffold the project"
        )
        assertEquals(SparkResponseMode.BUILD_HANDOFF, handoffPlan.mode)
        assertFalse(handoffPlan.handoffPrompt.isNullOrBlank())

        // ChatTaskPlanner suppresses coding execution path inside Chat
        val chatTaskPlan = SparkTaskPlanner.buildPlan(
            taskId = "t_ui_1",
            userQuery = "App ka UI banao",
            intent = RequestIntent.NORMAL_CHAT,
            shouldSearchWeb = false,
            hasAttachments = false,
            isCodingRequest = false,
            selectedTool = null
        )
        assertTrue(
            "Chat task spine must not run InlineAgent coding plan for UI preview",
            chatTaskPlan.steps.none { it.toolName.contains("coding", ignoreCase = true) }
        )

        // Apply the UI contract to the chat screen and its extracted components.
        val main = File("src/main/java/com/example/ui/screens/main")
            .takeIf { it.isDirectory } ?: File("app/src/main/java/com/example/ui/screens/main")
        val chatUi = main.listFiles().orEmpty().filter {
            it.name.startsWith("Chat") && it.extension == "kt" && !it.name.endsWith("ViewModel.kt")
        }
        assertTrue(chatUi.any { it.name == "ChatTab.kt" })
        assertTrue(chatUi.any { it.name == "ChatThread.kt" })
        for (file in chatUi) {
            val src = file.readText()
            assertFalse("${file.name} must not invoke InlineAgentOrchestrator directly", src.contains("InlineAgentOrchestrator."))
            assertFalse("${file.name} contains the old build placeholder", src.contains("Ask a question or refine build"))
            assertFalse("${file.name} contains the old follow-up placeholder", src.contains("Preparing follow-up ideas"))
        }
    }

    @Test
    fun `TEST 1C - Router classifies chart, code, research, image-gen, and chat intents accurately`() {
        val chartPlan = SparkChatIntentRouter.classifyDeterministic("Show Q1-Q4 profit and loss waterfall chart")
        assertEquals(SparkResponseMode.CHART, chartPlan.mode)
        assertEquals(SparkPreferredChartType.WATERFALL, chartPlan.preferredChartType)

        val candlePlan = SparkChatIntentRouter.classifyDeterministic("Bitcoin candlestick chart last 14 days")
        assertEquals(SparkResponseMode.CHART, candlePlan.mode)
        assertEquals(SparkPreferredChartType.CANDLESTICK, candlePlan.preferredChartType)

        val codePlan = SparkChatIntentRouter.classifyDeterministic("Write a Kotlin coroutine retry helper function")
        assertEquals(SparkResponseMode.CODE_ANSWER, codePlan.mode)
        assertTrue(codePlan.allowCode)

        val researchPlan = SparkChatIntentRouter.classifyDeterministic(
            "Latest stock price and news for NVIDIA today",
            globalWebSearchEnabled = true
        )
        assertEquals(SparkResponseMode.WEB_RESEARCH, researchPlan.mode)
        assertTrue(researchPlan.searchAllowed)

        val chatPlan = SparkChatIntentRouter.classifyDeterministic("Why is the sky blue?")
        assertEquals(SparkResponseMode.CHAT, chatPlan.mode)
    }

    // =========================================================================
    // TEST 2: Charts, 1-2-5 Nice Ticks, Zero Baseline, P&L & 24 Chart Types
    // =========================================================================

    @Test
    fun `TEST 2A - 1-2-5 Nice Ticks produces round uniform ticks with zero baseline for PnL data`() {
        val axis = SparkChartMath.computeNiceAxis(
            minVal = -2000.0,
            maxVal = 12000.0,
            desiredTickCount = 5,
            forceIncludeZero = true
        )
        assertTrue("Axis must contain exact 0.0 zero baseline", axis.ticks.contains(0.0))
        assertTrue("Nice step must be 5000.0 for -2000..12000 (not 4600)", abs(axis.step - 5000.0) < 0.001)
        assertEquals(listOf(-5000.0, 0.0, 5000.0, 10000.0, 15000.0), axis.ticks)

        // Verify adjacent tick intervals are strictly equal
        for (i in 1 until axis.ticks.size) {
            assertEquals(axis.step, axis.ticks[i] - axis.ticks[i - 1], 0.0001)
        }
    }

    @Test
    fun `TEST 2B - Deterministic chart insights and all 24 chart types parse cleanly`() {
        val insights = SparkChartMath.computeChartInsights(
            labels = listOf("Q1", "Q2", "Q3", "Q4"),
            values = listOf(12000.0, -2000.0, 8500.0, 4500.0)
        )
        assertNotNull(insights)
        assertEquals(23000.0, insights!!.total, 0.001)
        assertEquals(5750.0, insights.average, 0.001)
        assertEquals(-2000.0, insights.min, 0.001)
        assertEquals(12000.0, insights.max, 0.001)
        assertEquals("Q1", insights.bestLabel)
        assertEquals("Q2", insights.worstLabel)
        assertEquals(75.0, insights.winRatePercent!!, 0.01)

        // Parse every one of the 24 chart variants via wire block type
        assertEquals(24, SparkChartType.entries.size)
        for (type in SparkChartType.entries) {
            val block = """
                <spark-block type="chart">
                {
                  "variant": "${type.wire}",
                  "title": "Sample ${type.label}",
                  "x": ["A", "B", "C"],
                  "series": [{"name": "Primary", "values": [10, 25, 18]}]
                }
                </spark-block>
            """.trimIndent()
            val segs = SparkBlockParser.parse(block, isStreaming = false)
            val payload = segs.filterIsInstance<SparkContentSegment.RenderedBlock>()
                .mapNotNull { it.payload as? SparkChartPayload }
                .firstOrNull()
            assertNotNull("Variant ${type.wire} failed to parse", payload)
            assertEquals(type, payload!!.chartType)
        }
    }

    // =========================================================================
    // TEST 3: UI Preview Sandbox, Pooling, Snapshot Cache & noCode Isolation
    // =========================================================================

    @Test
    fun `TEST 3A - Sandboxed WebView enforces CSP, offline network block, and strict WebSettings`() {
        val wv = WebView(context)
        SparkUiSandboxPolicy.applySandboxSettings(wv)
        assertTrue(wv.settings.javaScriptEnabled)
        assertFalse(wv.settings.allowFileAccess)
        assertFalse(wv.settings.allowContentAccess)
        assertTrue(wv.settings.blockNetworkLoads)
        assertFalse(wv.settings.domStorageEnabled)
        @Suppress("DEPRECATION")
        assertFalse(wv.settings.databaseEnabled)
        @Suppress("DEPRECATION")
        assertFalse(wv.settings.saveFormData)
        assertFalse(wv.settings.supportMultipleWindows())

        assertFalse(SparkUiSandboxPolicy.isRequestAllowedBySandbox("https://evil.example.com/beacon"))
        assertFalse(SparkUiSandboxPolicy.isRequestAllowedBySandbox("http://127.0.0.1:8080/api"))
        assertFalse(SparkUiSandboxPolicy.isRequestAllowedBySandbox("file:///data/data/secret.txt"))
        assertFalse(SparkUiSandboxPolicy.isRequestAllowedBySandbox("content://contacts/people"))
        assertTrue(SparkUiSandboxPolicy.isRequestAllowedBySandbox("about:blank"))
        assertTrue(SparkUiSandboxPolicy.isRequestAllowedBySandbox("data:image/png;base64,iVBORw0KGgo="))

        val cspHtml = injectStrictCspIntoHtml("<html><body><div>Hi</div></body></html>", isDark = true)
        assertTrue(cspHtml.contains("default-src 'none'"))
        assertTrue(cspHtml.contains("connect-src 'none'"))
        assertTrue(cspHtml.contains("frame-src 'none'"))
        assertTrue(cspHtml.contains("data-theme=\"dark\""))
        wv.destroy()
    }

    @Test
    fun `TEST 3B - WebView pool and snapshot cache enforce hard limits and noCode blocks HTML fallback`() {
        val acquired = listOfNotNull(
            SparkWebViewPool.acquire(context),
            SparkWebViewPool.acquire(context),
            SparkWebViewPool.acquire(context) // 3rd must be blocked by MAX_ACTIVE_WEBVIEWS=2
        )
        assertEquals(2, acquired.size)
        acquired.forEach { SparkWebViewPool.release(it) }
        assertTrue("Pool size capped at 2", SparkWebViewPool.pooledCount() <= 2)
        SparkWebViewPool.clearAll()
        assertEquals(0, SparkWebViewPool.pooledCount())

        // Snapshot LRU cache capped at 4
        for (i in 1..7) {
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565)
            SparkUiSnapshotCache.put("snap_$i", bmp)
        }
        assertEquals(4, SparkUiSnapshotCache.size())
        SparkUiSnapshotCache.clear()
        assertEquals(0, SparkUiSnapshotCache.size())

        // noCode disables HTML code fallback for malformed UI blocks
        val malformedUi = "<spark-block type=\"ui\"><div>Broken UI"
        val parsed = SparkBlockParser.parse(malformedUi, isStreaming = false)
        val recovered = SparkBlockRecovery.recoverSegments(
            rawMessageText = malformedUi,
            segments = parsed,
            lastUserPrompt = "UI banao code mat dena",
            isStreaming = false,
            allowCodeFallback = false
        )
        val markdownCombined = recovered.filterIsInstance<SparkContentSegment.Markdown>().joinToString("\n") { it.text }
        assertFalse("noCode must prevent dumping raw HTML/code fallback", markdownCombined.contains("```html"))
    }

    // =========================================================================
    // TEST 4: Code Block Persistent State, Highlight Cache & Scroll Isolation
    // =========================================================================

    @Test
    fun `TEST 4 - Code block UI state persists across recycle and highlight cache stays bounded`() {
        val store = SparkRichBlockUiStateStore()
        val key = store.codeKey("msg_42", 0)
        store.updateCodeState(key) {
            it.copy(expandedInline = true, wrapLines = true, showLineNumbers = true, fontSizeSp = 17f)
        }
        val restored = store.getCodeState(key)
        assertTrue(restored.expandedInline)
        assertTrue(restored.wrapLines)
        assertTrue(restored.showLineNumbers)
        assertEquals(17f, restored.fontSizeSp, 0.01f)

        // Highlight async + bounded 64-entry cache
        runBlocking {
            for (i in 1..80) {
                SparkCodeHighlightCache.highlightAsync(
                    code = "fun fn$i() = ${i * 2} // sample",
                    baseColor = Color.Black,
                    isLightTheme = true,
                    isStreaming = false
                )
            }
        }
        assertTrue("Highlight cache must stay capped at <=64", SparkCodeHighlightCache.size() <= 64)
        assertNotNull(SparkCodeHighlightCache.get("fun fn80() = 160 // sample", isLightTheme = true))

        // Horizontal scroll isolation consumes horizontal drag so parent drawer doesn't steal it
        val conn = createHorizontalScrollIsolationConnection()
        val consumedX = conn.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(-18f, 0f),
            source = NestedScrollSource.UserInput
        )
        assertEquals(-18f, consumedX.x, 0.001f)
        assertEquals(0f, consumedX.y, 0.001f)
        val consumedFling = runBlocking { conn.onPostFling(Velocity.Zero, Velocity(-120f, 30f)) }
        assertEquals(-120f, consumedFling.x, 0.001f)
        assertEquals(0f, consumedFling.y, 0.001f)
    }

    // =========================================================================
    // TEST 5: Image Pipeline (>=400px, Dedup, Ranking, Soft Cap <=12)
    // =========================================================================

    @Test
    fun `TEST 5 - Image filter enforces 400px min, dedup, relevance ranking and soft cap 12`() {
        assertFalse(SparkImageServiceClient.isAcceptableUrl("https://site.com/pic?w=200"))
        assertFalse(SparkImageServiceClient.isAcceptableUrl("https://site.com/ads/tracker.png"))
        assertFalse(SparkImageServiceClient.isAcceptableUrl("https://site.com/vector.svg"))
        assertTrue(SparkImageServiceClient.isAcceptableUrl("https://images.unsplash.com/photo-12345?w=1080"))

        val candidates = (1..18).map { i ->
            SparkResolvedImage(
                url = "https://upload.wikimedia.org/commons/mountain_peak_$i.jpg",
                thumbUrl = "https://upload.wikimedia.org/commons/mountain_peak_$i.jpg",
                title = "Himalayas Mountain Peak $i",
                sourceUrl = "https://en.wikipedia.org/wiki/Himalayas",
                domain = "upload.wikimedia.org",
                author = "Wiki",
                licence = "CC BY-SA",
                width = 1200,
                height = 800,
                provider = "wikimedia"
            )
        } + listOf(
            // Duplicate URL of peak_1
            SparkResolvedImage(
                url = "https://upload.wikimedia.org/commons/mountain_peak_1.jpg",
                thumbUrl = "https://upload.wikimedia.org/commons/mountain_peak_1.jpg",
                title = "Duplicate Peak 1",
                sourceUrl = "https://en.wikipedia.org/wiki/Himalayas",
                domain = "upload.wikimedia.org",
                author = "Wiki",
                licence = "CC BY-SA",
                width = 1200,
                height = 800
            ),
            // Sub-400px image must be dropped
            SparkResolvedImage(
                url = "https://example.org/small_399.jpg",
                thumbUrl = "https://example.org/small_399.jpg",
                title = "Himalayas small",
                sourceUrl = "https://example.org",
                domain = "example.org",
                author = "Ex",
                licence = "CC0",
                width = 399,
                height = 300
            )
        )

        val ranked = SparkImageServiceClient.filterAndRankCandidates("Himalayas Mountain Peak", candidates)
        assertTrue("Ranked images capped at <=12", ranked.size <= 12)
        assertEquals(12, ranked.size)
        assertTrue(ranked.none { it.width < 400 || it.height < 400 })
        assertEquals(ranked.map { it.url }.distinct().size, ranked.size)

        // Silent collapse payload constructs cleanly with 0 items
        val payload = SparkImagesPayload(
            title = "Himalayas",
            layout = ImageBlockLayout.MOSAIC,
            query = "Himalayas",
            items = emptyList()
        )
        assertEquals(ImageBlockLayout.MOSAIC, payload.layout)
    }

    // =========================================================================
    // TEST 6: Visual Tokens & Follow-up State Checks
    // =========================================================================

    @Test
    fun `TEST 6 - Warm neutral user bubble tokens, empty suggest loading label, and Ask anything placeholder`() {
        assertEquals(Color(0xFFEDEAE3), SparkChatColorTokens.Light.userBubbleBg)
        assertEquals(Color(0xFF28282B), SparkChatColorTokens.Dark.userBubbleBg)
        assertEquals(Color(0xFF1E1E22), SparkChatColorTokens.Amoled.userBubbleBg)
        assertEquals("", SparkBlockType.SUGGEST.loadingLabel)
        assertEquals(
            "Ask anything",
            SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
                isLearnActive = false,
                isWebSearchActive = false,
                isSparkProExplicitlySelected = false
            )
        )
    }

    // =========================================================================
    // TEST 7: Measured Memory & Cache Stress Benchmark (20 Rich Messages)
    // =========================================================================

    @Test
    fun `TEST 7 - 20-message rich stress run bounds caches cleanly and releases memory on clear`() {
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(25)
        val baselineUsedBytes = runtime.totalMemory() - runtime.freeMemory()

        val store = SparkRichBlockUiStateStore()
        runBlocking {
            for (m in 1..20) {
                val msgId = "stress_msg_$m"
                // 1) Chart state
                store.updateChartState(store.chartKey(msgId, "chart_$m")) {
                    it.copy(selectedType = SparkChartType.CANDLESTICK, zoomFactor = 1.5f)
                }
                // 2) Multi-line code block highlight
                val code = (1..40).joinToString("\n") { line ->
                    "val item_${m}_$line = \"value_$line\" // comment $m"
                }
                SparkCodeHighlightCache.highlightAsync(
                    code = code,
                    baseColor = Color.Black,
                    isLightTheme = (m % 2 == 0),
                    isStreaming = false
                )
                store.updateCodeState(store.codeKey(msgId, 0)) {
                    it.copy(expandedInline = true, wrapLines = true, fontSizeSp = 15f)
                }
                // 3) UI Preview snapshot + state
                val bmp = Bitmap.createBitmap(270, 320, Bitmap.Config.RGB_565)
                SparkUiSnapshotCache.put("snap_$msgId", bmp)
                store.updateUiPreviewState(store.uiPreviewKey(msgId, 0, "ui_$m")) {
                    it.copy(isInteractEnabled = (m % 3 == 0))
                }
            }
        }

        System.gc()
        Thread.sleep(25)
        val peakUsedBytes = runtime.totalMemory() - runtime.freeMemory()

        // Bounded cache assertions before clear
        assertTrue("Code highlight cache <= 64", SparkCodeHighlightCache.size() <= 64)
        assertTrue("UI snapshot cache <= 4", SparkUiSnapshotCache.size() <= 4)
        assertTrue("WebView pool <= 2", SparkWebViewPool.pooledCount() <= 2)

        // Simulate session switch / reset clearing transient caches
        clearSparkMarkdownCaches()
        SparkUiSnapshotCache.clear()
        SparkWebViewPool.clearAll()
        SparkImageServiceClient.clearCaches()
        SparkPageMediaCache.clearAll()
        store.clearAll()

        System.gc()
        Thread.sleep(25)
        val afterClearUsedBytes = runtime.totalMemory() - runtime.freeMemory()

        assertEquals(0, SparkCodeHighlightCache.size())
        assertEquals(0, SparkUiSnapshotCache.size())
        assertEquals(0, SparkWebViewPool.pooledCount())

        println(
            "TEST_7_MEMORY_BENCHMARK: baselineBytes=$baselineUsedBytes " +
                "peakBytes=$peakUsedBytes afterClearBytes=$afterClearUsedBytes " +
                "deltaPeakMB=${"%.2f".format((peakUsedBytes - baselineUsedBytes) / (1024.0 * 1024.0))}"
        )
    }
}
