package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.main.ComposerSizeState
import com.example.ui.screens.main.MainTab
import com.example.ui.screens.main.NavAmbientState
import com.example.ui.screens.main.SparkNavScrollController
import com.example.ui.screens.main.buildTabTalkBackDescription
import com.example.util.AppStartPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkHomeNavigationUpgradeTest {

    @Test
    fun `four-tab navigation has Chat Projects Spark Code Artifacts and no Explore`() {
        val entries = MainTab.entries
        assertEquals(
            listOf(MainTab.CHAT, MainTab.PROJECTS, MainTab.CODE, MainTab.HUB),
            entries
        )
        assertEquals(listOf("Chat", "Projects", "Spark Code", "Spark Hub"), entries.map { it.label })
        assertFalse(entries.any { it.name.equals("EXPLORE", ignoreCase = true) })
    }

    @Test
    fun `talkback announcements match four-tab indices and selected states`() {
        assertEquals(
            "Chat, tab 1 of 4, selected",
            buildTabTalkBackDescription(MainTab.CHAT, isSelected = true)
        )
        assertEquals(
            "Projects, tab 2 of 4",
            buildTabTalkBackDescription(MainTab.PROJECTS, isSelected = false)
        )
        assertEquals(
            "Spark Code, tab 3 of 4, selected",
            buildTabTalkBackDescription(MainTab.CODE, isSelected = true)
        )
        assertEquals(
            "Spark Hub, tab 4 of 4",
            buildTabTalkBackDescription(MainTab.HUB, isSelected = false)
        )
    }

    @Test
    fun `nav scroll controller hides on downward scroll restores on upward scroll and locks visible while AI thinks`() {
        val controller = SparkNavScrollController()
        assertFalse(controller.isHiddenByScroll)

        // Downward scroll while idle hides the floating navigation smoothly
        controller.onScrollDirection(isScrollingDown = true, isAiThinking = false)
        assertTrue(controller.isHiddenByScroll)
        assertTrue(controller.lastScrollInteractionMs > 0L)

        // Upward scroll restores immediately
        controller.onScrollDirection(isScrollingDown = false, isAiThinking = false)
        assertFalse(controller.isHiddenByScroll)

        // Downward scroll during AI thinking or tool execution MUST keep navigation visible
        controller.onScrollDirection(isScrollingDown = true, isAiThinking = true)
        assertFalse(controller.isHiddenByScroll)

        // Hide again while idle, then verify restore() brings it back cleanly
        controller.onScrollDirection(isScrollingDown = true, isAiThinking = false)
        assertTrue(controller.isHiddenByScroll)
        controller.restore()
        assertFalse(controller.isHiddenByScroll)
    }

    @Test
    fun `app start preferences resolve new four tabs and safely migrate legacy tabs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("spark_app_start_prefs", Context.MODE_PRIVATE)

        prefs.edit().putString("start_screen", "projects").commit()
        assertEquals(MainTab.PROJECTS, AppStartPreferences.resolveNormalStartTab(context))

        prefs.edit().putString("start_screen", "code").commit()
        assertEquals(MainTab.CODE, AppStartPreferences.resolveNormalStartTab(context))

        prefs.edit().putString("start_screen", "artifacts").commit()
        assertEquals(MainTab.HUB, AppStartPreferences.resolveNormalStartTab(context))

        // Legacy preferences (research, settings, account, explore) safely fall back to Chat
        prefs.edit().putString("start_screen", "research").commit()
        assertEquals(MainTab.CHAT, AppStartPreferences.resolveNormalStartTab(context))

        prefs.edit().putString("start_screen", "settings").commit()
        assertEquals(MainTab.CHAT, AppStartPreferences.resolveNormalStartTab(context))

        prefs.edit().putString("start_screen", "explore").commit()
        assertEquals(MainTab.CHAT, AppStartPreferences.resolveNormalStartTab(context))
    }

    @Test
    fun `ambient nav states and adaptive composer size states cover full lifecycle`() {
        assertEquals(
            setOf(
                NavAmbientState.IDLE,
                NavAmbientState.THINKING,
                NavAmbientState.TOOL_EXECUTION,
                NavAmbientState.COMPLETED,
                NavAmbientState.ERROR
            ),
            NavAmbientState.entries.toSet()
        )
        assertEquals(
            listOf(
                ComposerSizeState.MINI,
                ComposerSizeState.COMPACT,
                ComposerSizeState.EXPANDED,
                ComposerSizeState.FULL
            ),
            ComposerSizeState.entries
        )
    }
}
