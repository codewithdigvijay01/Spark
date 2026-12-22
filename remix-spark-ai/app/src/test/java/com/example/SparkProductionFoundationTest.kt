package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingPermissionType
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.context.SparkThinkHarderStore
import com.example.data.context.ThinkHarderPersistenceMode
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ActivityEventEngine
import com.example.data.engine.AdaptiveResearchPlanner
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.OrchestratorTaskStatus
import com.example.data.engine.PerMessageWebOverride
import com.example.data.engine.RequestIntent
import com.example.data.engine.ResearchDepthTier
import com.example.data.engine.SearchAgent
import com.example.data.engine.SearchBatchOutcome
import com.example.data.engine.SearchDecision
import com.example.data.engine.SearchProviderErrorKind
import com.example.data.engine.SearchService
import com.example.data.engine.SparkContextManager
import com.example.data.engine.SparkPersistentTaskOrchestrator
import com.example.data.engine.SparkResultVerifier
import com.example.data.engine.SparkTaskPlanner
import com.example.data.engine.ToolCallingSystem
import com.example.data.engine.VisionService
import com.example.data.engine.WebPageExtract
import com.example.data.engine.WebSearchControlPolicy
import com.example.data.engine.WebSearchPolicyInput
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.data.gemini.WebSourceChip
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.security.SparkReliabilityMonitor
import com.example.data.workspace.AttachmentQueueStatus
import com.example.data.workspace.SparkArtifactGenerator
import com.example.data.workspace.SparkArtifactKind
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.data.workspace.SparkFileCategory
import com.example.data.workspace.SparkFileIntelligenceEngine
import com.example.ui.components.formatElapsedWorkDuration
import com.example.ui.components.resolveBackendStatusForMessage
import com.example.ui.components.resolveContextualWorkingLabel
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.theme.SparkTokens
import java.io.ByteArrayInputStream
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Phase 8 — Full 20-Case Acceptance Verification Suite for Spark AI Production Foundation Upgrade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkProductionFoundationTest {

    private lateinit var context: Context

    private val samplePngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte()
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkThinkHarderStore.clearAllForTest(context)
        SparkPersistentTaskOrchestrator.clearForTest(context)
        SparkAttachmentQueueManager.clearAll()
        SparkReliabilityMonitor.clearForTest(context)
        CodingWorkspaceEngine.clearAllForTest(context)
        SearchService.resetForTest()
    }

    // 1. Simple greeting with Web Search ON -> must NOT trigger external web search
    @Test
    fun `case 01 simple greeting with web search ON skips external web search`() {
        val intent = IntentDetectionService.detectIntent("Hi", explicitWebSearch = true)
        assertEquals(RequestIntent.NORMAL_CHAT, intent)

        val decision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = true,
                perMessageOverride = PerMessageWebOverride.FORCE_ON,
                deepThinkEnabled = false,
                userQuery = "Hello!",
                detectedIntent = intent
            )
        )
        assertFalse("Simple greeting must never trigger web search", decision.shouldExecuteSearch)
        assertNull(decision.effectiveDepthTier)

        // Pure arithmetic with Web Search ON also skips external web search
        val mathDecision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = true,
                perMessageOverride = PerMessageWebOverride.FORCE_ON,
                userQuery = "What is 25 * 4 + 12?",
                detectedIntent = IntentDetectionService.detectIntent("What is 25 * 4 + 12?", explicitWebSearch = true)
            )
        )
        assertFalse("Pure math must never trigger web search", mathDecision.shouldExecuteSearch)
    }

    // 2. Simple greeting with Web Search OFF -> zero web requests & no offline error notice
    @Test
    fun `case 02 simple greeting with web search OFF blocks web cleanly`() {
        val intent = IntentDetectionService.detectIntent("Good morning", explicitWebSearch = false)
        val decision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = false,
                perMessageOverride = PerMessageWebOverride.AUTO,
                userQuery = "Good morning",
                detectedIntent = intent
            )
        )
        assertFalse(decision.allowExternalWeb)
        assertFalse(decision.shouldExecuteSearch)
        assertNull(decision.offlineLimitationNotice)
    }

    // 3. Current news research -> triggers LIVE_NEWS intent, web search, and URL deduplication
    @Test
    fun `case 03 current news research enables live web search and canonical deduplication`() {
        val query = "Today's technology news and latest AI updates"
        val intent = IntentDetectionService.detectIntent(query, explicitWebSearch = false)
        assertEquals(RequestIntent.LIVE_NEWS, intent)

        val decision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = true,
                perMessageOverride = PerMessageWebOverride.AUTO,
                userQuery = query,
                detectedIntent = intent
            )
        )
        assertTrue(decision.allowExternalWeb)
        assertTrue(decision.shouldExecuteSearch)
        assertNotNull(decision.effectiveDepthTier)

        // Verify canonical URL deduplication strips tracking parameters & www
        val u1 = SearchService.canonicalizeUrl("https://www.reuters.com/tech/ai-update/?utm_source=x&fbclid=123")
        val u2 = SearchService.canonicalizeUrl("https://reuters.com/tech/ai-update")
        assertEquals(u1, u2)
    }

    // 4. Multi-topic research -> adaptive planner scales beyond legacy 6-9 query cap when complexity justifies it
    @Test
    fun `case 04 multi-topic research scales adaptively beyond hardcoded cap and detects contradictions`() {
        val complexQuery = "Provide a comprehensive deep dive comparison of Android, iOS, Flutter, React Native, " +
            "and Kotlin Multiplatform across India, US, and Europe benchmarks, pricing, and 2026 release roadmaps"
        val plan = AdaptiveResearchPlanner.plan(
            userQuery = complexQuery,
            intent = RequestIntent.WEB_SEARCH,
            explicitDepthOverride = ResearchDepthTier.DEEP
        )
        assertTrue("Expected >= DEEP tier, got ${plan.depthTier}", plan.depthTier.ordinal >= ResearchDepthTier.DEEP.ordinal)
        assertTrue("Adaptive budget should scale beyond 9 queries for deep multi-topic research", plan.budget.maxSearchOperations >= 12)
        assertTrue("Expected multi-round budget", plan.budget.maxRounds >= 3)

        // Contradiction detection across conflicting extracted pages
        val pages = listOf(
            WebPageExtract(
                url = "https://source-a.example.com/report",
                finalUrl = "https://source-a.example.com/report",
                domain = "source-a.example.com",
                httpStatus = 200,
                title = "Market Report A",
                description = "Enterprise pricing report A",
                sanitizedText = "Enterprise tier pricing starts at $199 per seat in 2026.",
                inspectionSucceeded = true
            ),
            WebPageExtract(
                url = "https://source-b.example.com/report",
                finalUrl = "https://source-b.example.com/report",
                domain = "source-b.example.com",
                httpStatus = 200,
                title = "Market Report B",
                description = "Enterprise pricing report B",
                sanitizedText = "Enterprise tier pricing is listed at $499 per seat in 2026.",
                inspectionSucceeded = true
            )
        )
        val contradictions = AdaptiveResearchPlanner.detectContradictions("Enterprise platform", pages)
        assertTrue("Should detect conflicting prices across sources", contradictions.isNotEmpty())
    }

    // 5. Deep Think without web search -> HIGH reasoning, ZERO web search, honest offline notice for live prompts
    @Test
    fun `case 05 deep think without web search never auto-enables web calls`() {
        SparkThinkHarderStore.enableForCurrentTask(context, conversationId = "conv_deep_offline")
        val thState = SparkThinkHarderStore.state.value
        assertEquals(ThinkHarderPersistenceMode.TASK_SCOPED, thState.persistenceMode)
        assertEquals(
            ReasoningIntensity.HIGH,
            thState.resolveEffectiveIntensity(ReasoningIntensity.MEDIUM, SparkAiModel.SPARK_PRO, "conv_deep_offline")
        )
        // Must NOT leak to an unrelated new conversation!
        assertEquals(
            ReasoningIntensity.MEDIUM,
            thState.resolveEffectiveIntensity(ReasoningIntensity.MEDIUM, SparkAiModel.SPARK_PRO, "conv_other_new_chat")
        )

        val liveQuery = "What is today's Bitcoin stock price?"
        val decision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = false,
                perMessageOverride = PerMessageWebOverride.AUTO,
                deepThinkEnabled = true,
                userQuery = liveQuery,
                detectedIntent = IntentDetectionService.detectIntent(liveQuery)
            )
        )
        assertFalse("Deep Think must NEVER enable web search when Web Search is OFF", decision.allowExternalWeb)
        assertFalse(decision.shouldExecuteSearch)
        assertNotNull("Must inform model/user honestly that live web search is off", decision.offlineLimitationNotice)
    }

    // 6. Deep Think with web search enabled -> HIGH reasoning + web search active together
    @Test
    fun `case 06 deep think with web search enabled activates both reasoning and research`() {
        SparkThinkHarderStore.enableForCurrentTask(context, conversationId = "conv_deep_web")
        val intensity = SparkThinkHarderStore.state.value.resolveEffectiveIntensity(
            ReasoningIntensity.MEDIUM,
            SparkAiModel.SPARK_PRO,
            "conv_deep_web"
        )
        assertEquals(ReasoningIntensity.HIGH, intensity)

        val query = "Latest Android 16 developer preview benchmarks and architecture changes"
        val decision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = true,
                perMessageOverride = PerMessageWebOverride.AUTO,
                deepThinkEnabled = true,
                userQuery = query,
                detectedIntent = IntentDetectionService.detectIntent(query)
            )
        )
        assertTrue(decision.allowExternalWeb)
        assertTrue(decision.shouldExecuteSearch)
    }

    // 7. Image upload and analysis -> Photo Picker staging + FileIntelligenceEngine + Vision readiness verification
    @Test
    fun `case 07 image upload stages cleanly and passes readiness gate for vision analysis`() {
        val uri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/9012")
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(uri, ByteArrayInputStream(samplePngBytes))

        val att = HomeAttachment(
            id = "img_case_07",
            uri = uri,
            name = "diagram.png",
            isImage = true,
            mimeType = "image/png",
            sizeBytes = samplePngBytes.size.toLong()
        )
        val staged = SparkAttachmentQueueManager.stageAndPrepareAttachment(context, att)
        assertEquals(AttachmentQueueStatus.READY, staged.status)

        val readiness = SparkFileIntelligenceEngine.verifyAttachmentsReadyForAi(listOf(att))
        assertTrue(readiness.allReady)
        assertEquals(1, readiness.readyCount)

        val intel = SparkFileIntelligenceEngine.extractFromBytes("diagram.png", samplePngBytes, "image/png")
        assertEquals(SparkFileCategory.IMAGE, intel.category)
        assertEquals("image/png", intel.mimeType)

        val inline = VisionService.readAndValidateAttachments(context, listOf(att))
        assertEquals(1, inline.size)
        assertTrue(inline.first().base64Data.isNotBlank())
    }

    // 8. PDF upload and extraction -> extracts real PDF text streams & page count
    @Test
    fun `case 08 pdf upload extracts text and page count accurately`() {
        val samplePdf = """
            %PDF-1.4
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj
            4 0 obj << /Length 68 >> stream
            BT
            /F1 12 Tf
            (Spark AI Quarterly Architecture Report 2026) Tj
            ET
            endstream endobj
            %%EOF
        """.trimIndent().toByteArray(StandardCharsets.ISO_8859_1)

        val intel = SparkFileIntelligenceEngine.extractFromBytes("architecture_report.pdf", samplePdf)
        assertEquals(SparkFileCategory.PDF, intel.category)
        assertEquals("application/pdf", intel.mimeType)
        assertTrue(
            "Expected extracted PDF text, got: ${intel.extractedText}",
            intel.extractedText.contains("Spark AI Quarterly Architecture Report 2026")
        )
        assertEquals("1", intel.metadata["pages"])
    }

    // 9. Large text conversation -> ContextManager compresses overflow cleanly within token budget
    @Test
    fun `case 09 large text conversation stays within token budget while preserving recent and relevant turns`() {
        val turns = buildList {
            add(ConversationTurn(isUser = true, text = "My project uses Kotlin Multiplatform and Firebase Firestore for sync."))
            add(ConversationTurn(isUser = false, text = "Noted: Kotlin Multiplatform + Firebase Firestore architecture."))
            for (i in 1..30) {
                add(ConversationTurn(isUser = true, text = "Discussion turn $i: " + "Lorem ipsum context filler ".repeat(35)))
                add(ConversationTurn(isUser = false, text = "Detailed answer $i: " + "Explanation detail block ".repeat(35)))
            }
            add(ConversationTurn(isUser = true, text = "How should I structure Firebase Firestore rules for my Kotlin project?"))
        }

        val managed = SparkContextManager.buildBudgetedContext(
            historyTurns = turns,
            currentUserQuery = "How should I structure Firebase Firestore rules for my Kotlin project?",
            maxTokenBudget = 3_500,
            recentVerbatimTurns = 4
        )
        assertTrue("Must compress dropped turns", managed.droppedTurnCount > 0)
        assertNotNull("Must emit compact summary of older turns", managed.compressedSummaryBlock)
        assertTrue("Latest user turn must always be preserved verbatim", managed.selectedTurns.last().text.contains("Firebase Firestore rules"))
        assertTrue("Relevant early turn about Kotlin/Firestore should be retrieved", managed.selectedTurns.any { it.text.contains("Kotlin Multiplatform") })
    }

    // 10. Interrupted network -> classified as NETWORK_OFFLINE, never marks search as COMPLETED
    @Test
    fun `case 10 interrupted network is classified honestly and never fabricated`() {
        val kind = SearchService.classifyException(UnknownHostException("Unable to resolve host"))
        assertEquals(SearchProviderErrorKind.NETWORK_OFFLINE, kind)

        val fakeFailedService = object : SearchService(enableBackoffDelays = false) {
            override suspend fun executeMultiQuerySearchDetailed(
                queries: List<String>,
                freshnessTtlMs: Long,
                isNewsSearch: Boolean,
                isProductResearch: Boolean,
                maxResultsPerQuery: Int,
                researchTaskId: String,
                conversationId: String,
                maxTotalResults: Int,
                maxPerDomain: Int
            ): SearchBatchOutcome = SearchBatchOutcome(
                results = emptyList(),
                providerTelemetry = emptyList(),
                queriesExecuted = queries.size,
                failedProviders = listOf("DuckDuckGo-HTML", "Wikipedia", "GoogleNews-RSS"),
                allProvidersFailed = true,
                primaryErrorKind = SearchProviderErrorKind.NETWORK_OFFLINE,
                failureSummary = "No network connection while contacting search providers"
            )
        }
        val agent = SearchAgent(fakeFailedService)
        val taskId = "task_offline_10"
        val decision = SearchDecision(
            shouldSearch = true,
            intent = RequestIntent.LIVE_NEWS,
            generatedQueries = listOf("latest tech news"),
            isNewsSearch = true,
            reason = "test offline"
        )
        val outcome = runBlocking {
            agent.executeSearchDetailed(
                conversationId = "conv_10",
                researchTaskId = taskId,
                searchDecision = decision,
                toolCallingSystem = ToolCallingSystem()
            )
        }
        assertTrue(outcome.allProvidersFailed)
        assertTrue(outcome.results.isEmpty())
        val events = ActivityEventEngine.getTaskEvents(taskId)
        assertTrue("Failed search MUST record FAILED status, never COMPLETED", events.any { it.status == ExecutionStatus.FAILED })
        assertFalse("Must NOT mark failed search event as COMPLETED", events.any { it.toolName == "web_search" && it.status == ExecutionStatus.COMPLETED })
    }

    // 11. API timeout -> classified as TIMEOUT with bounded exponential backoff + jitter
    @Test
    fun `case 11 api timeout classifies properly and computes bounded exponential backoff`() {
        val kind = SearchService.classifyException(SocketTimeoutException("Read timed out"))
        assertEquals(SearchProviderErrorKind.TIMEOUT, kind)

        val d0 = SearchService.computeBackoffDelayMs(attempt = 0)
        val d1 = SearchService.computeBackoffDelayMs(attempt = 1)
        val d2 = SearchService.computeBackoffDelayMs(attempt = 2)
        assertTrue("Attempt 0 backoff should be >= 250ms, was $d0", d0 in 250L..600L)
        assertTrue("Attempt 1 backoff should grow exponentially, was $d1", d1 in 500L..1200L)
        assertTrue("Attempt 2 backoff should be capped safely, was $d2", d2 <= 5_000L)
    }

    // 12. Provider rate limit (HTTP 429) -> circuit breaker cools down rate-limited provider & tracks telemetry
    @Test
    fun `case 12 provider rate limit triggers cooldown and telemetry tracking`() {
        assertFalse(SearchService.isProviderInCooldown("DuckDuckGo-HTML"))
        SearchService.recordProviderRateLimitForTest("DuckDuckGo-HTML", cooldownMs = 5_000L)
        assertTrue("Rate-limited provider must enter cooldown", SearchService.isProviderInCooldown("DuckDuckGo-HTML"))

        SparkReliabilityMonitor.recordApiCall(
            providerName = "DuckDuckGo-HTML",
            latencyMs = 420L,
            succeeded = false,
            rateLimited = true,
            errorMessage = "HTTP 429 Too Many Requests"
        )
        val snap = SparkReliabilityMonitor.getProviderHealthSnapshots().first { it.providerName == "DuckDuckGo-HTML" }
        assertEquals(1, snap.rateLimitCount)
        assertEquals(1, snap.errorCount)
    }

    // 13. Failed tool execution -> ResultVerifier flags failure honestly (never pretends pass)
    @Test
    fun `case 13 failed tool execution is detected honestly by ResultVerifier`() {
        val failedEvent = ActivityEvent(
            conversationId = "conv_13",
            researchTaskId = "task_13",
            agentName = "SearchAgent",
            toolName = "web_search",
            operation = "Search failed: HTTP 503",
            status = ExecutionStatus.FAILED
        )
        val report = SparkResultVerifier.verify(
            responseText = "Here is a fabricated link https://fake-unverified.example.com/article",
            activityEvents = listOf(failedEvent),
            verifiedSources = listOf(WebSourceChip("Verified", "https://reuters.com/real", "reuters.com")),
            webSearchAllowed = true
        )
        assertFalse("Verification MUST fail when a tool failed or unverified URL appears", report.passed)
        assertEquals(1, report.failedTools.size)
        assertEquals(1, report.unverifiedClaimedUrls.size)
    }

    // 14. Retry after failure -> Failed task cleanly transitions back to executing and completes
    @Test
    fun `case 14 retry after failure recovers persisted orchestrator task cleanly`() {
        val taskId = "task_retry_14"
        SparkPersistentTaskOrchestrator.createTask(
            context = context,
            taskId = taskId,
            conversationId = "conv_14",
            idempotencyKey = "idem_14",
            promptPreview = "Analyze EV battery market"
        )
        val failed = SparkPersistentTaskOrchestrator.updateStage(
            context = context,
            taskId = taskId,
            status = OrchestratorTaskStatus.FAILED,
            activeLabel = "Execution failed",
            errorMessage = "Upstream timeout"
        )
        assertEquals(OrchestratorTaskStatus.FAILED, failed?.status)
        assertTrue(failed?.canRetry == true)

        // Retry transitions cleanly to EXECUTING -> COMPLETED
        val retrying = SparkPersistentTaskOrchestrator.updateStage(
            context = context,
            taskId = taskId,
            status = OrchestratorTaskStatus.EXECUTING,
            activeLabel = "Searching the web",
            checkpointNote = "Retry attempt #2"
        )
        assertEquals(OrchestratorTaskStatus.EXECUTING, retrying?.status)

        val completed = SparkPersistentTaskOrchestrator.updateStage(
            context = context,
            taskId = taskId,
            status = OrchestratorTaskStatus.COMPLETED,
            activeLabel = "Completed",
            recoverableSummary = "EV battery report completed successfully."
        )
        assertEquals(OrchestratorTaskStatus.COMPLETED, completed?.status)
        assertNull(completed?.errorMessage)
    }

    // 15. Background task recovery -> research & orchestrator checkpoints survive disk reload
    @Test
    fun `case 15 background task checkpoints persist to disk and reload intact`() {
        val taskId = "task_bg_15"
        val plan = SparkTaskPlanner.buildPlan(
            taskId = taskId,
            userQuery = "Compare cloud providers and build summary report",
            intent = RequestIntent.WEB_SEARCH,
            shouldSearchWeb = true,
            hasAttachments = true,
            isCodingRequest = false,
            selectedTool = null
        )
        val waves = plan.topologicalWaves()
        assertTrue("DAG planner should schedule parallelizable steps in same wave", waves.any { it.size >= 2 })

        SparkPersistentTaskOrchestrator.createTask(
            context = context,
            taskId = taskId,
            conversationId = "conv_15",
            idempotencyKey = "idem_15",
            promptPreview = "Cloud comparison",
            initialSteps = plan.steps
        )
        SparkPersistentTaskOrchestrator.updateStage(
            context = context,
            taskId = taskId,
            status = OrchestratorTaskStatus.RESEARCHING,
            activeLabel = "Searching the web",
            checkpointNote = "Round 1 completed with 8 sources"
        )

        val reloaded = SparkPersistentTaskOrchestrator.load(context, taskId)
        assertNotNull(reloaded)
        assertEquals(OrchestratorTaskStatus.RESEARCHING, reloaded?.status)
        assertTrue(reloaded?.checkpointNotes?.any { it.contains("8 sources") } == true)
    }

    // 16. Long-running task -> LONG_RUNNING depth tier + checkpoints + exact elapsed duration formatting
    @Test
    fun `case 16 long running task scales budget and formats elapsed duration accurately`() {
        val plan = AdaptiveResearchPlanner.plan(
            userQuery = "Conduct an exhaustive comprehensive long-running multi-region literature review of renewable grid storage technologies in India, Europe, and US across 2024, 2025, and 2026",
            intent = RequestIntent.WEB_SEARCH,
            explicitDepthOverride = ResearchDepthTier.LONG_RUNNING
        )
        assertTrue("Should select EXTENSIVE or LONG_RUNNING tier", plan.depthTier.ordinal >= ResearchDepthTier.EXTENSIVE.ordinal)
        assertTrue("Should support >= 20 queries for extensive/long-running tasks", plan.budget.maxSearchOperations >= 20)

        // Verify genuine wall-clock elapsed formatting (seconds, minutes, hours+minutes)
        assertEquals("Worked for 12s", formatElapsedWorkDuration(12_000L))
        assertEquals("Worked for 10 min", formatElapsedWorkDuration(10 * 60 * 1000L))
        assertEquals("Worked for 1 hr 24 min", formatElapsedWorkDuration((84 * 60) * 1000L))
    }

    // 17. ZIP generation -> real valid ZIP archive excluding secrets and blocking path traversal
    @Test
    fun `case 17 zip generation produces valid archive excludes secrets and blocks traversal`() {
        val result = SparkArtifactGenerator.generateZipArtifact(
            context = context,
            title = "Spark Web Starter",
            files = mapOf(
                "index.html" to "<h1>Hello Spark</h1>",
                "src/app.js" to "console.log('ready');",
                ".env" to "API_SECRET=should_never_be_packaged"
            ),
            kind = SparkArtifactKind.WEBSITE_BUNDLE_ZIP
        )
        assertTrue(result.isSuccess)
        val record = result.getOrThrow()
        assertTrue(File(record.filePath).exists())
        assertEquals(2, record.entryCount)
        assertTrue(record.skippedSecretFiles.contains(".env"))

        ZipFile(File(record.filePath)).use { zip ->
            assertNotNull(zip.getEntry("index.html"))
            assertNotNull(zip.getEntry("src/app.js"))
            assertNull("Secrets (.env) must NEVER be inside generated ZIP", zip.getEntry(".env"))
        }

        // Zip-slip traversal attempt must be rejected
        val badZip = SparkArtifactGenerator.generateZipArtifact(
            context = context,
            title = "Traversal Attempt",
            files = mapOf("../../etc/passwd" to "blocked")
        )
        assertTrue("Path traversal entries must be rejected", badZip.isFailure)
    }

    // 18. Coding project generation -> multi-file project, dependency detection, code review, explicit Python consent gate
    @Test
    fun `case 18 coding agent generates multi-file project detects deps reviews code and gates python install`() {
        val project = CodingWorkspaceEngine.createProject(
            context = context,
            name = "Data Pipeline",
            language = CodingLanguage.PYTHON,
            description = "CSV processing script"
        )
        val withReqs = CodingWorkspaceEngine.upsertFile(
            context = context,
            projectId = project.projectId,
            relativePath = "requirements.txt",
            content = "pandas==2.2.0\nrequests>=2.31.0\n"
        ).getOrThrow()

        val deps = CodingWorkspaceEngine.detectProjectDependencies(withReqs)
        assertEquals(2, deps.size)
        assertTrue(deps.any { it.name == "pandas" && it.ecosystem == "PyPI" })

        val review = CodingWorkspaceEngine.reviewProjectCode(withReqs)
        assertTrue("Clean starter project should have no hardcoded secret warnings", review.none { it.startsWith("Security:") })

        // Requesting Python runtime install MUST surface an explicit user permission gate (never silent install!)
        var userDecision: Boolean? = null
        val permReq = CodingWorkspaceEngine.requestExternalRuntimeInstallPermission(
            runtimeName = "Python 3.12",
            reason = "Execute Python scripts in isolated sandbox",
            sourceInfo = "Official Python runtime",
            dependencies = listOf("pandas==2.2.0"),
            onDecision = { userDecision = it }
        )
        assertEquals(CodingPermissionType.INSTALL_RUNTIME, permReq.type)
        assertNotNull(CodingWorkspaceEngine.pendingPermission.value)
        assertNull("Must wait for explicit user choice", userDecision)
    }

    // 19. App restart during a task -> StartupConsistencyCheck recovers both Room streaming row & orchestrator task
    @Test
    fun `case 19 app restart during active task recovers streaming db rows and orchestrator task cleanly`() = runBlocking {
        // Seed an in-flight orchestrator task
        val taskId = "task_restart_19"
        SparkPersistentTaskOrchestrator.createTask(
            context = context,
            taskId = taskId,
            conversationId = "chat_restart_19",
            idempotencyKey = "idem_19",
            promptPreview = "Long analysis"
        )
        SparkPersistentTaskOrchestrator.updateStage(
            context = context,
            taskId = taskId,
            status = OrchestratorTaskStatus.RESEARCHING,
            activeLabel = "Searching the web"
        )

        // Seed a stuck streaming message in Room DB
        val dao = SparkDatabase.getInstance(context).chatDao()
        val now = System.currentTimeMillis()
        dao.upsertChat(
            ChatEntity(
                id = "chat_restart_19",
                uid = "guest_local",
                title = "Interrupted Chat",
                createdAt = now,
                updatedAt = now
            )
        )
        dao.upsertMessage(
            MessageEntity(
                id = "msg_streaming_19",
                chatId = "chat_restart_19",
                role = "model",
                text = "Partial streamed answer...",
                createdAtClient = now,
                status = "streaming",
                syncState = "local_streaming"
            )
        )

        // Simulate app cold-start recovery check
        val report = SparkReliabilityMonitor.runStartupConsistencyCheck(context)
        assertTrue("Must recover interrupted orchestrator task", report.recoveredOrchestratorTasks.any { it.taskId == taskId })
        assertTrue("Must recover stuck Room streaming message", report.recoveredStreamingMessagesCount >= 1)

        val recoveredTask = SparkPersistentTaskOrchestrator.getTask(context, taskId)
        assertEquals(OrchestratorTaskStatus.PAUSED, recoveredTask?.status)
        assertTrue(recoveredTask?.canRetry == true)

        val recoveredMsg = dao.getMessageById("msg_streaming_19")
        assertEquals("interrupted", recoveredMsg?.status)
    }

    // 20. Dark and light theme tokens + Working Summary contextual labels (NEVER "Spark AI" when thinking!)
    @Test
    fun `case 20 dark and light theme contrast and contextual working summary labels`() {
        // Verify dark and light tokens are distinct and properly configured
        assertTrue(SparkTokens.DarkBlack.isDark)
        assertFalse(SparkTokens.Light.isDark)
        assertNotEquals(SparkTokens.DarkBlack.bg, SparkTokens.Light.bg)
        assertNotEquals(SparkTokens.DarkBlack.text, SparkTokens.Light.text)

        // Verify Working Summary NEVER uses "Spark AI" as thinking/activity label
        val searchingMsg = ChatMessage(
            id = "msg_search_20",
            isUser = false,
            text = "",
            isStreaming = true,
            isSearchingWeb = true
        )
        val searchLabel = resolveContextualWorkingLabel(searchingMsg)
        assertEquals("Searching the web", searchLabel)
        assertFalse(searchLabel.equals("Spark AI", ignoreCase = true))

        val genericThinkingMsg = ChatMessage(
            id = "msg_think_20",
            isUser = false,
            text = "",
            isStreaming = true
        )
        val thinkLabel = resolveContextualWorkingLabel(genericThinkingMsg)
        assertEquals("Working", thinkLabel)
        assertFalse(thinkLabel.equals("Spark AI", ignoreCase = true))

        val failedMsg = ChatMessage(
            id = "msg_fail_20",
            isUser = false,
            text = "",
            isStreaming = false,
            errorText = "Provider rate limit exceeded",
            status = "failed"
        )
        assertEquals(OrchestratorTaskStatus.FAILED, resolveBackendStatusForMessage(failedMsg))
        assertEquals("Execution failed", resolveContextualWorkingLabel(failedMsg))

        // Verify secret redaction in reliability logs
        val redacted = SparkReliabilityMonitor.redactSensitiveText("Error with AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz1234 and user@example.com")
        assertFalse(redacted.contains("AIzaSy"))
        assertFalse(redacted.contains("user@example.com"))
    }
}
