package com.example.data.navigation

import android.content.Context
import com.example.R
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TabSync { LOCAL, CHECKING, SAVING, SYNCED, OFFLINE, UNAVAILABLE, INVALID }

data class SparkNavigationState(
    val access: SparkAccess,
    val personalOrder: List<SparkPlace>?,
    val sync: TabSync
)

/**
 * Scoped to one authenticated identity and disposed when the account changes.
 * Persist resolved IDs, never membership names, in private local storage.
 * Firestore snapshots and public mutators run on the main thread.
 */
class SparkNavigationPreferences(
    context: Context,
    private val uid: String?,
    private val database: () -> FirebaseFirestore = {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }
) : AutoCloseable {
    private val cache = context.applicationContext.getSharedPreferences("spark.navigation.v1", Context.MODE_PRIVATE)
    private val prefix = uid?.let { "account.${it.length}.$it." } ?: "guest."
    private fun readList(key: String) = cache.getString(prefix + key, null)?.split(',')
    private fun cachedAccess(): SparkAccess {
        val ids = SparkPlace.parseList(readList("available"))?.takeIf { it.containsAll(SparkPlace.safe) }
            ?: return SparkAccess()
        val defaults = SparkPlace.pins(readList("defaults")) ?: listOf(SparkPlace.CHAT)
        return SparkAccess(ids, defaults, cache.getLong(prefix + "revision", 0L))
    }
    private var dirty = cache.getBoolean(prefix + "dirty", false)
    private var personal = SparkPlace.pins(readList("pins"))
    private var access = cachedAccess()
    private var policy: SparkOwnerPolicy? = null
    private var membership: SparkMembership? = null
    private val received = mutableSetOf<Int>()
    private val invalid = mutableSetOf<Int>()
    private val online = mutableSetOf<Int>()
    private val failed = mutableSetOf<Int>()
    private val subscriptions = mutableListOf<ListenerRegistration>()
    private var reference: DocumentReference? = null
    private var generation = 0L
    private var writeGeneration = 0L

    private fun snapshot() = SparkNavigationState(access, personal, when {
        uid == null -> TabSync.LOCAL
        invalid.isNotEmpty() -> TabSync.INVALID
        failed.isNotEmpty() -> TabSync.UNAVAILABLE
        dirty -> TabSync.SAVING
        online.size == 3 -> TabSync.SYNCED
        received.size == 3 -> TabSync.OFFLINE
        else -> TabSync.CHECKING
    })
    private val states = MutableStateFlow(snapshot())
    val state = states.asStateFlow()

    private fun applyAccess() {
        if (0 !in received || 1 !in received) return
        val next = policy?.let { p -> membership?.let(p::resolve) } ?: SparkAccess.Essential
        access = next
        cache.edit().putString(prefix + "available", next.available.joinToString(",") { it.id })
            .putString(prefix + "defaults", next.defaults.joinToString(",") { it.id })
            .putLong(prefix + "revision", next.revision).apply()
    }

    fun start() {
        close()
        val account = uid ?: return
        val active = generation
        received.clear()
        online.clear()
        invalid.clear()
        failed.clear()
        try {
            val db = database()
            val pins = db.collection("users").document(account).collection("preferences").document("navigation")
            reference = pins
            listOf(
                db.collection("spark_config").document("navigation"),
                db.collection("spark_access").document(account), pins
            ).forEachIndexed { slot, ref ->
                subscriptions += ref.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                    if (generation != active) return@addSnapshotListener
                    if (error != null || snap == null) {
                        failed += slot
                        states.value = snapshot()
                        return@addSnapshotListener
                    }
                    val cached = snap.metadata.isFromCache
                    if (cached) online -= slot else online += slot
                    // A cached miss is not proof that an owner rule has been deleted.
                    if (cached && !snap.exists()) {
                        states.value = snapshot().copy(sync = if (dirty) TabSync.SAVING else TabSync.OFFLINE)
                        return@addSnapshotListener
                    }
                    received += slot
                    failed -= slot
                    invalid -= slot
                    val fields = snap.data
                    when (slot) {
                        0 -> {
                            policy = if (fields == null) SparkOwnerPolicy() else SparkOwnerPolicy.parse(fields)
                            if (policy == null) invalid += slot
                            applyAccess()
                        }
                        1 -> {
                            membership = if (fields == null) SparkMembership() else SparkMembership.parse(fields)
                            if (membership == null) invalid += slot
                            applyAccess()
                        }
                        2 -> if (!dirty && !snap.metadata.hasPendingWrites() && (!cached || personal == null)) {
                            val order = SparkPlace.pins(fields?.get("tabs"))
                            if (fields == null) persist(null, false)
                            else if (fields["schema"] == 1L && order != null) persist(order, false)
                            else invalid += slot
                        }
                    }
                    states.value = snapshot()
                }
            }
            if (dirty) upload()
        } catch (_: Exception) {
            failed += 2
            states.value = snapshot()
        }
    }

    fun choose(order: List<SparkPlace>?) {
        if (order != null && (order.size !in 1..5 || order.distinct().size != order.size || !access.available.containsAll(order))) return
        persist(order?.toList(), uid != null)
        states.value = snapshot()
        if (uid != null) upload()
    }

    private fun persist(order: List<SparkPlace>?, pending: Boolean) {
        personal = order
        dirty = pending
        cache.edit().putString(prefix + "pins", order?.joinToString(",") { it.id })
            .putBoolean(prefix + "dirty", pending).apply()
    }

    private fun upload() {
        val doc = reference ?: return
        val issued = ++writeGeneration
        val order = personal
        val task = if (order == null) doc.delete() else doc.set(
            mapOf("schema" to 1, "tabs" to order.map { it.id }, "updatedAt" to FieldValue.serverTimestamp())
        )
        task.addOnCompleteListener { result ->
            if (issued != writeGeneration) return@addOnCompleteListener
            if (result.isSuccessful) {
                failed -= 2
                invalid -= 2
                persist(order, false)
            } else failed += 2
            states.value = snapshot()
        }
    }

    override fun close() {
        generation++
        writeGeneration++
        subscriptions.forEach { it.remove() }
        subscriptions.clear()
        reference = null
    }
}
