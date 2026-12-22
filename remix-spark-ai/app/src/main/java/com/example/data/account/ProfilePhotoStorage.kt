package com.example.data.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Persists user-picked profile avatars privately inside `filesDir/profile_avatars` per UID.
 * Uses Android Photo Picker (`PickVisualMedia`), so zero external storage permissions are required.
 */
object ProfilePhotoStorage {
    private const val PREFS_NAME = "spark_profile_photo_v1"
    private const val KEY_PATH_PREFIX = "avatar_path_"
    private const val GUEST_KEY = "guest_local"
    private const val MAX_AVATAR_DIM_PX = 512

    private val _customAvatarPath = MutableStateFlow<String?>(null)
    val customAvatarPath: StateFlow<String?> = _customAvatarPath.asStateFlow()

    private fun resolveOwnerKey(overrideUid: String? = null): String {
        if (!overrideUid.isNullOrBlank()) return overrideUid
        return try {
            val u = Firebase.auth.currentUser
            if (u != null && !u.isAnonymous && u.uid.isNotBlank()) u.uid else GUEST_KEY
        } catch (_: Exception) {
            GUEST_KEY
        }
    }

    fun refreshForCurrentUser(context: Context, overrideUid: String? = null): String? {
        val uid = resolveOwnerKey(overrideUid)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString("$KEY_PATH_PREFIX$uid", null)
        val valid = saved?.takeIf { path ->
            val f = File(path)
            f.exists() && f.length() > 0L
        }
        if (saved != null && valid == null) {
            prefs.edit().remove("$KEY_PATH_PREFIX$uid").apply()
        }
        _customAvatarPath.value = valid
        return valid
    }

    suspend fun savePickedAvatar(
        context: Context,
        sourceUri: Uri,
        overrideUid: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val uid = resolveOwnerKey(overrideUid)
        try {
            val bytes = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Couldn't read selected image."))

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            while (
                (bounds.outWidth / sampleSize) > MAX_AVATAR_DIM_PX * 2 ||
                (bounds.outHeight / sampleSize) > MAX_AVATAR_DIM_PX * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported image format."))

            val w = decoded.width
            val h = decoded.height
            val scale = if (w > MAX_AVATAR_DIM_PX || h > MAX_AVATAR_DIM_PX) {
                MAX_AVATAR_DIM_PX.toFloat() / maxOf(w, h).toFloat()
            } else {
                1f
            }
            val finalBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                    true
                ).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val dir = File(appContext.filesDir, "profile_avatars").apply { mkdirs() }
            val target = File(dir, "avatar_${uid.replace(Regex("[^A-Za-z0-9_-]"), "_")}.jpg")
            FileOutputStream(target).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            finalBitmap.recycle()

            val path = target.absolutePath
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("$KEY_PATH_PREFIX$uid", path)
                .apply()
            _customAvatarPath.value = path
            Result.success(path)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearCustomAvatar(context: Context, overrideUid: String? = null) {
        val appContext = context.applicationContext
        val uid = resolveOwnerKey(overrideUid)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val oldPath = prefs.getString("$KEY_PATH_PREFIX$uid", null)
        if (!oldPath.isNullOrBlank()) {
            runCatching { File(oldPath).delete() }
        }
        prefs.edit().remove("$KEY_PATH_PREFIX$uid").apply()
        if (_customAvatarPath.value == oldPath) {
            _customAvatarPath.value = null
        }
    }
}
