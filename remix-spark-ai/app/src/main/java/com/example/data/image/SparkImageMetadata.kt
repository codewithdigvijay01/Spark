package com.example.data.image

import androidx.annotation.Keep

/**
 * Metadata record for user-submitted images in Spark AI.
 * Persisted to Cloud Firestore under `users/{userId}/spark_images/{imageId}`.
 */
@Keep
data class SparkImageMetadata(
    val imageId: String = "",
    val userId: String = "",
    val conversationId: String? = null,
    val storagePath: String = "",
    val thumbnailPath: String? = null,
    val fileName: String = "",
    val mimeType: String = "image/jpeg",
    val fileSize: Long = 0L,
    val uploadedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = "synced" // "pending", "synced", "failed"
)
