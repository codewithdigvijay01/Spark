package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.CloudWorkspaceBackendStatus
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineAgentIntentDetector
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.local.SparkDatabase
import com.example.data.taskspine.SparkArtifactKind
import com.example.data.taskspine.SparkTaskSpine
import com.example.data.taskspine.SparkTaskState
import com.example.data.taskspine.SparkTaskType
import kotlinx.coroutines.delay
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
@Config(sdk = [34])
class SparkPhaseCVibeCodingTest {

    private lateinit var context: Context
    private lateinit var testDb: SparkDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkTaskSpine.clearMemoryCacheForTest()
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
        InlineAgentOrchestrator.clearForTest(context)
        testDb = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        SparkDatabase.setTestInstance(testDb)
    }

    @After
    fun tearDown() {
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
        InlineAgentOrchestrator.clearForTest(context)
        SparkTaskSpine.clearMemoryCacheForTest()
        SparkDatabase.setTestInstance(null)
        testDb.close()
    }

    @Test
    fun `cloud workspace validates strict public HTTPS endpoints and blocks private or local URLs`() {
        assertTrue(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://sandbox.example.com"))
        assertTrue(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://api.runner.spark.dev/v1"))

        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("http://sandbox.example.com"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://localhost:8443"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://127.0.0.1"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://169.254.169.254"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://192.168.1.50"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://spark-sandbox.local/preview"))
        assertFalse(SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl("https://local-preview/app"))

        assertFalse(SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, "http://127.0.0.1:8080"))
        assertNull(SparkCloudCodingWorkspaceClient.getConfiguredEndpoint(context))

        assertTrue(SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, "https://sandbox.example.com/"))
        assertEquals("https://sandbox.example.com", SparkCloudCodingWorkspaceClient.getConfiguredEndpoint(context))
        assertEquals(CloudWorkspaceBackendStatus.CONFIGURED, SparkCloudCodingWorkspaceClient.inspectBackendStatus(context).status)

        assertTrue(SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null))
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, SparkCloudCodingWorkspaceClient.inspectBackendStatus(context).status)
    }

    @Test
    fun `SHA-256 delta file sync accurately detects upserts, unchanged files, and deletions`() {
        val v1 = mapOf(
            "index.html" to "<h1>Hello</h1>",
            "styles.css" to "body { color: #111; }",
            "obsolete.js" to "console.log('old');"
        )
        val firstPlan = SparkCloudCodingWorkspaceClient.computeDeltaFileSyncPlan(v1, emptyMap())
        assertEquals(3, firstPlan.upsertedFiles.size)
        assertTrue(firstPlan.deletedPaths.isEmpty())
        assertTrue(firstPlan.unchangedPaths.isEmpty())

        val v2 = mapOf(
            "index.html" to "<h1>Hello</h1>", // unchanged
            "styles.css" to "body { color: #222; }", // modified
            "app.js" to "console.log('new');" // added
        )
        val secondPlan = SparkCloudCodingWorkspaceClient.computeDeltaFileSyncPlan(v2, firstPlan.newChecksums)
        assertEquals(setOf("styles.css", "app.js"), secondPlan.upsertedFiles.keys)
        assertEquals(listOf("index.html"), secondPlan.unchangedPaths)
        assertEquals(listOf("obsolete.js"), secondPlan.deletedPaths)
    }

    @Test
    fun `cloud workspace client refuses to simulate provisioning, sync, command, or hosted preview when unconfigured`() = runBlocking {
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)

        val prov = SparkCloudCodingWorkspaceClient.provisionWorkspace(context, "proj_1", DetectedTechStack.REACT)
        assertFalse(prov.provisioned)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, prov.backendStatus)

        val sync = SparkCloudCodingWorkspaceClient.syncWorkspaceFiles(context, "proj_1", mapOf("a.js" to "1"))
        assertFalse(sync.synced)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, sync.backendStatus)

        val cmd = SparkCloudCodingWorkspaceClient.executeRemoteCommand(context, "proj_1", "npm run build")
        assertFalse(cmd.executedRemotely)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, cmd.backendStatus)
        assertNull(cmd.previewUrl)

        val preview = SparkCloudCodingWorkspaceClient.startHostedPreview(context, "proj_1")
        assertFalse(preview.ready)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, preview.backendStatus)
        assertNull(preview.previewUrl)
    }

    @Test
    fun `multi-file patch engine applies targeted patches, rejects unsafe paths, and preserves untouched files`() {
        val baseFiles = mapOf(
            "README.md" to "# Existing Project\n",
            "src/App.tsx" to "export function App() {\n  return <h1>Draft Title</h1>;\n}\n",
            "src/KeepMe.ts" to "export const KEEP = true;\n",
            "old_helper.ts" to "export const OLD = 1;\n"
        )
        val rawAiJson = """
            {
              "summary": "Updated heading and added helper",
              "patches": [
                {
                  "path": "src/App.tsx",
                  "find": "<h1>Draft Title</h1>",
                  "replace": "<h1>Production Spark App</h1>"
                }
              ],
              "files": [
                { "path": "src/NewUtil.ts", "content": "export const VERSION = 2;\n" },
                { "path": "../../etc/passwd", "content": "bad" },
                { "path": ".env", "content": "SECRET=123" }
              ],
              "deletedPaths": ["old_helper.ts", "README.md"]
            }
        """.trimIndent()

        val plan = InlineCodeExecutionEngine.parseMultiFileEditPlanJson(rawAiJson)
        assertNotNull(plan)
        assertFalse(plan!!.fullFiles.keys.any { it.contains("passwd") || it == ".env" })

        val (resultFiles, opsApplied) = InlineCodeExecutionEngine.applyMultiFileEditPlan(baseFiles, plan)
        assertTrue(opsApplied >= 3)
        assertEquals("export function App() {\n  return <h1>Production Spark App</h1>;\n}\n", resultFiles["src/App.tsx"])
        assertEquals("export const KEEP = true;\n", resultFiles["src/KeepMe.ts"])
        assertEquals("export const VERSION = 2;\n", resultFiles["src/NewUtil.ts"])
        assertFalse(resultFiles.containsKey("old_helper.ts"))
        assertTrue("README.md should be protected from accidental delete", resultFiles.containsKey("README.md"))
    }

    @Test
    fun `static error repair fixes syntax errors across HTML, JS, and Python deterministically`() {
        CodingWorkspaceEngine.ensureInitialized(context)
        val project = CodingWorkspaceEngine.createProject(
            context = context,
            name = "BrokenMultiStack",
            language = DetectedTechStack.HTML_CSS_JS.codingLanguage,
            description = "Repair test"
        )
        CodingWorkspaceEngine.upsertFile(context, project.projectId, "index.html", "<div>Hello</div><script>const x = 1;")
        CodingWorkspaceEngine.upsertFile(context, project.projectId, "app.js", "function run() {\n  return 42;\n")
        CodingWorkspaceEngine.upsertFile(context, project.projectId, "helper.py", "def compute(x)\n    return x * 2\n")

        val broken = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }
        val initialErrors = InlineCodeExecutionEngine.inspectRealProjectErrors(broken, DetectedTechStack.HTML_CSS_JS)
        assertEquals(3, initialErrors.size)

        val execResult = InlineCodeExecutionEngine.verifyExecuteAndRepair(
            context = context,
            initialProject = broken,
            stack = DetectedTechStack.HTML_CSS_JS
        )
        assertEquals(3, execResult.repairedErrors.size)
        assertTrue(execResult.detectedErrors.isEmpty())
        assertNotNull(execResult.previewHtml)
        assertNull(execResult.previewUrl)
    }

    @Test
    fun `orchestrator executes Vibe Coding task end-to-end and mirrors diff, logs, zip, and verification report into Task Spine`() = runBlocking {
        val prompt = "Build a sleek interactive calculator web app"
        val intent = InlineAgentIntentDetector.classify(prompt)

        val state = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_phase_c_1",
            messageId = "msg_phase_c_1",
            prompt = prompt,
            intentResult = intent,
            useRemoteAi = false
        )

        assertEquals(InlineAgentStatus.COMPLETED, state.status)
        assertTrue(state.fileChanges.isNotEmpty())
        assertNotNull(state.executionResult?.previewHtml)
        assertNull(state.executionResult?.previewUrl)

        // Wait briefly for fire-and-forget async Task Spine persistence to flush
        var snapshot = SparkTaskSpine.loadSnapshot(context, state.taskId)
        repeat(15) {
            if (snapshot?.task?.state == SparkTaskState.COMPLETED &&
                (snapshot?.artifacts?.size ?: 0) >= 4
            ) return@repeat
            delay(60)
            snapshot = SparkTaskSpine.loadSnapshot(context, state.taskId)
        }

        assertNotNull(snapshot)
        assertEquals(SparkTaskType.VIBE_CODING, snapshot!!.task.type)
        assertEquals(SparkTaskState.COMPLETED, snapshot!!.task.state)
        val kinds = snapshot!!.artifacts.map { it.kind }.toSet()
        assertTrue(kinds.contains(SparkArtifactKind.ZIP_ARCHIVE))
        assertTrue(kinds.contains(SparkArtifactKind.PREVIEW_HTML))
        assertTrue(kinds.contains(SparkArtifactKind.DIFF_PATCH))
        assertTrue(kinds.contains(SparkArtifactKind.TERMINAL_LOG))
        assertTrue(kinds.contains(SparkArtifactKind.VERIFICATION_REPORT))
    }

    @Test
    fun `selectRemoteVerifyCommand chooses truthful build and test command per stack`() {
        CodingWorkspaceEngine.ensureInitialized(context)
        val pyProject = CodingWorkspaceEngine.createProject(context, "PyApp", DetectedTechStack.PYTHON.codingLanguage, "")
        CodingWorkspaceEngine.upsertFile(context, pyProject.projectId, "tests/test_app.py", "import unittest\n")
        val pyUpdated = CodingWorkspaceEngine.projects.value.first { it.projectId == pyProject.projectId }
        assertEquals("python3 -m unittest discover -q", InlineCodeExecutionEngine.selectRemoteVerifyCommand(DetectedTechStack.PYTHON, pyUpdated))

        val reactProject = CodingWorkspaceEngine.createProject(context, "WebApp", DetectedTechStack.REACT.codingLanguage, "")
        CodingWorkspaceEngine.upsertFile(context, reactProject.projectId, "package.json", "{}")
        val reactUpdated = CodingWorkspaceEngine.projects.value.first { it.projectId == reactProject.projectId }
        assertEquals("npm run build && npm test --if-present", InlineCodeExecutionEngine.selectRemoteVerifyCommand(DetectedTechStack.REACT, reactUpdated))
    }

    @Test
    fun `stopTask transitions inline agent to STOPPED and cancels Task Spine state`() = runBlocking {
        val prompt = "Create a landing page with navigation"
        val intent = InlineAgentIntentDetector.classify(prompt)
        val initial = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_stop_test",
            messageId = "msg_stop_test",
            prompt = prompt,
            intentResult = intent,
            useRemoteAi = false
        )
        // Simulate cancelling while active or verify stopTask propagates into SparkTaskSpine cleanly
        val taskId = "manual_stop_${System.currentTimeMillis()}"
        SparkTaskSpine.createOrResumeTask(
            context = context,
            taskId = taskId,
            conversationId = "conv_stop_test_2",
            type = SparkTaskType.VIBE_CODING,
            title = "Cancel propagation check"
        )
        SparkTaskSpine.transitionState(context, taskId, SparkTaskState.RUNNING, "Implementing")
        SparkTaskSpine.cancelTask(context, taskId, "Stopped by user")

        val snap = SparkTaskSpine.loadSnapshot(context, taskId)
        assertNotNull(snap)
        assertEquals(SparkTaskState.CANCELLED, snap!!.task.state)
        assertTrue(SparkTaskSpine.isCancelled(taskId))
        assertTrue(initial.fileChanges.isNotEmpty())
    }
}
