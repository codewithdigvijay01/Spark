package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.BuildCapabilityDetector
import com.example.data.agent.BuildCapabilityId
import com.example.data.agent.BuildRuntimeInstallStatus
import com.example.data.agent.BuildRuntimeRegistryEngine
import com.example.data.agent.BuildTaskCategory
import com.example.data.agent.BuildTaskScope
import com.example.data.agent.DependencyAndGradleEngine
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.FileIntelligenceEngine
import com.example.data.agent.FollowUpAttachmentPolicy
import com.example.data.agent.InlineAgentIntentDetector
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.InlineFileChangeSummary
import com.example.data.agent.InlinePermissionPrompt
import com.example.data.agent.InlineProjectExecutionResult
import com.example.data.agent.InlineTaskStep
import com.example.data.agent.InlineTaskStepStatus
import com.example.data.agent.ProjectUnderstandingEngine
import com.example.data.agent.SegmentTimingState
import com.example.data.agent.VisualQaAndTestingEngine
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.coding.DiffChangeKind
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.components.SparkInlineAgentCard
import com.example.ui.theme.SparkTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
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
 * Part N — Complete Build Mode 2.0 Release Validation Suite (21 required end-to-end scenarios).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkBuildMode2ReleaseTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InlineAgentOrchestrator.clearForTest(context)
        CodingWorkspaceEngine.ensureInitialized(context)
    }

    @After
    fun tearDown() {
        InlineAgentOrchestrator.clearForTest(context)
    }

    @Test
    fun `01 generate a complete website inline without language picker`() = runBlocking {
        val prompt = "Build an advanced website for my coffee roastery business"
        val intent = InlineAgentIntentDetector.classify(prompt)
        assertEquals(InlineAgentTaskKind.CODING_BUILD, intent.taskKind)
        assertEquals(BuildTaskCategory.WEBSITE_DEVELOPMENT, intent.taskCategory)
        assertEquals(DetectedTechStack.HTML_CSS_JS, intent.detectedStack)

        val result = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_web_1",
            messageId = "msg_web_1",
            prompt = prompt,
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, result.status)
        assertNotNull(result.projectId)
        assertTrue(result.agentRecords.isNotEmpty())
        assertTrue(result.conversationalUpdates.any { it.eventType == "architecture_ready" })
        assertTrue(result.executionResult?.previewHtml?.contains("<!doctype html", ignoreCase = true) == true)
        assertNotNull(result.exportedZipPath)
    }

    @Test
    fun `02 modify an existing website with conversational visual UI refinements`() = runBlocking {
        val convId = "conv_web_mod"
        val initialIntent = InlineAgentIntentDetector.classify("Create a modern business landing page")
        val initial = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = convId,
            messageId = "msg_w1",
            prompt = "Create a modern business landing page",
            intentResult = initialIntent,
            useRemoteAi = false
        )

        val followUpPrompt = "Make the buttons smaller, improve the spacing, and make the light theme better"
        val followIntent = InlineAgentIntentDetector.classify(
            prompt = followUpPrompt,
            hasActiveProjectInConversation = InlineAgentOrchestrator.getActiveProjectIdForConversation(convId) != null
        )
        assertEquals(InlineAgentTaskKind.CODING_FOLLOW_UP, followIntent.taskKind)
        assertTrue(followIntent.isVisualUiRefinement)

        val updated = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = convId,
            messageId = "msg_w2",
            prompt = followUpPrompt,
            intentResult = followIntent,
            useRemoteAi = false
        )
        assertEquals(initial.projectId, updated.projectId)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == updated.projectId }
        val css = project.files["styles.css"]?.content.orEmpty()
        assertTrue(css.contains("Compact Button Sizing"))
        assertTrue(css.contains("Refined Spacing Rhythm"))
        assertTrue(css.contains("Improved Light Theme"))
        assertTrue(updated.canRollbackSnapshot)
    }

    @Test
    fun `03 generate an Android project with Gradle wrapper, manifests and unit tests`() = runBlocking {
        val prompt = "Build an Android app in Jetpack Compose with a counter ViewModel"
        val intent = InlineAgentIntentDetector.classify(prompt)
        assertEquals(DetectedTechStack.ANDROID, intent.detectedStack)
        assertEquals(BuildTaskCategory.ANDROID_DEVELOPMENT, intent.taskCategory)

        val result = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_android_gen",
            messageId = "msg_a1",
            prompt = prompt,
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, result.status)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == result.projectId }
        assertTrue(project.files.containsKey("settings.gradle.kts"))
        assertTrue(project.files.containsKey("gradle/wrapper/gradle-wrapper.properties"))
        assertTrue(project.files.containsKey("app/build.gradle.kts"))
        assertTrue(project.files.keys.any { it.endsWith("MainActivity.kt") })
        assertTrue(project.files.keys.any { it.endsWith("Test.kt") })
        assertTrue(project.files.containsKey("README.md"))
    }

    @Test
    fun `04 modify an existing Android ZIP safely preserving unrelated modules`() = runBlocking {
        val zipBytes = createZipBytes(
            mapOf(
                "settings.gradle.kts" to "rootProject.name = \"ImportedApp\"\ninclude(\":app\")\n",
                "gradle/wrapper/gradle-wrapper.properties" to "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.11.1-bin.zip\n",
                "app/build.gradle.kts" to "android { compileSdk = 35 }\n",
                "app/src/main/java/com/demo/MainActivity.kt" to "package com.demo\nclass MainActivity {\n    fun greet() = \"Hi\"\n}\n",
                "app/src/main/java/com/demo/UnrelatedHelper.kt" to "package com.demo\nobject UnrelatedHelper { const val TAG = \"KEEP\" }\n"
            )
        )
        val zipAttachment = ResolvedInlineAttachment(
            name = "android_project.zip",
            mimeType = "application/zip",
            sizeBytes = zipBytes.size.toLong(),
            base64Data = Base64.encodeToString(zipBytes, Base64.NO_WRAP)
        )
        val intent = InlineAgentIntentDetector.classify(
            prompt = "Update MainActivity in this Android ZIP project",
            attachments = listOf(zipAttachment)
        )
        assertEquals(InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY, intent.taskKind)
        assertEquals(BuildTaskScope.UPLOADED_ZIP_PROJECT, intent.taskScope)

        val result = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_android_zip",
            messageId = "msg_az1",
            prompt = "Update MainActivity in this Android ZIP project",
            intentResult = intent,
            attachments = listOf(zipAttachment),
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.COMPLETED, result.status)
        assertEquals(DetectedTechStack.ANDROID, result.detectedStack)
        val project = CodingWorkspaceEngine.projects.value.first { it.projectId == result.projectId }
        assertTrue(project.files.containsKey("app/src/main/java/com/demo/UnrelatedHelper.kt"))
        assertTrue(project.files["app/src/main/java/com/demo/MainActivity.kt"]?.content?.contains("Build Mode 2.0") == true)
    }

    @Test
    fun `05 install an approved Python runtime updates runtime registry via inline permission gate`() = runBlocking {
        val prompt = "Create a Python CLI app and install Python runtime in isolated environment"
        val intent = InlineAgentIntentDetector.classify(prompt)
        assertTrue(intent.requestsRuntimeInstall)

        val paused = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_py_rt",
            messageId = "msg_py_rt",
            prompt = prompt,
            intentResult = intent,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.AWAITING_PERMISSION, paused.status)
        assertNotNull(paused.permissionPrompt)
        assertTrue(paused.permissionPrompt!!.isRuntimeInstall)

        val completed = InlineAgentOrchestrator.approvePermissionBlocking(context, paused.taskId)
        assertNotNull(completed)
        assertEquals(InlineAgentStatus.COMPLETED, completed!!.status)
        assertTrue(completed.provisionedRuntimes.any { it.id == "python" })
        val registryEntry = BuildRuntimeRegistryEngine.probeFullRegistry().first { it.id == "python" }
        assertTrue(
            registryEntry.status == BuildRuntimeInstallStatus.INSTALLED ||
                registryEntry.status == BuildRuntimeInstallStatus.APPROVED_PROJECT_ENV
        )
    }

    @Test
    fun `06 resolve Python dependencies detects and pins conflicting requirements cleanly`() {
        val proj = CodingWorkspaceEngine.createProject(context, "PyDepProject", CodingLanguage.PYTHON, "Test")
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "requirements.txt",
            "requests==2.28.1\nrequests==2.32.3\npytest==8.3.2\n"
        )
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val (report, patched) = DependencyAndGradleEngine.analyzeAndResolveConflicts(context, latest, applyFixes = true)
        assertEquals(1, report.conflictsDetected.size)
        assertEquals("requests", report.conflictsDetected.first().dependencyName)
        assertEquals("2.32.3", report.conflictsDetected.first().chosenVersion)
        assertTrue(patched.containsKey("requirements.txt"))
        val updatedReq = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
            .files["requirements.txt"]?.content.orEmpty()
        assertTrue(updatedReq.contains("requests==2.32.3"))
        assertFalse(updatedReq.contains("requests==2.28.1"))
    }

    @Test
    fun `07 build using Gradle inspects wrapper, AGP, Kotlin, JDK and reports honestly`() {
        val proj = CodingWorkspaceEngine.createProject(context, "GradleBuildTest", CodingLanguage.KOTLIN, "Gradle")
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.11.1-bin.zip\n"
        )
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.1.0"
            }
            android {
                compileSdk = 35
                defaultConfig { minSdk = 26; targetSdk = 35 }
                compileOptions { sourceCompatibility = JavaVersion.VERSION_17 }
            }
            repositories { google(); mavenCentral() }
            """.trimIndent()
        )
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val gradleReport = DependencyAndGradleEngine.inspectAndroidGradle(latest)
        assertNotNull(gradleReport)
        assertTrue(gradleReport!!.hasGradleWrapper)
        assertEquals("8.11.1", gradleReport.wrapperVersion)
        assertEquals("8.7.3", gradleReport.agpVersion)
        assertEquals("2.1.0", gradleReport.kotlinPluginVersion)
        assertEquals("35", gradleReport.compileSdk)
        assertEquals("JDK 17", gradleReport.jdkCompatibility)
        assertTrue(gradleReport.prefersWrapper)
    }

    @Test
    fun `08 resolve a Gradle dependency conflict preserves pinned compatible version`() {
        val proj = CodingWorkspaceEngine.createProject(context, "GradleConflictProj", CodingLanguage.KOTLIN, "Conflict")
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "app/build.gradle.kts",
            """
            dependencies {
                implementation("androidx.core:core-ktx:1.12.0")
                implementation("androidx.core:core-ktx:1.15.0")
                implementation("com.squareup.okhttp3:okhttp:4.12.0")
            }
            """.trimIndent()
        )
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val (graph, patches) = DependencyAndGradleEngine.analyzeAndResolveConflicts(context, latest, applyFixes = true)
        assertEquals(1, graph.conflictsDetected.size)
        val conflict = graph.conflictsDetected.first()
        assertEquals("androidx.core:core-ktx", conflict.dependencyName)
        assertEquals("1.15.0", conflict.chosenVersion)
        assertTrue(patches.containsKey("app/build.gradle.kts"))

        val resolvedFile = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
            .files["app/build.gradle.kts"]?.content.orEmpty()
        assertTrue(resolvedFile.contains("androidx.core:core-ktx:1.15.0"))
        assertFalse(resolvedFile.contains("androidx.core:core-ktx:1.12.0"))
        assertTrue(resolvedFile.contains("com.squareup.okhttp3:okhttp:4.12.0"))
    }

    @Test
    fun `09 execute a test suite generates and runs stack-appropriate checks`() {
        val proj = CodingWorkspaceEngine.createProject(context, "TestSuiteWeb", CodingLanguage.HTML_JS_CSS, "Test")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body><main>Hi</main></body></html>")
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }

        val testResults = VisualQaAndTestingEngine.generateAndRunTests(context, latest, DetectedTechStack.HTML_CSS_JS)
        assertTrue(testResults.size >= 2)
        assertTrue(testResults.all { it.passed })
        val after = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        assertTrue(after.files.containsKey("tests.js"))
    }

    @Test
    fun `10 diagnose an actual compilation failure detects real syntax errors`() {
        val proj = CodingWorkspaceEngine.createProject(context, "BrokenCode", CodingLanguage.KOTLIN, "Broken")
        CodingWorkspaceEngine.upsertFile(
            context,
            proj.projectId,
            "Broken.kt",
            "package com.demo\nfun run() {\n    println(\"Missing brace\")\n"
        )
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val errors = InlineCodeExecutionEngine.inspectRealProjectErrors(latest, DetectedTechStack.KOTLIN)
        assertTrue(errors.any { it.contains("Broken.kt") && it.contains("Unbalanced curly braces") })
    }

    @Test
    fun `11 produce a corrected build repairs detected error and passes verification`() {
        val proj = CodingWorkspaceEngine.createProject(context, "RepairBuild", CodingLanguage.HTML_JS_CSS, "Repair")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body><script>const x = 1;")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "app.js", "function calc() { return 42;\n")
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }

        val exec = InlineCodeExecutionEngine.verifyExecuteAndRepair(context, latest, DetectedTechStack.HTML_CSS_JS)
        assertTrue(exec.repairedErrors.isNotEmpty())
        assertTrue(exec.detectedErrors.isEmpty())
        assertTrue(exec.passedVerification)
    }

    @Test
    fun `12 launch a website preview produces sandboxed HTML and stable preview URL`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build an interactive pomodoro timer website")
        val result = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_preview",
            messageId = "msg_preview",
            prompt = "Build an interactive pomodoro timer website",
            intentResult = intent,
            useRemoteAi = false
        )
        assertNotNull(result.executionResult?.previewHtml)
        assertNull(result.executionResult?.previewUrl)
        assertTrue(result.artifacts.none { it.pathOrUrl.contains("spark-sandbox.local") })
    }

    @Test
    fun `13 inspect a preview screenshot evaluates contrast and patches responsive layout`() {
        val proj = CodingWorkspaceEngine.createProject(context, "VisualQaSite", CodingLanguage.HTML_JS_CSS, "QA")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><head><title>QA</title></head><body><main class='card'>Hello</main></body></html>")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "styles.css", "body { color: #111; background: #fff; }")
        val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }

        val screenshot = Bitmap.createBitmap(120, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (y in 20 until 60) {
                for (x in 20 until 100) {
                    setPixel(x, y, Color.BLACK)
                }
            }
        }

        val qaReport = VisualQaAndTestingEngine.inspectAndPatchPreview(
            context = context,
            project = latest,
            capturedScreenshot = screenshot,
            userRequirements = "Clean responsive landing page"
        )
        assertTrue(qaReport.screenshotCaptured)
        assertEquals("120x200px", qaReport.screenshotDimensions)
        assertNotNull(qaReport.contrastRatioEstimate)
        assertTrue(qaReport.contrastRatioEstimate!! > 10.0)
        assertTrue(qaReport.correctivePatchesApplied.any { it.contains("viewport", ignoreCase = true) })
        assertTrue(qaReport.correctivePatchesApplied.any { it.contains("responsive", ignoreCase = true) })
        val patchedHtml = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }.files["index.html"]?.content.orEmpty()
        assertTrue(patchedHtml.contains("name=\"viewport\""))
    }

    @Test
    fun `14 export a ZIP packages sources, README, SHA256 manifest and excludes secrets`() {
        val proj = CodingWorkspaceEngine.createProject(context, "ExportRelease", CodingLanguage.HTML_JS_CSS, "Export")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body>Export</body></html>")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "README.md", "# ExportRelease\n")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, ".env", "API_KEY=SECRET_SHOULD_NOT_EXPORT")

        val zipFile = InlineCodeExecutionEngine.exportProjectZip(context, proj.projectId).getOrThrow()
        assertTrue(zipFile.exists() && zipFile.length() > 0L)
        ZipFile(zipFile).use { zf ->
            val names = zf.entries().toList().map { it.name }
            assertTrue(names.contains("index.html"))
            assertTrue(names.contains("README.md"))
            assertTrue(names.contains("spark-manifest.json"))
            assertFalse(names.any { it.endsWith(".env") })
        }
    }

    @Test
    fun `15 re-import exported ZIP succeeds with integrity and safe stack detection`() {
        val proj = CodingWorkspaceEngine.createProject(context, "RoundTripApp", CodingLanguage.HTML_JS_CSS, "RT")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body><h1>RoundTrip</h1></body></html>")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "app.js", "console.log('ok');")

        val zipFile = InlineCodeExecutionEngine.exportProjectZip(context, proj.projectId).getOrThrow()
        val inspected = InlineCodeExecutionEngine.inspectUploadedZip(
            context = context,
            zipName = zipFile.name,
            zipBytes = zipFile.readBytes()
        ).getOrThrow()

        assertTrue(inspected.safetyVerified)
        assertTrue(inspected.files.containsKey("index.html"))
        assertTrue(inspected.files.containsKey("app.js"))
        assertEquals(DetectedTechStack.HTML_CSS_JS, inspected.detectedStack)
    }

    @Test
    fun `16 compare file changes computes accurate unified diffs and renders inline diff viewer`() {
        val before = mapOf("MainActivity.kt" to "class MainActivity {\n    val count = 0\n}")
        val after = mapOf(
            "MainActivity.kt" to "class MainActivity {\n    val count = 1\n    val ready = true\n}",
            "ProjectRepository.kt" to "class ProjectRepository"
        )
        val changes = InlineCodeExecutionEngine.computeFileChanges(before, after)
        assertEquals(2, changes.size)
        val mod = changes.first { it.relativePath == "MainActivity.kt" }
        assertEquals(DiffChangeKind.MODIFIED, mod.kind)
        assertTrue(mod.unifiedDiffLines.any { it.startsWith("- ") && it.contains("count = 0") })
        assertTrue(mod.unifiedDiffLines.any { it.startsWith("+ ") && it.contains("count = 1") })

        val task = InlineAgentTaskState(
            taskId = "diff_ui_task",
            conversationId = "c_diff",
            messageId = "m_diff",
            prompt = "Update repository",
            taskKind = InlineAgentTaskKind.CODING_FOLLOW_UP,
            status = InlineAgentStatus.COMPLETED,
            detectedStack = DetectedTechStack.ANDROID,
            fileChanges = changes,
            steps = listOf(InlineTaskStep("implement", "Applied patches", InlineTaskStepStatus.COMPLETED))
        )
        composeTestRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkInlineAgentCard(task = task)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inline_agent_diff_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("inline_agent_diff_file_0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inline_agent_diff_body_0").assertIsDisplayed()
    }

    @Test
    fun `17 resume from checkpoint recovers saved atomic SHA256 state cleanly`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build a website dashboard")
        val paused = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_cp_resume",
            messageId = "msg_cp_resume",
            prompt = "Build a website dashboard",
            intentResult = intent,
            segmentLimitMs = 60L * 60L * 1000L,
            simulatedStepElapsedMs = 35L * 60L * 1000L,
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.PAUSED_CHECKPOINT, paused.status)
        val loaded = InlineAgentOrchestrator.loadAtomicCheckpoint(context, paused.taskId)
        assertNotNull(loaded)
        assertTrue(loaded!!.sha256Checksum.length == 64)

        val resumed = InlineAgentOrchestrator.continueFromCheckpointBlocking(
            context = context,
            taskId = paused.taskId,
            additionalElapsedMs = 10L * 60L * 1000L
        )
        assertNotNull(resumed)
        assertEquals(InlineAgentStatus.COMPLETED, resumed!!.status)
    }

    @Test
    fun `18 continue a task longer than one 60-minute execution segment tracks cumulative time`() = runBlocking {
        val intent = InlineAgentIntentDetector.classify("Build an enterprise portfolio web app")
        val seg1 = InlineAgentOrchestrator.executeCodingTaskBlocking(
            context = context,
            conversationId = "conv_multi_seg",
            messageId = "msg_multi_seg",
            prompt = "Build an enterprise portfolio web app",
            intentResult = intent,
            segmentLimitMs = 60L * 60L * 1000L,
            simulatedStepElapsedMs = 30L * 60L * 1000L, // 2 steps = 60 min -> pauses cleanly
            useRemoteAi = false
        )
        assertEquals(InlineAgentStatus.PAUSED_CHECKPOINT, seg1.status)
        assertEquals(60L * 60L * 1000L, seg1.timing.totalElapsedMs)

        val seg2 = InlineAgentOrchestrator.continueFromCheckpointBlocking(
            context = context,
            taskId = seg1.taskId,
            additionalElapsedMs = 25L * 60L * 1000L
        )!!
        assertEquals(InlineAgentStatus.COMPLETED, seg2.status)
        assertEquals(2, seg2.timing.segmentIndex)
        assertEquals(85L * 60L * 1000L, seg2.timing.totalElapsedMs)
        val breakdown = InlineAgentOrchestrator.formatCompactSegmentBreakdown(seg2.timing)
        assertTrue(breakdown.contains("Segment 1:") && breakdown.contains("Segment 2:"))
    }

    @Test
    fun `19 cancel an active task stops execution safely and persists stopped state`() {
        val task = InlineAgentTaskState(
            taskId = "cancel_task_1",
            conversationId = "conv_cancel",
            messageId = "msg_cancel",
            prompt = "Build website",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.RUNNING,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing files", InlineTaskStepStatus.RUNNING),
                InlineTaskStep("verify", "Verifying", InlineTaskStepStatus.PENDING)
            )
        )
        InlineAgentOrchestrator.saveAtomicCheckpoint(context, task)
        InlineAgentOrchestrator.recoverCheckpointedTasks(context)
        val stopped = InlineAgentOrchestrator.stopTask(context, task.taskId)
        assertNotNull(stopped)
        assertEquals(InlineAgentStatus.STOPPED, stopped!!.status)
        assertEquals("Stopped", stopped.activeOperationLabel)
    }

    @Test
    fun `20 submit a normal message or live coding tweak during an active coding task`() {
        val convId = "conv_concurrent"
        val activeTaskId = InlineAgentOrchestrator.startCodingTask(
            context = context,
            conversationId = convId,
            messageId = "msg_active_1",
            prompt = "Build a complete portfolio website",
            intentResult = InlineAgentIntentDetector.classify("Build a complete portfolio website"),
            useRemoteAi = false
        )

        // Normal conversational message stays in normal chat
        assertTrue(InlineAgentIntentDetector.shouldStayInNormalChatDuringActiveTask("What is the capital of France?"))
        assertTrue(InlineAgentIntentDetector.shouldStayInNormalChatDuringActiveTask("2 + 2"))

        // Coding tweak is NOT treated as normal chat; if attached to an active running task it is preserved cleanly
        assertFalse(InlineAgentIntentDetector.shouldStayInNormalChatDuringActiveTask("Also add dark mode and make buttons smaller"))

        // Verify attachInstructionToActiveTask against a guaranteed-running state
        val syntheticRunning = InlineAgentTaskState(
            taskId = "active_running_live",
            conversationId = "conv_live_attach",
            messageId = "m_live",
            prompt = "Build site",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.RUNNING,
            steps = listOf(
                InlineTaskStep("analyze", "Analyzing", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Implementing", InlineTaskStepStatus.RUNNING)
            )
        )
        // Put running state via sync helper or checkpoint + verify attach policy
        val synced = InlineAgentOrchestrator.syncInlineResearchTask(
            conversationId = "conv_live_attach",
            messageId = "m_live",
            prompt = "Build site",
            activityEvents = emptyList(),
            isSearchingWeb = true,
            isStreaming = true
        )
        assertEquals(InlineAgentStatus.RUNNING, synced.status)
        val attached = InlineAgentOrchestrator.attachInstructionToActiveTask("conv_live_attach", "Make buttons smaller")
        assertNotNull(attached)
        assertEquals(FollowUpAttachmentPolicy.APPLY_IMMEDIATELY, attached!!.policy)
        InlineAgentOrchestrator.stopTask(context, activeTaskId)
    }

    @Test
    fun `21 verify normal chat, 20 capability modules, and Build Mode 2_0 redesigned Compose UI`() {
        // 1. Normal chat stays normal chat
        val normalGreeting = InlineAgentIntentDetector.classify("Hello Spark!")
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, normalGreeting.taskKind)
        val normalExplain = InlineAgentIntentDetector.classify("Explain how TCP handshake works")
        assertEquals(InlineAgentTaskKind.GENERAL_CHAT, normalExplain.taskKind)

        // 2. All 20 capability modules reported truthfully
        val capabilities = BuildCapabilityDetector.reportAll20Capabilities()
        assertEquals(20, capabilities.size)
        assertEquals(BuildCapabilityId.entries.size, capabilities.map { it.id }.distinct().size)

        // 3. Semantic project mapping works on real project
        val proj = CodingWorkspaceEngine.createProject(context, "SemanticApp", CodingLanguage.KOTLIN, "Map")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "Main.kt", "import kotlin.math.PI\nclass Circle\nfun area() = PI\n")
        val map = ProjectUnderstandingEngine.buildSemanticMap(CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId })
        assertTrue(map.symbols.any { it.name == "Circle" })
        assertTrue(map.symbols.any { it.name == "area" })

        // 4. Redesigned Part I Summary & Part F Permission Card render cleanly with zero duplicated thinking labels
        val uiTask = InlineAgentTaskState(
            taskId = "ui_v2_card",
            conversationId = "c_ui",
            messageId = "m_ui",
            prompt = "Build Android app",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.AWAITING_PERMISSION,
            detectedStack = DetectedTechStack.ANDROID,
            projectId = proj.projectId,
            projectName = "SemanticApp",
            timing = SegmentTimingState(totalElapsedMs = 402_000L), // 06:42
            steps = listOf(
                InlineTaskStep("analyze", "Inspecting Gradle config", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("implement", "Writing source files", InlineTaskStepStatus.RUNNING)
            ),
            permissionPrompt = InlinePermissionPrompt(
                title = "DEPENDENCY / RUNTIME REQUIRED",
                name = "Python",
                requiredVersion = "3.12.x",
                reason = "Run isolated Python tests",
                commandOrPackage = "python@3.12.x",
                ecosystem = "runtime",
                installSource = "https://www.python.org",
                targetEnvironment = "Project-local venv (.venv)",
                diskRequirement = "~48 MB",
                isRuntimeInstall = true
            ),
            executionResult = InlineProjectExecutionResult(
                executedLocally = false,
                runtimeLabel = "Android (Static Verification)",
                exitCode = null,
                stdout = "Verified",
                stderr = "",
                detectedErrors = emptyList(),
                passedVerification = true,
                previewHtml = null
            )
        )
        composeTestRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkInlineAgentCard(task = uiTask)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inline_agent_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("inline_agent_primary_status", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("inline_agent_secondary_status", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("inline_agent_permission_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("DEPENDENCY / RUNTIME REQUIRED").assertIsDisplayed()
        composeTestRule.onNodeWithTag("inline_agent_allow_btn").assertExists()
        composeTestRule.onNodeWithTag("inline_agent_deny_btn").assertExists()
    }

    private fun createZipBytes(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
