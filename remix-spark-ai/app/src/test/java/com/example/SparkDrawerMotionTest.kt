package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.ui.screens.main.*
import com.example.ui.theme.SparkTheme
import com.example.util.UiPrefs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w360dp-h760dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SparkDrawerMotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun changingOffsetMovesDrawerWithoutInvalidatingHostOrLosingDraft() {
        val motion = SparkDrawerMotion(true)
        val controls = AtomicInteger()
        val hosts = AtomicInteger()
        val observed = java.util.concurrent.atomic.AtomicReference(-1f)
        compose.runOnIdle {
            UiPrefs.init(compose.activity)
            UiPrefs.setReduceMotion(compose.activity,true)
        }
        compose.setContent { SparkTheme {
                Control(motion, controls, observed)
                Surface(motion, hosts)
            } }
        compose.onNodeWithTag("chat_sidebar_drawer").assertIsDisplayed()
        compose.onNodeWithText("Draft 42").assertExists()
        fun edge() = compose.onNodeWithTag("chat_sidebar_drawer").fetchSemanticsNode().boundsInRoot.right
        val full = edge()
        val before = compose.runOnIdle { controls.get() to hosts.get() }
        for (step in 1..16) {
            val value = 1f - step / 32f
            compose.runOnIdle { runBlocking { motion.slide.snapTo(value) } }
            compose.waitForIdle()
            assertEquals(value,observed.get(),0.001f)
        }
        val half = edge()
        assertTrue("Drawer did not translate",half < full * 0.7f && half > full * 0.3f)
        compose.runOnIdle {
            val controlChanges = controls.get()-before.first
            val hostChanges = hosts.get()-before.second
            println("SPARK_DRAWER samples=16 eagerCompositions=$controlChanges deferredCompositions=$hostChanges fullPx=$full halfPx=$half")
            assertTrue(controlChanges >= 16)
            assertEquals(0,hostChanges)
            System.getProperty("studio.screenshots")?.let { folder ->
                val root = compose.activity.window.decorView
                val image = Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                try {
                    root.draw(Canvas(image))
                    File(folder,"drawer-half.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                } finally { image.recycle() }
            }
            runBlocking { motion.slide.snapTo(1f) }
        }
        assertEquals(full,edge(),1f)
        compose.onNodeWithText("Draft 42").assertExists()
    }

    // These are separate restartable composables. Local functions would share
    // their caller's scope, allowing an eager read to invalidate both counters.
    @Composable private fun Control(
        motion: SparkDrawerMotion,
        controls: AtomicInteger,
        observed: java.util.concurrent.atomic.AtomicReference<Float>
    ) {
        val p = motion.fraction()
        SideEffect { observed.set(p); controls.incrementAndGet() }
    }

    @Composable private fun Surface(motion: SparkDrawerMotion, hosts: AtomicInteger) {
        SideEffect { hosts.incrementAndGet() }
        Box {
            ChatTab("Guest","Draft 42",{},{},drawerProgress = motion.fraction)
            ChatSidebarDrawer(isOpen=true, sessions=emptyList(),currentSessionId=null,
                pinnedSessionIds=emptySet(),pendingUndoSession=null,isGuest=true,
                onClose={},motion=motion)
        }
    }
}
