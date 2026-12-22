package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineAgentIntentDetector
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlineTaskStep
import com.example.data.agent.InlineTaskStepStatus
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.data.local.SparkDatabase
import com.example.data.ultrapro.BrowserActionType
import com.example.data.ultrapro.BrowserSessionStatus
import com.example.data.ultrapro.BrowserWorkflowStep
import com.example.data.ultrapro.ChangeImpactLevel
import com.example.data.ultrapro.ConnectorProtocol
import com.example.data.ultrapro.DataSourceFormat
import com.example.data.ultrapro.ModelRoutingRequest
import com.example.data.ultrapro.ModelRoutingTaskType
import com.example.data.ultrapro.PolicyDecisionStatus
import com.example.data.ultrapro.PolicyOperationRisk
import com.example.data.ultrapro.PolicyScopeLevel
import com.example.data.ultrapro.PolicyValidationRequest
import com.example.data.ultrapro.SparkComputerOperatorEngine
import com.example.data.ultrapro.SparkConnectorDefinition
import com.example.data.ultrapro.SparkConnectorFabricEngine
import com.example.data.ultrapro.SparkDataIntelligenceLabEngine
import com.example.data.ultrapro.SparkEvaluationLabEngine
import com.example.data.ultrapro.SparkModelRouterEngine
import com.example.data.ultrapro.SparkProjectGuardianEngine
import com.example.data.ultrapro.SparkReusableSkill
import com.example.data.ultrapro.SparkSkillForgeEngine
import com.example.data.ultrapro.SparkSpecIntelligenceEngine
import com.example.data.ultrapro.SparkTimeMachineEngine
import com.example.data.ultrapro.SparkTrustPolicyEngine
import com.example.data.ultrapro.TraceEventKind
import com.example.ui.components.SparkInlineAgentCard
import com.example.ui.theme.SparkTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for SPARK AI — ULTRA PRO ADVANCED CAPABILITY EXPANSION:
 * Covers all 10 engines (P0..P9), Room MIGRATION_7_8, central orchestrator integration,
 * and compact progressive-disclosure inline Compose UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkUltraProExpansionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InlineAgentOrchestrator.clearForTest(context)
        SparkTrustPolicyEngine.clearForTest(context)
        SparkTimeMachineEngine.clearForTest(context)
        SparkModelRouterEngine.clearForTest()
        SparkComputerOperatorEngine.clearForTest(context)
        SparkSkillForgeEngine.clearForTest(context)
        SparkConnectorFabricEngine.clearForTest(context)
        CodingWorkspaceEngine.ensureInitialized(context)
    }

    @After
    fun tearDown() {
        InlineAgentOrchestrator.clearForTest(context)
        SparkTrustPolicyEngine.clearForTest(context)
        SparkTimeMachineEngine.clearForTest(context)
        SparkModelRouterEngine.clearForTest()
        SparkComputerOperatorEngine.clearForTest(context)
        SparkSkillForgeEngine.clearForTest(context)
        SparkConnectorFabricEngine.clearForTest(context)
    }

    // ── P0: MODULE 10 — SPARK TRUST & POLICY ENGINE ─────────────────────────────────────────────

    @Test
    fun p0_trustPolicy_enforcesScopedLeastPrivilege_expiry_revocation_ssrf_andRedaction() {
        // 1. Scoped grant for project-alpha must NOT authorize project-beta
        val grant = SparkTrustPolicyEngine.grantPermission(
            context = context,
            scopeLevel = PolicyScopeLevel.PROJECT,
            resourceTarget = "project-alpha",
            toolScope = "deployer",
            ttlMs = 60_000L,
            reason = "Approved deployment for alpha"
        )
        val alphaDecision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = "project-alpha",
                toolId = "deployer",
                actionSummary = "Publish alpha",
                risk = PolicyOperationRisk.EXTERNAL_PUBLICATION
            )
        )
        val betaDecision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = "project-beta",
                toolId = "deployer",
                actionSummary = "Publish beta",
                risk = PolicyOperationRisk.EXTERNAL_PUBLICATION
            )
        )
        assertEquals(PolicyDecisionStatus.ALLOWED, alphaDecision.status)
        assertEquals(PolicyDecisionStatus.REQUIRES_APPROVAL, betaDecision.status)
        assertTrue(betaDecision.requiresAdditionalConfirmation)

        // 2. Expired TTL denies automatic access
        val afterExpiry = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = "project-alpha",
                toolId = "deployer",
                actionSummary = "Publish alpha after expiry",
                risk = PolicyOperationRisk.EXTERNAL_PUBLICATION
            ),
            nowMs = grant.grantedAtMs + 120_000L
        )
        assertEquals(PolicyDecisionStatus.REQUIRES_APPROVAL, afterExpiry.status)

        // 3. Explicit revocation immediately removes access
        assertTrue(SparkTrustPolicyEngine.revokeGrant(context, grant.grantId))
        val afterRevoke = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = "project-alpha",
                toolId = "deployer",
                actionSummary = "Publish alpha after revoke",
                risk = PolicyOperationRisk.EXTERNAL_PUBLICATION
            )
        )
        assertEquals(PolicyDecisionStatus.REQUIRES_APPROVAL, afterRevoke.status)

        // 4. SSRF, unsafe URI scheme, path traversal, and secret files are strictly DENIED
        val ssrfLoopback = SparkTrustPolicyEngine.validate(
            context,
            PolicyValidationRequest(toolId = "browser", domain = "http://127.0.0.1:8080/admin", actionSummary = "Open loopback")
        )
        val ssrfMeta = SparkTrustPolicyEngine.validate(
            context,
            PolicyValidationRequest(toolId = "browser", domain = "http://169.254.169.254/latest/meta-data", actionSummary = "Open IMDS")
        )
        val unsafeScheme = SparkTrustPolicyEngine.validate(
            context,
            PolicyValidationRequest(toolId = "browser", domain = "javascript:alert(1)", actionSummary = "JS scheme")
        )
        val secretFile = SparkTrustPolicyEngine.validate(
            context,
            PolicyValidationRequest(toolId = "reader", filePath = ".env", actionSummary = "Read secrets")
        )
        val traversal = SparkTrustPolicyEngine.validate(
            context,
            PolicyValidationRequest(toolId = "reader", filePath = "../../etc/passwd", actionSummary = "Read outside")
        )
        assertEquals(PolicyDecisionStatus.DENIED, ssrfLoopback.status)
        assertEquals(PolicyDecisionStatus.DENIED, ssrfMeta.status)
        assertEquals(PolicyDecisionStatus.DENIED, unsafeScheme.status)
        assertEquals(PolicyDecisionStatus.DENIED, secretFile.status)
        assertEquals(PolicyDecisionStatus.DENIED, traversal.status)

        // 5. Sensitive credential redaction
        val raw = "Authorization: Bearer super_secret_token_1234567890 api_key=AIzaSyDummyKeyValue123456789012345 ghp_1234567890abcdefghij"
        val redacted = SparkTrustPolicyEngine.redactSensitive(raw)
        assertFalse(redacted.contains("super_secret_token_1234567890"))
        assertFalse(redacted.contains("AIzaSyDummyKeyValue123456789012345"))
        assertFalse(redacted.contains("ghp_1234567890abcdefghij"))
    }

    // ── P1: MODULE 4 — SPARK TIME MACHINE ───────────────────────────────────────────────────────

    @Test
    fun p1_timeMachine_persistsChecksummedTrace_rejectsTamper_guardsRestore_andSkipsExternalReplay() {
        val project = CodingWorkspaceEngine.createProject(
            context = context,
            name = "TimeMachineProj",
            language = CodingLanguage.KOTLIN
        )
        CodingWorkspaceEngine.upsertFile(context, project.projectId, "src/Main.kt", "fun main() = println(\"v1\")")
        val taskId = "tm_task_1"
        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = taskId,
            conversationId = "conv_tm",
            kind = TraceEventKind.TOOL_CALL,
            title = "Read workspace with token Bearer abcdef1234567890secret",
            detail = "safe deterministic step",
            durationMs = 15L,
            isExternalSideEffect = false
        )
        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = taskId,
            conversationId = "conv_tm",
            kind = TraceEventKind.TOOL_CALL,
            title = "External webhook POST",
            detail = "Sent payload externally",
            durationMs = 45L,
            isExternalSideEffect = true
        )
        val cp1 = SparkTimeMachineEngine.captureCheckpoint(
            context = context,
            taskId = taskId,
            conversationId = "conv_tm",
            projectId = project.projectId,
            label = "Baseline v1",
            files = mapOf("src/Main.kt" to "fun main() = println(\"v1\")", ".env" to "SECRET=should_be_excluded")
        )
        assertFalse(cp1.filesSnapshot.containsKey(".env"))

        CodingWorkspaceEngine.upsertFile(context, project.projectId, "src/Main.kt", "fun main() = println(\"v2\")")
        val cp2 = SparkTimeMachineEngine.captureCheckpoint(
            context = context,
            taskId = taskId,
            conversationId = "conv_tm",
            projectId = project.projectId,
            label = "Modified v2",
            files = mapOf("src/Main.kt" to "fun main() = println(\"v2\")")
        )

        val comparison = SparkTimeMachineEngine.compareCheckpoints(taskId, cp1.checkpointId, cp2.checkpointId)
        assertNotNull(comparison)
        assertTrue(comparison!!.fileDiffs.isNotEmpty())

        // Unapproved restore MUST fail
        val unapproved = SparkTimeMachineEngine.restoreApprovedCheckpoint(context, taskId, cp1.checkpointId, userApproved = false)
        assertTrue(unapproved.isFailure)

        // Approved restore succeeds and restores file contents
        val approved = SparkTimeMachineEngine.restoreApprovedCheckpoint(context, taskId, cp1.checkpointId, userApproved = true)
        assertTrue(approved.isSuccess)
        val restoredProj = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }
        assertEquals("fun main() = println(\"v1\")", restoredProj.files["src/Main.kt"]?.content)

        // Safe replay skips external side-effect steps
        val replay = SparkTimeMachineEngine.replaySafeSteps(context, taskId)
        assertTrue(replay.replayedEventIds.isNotEmpty())
        assertEquals(1, replay.skippedSideEffectEventIds.size)

        // Bug report redacts secrets
        val bugReport = SparkTimeMachineEngine.generateReproducibleBugReport(taskId, "Using password=mySecretPassword123")
        assertTrue(bugReport.contains("Reproducible Bug Report"))
        assertFalse(bugReport.contains("abcdef1234567890secret"))
        assertFalse(bugReport.contains("mySecretPassword123"))

        // Persisted trace loads cleanly, and tampered trace is rejected
        val reloaded = SparkTimeMachineEngine.loadPersistedTrace(context, taskId)
        assertNotNull(reloaded)
        assertTrue(reloaded!!.eventCount >= 4)

        val traceFile = File(File(context.filesDir, "spark_time_machine"), "trace_$taskId.json")
        assertTrue(traceFile.exists())
        traceFile.writeText(traceFile.readText().replace("Baseline v1", "Tampered v99"))
        assertNull(SparkTimeMachineEngine.loadPersistedTrace(context, taskId))
    }

    // ── P2: MODULE 3 — SPARK MODEL INTELLIGENCE ROUTER ──────────────────────────────────────────

    @Test
    fun p2_modelRouter_routesByComplexity_honorsUserLock_skipsDeterministic_andHandlesHealthFallback() {
        val simple = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(taskType = ModelRoutingTaskType.SIMPLE_CHAT, estimatedInputTokens = 100)
        )
        assertEquals(SparkAiModel.SPARK_CORE, simple.selectedSparkModel)
        assertFalse(simple.honoredUserLock)

        val coding = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(taskType = ModelRoutingTaskType.CODING_GENERATION, estimatedInputTokens = 1500, requiresTools = true)
        )
        assertEquals(SparkAiModel.SPARK_PRO, coding.selectedSparkModel)

        // Strict user lock must never be overridden
        val locked = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(
                taskType = ModelRoutingTaskType.CODING_GENERATION,
                estimatedInputTokens = 2000,
                userLockedModel = SparkAiModel.SPARK_CORE
            )
        )
        assertEquals(SparkAiModel.SPARK_CORE, locked.selectedSparkModel)
        assertTrue(locked.honoredUserLock)

        // Deterministic short-circuit avoids remote model call
        val deterministic = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(
                taskType = ModelRoutingTaskType.EVALUATION,
                estimatedInputTokens = 500,
                canHandleDeterministically = true
            )
        )
        assertTrue(deterministic.skippedUnnecessaryModelCall)
        assertEquals(0.0, deterministic.estimatedCostUsd, 0.000001)

        // Health failure on Pro automatically falls back to healthy Core
        SparkModelRouterEngine.updateProviderHealth(GeminiConstants.PRIMARY_MODEL, healthy = false, errorMessage = "503")
        val fallback = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(taskType = ModelRoutingTaskType.CODING_GENERATION, estimatedInputTokens = 1000)
        )
        assertEquals(SparkAiModel.SPARK_CORE, fallback.selectedSparkModel)

        // Token usage accounting
        SparkModelRouterEngine.recordModelUsage(GeminiConstants.FALLBACK_MODEL, 400, 120, 220L, succeeded = true)
        val health = SparkModelRouterEngine.getHealthRecord(GeminiConstants.FALLBACK_MODEL)
        assertEquals(400L, health.totalInputTokens)
        assertEquals(120L, health.totalOutputTokens)
        assertEquals(1, health.totalCalls)
    }

    // ── P3: MODULE 2 — SPARK SPEC INTELLIGENCE ──────────────────────────────────────────────────

    @Test
    fun p3_specIntelligence_extractsRequirements_detectsDuplicatesContradictions_andComputesCoverage() {
        val rawPrompt = """
            Build a checkout login app with dark mode only.
            Add a light mode only theme switcher.
            Build a checkout login app with dark mode only.
            Include unit tests for the shopping cart calculator.
        """.trimIndent()

        val spec = SparkSpecIntelligenceEngine.extractSpec(rawPrompt)
        assertEquals(rawPrompt, spec.originalUserRequest)
        assertTrue(spec.requirements.size >= 3)
        assertTrue(spec.duplicateInstructions.isNotEmpty())
        assertTrue(spec.contradictions.isNotEmpty())
        assertTrue(spec.missingRequirements.isNotEmpty()) // Missing auth/error handling hint for login/checkout

        val verified = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = mapOf(
                "src/CheckoutLoginTheme.kt" to "class CheckoutLoginTheme { fun toggleDarkLightMode() {} }",
                "test/CartCalculatorTest.kt" to "class CartCalculatorTest { fun testCart() {} }"
            ),
            passedTests = true,
            executionEvidence = "All unit tests passed"
        )
        assertTrue(verified.coveragePercent > 0)
        assertTrue(verified.finalCoverageSummary.isNotBlank())
    }

    // ── P4: MODULE 1 — SPARK COMPUTER OPERATOR ──────────────────────────────────────────────────

    @Test
    fun p4_computerOperator_inspectsDevelopedSite_refusesCaptchaBypass_gatesExternalActions_andRecoversSession() {
        val html = """
            <!doctype html>
            <html>
              <head><title>Spark Store Demo</title></head>
              <body>
                <h1>Welcome</h1>
                <form id="contact" action="/submit"><input name="email" type="email"/><button id="send">Send</button></form>
                <a href="/pricing">Pricing</a>
              </body>
            </html>
        """.trimIndent()

        val inspected = SparkComputerOperatorEngine.inspectDevelopedWebsite(
            context = context,
            taskId = "task_co_1",
            conversationId = "conv_co",
            previewUrl = "local-preview://workspace/store",
            htmlContent = html
        )
        assertEquals(BrowserSessionStatus.COMPLETED, inspected.status)
        assertEquals("Spark Store Demo", inspected.pageStructure?.title)
        assertEquals(1, inspected.pageStructure?.forms?.size)
        assertEquals(1, inspected.pageStructure?.buttons?.size)
        assertNull(inspected.screenshotNote)
        assertTrue(File(inspected.isolatedStorageDir).exists())

        // CAPTCHA page MUST trigger human takeover, NEVER bypass
        val captchaSession = SparkComputerOperatorEngine.createIsolatedSession(context, "task_co_2", "conv_co")
        val captchaRes = SparkComputerOperatorEngine.executeWorkflowBatch(
            context = context,
            sessionId = captchaSession.sessionId,
            steps = listOf(BrowserWorkflowStep(actionType = BrowserActionType.OPEN_URL, target = "local-preview://workspace/gate")),
            inlineHtmlProvider = { "<html><body><div class='g-recaptcha'>Verify you are human</div></body></html>" }
        )
        assertEquals(BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER, captchaRes.status)
        assertNotNull(captchaRes.humanTakeoverReason)

        val resumed = SparkComputerOperatorEngine.resumeAfterHumanTakeover(context, captchaSession.sessionId, "Solved manually")
        assertEquals(BrowserSessionStatus.READY, resumed?.status)

        // Consequential external form submission requires explicit approval
        val submitRes = SparkComputerOperatorEngine.executeWorkflowBatch(
            context = context,
            sessionId = captchaSession.sessionId,
            steps = listOf(
                BrowserWorkflowStep(
                    actionType = BrowserActionType.SUBMIT_FORM,
                    target = "local-preview://workspace/checkout",
                    isConsequentialExternalAction = true
                )
            )
        )
        assertEquals(BrowserSessionStatus.AWAITING_APPROVAL, submitRes.status)

        // Session persists and recovers cleanly
        val savedId = inspected.sessionId
        val recovered = SparkComputerOperatorEngine.recoverPersistedSession(context, savedId)
        assertNotNull(recovered)
        assertEquals("local-preview://workspace/store", recovered!!.currentUrl)
    }

    // ── P5: MODULE 5 — CONTINUOUS PROJECT GUARDIAN ──────────────────────────────────────────────

    @Test
    fun p5_projectGuardian_skipsRebuildOnTrivialEdit_andFlagsAdvisoriesUnusedDuplicatesRegressions() {
        val baseProject = CodingWorkspaceEngine.createProject(
            context = context,
            name = "GuardianApp",
            language = CodingLanguage.JAVASCRIPT
        )
        CodingWorkspaceEngine.upsertFile(context, baseProject.projectId, "package.json", """{"name":"guardian","dependencies":{"lodash":"4.17.15","unused-pkg":"1.0.0"}}""")
        CodingWorkspaceEngine.upsertFile(context, baseProject.projectId, "src/a.js", "export function calculateTotal(x) { return x * 2; }\n// comment")
        CodingWorkspaceEngine.upsertFile(context, baseProject.projectId, "src/b.js", "export function calculateTotal(x) { return x * 2; }")
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == baseProject.projectId }

        // 1. Trivial comment-only edit skips full rebuild
        val trivialReport = SparkProjectGuardianEngine.analyzeAndVerify(
            context = context,
            project = project,
            stack = DetectedTechStack.HTML_CSS_JS,
            changedFiles = mapOf(
                "src/a.js" to (
                    "export function calculateTotal(x) { return x * 2; }\n// old comment" to
                        "export function calculateTotal(x) { return x * 2; }\n// new comment"
                    )
            )
        )
        assertEquals(ChangeImpactLevel.TRIVIAL, trivialReport.impactLevel)
        assertTrue(trivialReport.skippedFullRebuild)
        assertTrue(trivialReport.targetedTestsRun.isEmpty())

        // 2. Meaningful edit runs tests & catches advisory, unused package, duplicate symbol, and regression
        val fullReport = SparkProjectGuardianEngine.analyzeAndVerify(
            context = context,
            project = project,
            stack = DetectedTechStack.HTML_CSS_JS,
            changedFiles = mapOf(
                "src/a.js" to (
                    "export function calculateTotal(x) { try { return x * 2; } catch (e) { return 0; } }" to
                        "export function calculateTotal(x) { return x * 2; } // TODO fix"
                    )
            )
        )
        assertFalse(fullReport.skippedFullRebuild)
        assertTrue(fullReport.securityAdvisories.any { it.packageName == "lodash" })
        assertTrue(fullReport.unusedPackages.contains("unused-pkg"))
        assertTrue(fullReport.duplicateImplementations.any { it.symbolName == "calculateTotal" })
        assertTrue(fullReport.regressionAlerts.isNotEmpty())
        assertTrue(fullReport.releaseVerificationSummary.isNotBlank())
    }

    // ── P6: MODULE 6 — SPARK DATA INTELLIGENCE LAB ──────────────────────────────────────────────

    @Test
    fun p6_dataIntelligenceLab_parsesAllFormats_enforcesMemoryCap_runsIsolatedSql_andBlocksInjection() {
        // 1. CSV cleaning, stats, upward trend, chart spec, export, and isolated SQL SELECT
        val csv = """
            month,revenue
            Jan,100
            Jan,100
            Feb,150
            Mar,220
            Apr,310
        """.trimIndent().toByteArray()
        val csvReport = SparkDataIntelligenceLabEngine.analyzeBytes(
            context = context,
            fileName = "quarterly.csv",
            bytes = csv,
            sqlQuery = "SELECT month, revenue FROM dataset WHERE revenue >= 150 ORDER BY revenue DESC"
        )
        assertEquals(DataSourceFormat.CSV, csvReport.format)
        assertEquals(1, csvReport.duplicatesRemoved)
        assertEquals(4, csvReport.rowsLoadedInMemory)
        assertEquals("UPWARD", csvReport.trend?.direction)
        assertNotNull(csvReport.chartSpec)
        assertNotNull(csvReport.exportedCsvPath)
        assertTrue(File(csvReport.exportedCsvPath!!).exists())
        assertNull(csvReport.sqlResult?.error)
        assertEquals(3, csvReport.sqlResult?.rowCount)

        // 2. SQL injection / mutation is strictly blocked
        val injection = SparkDataIntelligenceLabEngine.executeIsolatedSelectSql(
            columns = listOf("month", "revenue"),
            rows = listOf(listOf("Jan", "100")),
            rawSql = "SELECT * FROM dataset; DROP TABLE dataset"
        )
        assertNotNull(injection.error)
        val pragma = SparkDataIntelligenceLabEngine.executeIsolatedSelectSql(
            columns = listOf("month", "revenue"),
            rows = listOf(listOf("Jan", "100")),
            rawSql = "PRAGMA table_info(dataset)"
        )
        assertNotNull(pragma.error)

        // 3. Memory safety cap truncation
        val bigCsv = buildString {
            appendLine("id,val")
            for (i in 1..25) appendLine("$i,${i * 10}")
        }.toByteArray()
        val capped = SparkDataIntelligenceLabEngine.analyzeBytes(
            context = null,
            fileName = "big.csv",
            bytes = bigCsv,
            maxRowsInMemory = 5
        )
        assertTrue(capped.truncatedForMemorySafety)
        assertEquals(5, capped.rowsLoadedInMemory)
        assertEquals(25, capped.totalRowsScanned)

        // 4. Real Excel .xlsx (ZIP + XML), JSON, PDF, and SQL dump formats
        val xlsxBytes = createMinimalXlsxBytes()
        val xlsxRep = SparkDataIntelligenceLabEngine.analyzeBytes(null, "sales.xlsx", xlsxBytes)
        assertEquals(DataSourceFormat.EXCEL_XLSX, xlsxRep.format)
        assertEquals(listOf("Item", "Price"), xlsxRep.columns)
        assertEquals(1, xlsxRep.rowsLoadedInMemory)

        val jsonRep = SparkDataIntelligenceLabEngine.analyzeBytes(
            null,
            "metrics.json",
            """[{"city":"Austin","users":120},{"city":"Seattle","users":180}]""".toByteArray()
        )
        assertEquals(DataSourceFormat.JSON, jsonRep.format)
        assertEquals(2, jsonRep.rowsLoadedInMemory)

        val sqlDumpRep = SparkDataIntelligenceLabEngine.analyzeBytes(
            null,
            "dump.sql",
            "INSERT INTO orders (sku, qty) VALUES ('A1', 5), ('B2', 9);".toByteArray()
        )
        assertEquals(DataSourceFormat.SQL_DUMP, sqlDumpRep.format)
        assertEquals(2, sqlDumpRep.rowsLoadedInMemory)

        val pdfRep = SparkDataIntelligenceLabEngine.analyzeBytes(
            null,
            "report.pdf",
            "%PDF-1.4\n(Region,Total) Tj\n(West,420) Tj\n%%EOF".toByteArray()
        )
        assertEquals(DataSourceFormat.PDF, pdfRep.format)
        assertTrue(pdfRep.rowsLoadedInMemory >= 1)

        // 5. Dataset comparison
        val cmp = SparkDataIntelligenceLabEngine.compareDatasets(
            leftColumns = listOf("id", "old_col"),
            leftRows = listOf(listOf("1", "a")),
            rightColumns = listOf("id", "new_col"),
            rightRows = listOf(listOf("1", "x"), listOf("2", "y"))
        )
        assertEquals(listOf("new_col"), cmp.addedColumns)
        assertEquals(listOf("old_col"), cmp.removedColumns)
        assertEquals(1, cmp.rowDelta)
    }

    // ── P7: MODULE 7 — SPARK SKILL FORGE ────────────────────────────────────────────────────────

    @Test
    fun p7_skillForge_requiresValidationBeforeReuse_tracksVersions_andCannotBypassPolicy() {
        val skill = SparkSkillForgeEngine.createFromNaturalLanguage(
            context = context,
            naturalLanguageSpec = "Create a skill named Invoice Auditor to inspect CSV invoices and flag totals"
        )
        assertEquals(1, skill.version)
        assertFalse(skill.validatedForReuse)

        // Unvalidated skill MUST NOT auto-invoke
        assertNull(SparkSkillForgeEngine.findAndValidateAutoSkill(context, "Please run invoice auditor on my file"))

        // Validate skill via test cases -> now reusable
        val validation = SparkSkillForgeEngine.testAndValidateSkill(context, skill.skillId)
        assertTrue(validation.passedAll)
        val matched = SparkSkillForgeEngine.findAndValidateAutoSkill(context, "Please run invoice auditor on my file")
        assertNotNull(matched)
        assertEquals(PolicyDecisionStatus.ALLOWED, matched!!.policyDecision.status)

        // Editing increments version history & requires re-validation
        val edited = SparkSkillForgeEngine.editSkill(context, skill.skillId, "Add currency check") {
            it.copy(instructions = it.instructions + " with USD currency check")
        }
        assertNotNull(edited)
        assertEquals(2, edited!!.version)
        assertEquals(2, edited.versionHistory.size)
        assertFalse(edited.validatedForReuse)

        // Duplicate, combine, export/import, and disable
        val copy = SparkSkillForgeEngine.duplicateSkill(context, skill.skillId, "Invoice Auditor Copy")
        assertNotNull(copy)
        val combined = SparkSkillForgeEngine.combineSkills(context, skill.skillId, copy!!.skillId, "Combined Auditor")
        assertNotNull(combined)
        val exportedJson = SparkSkillForgeEngine.exportSkillJson(skill.skillId)
        assertNotNull(exportedJson)
        val imported = SparkSkillForgeEngine.importSkillJson(context, exportedJson!!)
        assertTrue(imported.isSuccess)
        assertFalse(imported.getOrThrow().validatedForReuse)

        // Skill requesting external/destructive scope CANNOT bypass global Trust & Policy
        val externalSkill = SparkSkillForgeEngine.createSkill(
            context,
            SparkReusableSkill(
                name = "External Publisher",
                description = "Publishes externally",
                instructions = "Publish external release",
                permissionScopes = listOf("external:publish"),
                triggerKeywords = listOf("publisher"),
                testCases = listOf(
                    com.example.data.ultrapro.SkillTestCase(
                        sampleInput = "Publish release",
                        expectedKeywords = listOf("publish"),
                        mustRequireApproval = true
                    )
                )
            )
        )
        assertTrue(SparkSkillForgeEngine.testAndValidateSkill(context, externalSkill.skillId).passedAll)
        val externalMatch = SparkSkillForgeEngine.findAndValidateAutoSkill(context, "Trigger external publisher now")
        assertNotNull(externalMatch)
        assertEquals(PolicyDecisionStatus.REQUIRES_APPROVAL, externalMatch!!.policyDecision.status)
    }

    // ── P8: MODULE 8 — SPARK EVALUATION LAB ─────────────────────────────────────────────────────

    @Test
    fun p8_evaluationLab_executesRealBenchmarks_andComputesBeforeAfterRegressionDelta() {
        val baseline = SparkEvaluationLabEngine.runReproducibleBenchmarkSuite(context, "Baseline Suite")
        assertTrue(baseline.totalCases >= 6)
        assertEquals(baseline.totalCases, baseline.passedCases)
        assertEquals(100, baseline.passRatePercent)
        assertTrue(baseline.totalLatencyMs > 0L)
        assertTrue(baseline.modelComparison.size >= 2)

        val simulatedRegression = baseline.copy(
            reportId = "eval_regressed",
            passedCases = baseline.passedCases - 1,
            passRatePercent = ((baseline.passedCases - 1) * 100) / baseline.totalCases,
            caseResults = baseline.caseResults.mapIndexed { idx, c ->
                if (idx == 0) c.copy(passed = false, failureCause = "Injected regression") else c
            }
        )
        val delta = SparkEvaluationLabEngine.compareBeforeAfter(baseline, simulatedRegression)
        assertTrue(delta.deltaPercent < 0)
        assertEquals(listOf(baseline.caseResults.first().caseId), delta.newlyFailingCases)
    }

    // ── P9: MODULE 9 — SPARK CONNECTOR FABRIC ───────────────────────────────────────────────────

    @Test
    fun p9_connectorFabric_importsOpenApi_rejectsRawSecretsAndSsrf_andGatesMutatingTools() {
        val openApi = """
            {
              "openapi": "3.0.3",
              "info": { "title": "Weather Hub", "version": "1.2.0" },
              "servers": [{ "url": "https://api.weatherhub.example.com" }],
              "paths": {
                "/forecast": {
                  "get": { "operationId": "getForecast", "summary": "Read city weather forecast" }
                },
                "/alerts": {
                  "post": { "operationId": "publishAlert", "summary": "Publish external weather alert" }
                }
              }
            }
        """.trimIndent()

        val imported = SparkConnectorFabricEngine.importOpenApiSchema(context, openApi, secretReferenceKey = "WEATHER_API_KEY")
        assertTrue(imported.isSuccess)
        val conn = imported.getOrThrow()
        assertEquals(2, conn.tools.size)

        // Raw secret in secretReferenceKey MUST be rejected
        val rawSecretReject = SparkConnectorFabricEngine.registerConnector(
            context,
            SparkConnectorDefinition(
                name = "BadSecret",
                protocol = ConnectorProtocol.REST_API,
                baseUrl = "https://api.example.com",
                secretReferenceKey = "sk-raw-secret-token-123456"
            )
        )
        assertTrue(rawSecretReject.isFailure)

        // SSRF baseUrl MUST be rejected
        val ssrfReject = SparkConnectorFabricEngine.registerConnector(
            context,
            SparkConnectorDefinition(
                name = "BadHost",
                protocol = ConnectorProtocol.MCP,
                baseUrl = "http://169.254.169.254"
            )
        )
        assertTrue(ssrfReject.isFailure)

        // Incompatible platform version MUST be rejected
        val versionReject = SparkConnectorFabricEngine.registerConnector(
            context,
            SparkConnectorDefinition(
                name = "FutureConnector",
                protocol = ConnectorProtocol.OAUTH2,
                baseUrl = "https://api.example.com",
                minSparkVersion = "9.0.0"
            )
        )
        assertTrue(versionReject.isFailure)

        // Prompt-scoped discovery finds relevant tools without auto-executing unrelated connectors
        val discovered = SparkConnectorFabricEngine.discoverRelevantToolsForPrompt("Check the city weather forecast")
        assertTrue(discovered.any { it.second.toolId == "getForecast" })

        // Mutating POST tool requires explicit Trust & Policy approval
        val mutatingCall = SparkConnectorFabricEngine.invokeTool(context, conn.connectorId, "publishAlert")
        assertFalse(mutatingCall.executed)
        assertTrue(mutatingCall.requiresApproval)
    }

    // ── ROOM MIGRATION 7 -> 8 + CENTRAL ORCHESTRATOR END-TO-END ────────────────────────────────

    @Test
    fun roomMigration7To8_createsUltraProRecordsTableCleanly() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null) // in-memory DB
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Baseline v7 table not required for migration smoke test
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val db = helper.writableDatabase
        SparkDatabase.MIGRATION_7_8.migrate(db)
        db.execSQL(
            "INSERT INTO ultra_pro_records (recordId, moduleKind, taskId, title, status, payloadJson, sha256Checksum, createdAt, updatedAt) " +
                "VALUES ('rec_1', 'TIME_MACHINE', 'task_1', 'Trace 1', 'COMPLETED', '{}', 'abc', 1000, 1000)"
        )
        db.query("SELECT recordId, moduleKind FROM ultra_pro_records WHERE recordId = 'rec_1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("rec_1", cursor.getString(0))
            assertEquals("TIME_MACHINE", cursor.getString(1))
        }
        helper.close()
    }

    @Test
    fun centralOrchestrator_routesUltraProModulesInline_andPreservesNormalChat() = runBlocking {
        // Normal chat must remain GENERAL_CHAT (never hijacked)
        val normal = InlineAgentIntentDetector.classify("What is the capital of France?")
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, normal.taskKind)
        assertFalse(normal.isInlineOrchestrated)

        // Data Intelligence Lab routed through central orchestrator
        val csvRaw = "team,score\nAlpha,10\nBeta,25\nGamma,40\n".toByteArray()
        val csvBase64 = Base64.encodeToString(csvRaw, Base64.NO_WRAP)
        val dataAttachment = ResolvedInlineAttachment("scores.csv", "text/csv", csvBase64, csvRaw.size.toLong())
        val dataIntent = InlineAgentIntentDetector.classify(
            prompt = "Analyze this CSV dataset and compute statistics",
            attachments = listOf(dataAttachment)
        )
        assertEquals(InlineAgentTaskKind.DATA_ANALYSIS, dataIntent.taskKind)
        val dataState = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_orch_1",
            messageId = "msg_orch_1",
            prompt = "Analyze this CSV dataset and compute statistics",
            intentResult = dataIntent,
            attachments = listOf(dataAttachment),
            userLockedModel = SparkAiModel.SPARK_PRO
        )
        assertEquals(InlineAgentStatus.COMPLETED, dataState.status)
        assertNotNull(dataState.dataAnalysisReport)
        assertNotNull(dataState.specMap)
        assertEquals(SparkAiModel.SPARK_PRO, dataState.modelRoutingDecision?.selectedSparkModel)
        assertTrue(dataState.modelRoutingDecision?.honoredUserLock == true)
        assertTrue((dataState.timeMachineSummary?.eventCount ?: 0) >= 2)

        // Evaluation Lab routed through central orchestrator
        val evalIntent = InlineAgentIntentDetector.classify("Run evaluation lab benchmark suite")
        assertEquals(InlineAgentTaskKind.EVALUATION_LAB, evalIntent.taskKind)
        val evalState = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_orch_2",
            messageId = "msg_orch_2",
            prompt = "Run evaluation lab benchmark suite",
            intentResult = evalIntent
        )
        assertEquals(InlineAgentStatus.COMPLETED, evalState.status)
        assertNotNull(evalState.evaluationReport)
        assertTrue(evalState.modelRoutingDecision?.skippedUnnecessaryModelCall == true)

        // Coding build through central orchestrator populates Guardian, Spec coverage, Browser preview inspection & Time Machine
        val buildIntent = InlineAgentIntentDetector.classify("Build a sleek calculator web app with dark mode")
        val buildState = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_orch_3",
            messageId = "msg_orch_3",
            prompt = "Build a sleek calculator web app with dark mode",
            intentResult = buildIntent
        )
        assertEquals(InlineAgentStatus.COMPLETED, buildState.status)
        assertNotNull(buildState.projectGuardianReport)
        assertNotNull(buildState.specMap)
        assertNotNull(buildState.browserSession)
        assertTrue((buildState.timeMachineSummary?.checkpointCount ?: 0) >= 1)
    }

    // ── COMPACT INLINE COMPOSE UI & PROGRESSIVE DISCLOSURE ─────────────────────────────────────

    @Test
    fun inlineUltraProUi_rendersCollapsedByDefault_expandsCleanly_andNeverDisplaysSparkAiLabel() {
        val spec = SparkSpecIntelligenceEngine.extractSpec("Analyze quarterly sales CSV and inspect preview site")
        val modelRoute = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(taskType = ModelRoutingTaskType.DATA_ANALYSIS, estimatedInputTokens = 300)
        )
        val dataRep = SparkDataIntelligenceLabEngine.analyzeBytes(
            context = context,
            fileName = "sales.csv",
            bytes = "month,rev\nJan,10\nFeb,20\nMar,35\n".toByteArray(),
            sqlQuery = "SELECT month, rev FROM dataset"
        )
        val browser = SparkComputerOperatorEngine.inspectDevelopedWebsite(
            context = context,
            taskId = "ui_task_1",
            conversationId = "conv_ui",
            previewUrl = "local-preview://workspace/demo",
            htmlContent = "<html><head><title>Demo App</title></head><body><h1>Demo</h1><button>Go</button></body></html>"
        )
        val evalRep = SparkEvaluationLabEngine.runReproducibleBenchmarkSuite(context, "UI Eval")
        val skill = SparkSkillForgeEngine.createFromNaturalLanguage(context, "Create skill named Sales Cleaner")
        val tmSummary = SparkTimeMachineEngine.getTraceSummary("ui_task_1")

        val uiState = InlineAgentTaskState(
            taskId = "ui_task_1",
            conversationId = "conv_ui",
            messageId = "msg_ui",
            prompt = "Analyze quarterly sales CSV",
            taskKind = InlineAgentTaskKind.DATA_ANALYSIS,
            status = InlineAgentStatus.COMPLETED,
            steps = listOf(InlineTaskStep("analyze", "Analyzed", InlineTaskStepStatus.COMPLETED)),
            specMap = spec,
            modelRoutingDecision = modelRoute,
            browserSession = browser,
            dataAnalysisReport = dataRep,
            invokedSkill = skill,
            evaluationReport = evalRep,
            connectorSummary = "1 connector active",
            timeMachineSummary = tmSummary
        )

        var takeoverClicked = false
        var replayClicked = false
        var bugReportClicked = false

        composeTestRule.setContent {
            SparkTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SparkInlineAgentCard(
                        task = uiState,
                        onBrowserTakeover = { takeoverClicked = true },
                        onReplaySafeSteps = { replayClicked = true },
                        onCopyBugReport = { bugReportClicked = true }
                    )
                }
            }
        }

        // Compact badges visible; detail drawers collapsed by default
        composeTestRule.onNodeWithTag("ultra_pro_model_chip", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("ultra_pro_skill_chip", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("ultra_pro_connector_chip", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("ultra_pro_spec_body").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ultra_pro_browser_body").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ultra_pro_data_body").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ultra_pro_eval_body").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ultra_pro_tm_body").assertDoesNotExist()

        // Expand Data Lab -> inline chart & table appear
        composeTestRule.onNodeWithTag("ultra_pro_data_header").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ultra_pro_data_chart", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("ultra_pro_data_table", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Collapse Data Lab & expand Browser Operator -> Take over button works
        composeTestRule.onNodeWithTag("ultra_pro_data_header").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ultra_pro_browser_header").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ultra_pro_browser_takeover_btn").performScrollTo().performClick()
        assertTrue(takeoverClicked)

        // Expand Time Machine -> Replay Safe & Bug Report buttons work
        composeTestRule.onNodeWithTag("ultra_pro_tm_header").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ultra_pro_tm_replay_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ultra_pro_tm_bug_report_btn").performScrollTo().performClick()
        assertTrue(replayClicked)
        assertTrue(bugReportClicked)

        // Ensure "Spark AI" never leaks inside the inline agent card
        val sparkAiNodes = composeTestRule.onAllNodesWithText("Spark AI", substring = true, ignoreCase = true)
            .fetchSemanticsNodes()
        assertTrue("Inline card must not display 'Spark AI'", sparkAiNodes.isEmpty())
    }

    private fun createMinimalXlsxBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <sst><si><t>Item</t></si><si><t>Price</t></si><si><t>Widget</t></si></sst>"""
                    .trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <worksheet><sheetData>
                  <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                  <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>49.99</v></c></row>
                </sheetData></worksheet>"""
                    .trimIndent().toByteArray()
            )
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
