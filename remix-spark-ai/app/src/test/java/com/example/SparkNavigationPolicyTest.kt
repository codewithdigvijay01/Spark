package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.base.FirestoreEmulatorTestBase
import com.example.data.navigation.*
import com.example.ui.screens.main.NewChatPull
import com.example.ui.screens.main.ScrollAnchors
import com.example.util.ScreenshotBurst
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class SparkNavigationPolicyTest {
    private val fields = mapOf("schema" to 1L, "revision" to 7L,
        "available" to SparkPlace.entries.map { it.id }, "defaults" to listOf("code", "hub"),
        "audiences" to mapOf("code" to listOf("pilot")))
    @Test fun oneToFiveNeverZeroAndUnknownOrRevokedIdsCannotBeInvoked() {
        var pins = listOf(SparkPlace.CHAT)
        assertEquals(pins, PinnedTabs.remove(pins, SparkPlace.CHAT))
        SparkPlace.entries.forEach { pins = PinnedTabs.add(pins, it) }
        assertEquals(5, pins.size)
        assertEquals(pins.distinct(), pins)
        val reordered = PinnedTabs.move(pins, 1, -1)
        assertEquals(SparkPlace.PROJECTS, reordered.first())
        assertEquals(reordered, PinnedTabs.move(reordered, 0, -1))
        assertEquals(listOf(SparkPlace.CHAT), SparkAccess.Essential.visible(listOf(SparkPlace.CODE)))
        assertEquals(listOf(SparkPlace.SETTINGS), SparkAccess().visible(listOf(SparkPlace.SETTINGS)))
        val policy = requireNotNull(SparkOwnerPolicy.parse(fields))
        val publicAccess = policy.resolve(SparkMembership())
        assertFalse(publicAccess.allows(SparkPlace.CODE))
        assertEquals(listOf(SparkPlace.HUB), publicAccess.visible(null))
        assertEquals(listOf(SparkPlace.CHAT), publicAccess.visible(listOf(SparkPlace.CHAT)))
        assertTrue(policy.resolve(SparkMembership("pilot")).allows(SparkPlace.CODE))
        assertFalse(policy.resolve(SparkMembership("pilot", setOf(SparkPlace.CODE))).allows(SparkPlace.CODE))
    }
    @Test fun invalidDocumentsAreNotAuthority() {
        for (patch in listOf(mapOf("schema" to 2L),mapOf("revision" to 1.9),mapOf("revision" to -1),
            mapOf("available" to listOf("code")),mapOf("defaults" to emptyList<String>()),
            mapOf("defaults" to listOf("settings","settings")),mapOf("audiences" to mapOf("settings" to listOf("pilot"))),
            mapOf("audiences" to mapOf("code" to listOf("*"))),mapOf("available" to listOf("unknown"))))
            assertNull(SparkOwnerPolicy.parse(fields + patch))
        assertNull(SparkMembership.parse(mapOf("schema" to 1,"cohort" to "!","denied" to emptyList<String>())))
        assertNull(SparkPlace.pins(listOf("chat","projects","settings","hub","code","plugins")))
    }
    @Test fun reversalAndCancellationResetTheGestureAndReleaseFiresOnce() {
        val pull = NewChatPull()
        pull.update(98f, 100f)
        assertFalse(pull.release())
        pull.update(120f, 100f)
        assertTrue(pull.armed)
        pull.update(40f, 100f)
        assertFalse(pull.release())
        pull.update(110f, 100f)
        pull.cancel()
        assertFalse(pull.release())
        pull.update(100f, 100f)
        assertTrue(pull.release())
        assertFalse(pull.release())
    }
    @Test fun burstCooldownExtendsOnEveryCapture() {
        val burst = ScreenshotBurst()
        assertTrue(burst.accept(0))
        for (time in listOf(500L,1500L,9000L,17000L,27000L,38000L)) assertFalse(burst.accept(time))
        assertTrue(burst.accept(50000L))
        assertFalse(burst.accept(50001L))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkNavigationLocalTest {
    @Test fun cacheSurvivesColdReadAndAccountSwitchWithNoTabLeak() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        fun instantiate(uid: String?) = SparkNavigationPreferences(app,uid){ error("Offline") }.also { it.start() }
        instantiate("first").use { it.choose(listOf(SparkPlace.CHAT)) }
        instantiate("second").use {
            assertNull(it.state.value.personalOrder)
            it.choose(listOf(SparkPlace.CODE,SparkPlace.HUB,SparkPlace.SHARE,SparkPlace.SETTINGS,SparkPlace.CHAT))
        }
        instantiate("first").use {
            assertEquals(listOf(SparkPlace.CHAT), it.state.value.personalOrder)
            it.choose(emptyList())
            assertEquals(listOf(SparkPlace.CHAT), it.state.value.personalOrder)
        }
        instantiate(null).use { assertNull(it.state.value.personalOrder) }
        instantiate("second").use { assertEquals(5,it.state.value.personalOrder?.size) }
    }
    @Test fun savedScrollOffsetsAreScopedBoundedAndClearOnSignOut() {
        val saved = androidx.lifecycle.SavedStateHandle()
        val a = ScrollAnchors(saved)
        repeat(36) { a.save("row:$it", it, it+8) }
        val b = ScrollAnchors(saved)
        assertEquals(35 to 43,b.read("row:35"))
        assertNull(b.read("row:0"))
        b.clear()
        assertNull(ScrollAnchors(saved).read("row:35"))
    }
}

class SparkNavigationCloudTest : FirestoreEmulatorTestBase() {
    @Test fun androidSnapshotRoundTripSupportsOfflineFirstEditsResignInAndCloudReset() = runBlocking {
        withTimeout(60_000L) {
            val app = ApplicationProvider.getApplicationContext<Context>()
            val email = "tabs-${System.nanoTime()}@spark.test"
            val uid = signInTestUser(email)
            fun store() = SparkNavigationPreferences(app,uid) { firestore }.also { it.start() }
            val doc = firestore.collection("users").document(uid).collection("preferences").document("navigation")
            val first = withContext(Dispatchers.Main) { store() }
            try {
                first.state.first { it.sync == TabSync.SYNCED }
                withContext(Dispatchers.Main) { first.choose(listOf(SparkPlace.CHAT)) }
                first.state.first { it.personalOrder == listOf(SparkPlace.CHAT) && it.sync == TabSync.SYNCED }
                assertEquals(listOf("chat"),doc.get(com.google.firebase.firestore.Source.SERVER).await()["tabs"])
            } finally { withContext(Dispatchers.Main) { first.close() } }
            auth.signOut()
            assertEquals(uid,signInTestUser(email))
            val second = withContext(Dispatchers.Main) { store() }
            try {
                assertEquals(listOf(SparkPlace.CHAT),second.state.value.personalOrder)
                doc.set(mapOf("schema" to 1, "tabs" to listOf("code","hub","projects","chat","settings"),
                    "updatedAt" to FieldValue.serverTimestamp())).await()
                second.state.first { it.personalOrder?.firstOrNull() == SparkPlace.CODE && it.personalOrder.size == 5 }
                firestore.disableNetwork().await()
                withContext(Dispatchers.Main) { second.choose(listOf(SparkPlace.HUB, SparkPlace.CHAT)) }
                assertEquals(listOf(SparkPlace.HUB,SparkPlace.CHAT),second.state.value.personalOrder)
                firestore.enableNetwork().await()
                second.state.first { it.sync == TabSync.SYNCED }
                assertEquals(listOf("hub","chat"), doc.get(com.google.firebase.firestore.Source.SERVER).await()["tabs"])
                withContext(Dispatchers.Main) { second.choose(null) }
                second.state.first { it.sync == TabSync.SYNCED && it.personalOrder == null }
                assertFalse(doc.get(com.google.firebase.firestore.Source.SERVER).await().exists())
            } finally {
                firestore.enableNetwork().await()
                withContext(Dispatchers.Main) { second.close() }
            }
        }
    }
}
