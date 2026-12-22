package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun saveAndGetUserProfile_authenticatedOwner_succeeds() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val repository = UserRepository(firestore)

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveUserProfile(
                email = ALICE_EMAIL,
                displayName = "Alice Spark",
                photoUrl = "https://example.com/alice.png"
            )
        }
        assertTrue(saveResult.isSuccess)
        assertEquals(aliceUid, saveResult.getOrThrow())

        val getResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getUserProfileById(aliceUid)
        }
        assertTrue(getResult.isSuccess)
        val fetched = getResult.getOrThrow()
        assertNotNull(fetched)
        assertEquals(aliceUid, fetched?.userId)
        assertEquals("Alice Spark", fetched?.displayName)
        assertEquals(ALICE_EMAIL, fetched?.email)
    }

    @Test
    fun observeUserProfile_authenticatedOwner_emitsUpdates() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val repository = UserRepository(firestore)

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveUserProfile(
                email = ALICE_EMAIL,
                displayName = "Alice Spark"
            ).getOrThrow()
        }

        val profile = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeUserProfile(aliceUid).first { it != null }
        }
        assertNotNull(profile)
        assertEquals("Alice Spark", profile?.displayName)
    }

    @Test
    fun getUserProfileById_crossUserAccess_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = UserRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.saveUserProfile(
                email = ALICE_EMAIL,
                displayName = "Alice Spark"
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        val bobRepo = UserRepository(firestore)
        val result = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.getUserProfileById(aliceUid)
        }
        assertTrue("Expected cross-user read to fail", result.isFailure)
        val firestoreEx = result.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", firestoreEx)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            firestoreEx?.code
        )
    }

    @Test
    fun observeUserProfile_unauthenticated_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repository = UserRepository(firestore)

        val result = runCatching {
            withTimeout(FLOW_TIMEOUT_MS) {
                repository.observeUserProfile("some-user-id").first()
            }
        }
        assertTrue("Expected unauthenticated listener to fail", result.isFailure)
        val firestoreEx = result.exceptionOrNull()?.unwrapFirestoreException()
        assertNotNull("Expected FirebaseFirestoreException", firestoreEx)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            firestoreEx?.code
        )
    }

    private companion object {
        const val ALICE_EMAIL = "alice@test.com"
        const val BOB_EMAIL = "bob@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 3000L
    }
}
