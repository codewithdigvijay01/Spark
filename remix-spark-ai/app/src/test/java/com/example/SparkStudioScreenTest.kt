package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.mutableStateOf
import com.example.ui.screens.main.ChatMinimalIosQueryBox
import com.example.ui.screens.main.SparkWelcomeHeader
import com.example.ui.screens.main.MainTab
import com.example.ui.navigation.SparkBottomNavigationBar
import com.example.ui.components.SparkHomeEmptyState2
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import android.view.inspector.WindowInspector
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import com.example.data.taskspine.SparkTaskEventRecord
import com.example.ui.screens.coding.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SparkStudioScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun render(dark: Boolean = false, prompt: String = "") {
        val tokens = if (dark) SparkTokens.DarkBlack else SparkTokens.Light
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides tokens) {
                CodingWorkspaceScreen(onBack = {}, tokens = tokens, isEmbeddedTab = true,
                    initialPrompt = prompt, onOpenSidebar = {}, modifier = Modifier.fillMaxSize())
            }
        }
        compose.waitForIdle()
    }

    private fun capture(label: String) {
        val destination = System.getProperty("studio.screenshots")?.let(::File) ?: return
        compose.waitForIdle()
        compose.runOnIdle {
            val main = compose.activity.window.decorView
            val root = if (label in setOf("studio-models","studio-patch","studio-github","studio-android","chat-ideas")) {
                WindowInspector.getGlobalWindowViews().lastOrNull {
                    it !== main && it.isShown && it.width > 0 && it.height > 0
                } ?: return@runOnIdle
            } else main
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            destination.mkdirs()
            File(destination, "$label.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
    }

    @Test fun referenceImageIsResizedAndEncodedWithoutOriginalMetadata() {
        val source = Bitmap.createBitmap(1800, 900, Bitmap.Config.ARGB_8888)
        source.eraseColor(android.graphics.Color.rgb(40, 90, 140))
        val output = java.io.ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, output))
        source.recycle()
        val png = android.util.Base64.decode(resizedReference(output.toByteArray()), android.util.Base64.NO_WRAP)
        val read = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)
        assertTrue(read.width in 1..1450 && read.height * 2 == read.width)
        assertEquals(android.graphics.Color.rgb(40, 90, 140), read.getPixel(0, 0))
        assertTrue(png.size < 1_340_000)
        read.recycle()
        assertThrows(StudioInputError::class.java) { resizedReference(byteArrayOf(1,2,3)) }
    }

    private fun chatAndComposer(dark: Boolean) {
        val palette = if (dark) SparkTokens.DarkBlack else SparkTokens.Light
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides palette) {
                Box(Modifier.fillMaxSize().background(palette.iosBackground)) {
                    SparkHomeEmptyState2(
                        firstName = "Digvijay", activeProjectName = null, pinnedHomeProjects = emptyList(), onOpenPinnedProject = {},
                        isDark = dark, isKeyboardOpen = false, reduceMotion = true, bottomNavClearanceDp = 64.dp,
                        isLearnActive = false, isSparkProActive = false, isWebSearchActive = false,
                        onLearnClick = {}, onSparkProClick = {}, onWebSearchClick = {}, onEnterPrivateSession = {}
                    )
                    SparkWelcomeHeader("Spark Pro", true, { 0f }, {}, {}, {})
                    SparkBottomNavigationBar(MainTab.CHAT, dark, true, true, {}, Modifier.align(Alignment.BottomCenter))
                    ChatMinimalIosQueryBox(tokens = palette, reduceMotion = true, textFieldValue = TextFieldValue(""),
                        onTextFieldValueChange = {}, focusRequester = remember { FocusRequester() },
                        isInputFocused = false, onFocusChanged = {}, selectedTool = null, isWebSearchEnabled = false,
                        attachments = emptyList(), isGenerating = false, isListening = false, voiceAmplitude = remember { mutableStateOf(0f) },
                        isEditingMessage = false, onCancelEditing = {}, onPlusClick = {}, onToggleWebSearch = {},
                        onClearTool = {}, onRemoveAttachment = {}, onMicClick = {}, onSendClick = {}, onStopClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 17.dp, end = 17.dp, bottom = 74.dp))
                }
            }
        }
        compose.onNodeWithTag("chat_home_heading").assertIsDisplayed()
        compose.onNodeWithTag("chat_input_glass_bar").assertIsDisplayed()
        compose.onNodeWithTag("home_mode_chip_spark_pro").assertDoesNotExist()
        compose.onNodeWithTag("home_mode_chip_web_search").assertDoesNotExist()
        capture(if (dark) "chat-dark" else "chat-light")
        if (!dark) {
            compose.onNodeWithTag("chat_home_ideas").performClick()
            compose.onNodeWithTag("home_mode_chip_web_search").assertIsDisplayed()
            capture("chat-ideas")
        }
    }

    @Test fun chatKeepsToolsBehindIdeasInLightMode() = chatAndComposer(false)
    @Test fun chatKeepsToolsBehindIdeasInDarkMode() = chatAndComposer(true)

    /** Native software draw micro-benchmark. These are host samples, never device frame timings. */
    @Test fun studioNativeSoftwareDrawSample() {
        val start = System.nanoTime()
        render()
        compose.onNodeWithTag("studio_heading").assertIsDisplayed()
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            val first = (System.nanoTime() - start) / 1_000_000
            val runtime = Runtime.getRuntime()
            val heap = (runtime.totalMemory() - runtime.freeMemory()) / 1024
            repeat(6) { root.draw(canvas) }
            val sample = LongArray(40) {
                val before = System.nanoTime()
                root.draw(canvas)
                (System.nanoTime() - before) / 1000
            }.sorted()
            println("SPARK_DRAW pixels=${bitmap.width}x${bitmap.height} firstMs=$first heapKiB=$heap p50Us=${sample[19]} p95Us=${sample[37]} above16667us=${sample.count { it > 16667 }}")
            bitmap.recycle()
        }
    }

    @Test fun githubRequiresSetupAndStillCreatesARealOfflineAndroidWorkspace() {
        render()
        compose.onNodeWithText("Import repository").performClick()
        compose.onNodeWithText("Open a ZIP").assertIsDisplayed()
        compose.onNodeWithText("GitHub").performClick()
        compose.onNodeWithTag("studio_github").assertIsDisplayed()
        compose.onNodeWithText("Start APK build").assertDoesNotExist()
        capture("studio-github")
        compose.onNodeWithText("Create Android project").performClick()
        compose.onNodeWithText("App name").performTextInput("Trail Notes")
        capture("studio-android")
        compose.onNodeWithText("Create Android project").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("studio_tree").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Trail Notes").assertExists()
        compose.onNodeWithText("settings.gradle.kts").assertExists()
        compose.onNodeWithTag("studio_tab_PREVIEW").performClick()
        compose.onNodeWithText("GitHub & APK builds").assertIsDisplayed()
    }

    @Test fun lightHomeOffersFourActionsAndShowsHonestModelState() {
        render()
        compose.onNodeWithTag("studio_heading").assertIsDisplayed()
        for (label in listOf("Build an app","Create a website","Fix a project","Import repository")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithTag("studio_start").assertIsNotEnabled()
        capture("studio-light")
        compose.onNodeWithTag("studio_model").performClick()
        compose.onNodeWithText("Coding model").assertIsDisplayed()
        compose.onNodeWithText("GLM 5.3 Free").assertExists()
        compose.onNodeWithText("Flint 1.1 Free").assertExists()
        compose.onNodeWithText("Nemotron 3 Ultra Free").assertExists()
        capture("studio-models")
    }

    @Test fun exactDiffApprovalIsSeparateFromThePaidReview() {
        val digest = "a".repeat(64)
        val patch = "@@ -1,1 +1,1 @@\n-const n = 1\n+const n = 2"
        val proposal = JSONObject().put("id", "edit-id").put("kind", "protected_edit")
            .put("digest", digest).put("patch", patch)
        var call: Pair<String, JSONObject>? = null
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides SparkTokens.Light, LocalStudioMotion provides false) {
                StudioApproval(proposal, false) { action, data -> call = action to data }
            }
        }
        compose.onNodeWithText("Approve").assertDoesNotExist()
        compose.onNodeWithText("Review diff").performClick()
        compose.onNodeWithText("+const n = 2", substring = true).assertIsDisplayed()
        capture("studio-patch")
        compose.onNodeWithContentDescription("Close diff").performClick()
        compose.runOnIdle { assertNull(call) }
        compose.onNodeWithText("Review diff").performClick()
        compose.onNodeWithText("Approve changes").performClick()
        compose.runOnIdle {
            assertEquals("approve", call?.first)
            assertEquals("edit-id", call?.second?.getString("approvalId"))
            assertEquals(digest, call?.second?.getString("digest"))
        }
    }

    @Test fun unsupportedApprovalDoesNotOfferSpendOrFileAuthorization() {
        val unknown = JSONObject().put("id", "one").put("kind", "unrecognized").put("usd", 0.05)
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides SparkTokens.Light, LocalStudioMotion provides false) {
                StudioApproval(unknown, false) { _, _ -> fail() }
            }
        }
        compose.onNodeWithText("Approval unavailable").assertIsDisplayed()
        compose.onNodeWithText("Approve").assertDoesNotExist()
        compose.onNodeWithText("Review diff").assertDoesNotExist()
    }

    @Test fun darkHandoffRequiresExplicitReviewAndKeepsDraft() {
        render(true, "Build a photo journal")
        compose.onNodeWithTag("studio_input").assertTextContains("Build a photo journal", substring = true)
        capture("studio-dark")
        compose.onNodeWithTag("studio_start").performClick()
        compose.onNodeWithText("Server & usage").assertIsDisplayed()
        compose.onNodeWithText("Start task").assertDoesNotExist()
        compose.onNodeWithTag("studio_activity").assertDoesNotExist()
    }

    @Test fun depthAndQuickActionUpdateTheActualComposer() {
        render()
        compose.onNodeWithTag("studio_depth").performClick()
        compose.onNodeWithText("Autonomous Build").performClick()
        compose.onNodeWithText("Use Autonomous Build").performScrollTo().performClick()
        compose.onNodeWithText("Create a website").performClick()
        compose.onNodeWithTag("studio_input").assertTextContains("Create a responsive website for ", substring = true)
        compose.onNodeWithTag("studio_start").assertIsEnabled()
    }

    /** Imports a real test-run recording when the isolated runner has been exercised.
     * No sample tasks or synthetic terminal records are shipped to production. */
    @Test fun replaysRecordedWorkerResultsAcrossActivityFilesAndLogs() {
        val source = System.getProperty("studio.replay")?.let(::File)
        assumeTrue("Set studio.replay to worker-container.mjs output", source?.isFile == true)
        val recorded = JSONObject(source!!.readText())
        val task = StudioTask.parse(recorded.getJSONObject("task"))
        val files = StudioFiles.parse(recorded.getJSONObject("files"))
        val recordedEvents = recorded.getJSONArray("events").entries()
        val app = compose.activity.applicationContext
        val uid = "integration"
        val tokens = SparkTokens.Light
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides tokens, LocalStudioMotion provides false) {
                val scope = rememberCoroutineScope()
                val state = remember {
                    StudioWorkspace(app, uid, scope).apply {
                        openCloud(task.id, task)
                        repository = files
                        for (json in recordedEvents) {
                            val event = SparkTaskEventRecord.fromSseFrame(null, null, json.toString(), uid, task.id)!!
                            check(accept(event))
                        }
                        check(timeline.sequence == task.seq)
                    }
                }
                StudioSurface(state, rememberStudioActions(state), {}, null, true, 0.dp, Modifier.fillMaxSize())
            }
        }
        compose.onNodeWithText("Completed with warnings").assertIsDisplayed()
        compose.onNodeWithText("• Lint unavailable or failed").assertIsDisplayed()
        compose.onNodeWithText("Verified").assertDoesNotExist()
        capture("studio-activity")
        compose.onNodeWithTag("studio_tab_FILES").performClick()
        compose.onNodeWithText("main.cjs").assertExists()
        capture("studio-files")
        compose.onNodeWithTag("studio_tab_LOGS").performClick()
        compose.onNodeWithText("No terminal or preview output yet.").assertDoesNotExist()
        capture("studio-logs")
    }

    @Test fun localWorkspaceOffersRealTabsAndNoInventedBuildOrLogs() {
        render()
        compose.onNodeWithTag("studio_project_selector").performClick()
        compose.onNodeWithText("New local project").performClick()
        compose.waitUntil(12000) { compose.onAllNodesWithTag("studio_tab_FILES").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("0 files").assertIsDisplayed()
        compose.onNodeWithTag("studio_tab_LOGS").performClick()
        compose.onNodeWithText("No terminal or preview output yet.").assertIsDisplayed()
        compose.onNodeWithTag("studio_tab_PREVIEW").performClick()
        compose.onNodeWithText("No rendered preview").assertIsDisplayed()
        compose.onNodeWithTag("studio_tab_ACTIVITY").performClick()
        compose.onNodeWithText("On this device").assertIsDisplayed()
        compose.onNodeWithText("Verified").assertDoesNotExist()
        capture("studio-local")
    }
}
