package com.example.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.storage.storage
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Handles Firebase Cloud Storage uploads for image binaries and downscaled thumbnails.
 * Storage Paths:
 * - Full image: `users/{userId}/images/{imageId}.jpg`
 * - Thumbnail:  `users/{userId}/thumbnails/{imageId}_thumb.jpg`
 */
object SparkFirebaseStorage {
    private const val TAG = "SparkFirebaseStorage"

    suspend fun uploadUserImage(
        context: Context,
        imageUri: Uri,
        fileName: String,
        mimeType: String = "image/jpeg"
    ): Result<SparkImageUploadResult> = withContext(Dispatchers.IO) {
        try {
            val user = Firebase.auth.currentUser
            val userId = user?.uid ?: "anonymous_user"

            val imageId = UUID.randomUUID().toString()
            val storage = Firebase.storage
            val storageRef = storage.reference

            val fullPath = "users/$userId/images/$imageId.jpg"
            val thumbPath = "users/$userId/thumbnails/${imageId}_thumb.jpg"

            val fullImageRef = storageRef.child(fullPath)
            val thumbImageRef = storageRef.child(thumbPath)

            // Read original bytes
            val input: InputStream? = context.contentResolver.openInputStream(imageUri)
            val originalBytes = input?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalArgumentException("Failed to read image URI"))

            // 1. Upload full image
            fullImageRef.putBytes(originalBytes).await()
            val fullDownloadUrl = try {
                fullImageRef.downloadUrl.await().toString()
            } catch (_: Exception) {
                ""
            }

            // 2. Generate and upload thumbnail (max 320px)
            val thumbBytes = generateThumbnailBytes(originalBytes, maxDimensionPx = 320)
            if (thumbBytes != null) {
                thumbImageRef.putBytes(thumbBytes).await()
            }
            val thumbDownloadUrl = if (thumbBytes != null) {
                try {
                    thumbImageRef.downloadUrl.await().toString()
                } catch (_: Exception) {
                    null
                }
            } else null

            val result = SparkImageUploadResult(
                imageId = imageId,
                userId = userId,
                storagePath = fullPath,
                thumbnailPath = thumbPath,
                downloadUrl = fullDownloadUrl,
                thumbnailUrl = thumbDownloadUrl,
                fileName = fileName,
                mimeType = mimeType,
                fileSize = originalBytes.size.toLong()
            )
            Result.success(result)
        } catch (e: Exception) {
            Log.e(TAG, "Error uploading user image to Firebase Storage", e)
            Result.failure(e)
        }
    }

    suspend fun uploadBitmap(
        bitmap: Bitmap,
        fileName: String = "captured_image.jpg"
    ): Result<SparkImageUploadResult> = withContext(Dispatchers.IO) {
        try {
            val user = Firebase.auth.currentUser
            val userId = user?.uid ?: "anonymous_user"

            val imageId = UUID.randomUUID().toString()
            val storage = Firebase.storage
            val storageRef = storage.reference

            val fullPath = "users/$userId/images/$imageId.jpg"
            val thumbPath = "users/$userId/thumbnails/${imageId}_thumb.jpg"

            val fullImageRef = storageRef.child(fullPath)
            val thumbImageRef = storageRef.child(thumbPath)

            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            val fullBytes = baos.toByteArray()

            fullImageRef.putBytes(fullBytes).await()
            val fullDownloadUrl = try {
                fullImageRef.downloadUrl.await().toString()
            } catch (_: Exception) {
                ""
            }

            // Thumbnail
            val thumbBytes = generateThumbnailBytes(fullBytes, maxDimensionPx = 320)
            if (thumbBytes != null) {
                thumbImageRef.putBytes(thumbBytes).await()
            }
            val thumbDownloadUrl = if (thumbBytes != null) {
                try {
                    thumbImageRef.downloadUrl.await().toString()
                } catch (_: Exception) {
                    null
                }
            } else null

            val result = SparkImageUploadResult(
                imageId = imageId,
                userId = userId,
                storagePath = fullPath,
                thumbnailPath = thumbPath,
                downloadUrl = fullDownloadUrl,
                thumbnailUrl = thumbDownloadUrl,
                fileName = fileName,
                mimeType = "image/jpeg",
                fileSize = fullBytes.size.toLong()
            )
            Result.success(result)
        } catch (e: Exception) {
            Log.e(TAG, "Error uploading bitmap to Firebase Storage", e)
            Result.failure(e)
        }
    }

    private fun generateThumbnailBytes(originalBytes: ByteArray, maxDimensionPx: Int): ByteArray? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, boundsOptions)
            val origW = boundsOptions.outWidth
            val origH = boundsOptions.outHeight
            if (origW <= 0 || origH <= 0) return null

            var inSampleSize = 1
            val maxSide = maxOf(origW, origH)
            if (maxSide > maxDimensionPx) {
                inSampleSize = (maxSide / maxDimensionPx).coerceAtLeast(1)
            }

            val decodeOptions = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val sampledBmp = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, decodeOptions)
                ?: return null

            val thumbStream = ByteArrayOutputStream()
            sampledBmp.compress(Bitmap.CompressFormat.JPEG, 80, thumbStream)
            sampledBmp.recycle()
            thumbStream.toByteArray()
        } catch (e: Exception) {
            Log.w(TAG, "Failed generating thumbnail bytes", e)
            null
        }
    }
}

data class SparkImageUploadResult(
    val imageId: String,
    val userId: String,
    val storagePath: String,
    val thumbnailPath: String?,
    val downloadUrl: String,
    val thumbnailUrl: String?,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long
)
