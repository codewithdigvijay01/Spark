package com.example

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
class SparkShellScreenTest {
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

    private fun hub(dark: Boolean) {
        var pins by mutableStateOf(SparkPlace.builtIns)
        var opened by mutableStateOf<SparkPlace?>(null)
        var edit by mutableStateOf(false)
        val t = if (dark) SparkTokens.DarkBlack else SparkTokens.Light
        compose.setContent {
            CompositionLocalProvider(LocalSparkTokens provides t) {
                Box(Modifier.fillMaxSize().background(t.iosBackground)) {
                    SparkHubScreen({}, { opened = it }, { edit = true }, { pins = it }, pins = pins,
                        bottomNavClearanceDp = SparkBottomNavMetrics.BarContentHeight, reduceMotion = true)
                    SparkBottomNavigationBar(MainTab.HUB, dark, true, true, { opened = it.place },
                        Modifier.align(Alignment.BottomCenter), pins, { opened = it }, { edit = true })
                    if (edit) SparkTabEditor(pins, SparkAccess(), TabSync.LOCAL, null, true,
                        { pins = it ?: SparkPlace.builtIns }, {}, { edit = false })
                }
            }
        }
        compose.onNodeWithTag("hub_code").assertIsDisplayed()
        draw(if (dark) "hub-dark" else "hub-light")
        if (dark) {
            compose.onNodeWithTag("hub_search").performTextInput("build")
            compose.onNodeWithTag("hub_projects").assertDoesNotExist()
            compose.onNodeWithTag("hub_code").performClick()
            compose.runOnIdle { assertEquals(SparkPlace.CODE,opened) }
            return
        }
        compose.onNodeWithTag("spark_nav_item_projects").performTouchInput { longClick() }
        compose.onNodeWithTag("spark_tab_editor").assertExists()
        listOf("hub","code","projects").forEach { compose.onNodeWithTag("unpin_$it").performClick() }
        compose.onNodeWithTag("unpin_chat").assertIsNotEnabled()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("spark_nav_item_chat").assertExists()
        compose.onNodeWithTag("spark_nav_item_hub").assertDoesNotExist()
        compose.onNodeWithTag("spark_nav_capsule").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(SparkPlace.CHAT),pins) }
        draw("hub-chat-only")
        compose.onNodeWithTag("hub_code").performTouchInput { longClick() }
        compose.onNodeWithText("Arrange tools").assertIsDisplayed()
        compose.onNodeWithTag("hub_menu_code").performClick()
        compose.onNodeWithTag("spark_nav_item_code").assertExists()
        compose.onNodeWithTag("hub_edit_tabs").performClick()
        compose.onNodeWithTag("earlier_code").performClick()
        for (id in listOf("hub", "projects", "settings")) {
            compose.onNodeWithTag("pin_$id").performScrollTo().performClick()
        }
        compose.runOnIdle { assertEquals(listOf(SparkPlace.CODE, SparkPlace.CHAT, SparkPlace.HUB,
            SparkPlace.PROJECTS, SparkPlace.SETTINGS),pins) }
        compose.onNodeWithTag("pin_schedule").assertIsNotEnabled()
        draw("tab-editor", true)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("spark_nav_item_settings").performClick()
        compose.runOnIdle { assertEquals(SparkPlace.SETTINGS,opened) }
    }
    @Test fun hubSupportsChatAloneReorderFiveAndShortcutDispatch() = hub(false)
    @Test fun hubDarkSearchAndOpen() = hub(true)

    @Test fun pullCancelsBelowThresholdOpensAboveAndLeavesPreviousAnchorIntact() {
        var id by mutableStateOf<String?>("saved")
        var resets = 0
        val anchors = ScrollAnchors(SavedStateHandle())
        val rows = List(32) { ChatMessage(isUser = it % 2 == 0, id = "row$it", text = "Message $it") }
        lateinit var list: LazyListState
        compose.setContent {
            val items = if (id == null) emptyList() else rows
            val scroll = rememberChatScrollState(anchors, items, id, null, true, {})
            list = scroll.listState
            val pull = remember(list) { NewChatPull() }
            Box(Modifier.fillMaxSize().background(SparkStyle.Ivory)) {
                if (id != null) {
                    LazyColumn(Modifier.fillMaxSize().newChatPull(pull, list, true) { resets++; id = null }
                        .testTag("messages"), state = list) {
                        items(items, key = { it.id }) { Text(it.text, modifier = Modifier.height(72.dp)) }
                    }
                    NewChatPullHint(pull, true, Modifier.align(Alignment.BottomCenter))
                } else Text("Fresh draft")
            }
        }
        compose.onNodeWithTag("messages").performScrollToIndex(9)
        compose.onNodeWithTag("messages").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(0,resets)
        compose.onNodeWithTag("messages").performScrollToIndex(31)
        compose.waitForIdle()
        val previous = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        compose.onNodeWithTag("messages").performTouchInput {
            swipe(center, Offset(center.x,center.y-165f),220)
        }
        compose.runOnIdle { assertEquals(0,resets) }
        compose.onNodeWithTag("messages").performTouchInput {
            down(center)
            moveTo(Offset(center.x,center.y-375f),200)
        }
        compose.onNodeWithContentDescription("Ready").assertIsDisplayed()
        compose.onNodeWithTag("messages").performTouchInput { up() }
        compose.onNodeWithText("Fresh draft").assertExists()
        compose.runOnIdle { assertEquals(1,resets); id = "saved" }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(previous,list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset) }
    }

    @Test fun foregroundCaptureCallbackDebouncesAndPromptsForLocalChoice() {
        val app = compose.activity
        var requested = false
        compose.setContent {
            val event by ScreenshotDetectionManager.currentEvent.collectAsState()
            Box(Modifier.fillMaxSize().background(SparkStyle.Ivory)) {
                ScreenshotAssistantPopup(event, ScreenshotDetectionManager::dismissPopup,
                    onCard = { assertNull(it.uri); requested = it.isPhotoPickerRequired })
            }
        }
        try {
            compose.runOnIdle {
                ScreenshotDetectionManager.setMainScreenActive(true)
                ScreenshotDetectionManager.startObserving(app)
                repeat(6) { ScreenshotDetectionManager.onScreenCaptureTriggered() }
            }
            compose.onAllNodesWithTag("create_share_card").assertCountEquals(1)
            compose.onNodeWithTag("create_share_card").performClick()
            compose.runOnIdle {
                assertTrue(requested)
                ScreenshotDetectionManager.onScreenCaptureTriggered()
                assertNull(ScreenshotDetectionManager.currentEvent.value)
            }
        } finally {
            compose.runOnIdle {
                ScreenshotDetectionManager.stopObserving()
                ScreenshotDetectionManager.setMainScreenActive(false)
            }
        }
    }

    @Test fun readyCardRendersBrandedImageAndSharesARealReadOnlyContentUri() {
        val context = compose.activity
        val bitmap = Bitmap.createBitmap(524, 860, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xfff8ece7.toInt())
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xffbc482c.toInt()
        canvas.drawCircle(275f, 346f, 175f, paint)
        paint.color = 0xff1c2922.toInt()
        paint.textSize = 39f
        canvas.drawText("A day in Jaipur", 72f, 656f, paint)
        val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_spark_brand_black)
        val source = CardImage(bitmap, logo)
        val style = CardStyle()
        var shareIntent: Intent? = null
        var exported: Bitmap? = null
        compose.setContent {
            Column(Modifier.fillMaxSize().background(SparkStyle.Ivory)) {
                CardControls(source, style, null, false,
                    {
                        val output = java.io.ByteArrayOutputStream()
                        SparkCardRenderer.write(source, style, output)
                        val bytes = output.toByteArray()
                        exported = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }, { shareIntent = LocalCards.shareIntent(context, source, style) })
            }
        }
        compose.onNodeWithText("Portrait").assertDoesNotExist()
        compose.onNodeWithText("Adjust").assertDoesNotExist()
        compose.onNodeWithTag("card_preview").assertIsDisplayed()
        compose.onNodeWithTag("card_save").performClick()
        assertEquals(1080, exported!!.width)
        assertEquals(SparkCardRenderer.height(bitmap, style.layout), exported!!.height)
        compose.onNodeWithTag("card_share").performClick()
        compose.runOnIdle {
            val intent = requireNotNull(shareIntent)
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("image/png",intent.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,intent.flags)
            val uri = requireNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java))
            assertEquals("content",uri.scheme)
            val decoded = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }!!
            assertTrue(decoded.sameAs(exported!!))
            val logoPixels = (440..500).any { x -> (decoded.height-90..decoded.height-40).any { y ->
                val pixel = decoded.getPixel(x,y)
                android.graphics.Color.red(pixel) > android.graphics.Color.green(pixel) + 65
            } }
            assertTrue("Spark emblem should be rendered", logoPixels)
            decoded.recycle()
            exported!!.recycle()
        }

        draw("share-card")
    }

    @Test fun projectListShowsRealSelectedProjectAndSearchResults() {
        var query by mutableStateOf("")
        var opened by mutableStateOf("")
        val projects = listOf("Field notes","Design system","Travel journal","Weekend planner","Garden log")
            .mapIndexed { index, name -> ProjectEntity("item$index", "local_user", name, syncState = "synced") }
        compose.setContent {
            Box(Modifier.fillMaxSize().background(SparkStyle.Ivory)) {
                SparkProjectsHomeScreen(projects, emptyList(), emptyList(),false, SparkProjectSortOrder.RECENTLY_UPDATED,
                    true, query, projects.filter { it.name.contains(query, true) },false,
                    bottomNavClearanceDp = 64.dp, onOpenSidebar = {}, onCreateProjectClick = {},onOpenProject = { opened = it.id },
                    onEditProject = {},onTogglePinToHome = {},onToggleArchive = {},onDeleteProject = {},
                    onToggleSearch = {},onCloseSearch = {},onSearchQueryChange = { query = it },
                    onSelectArchivedFilter = {},onSelectSortOrder = {})
                SparkBottomNavigationBar(MainTab.PROJECTS,false,true,true,{},Modifier.align(Alignment.BottomCenter))
            }
        }
        compose.onNodeWithTag("project_row_item0").assertExists()
        draw("projects")
        compose.onNodeWithTag("projects_search_input").performTextInput("Garden")
        compose.onNodeWithTag("project_row_item0").assertDoesNotExist()
        compose.onNodeWithTag("project_row_item4").performClick()
        compose.runOnIdle { assertEquals("item4",opened) }
    }
}
