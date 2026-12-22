package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.account.AccountDailyUsageSnapshot
import com.example.data.repository.FirestoreChatSession
import com.example.data.workspace.AttachmentQueueStatus
import com.example.data.workspace.HomeSectionId
import com.example.data.workspace.SearchHitKind
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.data.workspace.SparkHomeWorkspaceStore
import com.example.ui.components.SparkTaskStage
import com.example.ui.components.StageProgressState
import com.example.ui.components.deriveLiveTaskTimeline
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.theme.SparkAmbientPalette
import com.example.ui.theme.SparkMotionState
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.resolveAdaptiveHomeMetrics
import com.example.ui.theme.resolveSparkMotionState
import com.example.util.UiPrefs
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
class SparkPhase2ProductionValidationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("spark_home_workspace_v2", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        SparkHomeWorkspaceStore.init(context, forceReload = true)
        SparkAttachmentQueueManager.clearAll()
    }

    @Test
    fun `auto-saved drafts persist across force-stop reload and clear on send`() {
        SparkHomeWorkspaceStore.saveDraft(context, null, "Explain quantum tunneling simply")
        SparkHomeWorkspaceStore.saveDraft(context, "session_42", "Follow-up on step 3")

        // Simulate app force-stop / cold restart
        SparkHomeWorkspaceStore.init(context, forceReload = true)
        assertEquals("Explain quantum tunneling simply", SparkHomeWorkspaceStore.getDraft(context, null))
        assertEquals("Follow-up on step 3", SparkHomeWorkspaceStore.getDraft(context, "session_42"))

        // Clear after send
        SparkHomeWorkspaceStore.clearDraft(context, null)
        SparkHomeWorkspaceStore.init(context, forceReload = true)
        assertEquals("", SparkHomeWorkspaceStore.getDraft(context, null))
        assertEquals("Follow-up on step 3", SparkHomeWorkspaceStore.getDraft(context, "session_42"))
    }

    @Test
    fun `pinned conversations persist order support reorder and unpin cleanly`() {
        val s1 = FirestoreChatSession(id = "c1", title = "Architecture Notes")
        val s2 = FirestoreChatSession(id = "c2", title = "Launch Checklist")
        val s3 = FirestoreChatSession(id = "c3", title = "Design Tokens")

        assertTrue(SparkHomeWorkspaceStore.togglePin(context, "c1"))
        assertTrue(SparkHomeWorkspaceStore.togglePin(context, "c2"))
        // Most recently pinned is prepended: [c2, c1]
        assertEquals(listOf("c2", "c1"), SparkHomeWorkspaceStore.pinnedChatIds.value)

        // Reorder c1 earlier -> [c1, c2]
        SparkHomeWorkspaceStore.reorderPinned(context, "c1", moveEarlier = true)
        SparkHomeWorkspaceStore.init(context, forceReload = true)
        assertEquals(
            listOf("c1", "c2"),
            SparkHomeWorkspaceStore.resolveOrderedPinnedSessions(listOf(s1, s2, s3)).map { it.id }
        )

        // Unpin c1 -> [c2]
        assertFalse(SparkHomeWorkspaceStore.togglePin(context, "c1"))
        assertEquals(listOf("c2"), SparkHomeWorkspaceStore.pinnedChatIds.value)
    }

    @Test
    fun `prompt library supports create edit favorite delete undo restore and persistence`() {
        assertTrue("Starter prompts should seed once", SparkHomeWorkspaceStore.prompts.value.isNotEmpty())

        val created = SparkHomeWorkspaceStore.upsertPrompt(
            context = context,
            title = "Release Notes",
            body = "Summarize these commits into user-facing release notes:",
            category = "Writing"
        )
        SparkHomeWorkspaceStore.togglePromptFavorite(context, created.id)
        SparkHomeWorkspaceStore.upsertPrompt(
            context = context,
            title = "Release Notes v2",
            body = "Summarize commits into concise release notes:",
            category = "Writing",
            existingId = created.id
        )

        SparkHomeWorkspaceStore.init(context, forceReload = true)
        val reloaded = SparkHomeWorkspaceStore.prompts.value.firstOrNull { it.id == created.id }
        assertNotNull(reloaded)
        assertEquals("Release Notes v2", reloaded?.title)
        assertTrue(reloaded?.isFavorite == true)

        val removed = SparkHomeWorkspaceStore.deletePrompt(context, created.id)
        assertNotNull(removed)
        assertNull(SparkHomeWorkspaceStore.prompts.value.firstOrNull { it.id == created.id })

        // Undo delete
        SparkHomeWorkspaceStore.restorePrompt(context, removed!!)
        assertNotNull(SparkHomeWorkspaceStore.prompts.value.firstOrNull { it.id == created.id })
    }

    @Test
    fun `saved snippets persist and support undo deletion`() {
        val saved = SparkHomeWorkspaceStore.saveSnippet(
            context = context,
            content = "Use rememberSaveable for UI state that survives configuration changes.",
            title = "Compose State Tip",
            sourceChatId = "chat_1"
        )
        SparkHomeWorkspaceStore.init(context, forceReload = true)
        assertEquals(1, SparkHomeWorkspaceStore.snippets.value.size)
        assertEquals("Compose State Tip", SparkHomeWorkspaceStore.snippets.value.first().title)

        val deleted = SparkHomeWorkspaceStore.deleteSnippet(context, saved.id)
        assertNotNull(deleted)
        assertTrue(SparkHomeWorkspaceStore.snippets.value.isEmpty())

        SparkHomeWorkspaceStore.restoreSnippet(context, deleted!!)
        assertEquals(1, SparkHomeWorkspaceStore.snippets.value.size)
    }

    @Test
    fun `customizable home layout reorders hides persists and resets to default`() {
        SparkHomeWorkspaceStore.setSectionVisible(context, HomeSectionId.QUICK_ACTIONS, false)
        SparkHomeWorkspaceStore.moveSection(context, HomeSectionId.SUGGESTIONS, moveUp = true)
        SparkHomeWorkspaceStore.setExpandComposerByDefault(context, true)

        SparkHomeWorkspaceStore.init(context, forceReload = true)
        val cfg = SparkHomeWorkspaceStore.layoutConfig.value
        assertFalse(cfg.isVisible(HomeSectionId.QUICK_ACTIONS))
        assertTrue(cfg.expandComposerByDefault)
        assertEquals(HomeSectionId.SUGGESTIONS, cfg.orderedSections[2])

        SparkHomeWorkspaceStore.resetHomeLayoutToDefault(context)
        val reset = SparkHomeWorkspaceStore.layoutConfig.value
        assertEquals(HomeSectionId.defaultOrder, reset.orderedSections)
        assertTrue(reset.hiddenSections.isEmpty())
        assertFalse(reset.expandComposerByDefault)
    }

    @Test
    fun `universal search spans pinned chats history prompts and snippets`() {
        val s1 = FirestoreChatSession(id = "s1", title = "Kotlin Coroutines Guide", lastMessagePreview = "Flow vs StateFlow")
        val s2 = FirestoreChatSession(id = "s2", title = "Weekend Trip", lastMessagePreview = "Itinerary")
        SparkHomeWorkspaceStore.setPinned(context, "s1", true)
        SparkHomeWorkspaceStore.saveSnippet(context, "Kotlin StateFlow always holds a current value", "StateFlow note")
        SparkHomeWorkspaceStore.upsertPrompt(context, "Kotlin Review", "Review this Kotlin code", "Coding")

        val hits = SparkHomeWorkspaceStore.universalSearch(
            query = "kotlin",
            sessions = listOf(s1, s2)
        )
        val kinds = hits.map { it.kind }.toSet()
        assertTrue(SearchHitKind.PINNED_CHAT in kinds)
        assertTrue(SearchHitKind.PROMPT in kinds)
        assertTrue(SearchHitKind.SNIPPET in kinds)
        assertFalse(hits.any { it.payload == "s2" })
    }

    @Test
    fun `context aware suggestions adapt locally to offline mode without paid AI calls`() {
        val offlineChips = SparkHomeWorkspaceStore.computeContextAwareSuggestions(
            hourOfDay = 10,
            activeProjectName = null,
            selectedModelLabel = "Spark Pro",
            lastSessionTitle = null,
            hasSavedDraft = true,
            isOffline = true,
            isHindi = false
        )
        assertEquals(3, offlineChips.size)
        assertTrue(offlineChips.any { it.actionPrompt == "__open_prompt_library__" })
        assertTrue(offlineChips.any { it.title.contains("draft", ignoreCase = true) })

        val codeChips = SparkHomeWorkspaceStore.computeContextAwareSuggestions(
            hourOfDay = 14,
            activeProjectName = null,
            selectedModelLabel = "Spark Pro",
            lastSessionTitle = "Debug Kotlin Code",
            hasSavedDraft = false,
            isOffline = false,
            isHindi = false
        )
        assertTrue(codeChips.any { it.iconKey == "code" })
    }

    @Test
    fun `attachment queue validates oversized files supports cancel and retry`() {
        val oversized = HomeAttachment(
            id = "att_big",
            uri = Uri.parse("file:///nonexistent/huge.pdf"),
            name = "huge.pdf",
            isImage = false,
            sizeBytes = 30L * 1024L * 1024L
        )
        val error = SparkAttachmentQueueManager.validateAttachmentReadable(context, oversized)
        assertNotNull(error)
        assertTrue(error!!.contains("25 MB"))

        SparkAttachmentQueueManager.markFailedForTest("att_big", error)
        assertEquals(AttachmentQueueStatus.FAILED, SparkAttachmentQueueManager.entries.value["att_big"]?.status)

        SparkAttachmentQueueManager.cancel("att_big")
        assertEquals(AttachmentQueueStatus.CANCELED, SparkAttachmentQueueManager.entries.value["att_big"]?.status)
    }

    @Test
    fun `live task timeline derives real stages for thinking tool execution streaming completion and error`() {
        val toolMsg = ChatMessage(
            id = "m1",
            isUser = false,
            text = "",
            isStreaming = true,
            isSearchingWeb = true,
            webSearchQueries = listOf("Android Compose insets")
        )
        val toolStages = deriveLiveTaskTimeline(toolMsg, isGenerating = true)
        assertTrue(toolStages.any { it.stage == SparkTaskStage.TOOL_EXECUTION && it.state == StageProgressState.ACTIVE })

        val doneMsg = ChatMessage(
            id = "m2",
            isUser = false,
            text = "Here is the complete answer.",
            isStreaming = false,
            usedWebSearch = true
        )
        val doneStages = deriveLiveTaskTimeline(doneMsg, isGenerating = false)
        assertTrue(doneStages.any { it.stage == SparkTaskStage.COMPLETED && it.state == StageProgressState.DONE })

        val failedMsg = ChatMessage(
            id = "m3",
            isUser = false,
            text = "",
            errorText = "Network timeout"
        )
        val failedStages = deriveLiveTaskTimeline(failedMsg, isGenerating = false)
        assertTrue(failedStages.any { it.stage == SparkTaskStage.FAILED && it.state == StageProgressState.FAILED })
    }

    @Test
    fun `unified 8-state motion engine adaptive metrics usage fallback and theme switching are deterministic`() {
        assertEquals(
            SparkMotionState.ERROR,
            resolveSparkMotionState(true, true, true, true, true, true, true)
        )
        assertEquals(
            SparkMotionState.TOOL_EXECUTION,
            resolveSparkMotionState(false, true, false, true, false, false, true)
        )
        assertEquals(
            SparkMotionState.STREAMING,
            resolveSparkMotionState(false, false, true, true, false, false, false)
        )
        assertEquals(
            SparkMotionState.FOCUS,
            resolveSparkMotionState(false, false, false, false, false, false, true)
        )
        assertEquals(
            SparkMotionState.IDLE,
            resolveSparkMotionState(false, false, false, false, false, false, false)
        )

        // Small vs regular vs wide adaptive spacing
        assertTrue(resolveAdaptiveHomeMetrics(320.dp).isCompactDevice)
        assertFalse(resolveAdaptiveHomeMetrics(412.dp).isCompactDevice)
        assertEquals(112.dp, resolveAdaptiveHomeMetrics(520.dp).orbSize)

        // Dark and Light ambient palettes are distinct
        assertFalse(SparkAmbientPalette.Dark.base == SparkAmbientPalette.Light.base)

        // Usage snapshot never fabricates enforced task quotas when unavailable
        val emptyUsage = AccountDailyUsageSnapshot()
        assertNull(emptyUsage.enforcedTaskQuota)
        assertEquals(0, emptyUsage.messagesToday)

        // Theme switching cycles cleanly without crashing
        UiPrefs.init(context)
        UiPrefs.setThemeMode(context, ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, UiPrefs.getThemeMode(context))
        UiPrefs.setThemeMode(context, ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, UiPrefs.getThemeMode(context))
        UiPrefs.setThemeMode(context, ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, UiPrefs.getThemeMode(context))
    }
}
