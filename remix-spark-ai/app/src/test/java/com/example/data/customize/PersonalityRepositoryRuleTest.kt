package com.example.data.customize

import com.example.base.FirestoreEmulatorTestBase
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalityRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun saveAndLoadPersonalitySettings_authenticatedOwner_succeeds() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val repository = PersonalityRepository(firestore)

        val input = PersonalitySettings(
            userId = aliceUid,
            styleTone = PersonalityStyle.FRIENDLY.id,
            warmth = 2,
            enthusiasm = 1,
            headersAndLists = 2,
            emoji = 0,
            customInstructions = "Keep explanations structured with practical Kotlin examples."
        )

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePersonalitySettings(input, targetUid = aliceUid)
        }
        assertTrue("Expected owner Personality save to succeed", saveResult.isSuccess)

        val loadResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.loadPersonalitySettings(targetUid = aliceUid)
        }
        assertTrue("Expected owner Personality load to succeed", loadResult.isSuccess)
        val loaded = loadResult.getOrThrow()
        assertEquals(aliceUid, loaded.userId)
        assertEquals(PersonalityStyle.FRIENDLY.id, loaded.styleTone)
        assertEquals(2, loaded.warmth)
        assertEquals(1, loaded.enthusiasm)
        assertEquals(2, loaded.headersAndLists)
        assertEquals(0, loaded.emoji)
        assertEquals("Keep explanations structured with practical Kotlin examples.", loaded.customInstructions)
    }

    @Test
    fun saveAndLoadPersonalitySettings_crossUserAccess_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = PersonalityRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.savePersonalitySettings(
                PersonalitySettings.defaults(aliceUid).copy(styleTone = PersonalityStyle.PROFESSIONAL.id),
                targetUid = aliceUid
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        val bobRepo = PersonalityRepository(firestore)

        val readResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.loadPersonalitySettings(targetUid = aliceUid)
        }
        assertTrue("Expected cross-user read to fail", readResult.isFailure)
        val readEx = readResult.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", readEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, readEx?.code)

        val writeResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.savePersonalitySettings(
                PersonalitySettings.defaults(aliceUid).copy(styleTone = PersonalityStyle.CANDID.id),
                targetUid = aliceUid
            )
        }
        assertTrue("Expected cross-user write to fail", writeResult.isFailure)
        val writeEx = writeResult.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", writeEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, writeEx?.code)
    }

    @Test
    fun loadPersonalitySettings_unauthenticated_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repository = PersonalityRepository(firestore)

        val result = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.loadPersonalitySettings(targetUid = "some-user-id")
        }
        assertTrue("Expected unauthenticated load to fail", result.isFailure)
        val ex = result.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", ex)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, ex?.code)
    }

    @Test
    fun writeInvalidPersonalitySchema_directToFirestore_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val badPayload = mapOf(
            "userId" to aliceUid,
            "styleTone" to "Default",
            "warmth" to 5, // Invalid: must be 0..2
            "enthusiasm" to 1,
            "headersAndLists" to 1,
            "emoji" to 1,
            "customInstructions" to "",
            "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )

        val result = runCatching {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users")
                    .document(aliceUid)
                    .collection("settings")
                    .document(PersonalitySettings.DOC_ID_PERSONALITY)
                    .set(badPayload)
                    .await()
            }
        }
        assertTrue("Expected out-of-range warmth to fail Firestore rules", result.isFailure)
        val ex = result.exceptionOrNull()?.unwrapFirestoreException()
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, ex?.code)
    }

    private companion object {
        const val ALICE_EMAIL = "alice-personality@test.com"
        const val BOB_EMAIL = "bob-personality@test.com"
        // The first gRPC connection also warms up the rules emulator on small CI runners.
        const val DEFAULT_TIMEOUT_MS = 20000L
    }
}
