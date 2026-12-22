package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun createSession_saveMessages_andObserveSessions_authenticatedOwner_succeeds() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val repository = ChatRepository(firestore)
        val sessionId = "session_quantum_${UUID.randomUUID()}"

        val createResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createSession(
                title = "Quantum Physics Overview",
                lastMessagePreview = "Explain quantum entanglement",
                messageCount = 1,
                selectedToolId = "deep_research",
                selectedToolLabel = "Deep Research",
                sessionId = sessionId,
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected session creation to succeed: ${createResult.exceptionOrNull()}", createResult.isSuccess)

        val saveUserMsg = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveMessage(
                sessionId = sessionId,
                role = "user",
                text = "Explain quantum entanglement",
                usedWebSearch = false,
                messageId = "msg_1",
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected user message save to succeed", saveUserMsg.isSuccess)

        val saveAiMsg = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveMessage(
                sessionId = sessionId,
                role = "model",
                text = "Quantum entanglement is a phenomenon where particles remain connected...",
                usedWebSearch = true,
                webSearchQueries = listOf("quantum entanglement simple explanation"),
                messageId = "msg_2",
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected AI message save to succeed", saveAiMsg.isSuccess)

        val updateResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateSessionSummary(
                sessionId = sessionId,
                title = "Quantum Physics Overview",
                lastMessagePreview = "Quantum entanglement is a phenomenon where particles remain connected...",
                messageCount = 2,
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected session update to succeed", updateResult.isSuccess)

        val sessions = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeChatSessions(aliceUid).first { list ->
                list.any { it.id == sessionId && it.messageCount == 2 }
            }
        }
        val quantumSession = sessions.find { it.id == sessionId }
        assertNotNull(quantumSession)
        assertEquals("Quantum Physics Overview", quantumSession?.title)
        assertEquals(2, quantumSession?.messageCount)

        val loadedMessages = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getSessionMessages(sessionId, aliceUid)
        }
        assertTrue(loadedMessages.isSuccess)
        val msgList = loadedMessages.getOrThrow()
        assertEquals(2, msgList.size)
        assertEquals("user", msgList[0].role)
        assertEquals("model", msgList[1].role)

        val deleteResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteSession(sessionId, aliceUid)
        }
        assertTrue("Expected session delete to succeed", deleteResult.isSuccess)
    }

    @Test
    fun crossUserSessionAccess_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = ChatRepository(firestore)
        val aliceSessionId = "alice_session_${UUID.randomUUID()}"

        withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.createSession(
                title = "Alice Private Session",
                lastMessagePreview = "Secret notes",
                sessionId = aliceSessionId,
                targetUserId = aliceUid
            ).getOrThrow()
        }

        // Sign in as Bob and attempt to read or write Alice's session
        signInTestUser(BOB_EMAIL)
        val bobRepo = ChatRepository(firestore)

        val bobWriteAlice = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.createSession(
                title = "Bob Spoofed Session",
                lastMessagePreview = "Spoofed",
                sessionId = "spoof_${UUID.randomUUID()}",
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected cross-user session creation to fail", bobWriteAlice.isFailure)
        val writeFirestoreEx = bobWriteAlice.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", writeFirestoreEx)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            writeFirestoreEx?.code
        )

        val bobReadAliceMessages = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.getSessionMessages(
                sessionId = aliceSessionId,
                targetUserId = aliceUid
            )
        }
        assertTrue("Expected cross-user message read to fail", bobReadAliceMessages.isFailure)
        val readFirestoreEx = bobReadAliceMessages.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", readFirestoreEx)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            readFirestoreEx?.code
        )
    }

    private companion object {
        const val ALICE_EMAIL = "alice@test.com"
        const val BOB_EMAIL = "bob@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 3000L
    }
}
