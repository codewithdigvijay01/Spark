package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object ScreenshotImageHelper {

    private const val MAX_DIMENSION = 1600
    private const val JPEG_QUALITY = 85

    /**
     * Loads a thumbnail for the screenshot (up to 168x168) or returns null if not accessible.
     */
    fun loadThumbnail(context: Context, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(168, 168), null)
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = 4
                    }
                    BitmapFactory.decodeStream(stream, null, options)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    data class DownscaledScreenshotResult(
        val uri: Uri,
        val localFilePath: String?,
        val sizeBytes: Long
    )

    /**
     * Downscales the screenshot off the main thread to a maximum of 1600px and returns
     * both the FileProvider [Uri] and the real local cache file path + byte size so the
     * composer can render an immediate local preview with zero AI/network dependency.
     */
    suspend fun downscaleToMax1600WithFile(
        context: Context,
        sourceUri: Uri
    ): DownscaledScreenshotResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        downscaleToMax1600Internal(context, sourceUri)
    }

    /**
     * Downscales the screenshot to a maximum of 1600px (width or height) and saves as a JPEG
     * in the cache directory. Returns the FileProvider Uri or the original Uri on failure.
     */
    fun downscaleToMax1600(context: Context, sourceUri: Uri): Uri {
        return downscaleToMax1600Internal(context, sourceUri).uri
    }

    private fun downscaleToMax1600Internal(context: Context, sourceUri: Uri): DownscaledScreenshotResult {
        return try {
            // First check bounds
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            val originalWidth = boundsOptions.outWidth
            val originalHeight = boundsOptions.outHeight

            if (originalWidth <= 0 || originalHeight <= 0) {
                return DownscaledScreenshotResult(uri = sourceUri, localFilePath = null, sizeBytes = 0L)
            }

            // Calculate sample size
            var sampleSize = 1
            val maxOriginal = max(originalWidth, originalHeight)
            while ((maxOriginal / (sampleSize * 2)) >= MAX_DIMENSION) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            val decodedBitmap = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return DownscaledScreenshotResult(uri = sourceUri, localFilePath = null, sizeBytes = 0L)

            val currentWidth = decodedBitmap.width
            val currentHeight = decodedBitmap.height
            val currentMax = max(currentWidth, currentHeight)

            val finalBitmap = if (currentMax > MAX_DIMENSION) {
                val scale = MAX_DIMENSION.toFloat() / currentMax.toFloat()
                val matrix = Matrix().apply { postScale(scale, scale) }
                val scaled = Bitmap.createBitmap(
                    decodedBitmap,
                    0,
                    0,
                    currentWidth,
                    currentHeight,
                    matrix,
                    true
                )
                if (scaled != decodedBitmap) {
                    decodedBitmap.recycle()
                }
                scaled
            } else {
                decodedBitmap
            }

            val dir = File(context.cacheDir, "screenshots").apply { mkdirs() }
            val destFile = File(dir, "screenshot_${System.currentTimeMillis()}.jpg")

            FileOutputStream(destFile).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            finalBitmap.recycle()

            val fileProviderUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile
            )
            DownscaledScreenshotResult(
                uri = fileProviderUri,
                localFilePath = destFile.absolutePath,
                sizeBytes = destFile.length()
            )
        } catch (_: Exception) {
            DownscaledScreenshotResult(uri = sourceUri, localFilePath = null, sizeBytes = 0L)
        }
    }
}
