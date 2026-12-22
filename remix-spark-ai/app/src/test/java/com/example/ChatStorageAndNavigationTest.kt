package com.example

import android.content.Context
import com.example.data.sync.SessionHistory
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.repository.ChatRepository
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.ChatSessionManager
import com.example.ui.screens.main.ChatViewModel
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatStorageAndNavigationTest {

    private lateinit var context: Context
    private lateinit var db: SparkDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        SparkDatabase.setTestInstance(db)
        ChatSessionManager.resetForTests()
    }

    @After
    fun tearDown() {
        db.close()
        SparkDatabase.setTestInstance(null)
        ChatSessionManager.resetForTests()
    }

    private fun drainMainLooper() {
        for (i in 0 until 5) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun saveChatAndMessages_recreateViewModel_messagesAreStillThere() = runBlocking {
        val uid = "test-user-uid-123"
        val history = SessionHistory(uid) { null }
        val chatId = UUID.randomUUID().toString()
        val repo = ChatRepository(db = null, appContext = context)

        // 1. Save a chat and 3 messages to Room via ChatRepository
        val createRes = repo.createSession(
            title = "Quantum Computing Basics",
            lastMessagePreview = "Superposition and entanglement",
            messageCount = 3,
            source = "chat",
            sessionId = chatId,
            targetUserId = uid
        )
        assertTrue(createRes.isSuccess)

        val baseTime = 1_700_000_000_000L
        repo.saveMessage(
            sessionId = chatId,
            role = "user",
            text = "Message 1: What is a qubit?",
            messageId = "msg-1",
            createdAtClient = baseTime + 100L,
            status = "done",
            targetUserId = uid
        )
        repo.saveMessage(
            sessionId = chatId,
            role = "model",
            text = "Message 2: A qubit is the basic unit of quantum information.",
            messageId = "msg-2",
            createdAtClient = baseTime + 200L,
            status = "done",
            targetUserId = uid
        )
        repo.saveMessage(
            sessionId = chatId,
            role = "user",
            text = "Message 3: How does entanglement work?",
            messageId = "msg-3",
            createdAtClient = baseTime + 300L,
            status = "done",
            targetUserId = uid
        )

        // 2. Open the chat in the first ChatViewModel instance
        val savedState1 = SavedStateHandle()
        val viewModel1 = ChatViewModel(savedState1)
        viewModel1.selectSession(chatId, context, history)
        waitForHistory { viewModel1.messages.value.size == 3 }

        assertEquals(chatId, viewModel1.currentSessionId.value)
        assertEquals(3, viewModel1.messages.value.size)
        assertEquals("Message 1: What is a qubit?", viewModel1.messages.value[0].text)
        assertEquals("Message 2: A qubit is the basic unit of quantum information.", viewModel1.messages.value[1].text)
        assertEquals("Message 3: How does entanglement work?", viewModel1.messages.value[2].text)

        // 3. Recreate the ViewModel (simulating process death / activity recreation with SavedStateHandle)
        val savedState2 = SavedStateHandle(mapOf(ChatViewModel.KEY_ACTIVE_CHAT_ID to chatId))
        val viewModel2 = ChatViewModel(savedState2)
        viewModel2.selectSession(viewModel2.currentSessionId.value!!, context, history)
        waitForHistory {
            viewModel2.messages.value.size == 3 && viewModel2.currentSessionTitle.value == "Quantum Computing Basics"
        }

        assertEquals(chatId, viewModel2.currentSessionId.value)
        assertEquals("Quantum Computing Basics", viewModel2.currentSessionTitle.value)
        assertEquals(3, viewModel2.messages.value.size)
        assertEquals("msg-1", viewModel2.messages.value[0].id)
        assertEquals("msg-2", viewModel2.messages.value[1].id)
        assertEquals("msg-3", viewModel2.messages.value[2].id)
        assertEquals("Message 3: How does entanglement work?", viewModel2.messages.value[2].text)
    }

    @Test
    fun openChatByIdFromSidebar_loadsRightChatAndNeverCreatesNewOne() = runBlocking {
        val uid = "test-user-uid-456"
        val history = SessionHistory(uid) { null }
        val dao = db.chatDao()

        val chatAId = "chat-alpha-id"
        val chatBId = "chat-beta-id"

        dao.upsertChat(
            ChatEntity(
                id = chatAId,
                uid = uid,
                title = "Alpha Architecture",
                category = "coding",
                preview = "Alpha preview",
                pinned = false,
                source = "chat",
                usedWeb = false,
                createdAt = 1000L,
                updatedAt = 2000L,
                syncState = "synced",
                deleted = false,
                messageCount = 2
            )
        )
        dao.upsertChat(
            ChatEntity(
                id = chatBId,
                uid = uid,
                title = "Quick: Beta Summary",
                category = "writing",
                preview = "Beta preview",
                pinned = true,
                source = "quick",
                usedWeb = false,
                createdAt = 3000L,
                updatedAt = 4000L,
                syncState = "synced",
                deleted = false,
                messageCount = 2
            )
        )

        dao.upsertMessages(
            listOf(
                MessageEntity(
                    id = "alpha-1",
                    chatId = chatAId,
                    role = "user",
                    text = "Explain clean architecture",
                    createdAtClient = 1010L,
                    status = "done",
                    syncState = "synced"
                ),
                MessageEntity(
                    id = "alpha-2",
                    chatId = chatAId,
                    role = "model",
                    text = "Clean architecture separates concerns into layers.",
                    createdAtClient = 1020L,
                    status = "done",
                    syncState = "synced"
                ),
                MessageEntity(
                    id = "beta-1",
                    chatId = chatBId,
                    role = "user",
                    text = "Summarize this article",
                    createdAtClient = 3010L,
                    status = "done",
                    syncState = "synced"
                ),
                MessageEntity(
                    id = "beta-2",
                    chatId = chatBId,
                    role = "model",
                    text = "Here is the concise summary of the Beta article.",
                    createdAtClient = 3020L,
                    status = "done",
                    syncState = "synced"
                )
            )
        )

        val viewModel = ChatViewModel(SavedStateHandle())

        // Open Chat B from sidebar
        viewModel.selectSession(chatBId, context, history)
        waitForHistory {
            viewModel.messages.value.size == 2 && viewModel.currentSessionTitle.value == "Quick: Beta Summary"
        }

        assertEquals(chatBId, viewModel.currentSessionId.value)
        assertEquals(chatBId, ChatSessionManager.activeChatId.value)
        assertEquals("Quick: Beta Summary", viewModel.currentSessionTitle.value)
        assertEquals(2, viewModel.messages.value.size)
        assertEquals("Summarize this article", viewModel.messages.value[0].text)
        assertEquals("Here is the concise summary of the Beta article.", viewModel.messages.value[1].text)

        // Switch to Chat A from sidebar
        viewModel.selectSession(chatAId, context, history)
        waitForHistory {
            viewModel.messages.value.size == 2 && viewModel.currentSessionTitle.value == "Alpha Architecture"
        }

        assertEquals(chatAId, viewModel.currentSessionId.value)
        assertEquals(chatAId, ChatSessionManager.activeChatId.value)
        assertEquals("Alpha Architecture", viewModel.currentSessionTitle.value)
        assertEquals(2, viewModel.messages.value.size)
        assertEquals("Explain clean architecture", viewModel.messages.value[0].text)
        assertEquals("Clean architecture separates concerns into layers.", viewModel.messages.value[1].text)

        // Verify no extra chats were created in Room when opening old chats
        val allChats = dao.getAllChatsForUserOnce(uid)
        assertEquals(2, allChats.size)
        // Also verify Spark Everywhere ("quick") chat is present in Room
        val quickChat = allChats.find { it.id == chatBId }
        assertNotNull(quickChat)
        assertEquals("quick", quickChat?.source)
    }

    @Test
    fun switchingSessions_hidesUnrelatedMessagesAndCancelsPendingMetadataOnReset() = runBlocking {
        val model = ChatViewModel(SavedStateHandle())
        val source = ChatMessage(isUser = false, text = "Linked discussion")
        val linkedId = model.continueInNewChat(source, context = null)
        val otherId = "another-session"
        db.chatDao().upsertChat(ChatEntity(id = otherId, uid = "local_user", title = "Old title"))

        model.selectSession(otherId, context)
        assertTrue(model.messages.value.isEmpty())
        assertNull(model.linkedConversationContext.value)
        model.selectSession(linkedId, context)
        assertEquals(source.text, model.messages.value.single().text)
        assertEquals(source.text, model.linkedConversationContext.value)

        model.selectSession(otherId, context)
        model.resetChat()
        drainMainLooper()
        assertNull(model.currentSessionId.value)
        assertEquals("New Chat", model.currentSessionTitle.value)
        assertTrue(model.messages.value.isEmpty())
        assertFalse(model.isLoadingSession.value)
    }

    @Test
    fun roomObserver_decodesMetadataAndDeliversChangesAfterSelection() = runBlocking {
        val dao = db.chatDao()
        val model = ChatViewModel(SavedStateHandle())
        val row = MessageEntity(
            id = "history-item",
            chatId = "history",
            role = "user",
            text = "Original",
            webSearchQueriesJson = """["one", "", "two"]""",
            usedMemoryIdsJson = """["memory-id"]""",
            attachmentsMeta = """[{"uri":"content://example/note","name":"Note"}]"""
        )
        dao.upsertChat(ChatEntity(id = row.chatId, uid = "local_user", title = "History"))
        dao.upsertMessage(row)
        model.selectSession(row.chatId, context)
        waitForHistory { model.messages.value.singleOrNull()?.text == "Original" }
        val loaded = model.messages.value.single()
        assertEquals(listOf("one", "two"), loaded.webSearchQueries)
        assertEquals(listOf("memory-id"), loaded.usedMemoryIds)
        assertEquals("Note", loaded.attachments.single().name)

        dao.upsertMessage(row.copy(text = "Updated", webSearchQueriesJson = "malformed"))
        waitForHistory { model.messages.value.singleOrNull()?.text == "Updated" }
        assertTrue(model.messages.value.single().webSearchQueries.isEmpty())
        model.resetChat()
    }

    private fun waitForHistory(ready: () -> Boolean) {
        val start = System.nanoTime()
        while (!ready() && System.nanoTime() - start < 3_000_000_000L) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("Timed out waiting for Room history", ready())
    }

    @Test
    fun processDeathRecovery_marksStreamingAiMessageAsInterrupted() = runBlocking {
        val uid = "test-user-uid-789"
        val chatId = "chat-interrupted-test"
        val dao = db.chatDao()

        dao.upsertChat(
            ChatEntity(
                id = chatId,
                uid = uid,
                title = "Streaming Test",
                category = "general",
                preview = "Partial...",
                pinned = false,
                source = "chat",
                usedWeb = false,
                createdAt = 1000L,
                updatedAt = 2000L,
                syncState = "pending",
                deleted = false
            )
        )
        dao.upsertMessage(
            MessageEntity(
                id = "ai-streaming-msg",
                chatId = chatId,
                role = "model",
                text = "Partial text before process death",
                createdAtClient = 1500L,
                status = "streaming",
                syncState = "local_streaming"
            )
        )

        val updatedCount = dao.markUnfinishedAiMessagesInterrupted(uid)
        assertEquals(1, updatedCount)

        val recovered = dao.getMessageById("ai-streaming-msg")
        assertNotNull(recovered)
        assertEquals("interrupted", recovered?.status)
        assertEquals("Partial text before process death", recovered?.text)
    }
}
