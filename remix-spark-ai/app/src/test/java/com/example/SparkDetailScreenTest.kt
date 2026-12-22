package com.example

import com.example.ui.components.SparkPlusWorkspaceSheet
import com.example.ui.components.DeepResearchAvailability
import com.example.ui.components.SparkChatActivityTimeline
import com.example.data.engine.BrowserAgent
import com.example.data.engine.CitationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import com.example.data.local.ProjectEntity
import com.example.data.navigation.*
import com.example.data.projects.SparkProjectSortOrder
import com.example.ui.navigation.*
import com.example.ui.screens.main.*
import com.example.ui.screens.projects.SparkProjectsHomeScreen
import com.example.ui.sharing.*
import com.example.ui.theme.*
import com.example.util.DetectedScreenshot
import com.example.util.ScreenshotDetectionManager
import org.junit.Assert.*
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
class SparkDetailScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun draw(label: String, sheet: Boolean = false) {
        val destination = System.getProperty("studio.screenshots")?.let(::File) ?: return
        compose.waitForIdle()
        compose.runOnIdle {
            val main = compose.activity.window.decorView
            val window = if (!sheet) main else WindowInspector.getGlobalWindowViews()
                .last { it !== main && it.isShown && it.width > 0 && it.height > 0 }
            val image = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
            window.draw(Canvas(image))
            destination.mkdirs()
            File(destination, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
        }
    }


    @Test fun currentAccessBlocksRetainedToolsAndExposesManualCaptureChoice() {
        val vm = ChatViewModel()
        val selected = SelectedTool(id = "deep_research", label = "Deep Research", prompt = "Search")
        vm.selectTool(selected)
        assertNotNull(vm.selectedTool.value)
        vm.applyAccess(SparkAccess.Essential)
        assertNull(vm.selectedTool.value)
        vm.startToolMode(selected)
        assertNull(vm.selectedTool.value)
        vm.selectTool(SelectedTool(id = "image_generator", label = "Image", prompt = "Draw"))
        assertNull(vm.selectedTool.value)
        vm.setWebSearchEnabled(true)
        assertFalse(vm.isWebSearchEnabled.value)
        var picked = false
        compose.setContent {
            CompositionLocalProvider(LocalSparkAccess provides SparkAccess.Essential) {
                SparkPlusWorkspaceSheet(true,false,true,false,DeepResearchAvailability.AVAILABLE,false,
                    {},{ picked = true },{},{},{},{},{},{},{})
            }
        }
        compose.onNodeWithTag("plus_action_deep_research").assertDoesNotExist()
        compose.onNodeWithTag("plus_action_create_image").assertDoesNotExist()
        compose.onNodeWithTag("plus_action_plugins").assertDoesNotExist()
        compose.onNodeWithTag("plus_action_photos").performClick()
        compose.runOnIdle { assertTrue(picked) }
    }

    @Test fun expandedActivityUsesRealParsedSourcesAndOpensTheCorrespondingPage() {
        val folder = System.getProperty("spark.test.pages")?.let(::File)
        val browser = BrowserAgent()
        val pages = listOf(
            "android" to "https://developer.android.com/develop/ui/compose/layouts/basics",
            "kotlin" to "https://kotlinlang.org/docs/coroutines-basics.html"
        ).map { (key, url) ->
            val html = folder?.let { File(it, "$key.html").readText() }
                ?: "<html><title>$key</title><body>Content used for checking the order of sources in the view.</body></html>"
            browser.parseHtmlMetadataAndContent(html, url, url, java.net.URI(url).host, 200)
        }
        assertTrue(pages.all { it.inspectionSucceeded })
        val sources = CitationManager.toWebSourceChips(CitationManager.buildCitations(emptyList(),pages, emptyList()))
        assertEquals(2,sources.size)
        var opened = ""
        val response = ChatMessage(isUser = false, text = "", usedWebSearch = true,
            webSearchQueries = listOf("Compose layout basics", "Kotlin coroutines कैसे काम करते हैं?"),
            groundingSources = sources)
        compose.setContent {
            Box(Modifier.fillMaxSize().background(SparkStyle.Ivory).padding(18.dp)) {
                SparkChatActivityTimeline(response, false, true, onOpenUrl = { opened = it })
            }
        }
        compose.onNodeWithTag("spark_activity_inline_row").performClick()
        compose.onNodeWithTag("search_query_1").assertIsDisplayed()
        compose.onNodeWithTag("search_source_0").assertTextContains("developer.android.com").assertIsDisplayed()
        compose.onNodeWithTag("search_source_1").assertTextContains("kotlinlang.org").performScrollTo().assertIsDisplayed()
        draw("research-sources", sheet = true)
        compose.onNodeWithTag("search_source_1").performClick()
        compose.runOnIdle { assertEquals(pages[1].finalUrl, opened) }
    }

    @Test fun attachmentMenuKeepsUploadControlsAndToolTogglesReachable() {
        var shown by mutableStateOf(false)
        compose.setContent {
            val palette = SparkTokens.Light
            CompositionLocalProvider(LocalSparkTokens provides palette) {
                Box(Modifier.fillMaxSize().background(palette.iosBackground)) {
                    SparkWelcomeHeader("Spark Pro", true, { 0f }, {}, {}, {})
                    SparkBottomNavigationBar(MainTab.CHAT,false,true,true,{},Modifier.align(Alignment.BottomCenter))
                    ChatMinimalIosQueryBox(tokens = palette, reduceMotion = true,
                        textFieldValue = androidx.compose.ui.text.input.TextFieldValue(""),
                        onTextFieldValueChange = {}, focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                        isInputFocused = false, onFocusChanged = {}, selectedTool = null, isWebSearchEnabled = false,
                        attachments = emptyList(), isGenerating = false, isListening = false,
                        voiceAmplitude = remember { mutableStateOf(0f) },
                        isEditingMessage = false, onCancelEditing = {}, onPlusClick = { shown = !shown }, onToggleWebSearch = {},
                        onClearTool = {}, onRemoveAttachment = {}, onMicClick = {}, onSendClick = {}, onStopClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 17.dp, end = 17.dp, bottom = 74.dp))
                    SparkPlusWorkspaceSheet(shown,false,true,false,DeepResearchAvailability.AVAILABLE,false,
                        { shown = false },{},{},{},{},{},{},{},{})
                }
            }
        }
        compose.onNodeWithTag("chat_attach_button").performClick()
        compose.onNodeWithTag("plus_action_camera").assertIsDisplayed()
        draw("attachments")
        compose.onNodeWithTag("plus_workspace_close_button").performClick()
        compose.onNodeWithTag("plus_action_camera").assertDoesNotExist()
    }

    @Test fun settingsSearchOpensLiveModelSelectionAndTabOrdering() {
        val vm = ChatViewModel()
        var edit = false
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides SparkTokens.Light) {
                AccountTab(isGuest = true, fullName = "Guest", firstName = "Guest", userEmail = "",
                    photoUrl = null, initialLetter = "G", chatViewModel = vm,
                    onBack = {}, onEditTabs = { edit = true })
            }
        }
        compose.onNodeWithTag("settings_back_button").assertIsDisplayed()
        draw("settings")
        compose.onNodeWithTag("search_settings_input").performTextInput("models")
        compose.onNodeWithTag("search_result_models").performClick()
        compose.onNodeWithTag("model_option_spark_core").performClick()
        compose.runOnIdle { assertEquals(com.example.data.gemini.SparkAiModel.SPARK_CORE,vm.selectedModel.value) }
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("search_settings_input").performTextInput("tabs")
        compose.onNodeWithTag("search_result_tabs").performClick()
        compose.runOnIdle { assertTrue(edit) }
    }
}
