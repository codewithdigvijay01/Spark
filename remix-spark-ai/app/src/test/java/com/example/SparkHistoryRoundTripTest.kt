package com.example

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.base.FirestoreEmulatorTestBase
import com.example.data.local.SparkDatabase
import com.example.data.sync.SessionHistory
import com.example.data.sync.SessionCatalog
import com.example.data.sync.HistoryPageState
import com.example.data.local.MessageEntity
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.data.sync.SyncEngine
import com.example.ui.screens.main.ChatViewModel
import com.google.firebase.Timestamp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Test

/** Real emulator, ViewModel and Room. The test never contacts the registered Firebase project. */
class SparkHistoryRoundTripTest : FirestoreEmulatorTestBase() {
    @Test fun evictionDoesNotDestroyHistoryAndTrueDeletionStaysOwnerScoped() = runBlocking {
        withTimeout(60_000) {
            val app = ApplicationProvider.getApplicationContext<Context>()
            val uid = signInTestUser("catalog-${System.nanoTime()}@spark.test")
            val sessions = firestore.collection("users").document(uid).collection("sessions")
            fun metadata(i: Int) = mapOf(
                "userId" to uid, "title" to "Session $i", "lastMessagePreview" to "Conversation $i",
                "messageCount" to 1, "createdAt" to Timestamp(1700000000L + i,0),
                "updatedAt" to Timestamp(1700000000L + i,0)
            )
            val seed = firestore.batch()
            for (i in 1..53) seed.set(sessions.document("chat-$i"),metadata(i))
            seed.commit().await()
            val db = Room.inMemoryDatabaseBuilder(app, SparkDatabase::class.java).build()
            val dao = db.chatDao()
            val state = MutableStateFlow(HistoryPageState())
            val catalog = SessionCatalog(uid,firestore,db,{ auth.currentUser?.uid == uid }, { state.value = it })
            try {
                catalog.start()
                dao.observeChatCount(uid).first { it == 50 }
                state.first { it.more }
                assertNull(dao.getChatById("chat-1"))
                val old = MessageEntity("first-visible","chat-4",uid,"user","Keep me",syncState="synced")
                dao.upsertMessage(old)
                sessions.document("chat-54").set(metadata(54)).await()
                dao.observeChatCount(uid).first { it == 51 }
                // Wait for the preceding snapshot and the new boundary before reading the older page.
                withContext(Dispatchers.Main) { catalog.more() }
                state.first { !it.more && !it.loading }
                dao.observeChatCount(uid).first { it == 54 }
                assertEquals("Session 1",dao.getChatById("chat-1")?.title)
                assertEquals(old,dao.getMessageById(old.id))
                val deleted = old.copy(id="removed",chatId="chat-53")
                val pending = old.copy(id="uploading",chatId="chat-52",syncState="pending")
                dao.upsertMessage(deleted)
                dao.upsertMessage(pending)
                sessions.document("chat-52").delete().await()
                sessions.document("chat-53").delete().await()
                dao.observeChatsForUser(uid).first { rows -> rows.none { it.id == "chat-53" } }
                assertNull(dao.getMessageById("removed"))
                assertEquals(pending,dao.getMessageById("uploading"))
                assertEquals(old,dao.getMessageById(old.id))
            } finally {
                catalog.close()
                db.close()
            }
        }
    }

    @Test fun openTwoPagesReturnToCachedChatAndRetryAfterOfflineMiss() = runBlocking {
        withTimeout(75_000) {
            val app = ApplicationProvider.getApplicationContext<Context>()
            val id = "history-${System.nanoTime()}"
            val uid = signInTestUser("$id@spark.test")
            val source = SyncEngine.historySource(app, auth) { firestore }
            val messages = firestore.collection("users").document(uid).collection("sessions")
                .document(id).collection("messages")
            val batch = firestore.batch()
            repeat(103) { index ->
                batch.set(messages.document("row-$index"), mapOf(
                    "userId" to uid, "sessionId" to id, "role" to if (index % 2 == 0) "user" else "model",
                    "text" to "संदेश $index", "usedWebSearch" to false,
                    "createdAtClient" to (1700000000000L + index * 1000),
                    "createdAt" to Timestamp(1700000000L + index, 0)
                ))
            }
            batch.commit().await()
            val db = Room.inMemoryDatabaseBuilder(app, SparkDatabase::class.java).build()
            SparkDatabase.setTestInstance(db)
            val vm = withContext(Dispatchers.Main) { ChatViewModel() }
            try {
                withContext(Dispatchers.Main) {
                    vm.selectSession(id, app, source)
                    assertTrue(vm.isLoadingSession.value)
                    assertTrue(vm.messages.value.isEmpty())
                }
                vm.isLoadingSession.first { !it }
                assertNull(vm.sessionIssue.value)
                assertTrue(vm.messages.value.isNotEmpty())
                val all = vm.messages.first { it.size == 103 }
                assertEquals("संदेश 0", all.first().text)
                assertEquals("संदेश 102", all.last().text)
                assertTrue(db.chatDao().hasOwnedMessages(id,uid))
                assertFalse(db.chatDao().hasOwnedMessages(id,"unrelated"))
                val row = requireNotNull(db.chatDao().getMessageById("row-11"))
                db.chatDao().upsertMessage(row.copy(text = "Pending edit", syncState = "pending"))
                assertNull(source.refresh(id))
                assertEquals("Pending edit",db.chatDao().getMessageById("row-11")?.text)
                withContext(Dispatchers.Main) {
                    vm.scrollAnchors.save(id, 12, 16)
                    vm.resetChat()
                    assertTrue(vm.messages.value.isEmpty())
                    assertNull(vm.currentSessionId.value)
                    vm.selectSession(id, app, source)
                    assertFalse(vm.isLoadingSession.value)
                    assertEquals(103,vm.messages.value.size)
                    assertEquals(12 to 16, vm.scrollAnchors.read(id))
                }
                firestore.disableNetwork().await()
                withContext(Dispatchers.Main) {
                    vm.selectSession("missing", app, source)
                    assertTrue(vm.isLoadingSession.value)
                }
                vm.isLoadingSession.first { !it }
                assertTrue(vm.messages.value.isEmpty())
                assertNotNull(vm.sessionIssue.value)
                firestore.enableNetwork().await()
                withContext(Dispatchers.Main) { vm.selectSession("missing", app, source) }
                vm.isLoadingSession.first { !it }
                assertNull(vm.sessionIssue.value)
                val entered = CompletableDeferred<Unit>()
                val delayed = SessionHistory(uid) { entered.complete(Unit); awaitCancellation() }
                withContext(Dispatchers.Main) { vm.selectSession("slow", app, delayed) }
                entered.await()
                withContext(Dispatchers.Main) {
                    vm.selectSession(id, app, source)
                    assertFalse(vm.isLoadingSession.value)
                    assertEquals(id,vm.currentSessionId.value)
                    assertEquals(103,vm.messages.value.size)
                }
                auth.signOut()
                assertNotNull(source.refresh(id))
            } finally {
                firestore.enableNetwork().await()
                withContext(Dispatchers.Main) {
                    vm.resetChat()
                    vm.viewModelScope.cancel()
                }
                SparkDatabase.setTestInstance(null)
                db.close()
            }
        }
    }
}
