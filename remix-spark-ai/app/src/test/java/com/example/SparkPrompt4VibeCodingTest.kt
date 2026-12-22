package com.example

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.local.SparkDatabase
import com.example.data.vibe.VibeBuildAgent
import com.example.data.vibe.VibeCapabilitiesDetector
import com.example.data.vibe.VibeConsoleEntry
import com.example.data.vibe.VibeConsoleLevel
import com.example.data.vibe.VibeDiskAssetCache
import com.example.data.vibe.VibeLocalBundler
import com.example.data.vibe.VibePlanStepStatus
import com.example.data.vibe.VibeProjectStore
import com.example.data.vibe.VibeRuntimeTier
import com.example.data.vibe.VibeSandboxOrigin
import com.example.data.vibe.VibeStackKind
import com.example.data.vibe.VibeTieredSandbox
import com.example.ui.screens.coding.CodingWorkspaceScreen
import com.example.ui.screens.main.SparkCodeHighlightCache
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkPrompt4VibeCodingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testDb: SparkDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        VibeBuildAgent.clearForTest()
        VibeCapabilitiesDetector.clearCacheForTest()
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
        VibeDiskAssetCache.clearAll(context)
        SparkCodeHighlightCache.clear()
        testDb = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        SparkDatabase.setTestInstance(testDb)
    }

    @After
    fun tearDown() {
        VibeBuildAgent.clearForTest()
        VibeCapabilitiesDetector.clearCacheForTest()
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
        VibeDiskAssetCache.clearAll(context)
        SparkCodeHighlightCache.clear()
        SparkDatabase.setTestInstance(null)
        testDb.close()
    }

    // -------------------------------------------------------------------------
    // TEST 1: Build multi-file app from one prompt + reopen the persisted project in Studio
    // -------------------------------------------------------------------------
    @Test
    fun `test1 build multi-file app from one prompt emits 6-step plan, persists on disk and Room, serves local origin, and opens in Studio`() = runBlocking {
        VibeBuildAgent.createNewProject(context, "Habit Pulse", VibeStackKind.HTML_CSS_JS)
        val built = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a daily habit tracker with streaks, search filter, and progress summary",
            useRemoteAi = false
        )

        // Multi-file creation on disk + Room
        assertTrue("Expected >1 file, got ${built.files.size}", built.files.size >= 3)
        assertTrue(built.files.containsKey("index.html"))
        assertTrue(built.files.keys.any { it.endsWith(".css") })
        assertTrue(built.files.keys.any { it.endsWith(".js") || it.endsWith(".ts") || it.endsWith(".tsx") })
        val allContent = built.files.values.joinToString("\n")
        assertFalse(allContent.contains("Built inline by Spark Build Mode 2.0", ignoreCase = true))
        assertFalse(allContent.contains("Lorem ipsum", ignoreCase = true))

        val diskFiles = VibeProjectStore.readDiskFiles(context, built.projectId)
        assertEquals(built.files.keys, diskFiles.keys)
        val roomEntity = testDb.vibeBuildDao().getProject(built.projectId)
        assertNotNull(roomEntity)
        assertTrue(roomEntity!!.isCompleted)

        // 6 plan steps all DONE & zero console errors
        val uiState = VibeBuildAgent.state.value
        val turn = uiState.currentTurn
        assertNotNull(turn)
        assertEquals(6, turn!!.planSteps.size)
        assertTrue(
            "Expected all 6 steps DONE, got: ${turn.planSteps.joinToString { "${it.id}=${it.status}:${it.detail}" }} | timeline=${turn.timelineEvents.joinToString { "${it.kind}:${it.title}" }}",
            turn.planSteps.all { it.status == VibePlanStepStatus.DONE }
        )
        assertTrue(turn.timelineEvents.any { it.title == "Console: 0 errors" })
        assertNotNull(turn.summary)
        assertTrue(turn.summary!!.bullets.isNotEmpty())

        // Local virtual origin preview + same-origin CSS/JS asset serving
        val bundle = uiState.activePreviewBundle
        assertNotNull(bundle)
        assertTrue(bundle!!.originUrl.startsWith(VibeSandboxOrigin.BASE_ORIGIN))
        assertTrue(bundle.staticErrors.isEmpty())

        val respHtml = VibeTieredSandbox.interceptRequest(context, built.projectId, bundle.originUrl, bundle)
        assertNotNull(respHtml)
        assertEquals("text/html", respHtml!!.mimeType)

        val cssPath = built.files.keys.first { it.endsWith(".css") }
        val safeProjId = built.projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val cssUrl = "${VibeSandboxOrigin.BASE_ORIGIN}/p/$safeProjId/$cssPath"
        val respCss = VibeTieredSandbox.interceptRequest(context, built.projectId, cssUrl, bundle)
        assertNotNull(respCss)
        assertEquals("text/css", respCss!!.mimeType)

        // Old projects remain available in the Studio selector. Inspect their
        // real files and local history without attributing them to a cloud run.
        composeRule.setContent { CodingWorkspaceScreen(onBack = {}, isEmbeddedTab = true) }
        composeRule.onNodeWithTag("studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_project_selector").performClick()
        val entry = hasText(built.name) and hasAnyAncestor(hasTestTag("studio_sheet"))
        composeRule.waitUntil(12_000) { composeRule.onAllNodes(entry).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(entry).performScrollTo().performClick()
        composeRule.waitUntil(12_000) {
            composeRule.onAllNodesWithTag("studio_tab_FILES").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("studio_tab_FILES").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_tree").performScrollToNode(hasText("index.html"))
        composeRule.onNodeWithText("index.html").performClick()
        composeRule.onNodeWithContentDescription("Edit file").assertIsDisplayed()
        composeRule.onNodeWithText(built.files.getValue("index.html")).assertExists()
        composeRule.onNodeWithContentDescription("Show file tree").performClick()
        composeRule.onNodeWithTag("studio_tab_ACTIVITY").performClick()
        composeRule.onNodeWithText("On this device").assertIsDisplayed()
        composeRule.onNodeWithText("Checkpoints").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Verified").assertDoesNotExist()
        assertEquals(0, composeRule.onAllNodesWithText("Spark Pro · Locked", substring = true).fetchSemanticsNodes().size)
    }

    // -------------------------------------------------------------------------
    // TEST 2: Auto-fix broken code within 3 attempts -> Console: 0 errors
    // -------------------------------------------------------------------------
    @Test
    fun `test2 auto-fix detects broken JavaScript syntax and runtime throws and repairs within 3 attempts`() = runBlocking {
        val project = VibeBuildAgent.createNewProject(context, "Broken Demo", VibeStackKind.HTML_CSS_JS)
        val brokenFiles = linkedMapOf(
            "index.html" to "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"styles.css\"></head><body><main id=\"app\">Hello</main><script src=\"app.js\"></script></body></html>",
            "styles.css" to "body { font-family: sans-serif; }",
            "app.js" to "function initApp() {\n  throw new Error('Widget failed');\n  console.log('ready');\n"
        )
        VibeProjectStore.saveProjectState(
            context = context,
            project = project.copy(files = brokenFiles, isCompleted = true),
            writeFilesToDisk = true
        )
        VibeBuildAgent.selectProject(context, project.projectId)

        var sawBroken = true
        VibeBuildAgent.attachPreviewBridge(
            consoleProvider = {
                val files = VibeProjectStore.readDiskFiles(context, project.projectId)
                val js = files["app.js"].orEmpty()
                val open = js.count { it == '{' }
                val close = js.count { it == '}' }
                sawBroken = open != close || js.contains("throw new Error")
                if (sawBroken) {
                    listOf(
                        VibeConsoleEntry(
                            level = VibeConsoleLevel.ERROR,
                            message = "SyntaxError: Unexpected end of input",
                            source = "app.js",
                            line = 3
                        )
                    )
                } else {
                    emptyList()
                }
            },
            screenshotProvider = null
        )

        val repairedProject = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Fix broken widget initialization in app.js",
            useRemoteAi = false
        )

        val fixedJs = repairedProject.files["app.js"].orEmpty()
        assertEquals(fixedJs.count { it == '{' }, fixedJs.count { it == '}' })
        assertFalse(fixedJs.contains("throw new Error('Widget failed')"))

        val turn = VibeBuildAgent.state.value.currentTurn!!
        assertTrue(turn.timelineEvents.any { it.title == "Console: 0 errors" })
        assertTrue(turn.planSteps.first { it.id == "console" }.status == VibePlanStepStatus.DONE)
        assertFalse(sawBroken)
    }

    // -------------------------------------------------------------------------
    // TEST 3: Follow-up edit preserves manual user edit from Files tab
    // -------------------------------------------------------------------------
    @Test
    fun `test3 follow-up edit reads live disk files first and preserves manual edit in Files tab`() = runBlocking {
        VibeBuildAgent.createNewProject(context, "Studio Tracker", VibeStackKind.HTML_CSS_JS)
        val built = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build an expense & budget studio app",
            useRemoteAi = false
        )
        val manualMarker = "<!-- USER_MANUAL_HEADER_BADGE -->"
        val originalHtml = built.files["index.html"].orEmpty()
        val manuallyEditedHtml = originalHtml.replace("</body>", "  $manualMarker\n</body>")

        VibeBuildAgent.saveManualFileEdit(context, built.projectId, "index.html", manuallyEditedHtml)

        val updated = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Change the header colour to emerald",
            useRemoteAi = false
        )

        val diskHtml = VibeProjectStore.readDiskFiles(context, updated.projectId)["index.html"].orEmpty()
        assertTrue("Manual edit was overwritten!", diskHtml.contains(manualMarker))
        val cssFile = updated.files.entries.first { it.key.endsWith(".css") }.value
        assertTrue("Expected emerald accent #059669 in CSS", cssFile.contains("#059669"))
        assertTrue(updated.checkpoints.size >= 2)
    }

    // -------------------------------------------------------------------------
    // TEST 4: Tier 2 -> Tier 1 fallback + TSX + Pyodide worker + zero dead-end copy
    // -------------------------------------------------------------------------
    @Test
    fun `test4 missing remote backend cleanly uses Tier 1 local sandbox with zero dead-end strings`() = runBlocking {
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)
        val caps = VibeCapabilitiesDetector.inspectSync(context, forceRefresh = true)
        assertEquals(VibeRuntimeTier.TIER1_LOCAL, caps.tier)
        assertFalse(caps.remoteSandboxAvailable)
        val statusLine = caps.fallbackStatusLine.orEmpty()
        assertTrue(statusLine.isNotBlank())

        val forbidden = listOf("not configured", "not installed", "configure a Cloud Coding Workspace backend")
        forbidden.forEach { bad ->
            assertFalse("Forbidden phrase '$bad' in status line", statusLine.contains(bad, ignoreCase = true))
            assertFalse("Forbidden phrase '$bad' in tierLabel", caps.tierLabel.contains(bad, ignoreCase = true))
        }

        // React/TSX build + local SimpleJsxTranspiler
        VibeBuildAgent.createNewProject(context, "React Analytics", VibeStackKind.REACT_TS)
        val reactProj = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a React TypeScript dashboard with search and charts",
            useRemoteAi = false
        )
        assertTrue(reactProj.files.keys.any { it.endsWith(".tsx") })
        val reactBundle = VibeLocalBundler.bundleProject(context, reactProj.projectId, reactProj.files)
        assertTrue(reactBundle.originUrl.startsWith(VibeSandboxOrigin.BASE_ORIGIN))
        val transpiledApp = reactBundle.transpiledAssets["src/App.tsx"].orEmpty()
        assertTrue("Expected JSX transpilation to React.createElement", transpiledApp.contains("createElement"))

        // Python build + Pyodide WASM runner bundle
        VibeBuildAgent.createNewProject(context, "Python CSV Tool", VibeStackKind.PYTHON)
        val pyProj = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a Python CSV analyzer script with tests",
            useRemoteAi = false
        )
        assertTrue(pyProj.files.containsKey("main.py"))
        val pyBundle = VibeLocalBundler.bundleProject(context, pyProj.projectId, pyProj.files)
        assertTrue(pyBundle.originUrl.contains("__spark_pyodide_runner.html"))
        assertTrue(pyBundle.entryHtml.contains("loadPyodide"))
        assertTrue(pyBundle.entryHtml.contains("/project/"))

        val turn = VibeBuildAgent.state.value.currentTurn!!
        val combinedUiCopy = (turn.narrationLines + listOfNotNull(turn.statusLine) +
            turn.timelineEvents.map { "${it.title} ${it.detail}" }).joinToString("\n")
        forbidden.forEach { bad ->
            assertFalse("Forbidden phrase '$bad' found in UI output", combinedUiCopy.contains(bad, ignoreCase = true))
        }
    }

    // -------------------------------------------------------------------------
    // TEST 5: Checkpoint restore & ZIP export / import round-trip
    // -------------------------------------------------------------------------
    @Test
    fun `test5 checkpoint restore reverts disk and Room and ZIP export-import round-trips all project files`() = runBlocking {
        VibeBuildAgent.createNewProject(context, "Notes Studio", VibeStackKind.HTML_CSS_JS)
        val builtV1 = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a clean notes workspace with categories",
            useRemoteAi = false
        )
        val v1Checkpoint = builtV1.checkpoints.first()
        val v1Index = builtV1.files["index.html"].orEmpty()

        val mutatedIndex = v1Index.replace("</body>", "<div id='v2-only'>V2</div></body>")
        VibeBuildAgent.saveManualFileEdit(context, builtV1.projectId, "index.html", mutatedIndex)
        assertTrue(VibeProjectStore.readDiskFiles(context, builtV1.projectId)["index.html"]!!.contains("v2-only"))

        val updatedV2Proj = VibeProjectStore.loadProject(context, builtV1.projectId)!!
        val zipBytes = VibeProjectStore.exportProjectZipBytes(updatedV2Proj.name, updatedV2Proj.files, updatedV2Proj.dependencies)
        assertTrue(zipBytes.isNotEmpty())

        val restoredOk = VibeBuildAgent.restoreCheckpoint(context, builtV1.projectId, v1Checkpoint.checkpointId)
        assertTrue(restoredOk)
        val restoredDiskIndex = VibeProjectStore.readDiskFiles(context, builtV1.projectId)["index.html"].orEmpty()
        assertFalse(restoredDiskIndex.contains("v2-only"))
        assertEquals(v1Index, restoredDiskIndex)

        val imported = VibeBuildAgent.importZipProject(
            context = context,
            name = "Imported Notes V2",
            stream = ByteArrayInputStream(zipBytes)
        )
        assertTrue(imported.files.containsKey("index.html"))
        assertTrue(imported.files["index.html"]!!.contains("v2-only"))
        val importedBundle = VibeTieredSandbox.preparePreview(context, imported.projectId, imported.files, imported.dependencies)
        assertTrue(importedBundle.staticErrors.isEmpty())
    }

    // -------------------------------------------------------------------------
    // TEST 6: Process kill / cold restart recovery from disk + Room
    // -------------------------------------------------------------------------
    @Test
    fun `test6 cold restart reloads persisted project, files, checkpoints, plan steps, and summary from disk and Room`() = runBlocking {
        VibeBuildAgent.createNewProject(context, "Persisted App", VibeStackKind.HTML_CSS_JS)
        val built = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a Kanban task board with filters",
            useRemoteAi = false
        )
        val savedId = built.projectId
        val savedFileCount = built.files.size

        VibeBuildAgent.clearForTest()
        assertTrue(VibeBuildAgent.state.value.projects.isEmpty())

        val reloadedState = VibeBuildAgent.ensureInitialized(context)
        val reloadedProj = reloadedState.projects.firstOrNull { it.projectId == savedId }
        assertNotNull("Persisted project missing after cold restart", reloadedProj)
        assertEquals(savedFileCount, reloadedProj!!.files.size)
        assertTrue(reloadedProj.isCompleted)
        assertEquals(6, reloadedProj.planSteps.size)
        assertNotNull(reloadedProj.buildSummary)
        assertTrue(reloadedProj.checkpoints.isNotEmpty())
        assertTrue(reloadedProj.timelineEvents.isNotEmpty())

        VibeBuildAgent.selectProject(context, savedId)
        assertNotNull(VibeBuildAgent.state.value.currentTurn)
        assertEquals(6, VibeBuildAgent.state.value.currentTurn!!.planSteps.size)
        assertNotNull(VibeBuildAgent.state.value.activePreviewBundle)
    }

    // -------------------------------------------------------------------------
    // TEST 7: Memory / throughput stress test & bounded cache verification
    // -------------------------------------------------------------------------
    @Test
    fun `test7 multi-iteration build, diff, preview bundling, and cache highlight remain memory-bounded`() = runBlocking {
        val runtime = Runtime.getRuntime()
        System.gc()
        val startHeapBytes = runtime.totalMemory() - runtime.freeMemory()
        val t0 = System.nanoTime()

        VibeBuildAgent.createNewProject(context, "Stress Workspace", VibeStackKind.HTML_CSS_JS)
        val built = VibeBuildAgent.runBuildBlocking(
            context = context,
            prompt = "Build a metrics dashboard with cards and search",
            useRemoteAi = false
        )

        var peakHeapDeltaMb = 0.0
        for (i in 1..12) {
            val modifiedCss = built.files["styles.css"].orEmpty() + "\n/* pass-$i */ .tag-$i { opacity: 0.95; }\n"
            VibeBuildAgent.saveManualFileEdit(context, built.projectId, "styles.css", modifiedCss)
            val diskFiles = VibeProjectStore.readDiskFiles(context, built.projectId)
            val bundle = VibeLocalBundler.bundleProject(context, built.projectId, diskFiles)
            assertTrue(bundle.entryHtml.isNotEmpty())
            SparkCodeHighlightCache.highlightAsync(
                code = diskFiles["app.js"].orEmpty() + "\n// pass $i",
                baseColor = Color(0xFF1F2328),
                isLightTheme = true
            )
            VibeDiskAssetCache.writeCachedBytes(
                context = context,
                bucket = "esm",
                url = "https://esm.sh/pkg-$i@1.0.0",
                bytes = ByteArray(4096) { (it % 127).toByte() }
            )
            val curDeltaMb = ((runtime.totalMemory() - runtime.freeMemory()) - startHeapBytes) / (1024.0 * 1024.0)
            if (curDeltaMb > peakHeapDeltaMb) peakHeapDeltaMb = curDeltaMb
        }

        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        SparkCodeHighlightCache.clear()
        System.gc()
        val endHeapBytes = runtime.totalMemory() - runtime.freeMemory()
        val retainedDeltaMb = (endHeapBytes - startHeapBytes) / (1024.0 * 1024.0)

        assertTrue("Cache size should remain well under 48MB cap", VibeDiskAssetCache.totalCacheSizeBytes(context) < 48L * 1024L * 1024L)
        assertTrue("12 build/bundle/highlight iterations took too long: $elapsedMs ms", elapsedMs < 30_000.0)
        println("SPARK_PROMPT4_BENCHMARK: iterations=12 elapsedMs=$elapsedMs peakHeapDeltaMb=$peakHeapDeltaMb retainedDeltaMb=$retainedDeltaMb")
    }
}
