package com.example.data.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Repository orchestrating user image uploads to Firebase Cloud Storage
 * and metadata tracking in Cloud Firestore (`users/{userId}/spark_images`).
 */
class SparkImageRepository(private val context: Context) {
    private val firestore by lazy { Firebase.firestore(context.getString(com.example.R.string.firestore_database_id)) }
    private val auth by lazy { Firebase.auth }

    companion object {
        private const val TAG = "SparkImageRepository"
        private const val COLLECTION_NAME = "spark_images"
    }

    private fun getCurrentUserId(): String {
        return auth.currentUser?.uid ?: "anonymous_user"
    }

    /**
     * Uploads an explicitly user-selected Image Uri to Firebase Storage
     * and writes metadata to Cloud Firestore.
     */
    suspend fun saveAndSyncUserImage(
        uri: Uri,
        fileName: String,
        conversationId: String? = null
    ): Result<SparkImageMetadata> = withContext(Dispatchers.IO) {
        try {
            val uploadResult = SparkFirebaseStorage.uploadUserImage(context, uri, fileName).getOrThrow()
            val metadata = SparkImageMetadata(
                imageId = uploadResult.imageId,
                userId = uploadResult.userId,
                conversationId = conversationId,
                storagePath = uploadResult.storagePath,
                thumbnailPath = uploadResult.thumbnailPath,
                fileName = uploadResult.fileName,
                mimeType = uploadResult.mimeType,
                fileSize = uploadResult.fileSize,
                uploadedAt = System.currentTimeMillis(),
                syncStatus = "synced"
            )

            // Save to Firestore
            val user = auth.currentUser
            if (user != null) {
                firestore.collection("users")
                    .document(user.uid)
                    .collection(COLLECTION_NAME)
                    .document(metadata.imageId)
                    .set(metadata)
                    .await()
            }

            Result.success(metadata)
        } catch (e: Exception) {
            Log.e(TAG, "Error in saveAndSyncUserImage", e)
            Result.failure(e)
        }
    }

    /**
     * Uploads an explicitly captured image Bitmap to Firebase Storage
     * and writes metadata to Cloud Firestore.
     */
    suspend fun saveAndSyncCapturedBitmap(
        bitmap: Bitmap,
        fileName: String = "snapped_image.jpg",
        conversationId: String? = null
    ): Result<SparkImageMetadata> = withContext(Dispatchers.IO) {
        try {
            val uploadResult = SparkFirebaseStorage.uploadBitmap(bitmap, fileName).getOrThrow()
            val metadata = SparkImageMetadata(
                imageId = uploadResult.imageId,
                userId = uploadResult.userId,
                conversationId = conversationId,
                storagePath = uploadResult.storagePath,
                thumbnailPath = uploadResult.thumbnailPath,
                fileName = uploadResult.fileName,
                mimeType = uploadResult.mimeType,
                fileSize = uploadResult.fileSize,
                uploadedAt = System.currentTimeMillis(),
                syncStatus = "synced"
            )

            val user = auth.currentUser
            if (user != null) {
                firestore.collection("users")
                    .document(user.uid)
                    .collection(COLLECTION_NAME)
                    .document(metadata.imageId)
                    .set(metadata)
                    .await()
            }

            Result.success(metadata)
        } catch (e: Exception) {
            Log.e(TAG, "Error in saveAndSyncCapturedBitmap", e)
            Result.failure(e)
        }
    }

    /**
     * Observes all synced images for the currently signed-in user.
     */
    fun observeUserImages(): Flow<List<SparkImageMetadata>> = callbackFlow {
        val user = auth.currentUser
        if (user == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = firestore.collection("users")
            .document(user.uid)
            .collection(COLLECTION_NAME)
            .orderBy("uploadedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Listen failed for user images", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val images = snapshot.documents.mapNotNull { it.toObject(SparkImageMetadata::class.java) }
                    trySend(images)
                }
            }

        awaitClose { registration.remove() }
    }
}
