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
import androidx.compose.ui.Alignment
import com.example.ui.navigation.*
import com.example.data.navigation.SparkPlace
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
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SparkCp3Test {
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

    private fun dock() = compose.onAllNodesWithTag("spark_input_dock", useUnmergedTree = true)
        .fetchSemanticsNodes().last().boundsInRoot

    private fun compareTabs(width: Int, scale: Float) {
        openShell(scale)
        fun tap(tag: String) { compose.onNodeWithTag(tag).performClick() }
        val expected = dock()
        fun check(route: String) {
            compose.waitForIdle()
            draw("cp3-$width-$route")
            val actual = dock()
            println("SPARK_DOCK $width $route $actual")
            assertEquals("Input bounds at $route", expected, actual)
        }
        check("chat")
        tap("spark_nav_item_projects")
        check("projects")
        compose.onNodeWithTag("projects_search_input").performTextInput("खाता")
        tap("spark_nav_item_code")
        check("code")
        compose.onNodeWithTag("studio_input").performTextInput("New app")
        tap("spark_nav_item_hub")
        check("hub")
        compose.onNodeWithTag("hub_search").performTextInput("schedule")
        tap("hub_settings")
        check("settings")
        compose.onNodeWithTag("search_settings_input").performTextInput("voice")
        tap("settings_back_button")
        compose.onNodeWithTag("hub_search").assertTextContains("schedule", substring = true)
        tap("spark_nav_item_projects")
        compose.onNodeWithTag("projects_search_input").assertTextContains("खाता", substring = true)
        tap("projects_create_button")
        compose.onNodeWithTag("project_form_name_input").assertIsDisplayed()
        draw("cp3-$width-create")
        tap("project_form_back")
        tap("spark_nav_item_code")
        compose.onNodeWithTag("studio_input").assertTextContains("New app", substring = true)
    }

    @Test fun sameDockAcrossFiveScreens() = compareTabs(360, 1f)

    @Test @Config(qualifiers = "w320dp-h690dp-xhdpi")
    fun smallPhoneWithLargerText() = compareTabs(320, 1.25f)

    @Test fun pinDragReordersAndOnlyReplacesTheTargetWhenFull() {
        val items = com.example.data.navigation.SparkPlace.entries
        val full = items.take(5)
        assertEquals(listOf(items[0],items[2],items[1]), com.example.ui.navigation.dropTab(items.take(2), items[2], 0))
        assertEquals(full.toMutableList().apply { this[2] = items[6] }, com.example.ui.navigation.dropTab(full, items[6], 2))
        assertEquals(full.reversed().take(1) + items.take(4), com.example.ui.navigation.dropTab(full, items[4], 0))
    }

    @Test fun dragFromHubToRailThenReorderToolsInPlace() {
        var pins by mutableStateOf(listOf(SparkPlace.CHAT))
        val drag = HubDrag("test-drag")
        compose.setContent {
            SparkTheme {
                CompositionLocalProvider(LocalHubDrag provides drag) {
                    Box(Modifier.fillMaxSize()) {
                        SparkHubScreen({}, {}, {}, { pins = it }, pins,
                            bottomNavClearanceDp = SparkBottomNavMetrics.BarContentHeight, reduceMotion = true)
                        SparkBottomNavigationBar(MainTab.HUB, false, true, true, {}, Modifier.align(Alignment.BottomCenter), pins)
                        HubDragPreview(drag)
                    }
                }
            }
        }
        fun centerOf(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center
        val tile = compose.onNodeWithTag("hub_code")
        tile.performTouchInput { longClick() }
        compose.onNodeWithText("Arrange tools").assertIsDisplayed()
        val target = centerOf("spark_nav_item_chat") - centerOf("hub_code")
        tile.performTouchInput { swipe(center, center + target, 490) }
        compose.runOnIdle { assertEquals(listOf(SparkPlace.CHAT, SparkPlace.CODE), pins) }
        val before = centerOf("hub_chat")
        val up = before - centerOf("hub_code")
        tile.performTouchInput { swipe(center, center + up, 340) }
        compose.waitForIdle()
        assertEquals(before, centerOf("hub_code"))
        compose.onNodeWithContentDescription("Done arranging").performClick()
        compose.onNodeWithText("Arrange tools").assertDoesNotExist()
    }
}
