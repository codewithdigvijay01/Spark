package com.example.data.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await

/**
 * Firestore does not cascade parent deletes. Keep the parent visible until all
 * confirmed server pages have been removed. A retry continues from the first
 * remaining page rather than an offset into the original set.
 */
internal suspend fun removeSessionTree(session: DocumentReference) {
    val children = session.collection("messages")
    while (true) {
        currentCoroutineContext().ensureActive()
        val page = children.limit(250).get(Source.SERVER).await()
        if (page.isEmpty) break
        val batch = session.firestore.batch()
        page.documents.forEach { batch.delete(it.reference) }
        batch.commit().await()
    }
    session.delete().await()
}

internal suspend fun removeUserSessions(db: FirebaseFirestore, uid: String): Int {
    require(uid.isNotBlank() && '/' !in uid)
    val sessions = db.collection("users").document(uid).collection("sessions")
    var count = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        val page = sessions.limit(50).get(Source.SERVER).await()
        if (page.isEmpty) return count
        for (session in page.documents) {
            removeSessionTree(session.reference)
            count++
        }
    }
}
