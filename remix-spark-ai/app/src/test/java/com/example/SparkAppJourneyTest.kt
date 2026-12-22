package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.sync.SessionHistory
import com.example.ui.screens.main.*
import com.example.ui.theme.SparkTheme
import com.example.util.UiPrefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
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
class SparkAppJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun draw(label: String) {
        val destination = System.getProperty("studio.screenshots")?.let(::File) ?: return
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                destination.mkdirs()
                File(destination,"$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally { bitmap.recycle() }
        }
    }

    private fun openShell(scale: Float = 1f) {
        compose.runOnIdle {
            UiPrefs.init(compose.activity)
            UiPrefs.setReduceMotion(compose.activity,true)
        }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,scale)) {
                SparkTheme { MainScreen() }
            }
        }
    }

    @Test fun mainScreenOpensAllDestinationsAndReturnsToDraft() {
        openShell()
        compose.onNodeWithTag("chat_input_glass_bar").assertIsDisplayed()
        draw("app-home")
        compose.onNodeWithTag("spark_sidebar_menu_button").performClick()
        compose.onNodeWithTag("sidebar_v2_search_input").assertIsDisplayed()
        draw("app-sidebar")
        compose.onNodeWithTag("sidebar_close_button").performClick()
        compose.onNodeWithTag("spark_nav_item_projects").performClick()
        compose.onNodeWithTag("projects_home_screen").assertIsDisplayed()
        compose.onNodeWithTag("spark_nav_item_hub").performClick()
        compose.onNodeWithTag("hub_code").performClick()
        compose.onNodeWithTag("studio_heading").assertIsDisplayed()
        draw("app-code")
        compose.onNodeWithTag("spark_nav_item_chat").performClick()
        compose.onNodeWithTag("chat_home_heading").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w320dp-h600dp-xhdpi")
    fun compactScreenWithLargeTextAndReducedMotion() {
        openShell(1.45f)
        compose.onNodeWithTag("chat_home_heading").assertIsDisplayed()
        compose.onNodeWithTag("chat_input_glass_bar").assertIsDisplayed()
        val title = compose.onNodeWithTag("chat_home_heading").fetchSemanticsNode().boundsInRoot
        val composer = compose.onNodeWithTag("chat_input_glass_bar").fetchSemanticsNode().boundsInRoot
        assertTrue(title.bottom < composer.top)
        draw("compact-chat")
        compose.onNodeWithTag("spark_nav_item_hub").performClick()
        compose.onNodeWithTag("hub_code").assertIsDisplayed()
        draw("compact-hub")
    }

    @Test fun realChatTabRendersOnlyDuringReadThenNewChatLeavesOldHistoryInRoom() {
        val app = compose.activity.applicationContext
        val db = Room.inMemoryDatabaseBuilder(app,SparkDatabase::class.java).allowMainThreadQueries().build()
        SparkDatabase.setTestInstance(db)
        val ready = CompletableDeferred<Unit>()
        val history = SessionHistory("local_user") { chat ->
            ready.await()
            db.chatDao().upsertChat(ChatEntity(id = chat,uid = "local_user",title = "Local notes"))
            db.chatDao().upsertMessage(MessageEntity("note", chat, "local_user","user","कल की मीटिंग के लिए नोट्स"))
            null
        }
        val vm = compose.runOnIdle {
            UiPrefs.init(app)
            UiPrefs.setReduceMotion(app,true)
            ViewModelProvider(compose.activity)[ChatViewModel::class.java]
        }
        try {
            compose.setContent { SparkTheme { ChatTab("Guest","",{},{},chatViewModel = vm) } }
            compose.runOnIdle { vm.selectSession("notes", app, history) }
            compose.onNodeWithTag("chat_loading").assertIsDisplayed()
            draw("history-loading")
            compose.runOnIdle { ready.complete(Unit) }
            // Room and ViewModel callbacks also post to Android's main looper,
            // which the Compose test clock does not advance on its own.
            compose.waitUntil(45_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                check(vm.currentSessionId.value == "notes") { "The requested history was reset" }
                check(vm.sessionIssue.value == null) { "The history read failed" }
                vm.messages.value.size == 1
            }
            compose.onNodeWithTag("chat_loading").assertDoesNotExist()
            compose.onNodeWithTag("chat_message_list").assertIsDisplayed()
            draw("conversation")
            compose.onNodeWithTag("chat_header_new_chat_button").performClick()
            compose.waitUntil(5_000) { vm.currentSessionId.value == null }
            compose.onNodeWithTag("chat_home_heading").assertIsDisplayed()
            compose.runOnIdle {
                vm.selectSession("notes",app,history)
                assertEquals("कल की मीटिंग के लिए नोट्स",vm.messages.value.single().text)
                assertFalse(vm.isLoadingSession.value)
            }
            compose.onNodeWithTag("chat_loading").assertDoesNotExist()
        } finally {
            ready.complete(Unit)
            compose.runOnIdle { vm.resetChat(); vm.viewModelScope.cancel() }
            SparkDatabase.setTestInstance(null)
            db.close()
        }
    }

    @Test fun streamedTokensOnlyInvalidateTheInFlightRow() {
        val original = listOf(ChatMessage("question",true,"Hello"), ChatMessage("answer",false,"",isStreaming = true))
        val feed = mutableStateOf(original)
        var shellDraws = 0
        var promptDraws = 0
        var answerDraws = 0
        compose.setContent {
            val structure by rememberThreadStructure(feed)
            SideEffect { shellDraws++ }
            LazyColumn(Modifier.fillMaxSize()) {
                items(structure,key={ it.id }) { placeholder ->
                    val row = placeholder.liveRow(feed)
                    SideEffect { if (row.isUser) promptDraws++ else answerDraws++ }
                    Text(row.text)
                }
            }
        }
        compose.waitForIdle()
        val start = shellDraws to promptDraws
        val initial = answerDraws
        repeat(24) { n ->
            compose.runOnIdle { feed.value = feed.value.withAssistantChange("answer") { it.copy(text = "Text $n") } }
            compose.onNodeWithText("Text $n").assertIsDisplayed()
        }
        compose.runOnIdle {
            assertEquals(start, shellDraws to promptDraws)
            assertEquals(initial+24, answerDraws)
            assertEquals("",original.last().text)
            feed.value = feed.value.withAssistantChange("answer") { it.copy(text = "Finished", isStreaming = false) }
        }
        compose.onNodeWithText("Finished").assertIsDisplayed()
        compose.runOnIdle { assertFalse(feed.value.last().isStreaming) }
    }
}
