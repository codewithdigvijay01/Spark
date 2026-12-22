package com.example

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineAgentIntentDetector
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.InlineFileChangeSummary
import com.example.data.agent.InlinePermissionPrompt
import com.example.data.agent.InlineTaskStep
import com.example.data.agent.InlineTaskStepStatus
import com.example.data.agent.SegmentTimingState
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingProjectZipManager
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.coding.DiffChangeKind
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.security.SparkReliabilityMonitor
import com.example.ui.components.SparkInlineAgentCard
import com.example.ui.components.formatElapsedWorkDuration
import com.example.ui.theme.SparkTheme
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkInlineAgenticVibeCodingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InlineAgentOrchestrator.clearForTest(context)
        CodingWorkspaceEngine.clearAllForTest(context)
        SparkReliabilityMonitor.clearForTest(context)
    }

    @Test
    fun `01 simple greeting and arithmetic skip coding and web search`() {
        val hiIntent = InlineAgentIntentDetector.classify("Hi", globalWebSearchEnabled = true)
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, hiIntent.taskKind)
        assertFalse(hiIntent.isAgenticCoding)
        assertFalse(hiIntent.webSearchDecision.shouldExecuteSearch)

        val mathIntent = InlineAgentIntentDetector.classify("24 * 15", globalWebSearchEnabled = true)
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, mathIntent.taskKind)
        assertFalse(mathIntent.isAgenticCoding)
        assertFalse(mathIntent.webSearchDecision.shouldExecuteSearch)
    }

    @Test
    fun `02 natural coding request auto-classifies without mode selector`() {
        val intent = InlineAgentIntentDetector.classify(
            prompt = "Build a responsive calculator web app with dark buttons"
        )
        assertEquals(InlineAgentTaskKind.CODING_BUILD, intent.taskKind)
        assertTrue(intent.isAgenticCoding)
        assertEquals(DetectedTechStack.HTML_CSS_JS, intent.detectedStack)
        assertTrue(intent.requiresWebPreview)
    }

    @Test
    fun `03 automatic multi-stack detection covers major languages and frameworks`() {
        assertEquals(DetectedTechStack.PYTHON, InlineAgentIntentDetector.detectTechStack("Write a FastAPI script in Python"))
        assertEquals(DetectedTechStack.REACT, InlineAgentIntentDetector.detectTechStack("Create a React dashboard component"))
        assertEquals(DetectedTechStack.NEXT_JS, InlineAgentIntentDetector.detectTechStack("Scaffold a Next.js portfolio page"))
        assertEquals(DetectedTechStack.KOTLIN, InlineAgentIntentDetector.detectTechStack("Write a Kotlin coroutine helper"))
        assertEquals(DetectedTechStack.ANDROID, InlineAgentIntentDetector.detectTechStack("Create an Android Jetpack Compose screen"))
        assertEquals(DetectedTechStack.FLUTTER_DART, InlineAgentIntentDetector.detectTechStack("Build a Flutter Dart timer widget"))
        assertEquals(DetectedTechStack.TYPESCRIPT, InlineAgentIntentDetector.detectTechStack("Build a TypeScript utility module"))
        assertEquals(DetectedTechStack.SQL, InlineAgentIntentDetector.detectTechStack("Write a SQL migration for users table"))
        assertEquals(DetectedTechStack.C_CPP, InlineAgentIntentDetector.detectTechStack("Write a C++ binary search program"))
    }

    @Test
    fun `04 pure conceptual question stays general chat`() {
        val intent = InlineAgentIntentDetector.classify("Explain what React hooks are")
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, intent.taskKind)
        assertFalse(intent.isAgenticCoding)
    }

    @Test
    fun `05 package installation request triggers inline permission prompt`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Create a dashboard and install tailwindcss")
        assertTrue(intent.requestsPackageInstall)

        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_perm",
            messageId = "msg_perm",
            prompt = "Create a dashboard and install tailwindcss",
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.AWAITING_PERMISSION, state.status)
        assertNotNull(state.permissionPrompt)
        assertFalse(state.permissionPrompt!!.isResolved)
        assertEquals("Waiting for permission", InlineAgentOrchestrator.resolveActiveInlineOperationLabel(state))
    }

    @Test
    fun `06 approving inline permission adds package to manifest and finishes task`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build a web widget and install dayjs")
        val initial = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_allow",
            messageId = "msg_allow",
            prompt = "Build a web widget and install dayjs",
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.AWAITING_PERMISSION, initial.status)

        val completed = InlineAgentOrchestrator.approvePermissionBlocking(context, initial.taskId)
        assertNotNull(completed)
        assertEquals(InlineAgentStatus.COMPLETED, completed!!.status)
        assertTrue(completed.permissionPrompt!!.approved)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == completed.projectId }
        assertTrue(project.dependencies.any { it.name.contains("dayjs", ignoreCase = true) && it.approvedByUser })
    }

    @Test
    fun `07 denying inline permission preserves clean project without adding dependency`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build a web widget and install lodash")
        val initial = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_deny",
            messageId = "msg_deny",
            prompt = "Build a web widget and install lodash",
            intentResult = intent,
            useRemoteAi = false
        )
        val denied = InlineAgentOrchestrator.denyPermission(context, initial.taskId)
        assertNotNull(denied)
        assertFalse(denied!!.permissionPrompt!!.approved)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == denied.projectId }
        assertTrue(project.dependencies.isEmpty())
    }

    @Test
    fun `08 inline web project generation creates real files and sandboxed preview HTML`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build a responsive calculator web app")
        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_web",
            messageId = "msg_web",
            prompt = "Build a responsive calculator web app",
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, state.status)
        assertNotNull(state.projectId)
        assertNotNull(state.executionResult?.previewHtml)
        assertTrue(state.executionResult!!.previewHtml!!.contains("<html"))
        assertTrue(state.fileChanges.any { it.relativePath == "index.html" })
        assertTrue(state.fileChanges.any { it.relativePath == "styles.css" })
        assertTrue(state.fileChanges.any { it.relativePath == "app.js" })
    }

    @Test
    fun `09 automated error inspection detects syntax errors and self-repairs`() {
        CodingWorkspaceEngine.ensureInitialized(context)
        val proj = CodingWorkspaceEngine.createProject(context, "Broken Web", CodingLanguage.HTML_JS_CSS)
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "index.html",
            "<html><head><script>console.log('hi');</head><body><h1>Hi</h1></body></html>"
        )
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "app.js",
            "function broken() { return 42;"
        )
        val broken = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val preErrors = InlineCodeExecutionEngine.inspectRealProjectErrors(broken, DetectedTechStack.HTML_CSS_JS)
        assertTrue(preErrors.size >= 2)

        val exec = InlineCodeExecutionEngine.verifyExecuteAndRepair(context, broken, DetectedTechStack.HTML_CSS_JS)
        assertTrue("Expected self-repair to clear syntax errors, remaining=${exec.detectedErrors}", exec.passedVerification)
        assertTrue(exec.detectedErrors.isEmpty())
    }

    @Test
    fun `10 unsupported local toolchains report honest limitation notice without fabricating output`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build an Android Kotlin module for stopwatch")
        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_kt",
            messageId = "msg_kt",
            prompt = "Build an Android Kotlin module for stopwatch",
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, state.status)
        val exec = state.executionResult
        assertNotNull(exec)
        if (!exec!!.executedLocally) {
            assertFalse(exec.honestLimitationNotice.isNullOrBlank())
            assertTrue(state.summaryMarkdown.contains("not installed on this Android device", ignoreCase = true))
        }
    }

    @Test
    fun `11 conversational follow-up edit modifies existing project and records snapshot`() = runBlocking {
        val firstIntent = InlineAgentIntentDetector.classify("Build a calculator app")
        val firstState = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_followup",
            messageId = "msg_1",
            prompt = "Build a calculator app",
            intentResult = firstIntent,
            useRemoteAi = false
        )
        val projectId = firstState.projectId!!

        val followIntent = InlineAgentIntentDetector.classify(
            prompt = "Make the button green and add dark mode",
            hasActiveProjectInConversation = true
        )
        assertEquals(InlineAgentTaskKind.CODING_FOLLOW_UP, followIntent.taskKind)

        val secondState = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_followup",
            messageId = "msg_2",
            prompt = "Make the button green and add dark mode",
            intentResult = followIntent,
            useRemoteAi = false
        )
        assertEquals(projectId, secondState.projectId)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == projectId }
        assertTrue(project.snapshots.size >= 2)
        val css = project.files["styles.css"]?.content.orEmpty()
        assertTrue(css.contains("#10b981") || css.contains("#0b0f17"))
    }

    @Test
    fun `12 uploaded ZIP archive inspection and inline modification blocks unsafe binaries`() = runBlocking {
        val zipBytes = buildZipBytes(
            mapOf(
                "index.html" to "<html><body><h1>Uploaded Site</h1></body></html>",
                "styles.css" to "body { color: white; }",
                "malware.exe" to "MZ",
                ".env" to "API_KEY=secret123"
            )
        )
        val attachment = ResolvedInlineAttachment(
            name = "starter.zip",
            mimeType = "application/zip",
            base64Data = Base64.encodeToString(zipBytes, Base64.NO_WRAP),
            sizeBytes = zipBytes.size.toLong()
        )
        val intent = InlineAgentIntentDetector.classify(
            prompt = "Inspect this ZIP and add dark mode",
            attachments = listOf(attachment)
        )
        assertEquals(InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY, intent.taskKind)

        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_zip",
            messageId = "msg_zip",
            prompt = "Inspect this ZIP and add dark mode",
            intentResult = intent,
            attachments = listOf(attachment),
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, state.status)
        assertNotNull(state.zipSummary)
        assertEquals(2, state.zipSummary!!.fileCount)
        assertTrue(state.zipSummary!!.blockedEntries.size == 2)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == state.projectId }
        assertFalse(project.files.containsKey("malware.exe"))
        assertFalse(project.files.containsKey(".env"))
        assertTrue(project.files["styles.css"]?.content.orEmpty().contains("#0b0f17"))
    }

    @Test
    fun `13 path traversal inside uploaded ZIP is blocked safely`() = runBlocking {
        val evilZipBytes = buildZipBytes(
            mapOf("../../etc/passwd" to "root:x:0:0")
        )
        val attachment = ResolvedInlineAttachment(
            name = "evil.zip",
            mimeType = "application/zip",
            base64Data = Base64.encodeToString(evilZipBytes, Base64.NO_WRAP),
            sizeBytes = evilZipBytes.size.toLong()
        )
        val intent = InlineAgentIntentDetector.classify("Inspect ZIP", listOf(attachment))
        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_evil_zip",
            messageId = "msg_evil",
            prompt = "Inspect ZIP",
            intentResult = intent,
            attachments = listOf(attachment),
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.FAILED, state.status)
        assertTrue(state.errorMessage.orEmpty().contains("traversal", ignoreCase = true))
    }

    @Test
    fun `14 ZIP export packages project with SHA256 manifest and excludes secrets`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build a calculator web app")
        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_export",
            messageId = "msg_export",
            prompt = "Build a calculator web app",
            intentResult = intent,
            useRemoteAi = false
        )
        val projectId = state.projectId!!
        CodingWorkspaceEngine.upsertFile(context, projectId, ".env", "GEMINI_API_KEY=AIzaFakeSecretKey1234567890")
        val exportedZip = InlineCodeExecutionEngine.exportProjectZip(context, projectId).getOrThrow()
        assertTrue(exportedZip.exists())

        ZipFile(exportedZip).use { zf ->
            val names = zf.entries().toList().map { it.name }
            assertTrue(names.contains(CodingProjectZipManager.MANIFEST_FILE_NAME))
            assertTrue(names.contains("index.html"))
            assertFalse(names.contains(".env"))
        }
    }

    @Test
    fun `15 atomic checkpoint persistence validates SHA256 and rejects tampered JSON`() {
        val state = InlineAgentTaskState(
            taskId = "cp_task_1",
            conversationId = "conv_cp",
            messageId = "msg_cp",
            prompt = "Build app",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.PAUSED_CHECKPOINT,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing files", InlineTaskStepStatus.PENDING)
            ),
            timing = SegmentTimingState(segmentIndex = 1, elapsedInSegmentMs = 3_600_000L, totalElapsedMs = 3_600_000L)
        )
        val file = InlineAgentOrchestrator.saveAtomicCheckpoint(context, state)
        assertTrue(file.exists())
        val loaded = InlineAgentOrchestrator.loadAtomicCheckpoint(context, "cp_task_1")
        assertNotNull(loaded)
        assertEquals("cp_task_1", loaded!!.taskId)

        val tampered = file.readText().replace("Build app", "Tampered Prompt")
        file.writeText(tampered)
        assertNull(InlineAgentOrchestrator.loadAtomicCheckpoint(context, "cp_task_1"))
    }

    @Test
    fun `16 60-minute segment limit pauses gracefully and saves checkpoint`() = runBlocking {
        val sixtyMinMs = 60L * 60L * 1000L
        assertEquals(sixtyMinMs, InlineAgentOrchestrator.DEFAULT_SEGMENT_LIMIT_MS)

        val intent = InlineAgentIntentDetector.classify("Build a web app")
        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_60m",
            messageId = "msg_60m",
            prompt = "Build a web app",
            intentResult = intent,
            segmentLimitMs = sixtyMinMs,
            simulatedStepElapsedMs = 30L * 60L * 1000L,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.PAUSED_CHECKPOINT, state.status)
        assertTrue(state.checkpointSaved)
        assertTrue(state.canContinueFromCheckpoint)
        assertEquals("Checkpoint saved — Ready to continue.", InlineAgentOrchestrator.resolveActiveInlineOperationLabel(state))
        assertEquals(InlineTaskStepStatus.COMPLETED, state.steps.first { it.id == "analyze" }.status)
        assertEquals(InlineTaskStepStatus.COMPLETED, state.steps.first { it.id == "implement" }.status)
        assertEquals(InlineTaskStepStatus.PENDING, state.steps.first { it.id == "verify" }.status)
    }

    @Test
    fun `17 continuing from checkpoint resumes remaining steps cleanly and tracks multi-segment duration`() = runBlocking {
        val sixtyMinMs = 60L * 60L * 1000L
        val tenMinMs = 10L * 60L * 1000L
        val intent = InlineAgentIntentDetector.classify("Build a web app")
        val paused = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_resume",
            messageId = "msg_resume",
            prompt = "Build a web app",
            intentResult = intent,
            segmentLimitMs = sixtyMinMs,
            simulatedStepElapsedMs = 30L * 60L * 1000L,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.PAUSED_CHECKPOINT, paused.status)

        val resumed = InlineAgentOrchestrator.continueFromCheckpointBlocking(
            context = context,
            taskId = paused.taskId,
            additionalElapsedMs = tenMinMs
        )
        assertNotNull(resumed)
        assertEquals(InlineAgentStatus.COMPLETED, resumed!!.status)
        assertTrue(resumed.steps.all { it.status == InlineTaskStepStatus.COMPLETED })
        assertEquals(sixtyMinMs + tenMinMs, resumed.timing.totalElapsedMs)
        assertEquals("Worked for 1 hr 10 min", formatElapsedWorkDuration(resumed.timing.totalElapsedMs))
        val segSummary = InlineAgentOrchestrator.formatCompactSegmentBreakdown(resumed.timing)
        assertTrue(segSummary.contains("Segment 1: 1 hr") || segSummary.contains("Segment 1: 60 min"))
        assertTrue(segSummary.contains("Segment 2: 10 min"))
    }

    @Test
    fun `18 startup consistency recovery restores interrupted checkpointed tasks`() = runBlocking {
        val state = InlineAgentTaskState(
            taskId = "recover_me",
            conversationId = "conv_rec",
            messageId = "msg_rec",
            prompt = "Build portfolio",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.RUNNING,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing files", InlineTaskStepStatus.RUNNING)
            ),
            timing = SegmentTimingState(segmentIndex = 1, elapsedInSegmentMs = 12_000L, totalElapsedMs = 12_000L)
        )
        InlineAgentOrchestrator.saveAtomicCheckpoint(context, state)
        SparkReliabilityMonitor.runStartupConsistencyCheck(context)

        val recovered = InlineAgentOrchestrator.getTask("recover_me")
        assertNotNull(recovered)
        assertEquals(InlineAgentStatus.PAUSED_CHECKPOINT, recovered!!.status)
        assertTrue(recovered.canContinueFromCheckpoint)
        assertEquals(InlineTaskStepStatus.PAUSED, recovered.steps.first { it.id == "implement" }.status)
    }

    @Test
    fun `19 adaptive research plan sync uses genuine steps and never displays Spark AI`() {
        val synced = InlineAgentOrchestrator.syncInlineResearchTask(
            conversationId = "conv_res",
            messageId = "msg_res",
            prompt = "Latest Android 16 release updates",
            activityEvents = listOf(
                ActivityEvent(
                    conversationId = "conv_res",
                    researchTaskId = "res_1",
                    agentName = "ResearchAgent",
                    toolName = "web_search",
                    operation = "Searching official release notes",
                    status = ExecutionStatus.RUNNING
                )
            ),
            isSearchingWeb = true,
            isStreaming = true
        )
        assertEquals(InlineAgentTaskKind.ADAPTIVE_RESEARCH, synced.taskKind)
        val label = InlineAgentOrchestrator.resolveActiveInlineOperationLabel(synced)
        assertFalse(label.equals("Spark AI", ignoreCase = true))
        assertEquals("Searching official release notes", label)
    }

    @Test
    fun `20 stopTask halts running step and retryTaskBlocking resumes cleanly`() = runBlocking {
        val running = InlineAgentTaskState(
            taskId = "stop_retry_1",
            conversationId = "conv_sr",
            messageId = "msg_sr",
            prompt = "Build timer",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.RUNNING,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing files", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("verify", "Verifying build & checks", InlineTaskStepStatus.RUNNING),
                InlineTaskStep("finalize", "Preparing preview & ZIP", InlineTaskStepStatus.PENDING)
            )
        )
        InlineAgentOrchestrator.saveAtomicCheckpoint(context, running)
        InlineAgentOrchestrator.recoverCheckpointedTasks(context)

        val stopped = InlineAgentOrchestrator.stopTask(context, "stop_retry_1")
        assertNotNull(stopped)
        assertEquals(InlineAgentStatus.STOPPED, stopped!!.status)

        val retried = InlineAgentOrchestrator.retryTaskBlocking(context, "stop_retry_1")
        assertNotNull(retried)
        assertEquals(InlineAgentStatus.COMPLETED, retried!!.status)
    }

    @Test
    fun `21 compose UI renders collapsed card, expands read-only TASK PLAN without Spark AI, and exposes Export ZIP`() {
        var exportClicked = false
        val task = InlineAgentTaskState(
            taskId = "ui_task_1",
            conversationId = "c1",
            messageId = "m1",
            prompt = "Build landing page",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.COMPLETED,
            projectId = "proj_1",
            projectName = "Landing Page",
            detectedStack = DetectedTechStack.HTML_CSS_JS,
            fileChanges = listOf(InlineFileChangeSummary("index.html", DiffChangeKind.ADDED, 25, 0)),
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing requirements", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing files", InlineTaskStepStatus.COMPLETED)
            ),
            timing = SegmentTimingState(segmentIndex = 1, elapsedInSegmentMs = 15_000L, totalElapsedMs = 15_000L)
        )

        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkInlineAgentCard(
                    task = task,
                    onExportZip = { exportClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("inline_agent_header").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Spark AI", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("inline_agent_plan_body").assertDoesNotExist()

        composeRule.onNodeWithTag("inline_agent_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("TASK PLAN").assertIsDisplayed()
        composeRule.onNodeWithText("Analyzing requirements").assertIsDisplayed()

        composeRule.onNodeWithTag("inline_agent_export_zip_btn").performClick()
        assertTrue(exportClicked)
    }

    @Test
    fun `22 compose UI surfaces inline permission card and 60-minute checkpoint continue action`() {
        var allowClicked = false
        var continueClicked = false
        val permissionAndCheckpointTask = InlineAgentTaskState(
            taskId = "ui_task_2",
            conversationId = "c2",
            messageId = "m2",
            prompt = "Build React chart",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.PAUSED_CHECKPOINT,
            permissionPrompt = InlinePermissionPrompt(
                title = "Install npm package",
                reason = "Needed for chart rendering",
                commandOrPackage = "recharts@2.12.0",
                ecosystem = "npm"
            ),
            canContinueFromCheckpoint = true,
            checkpointSaved = true,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing React requirements", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("verify", "Running checks", InlineTaskStepStatus.PAUSED)
            ),
            timing = SegmentTimingState(segmentIndex = 1, elapsedInSegmentMs = 3_600_000L, totalElapsedMs = 3_600_000L)
        )

        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SparkInlineAgentCard(
                        task = permissionAndCheckpointTask,
                        onApprovePermission = { allowClicked = true },
                        onContinueCheckpoint = { continueClicked = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("inline_agent_permission_card").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_agent_allow_btn").performScrollTo().performClick()
        assertTrue(allowClicked)

        composeRule.onNodeWithTag("inline_agent_checkpoint_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("inline_agent_continue_btn").performScrollTo().performClick()
        assertTrue(continueClicked)
    }

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
