package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DetectedScreenshot(
    val uri: Uri?,
    val thumbnail: Bitmap?,
    val isPhotoPickerRequired: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

/** Sliding cooldown measured with a monotonic clock. Every capture extends its own burst. */
class ScreenshotBurst(private val cooldownMs: Long = 12_000L) {
    private var previous: Long? = null
    @Synchronized fun accept(now: Long): Boolean {
        val elapsed = previous?.let { now - it }
        previous = now
        return elapsed == null || elapsed < 0 || elapsed >= cooldownMs
    }
}

object ScreenshotDetectionManager {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var burst = ScreenshotBurst()
    private var enabled = true
    fun setCooldown(context: Context, seconds: Int) {
        require(seconds in listOf(0, 12, 30, 60))
        context.getSharedPreferences("spark_capture", 0).edit().putInt("gap", seconds).apply()
        configure(seconds)
        dismissPopup()
    }
    fun cooldown(context: Context) = context.getSharedPreferences("spark_capture", 0).getInt("gap", 12)
    private var lastSetting = 12
    private fun configure(seconds: Int) {
        if (lastSetting == seconds) return
        lastSetting = seconds
        enabled = seconds > 0
        burst = ScreenshotBurst(seconds * 1000L)
    }
    private var observer: ContentObserver? = null
    private var resolver: android.content.ContentResolver? = null
    private var scan: Job? = null
    private var lastUri: Uri? = null
    private var startedAt = 0L
    private var active = false
    private val events = MutableStateFlow<DetectedScreenshot?>(null)
    val currentEvent = events.asStateFlow()

    fun setMainScreenActive(isActive: Boolean) {
        active = isActive
        if (!active) {
            scan?.cancel()
            dismissPopup()
        }
    }

    fun startObserving(context: Context) {
        val application = context.applicationContext
        configure(cooldown(application))
        resolver = application.contentResolver
        startedAt = System.currentTimeMillis()
        // API 34+ provides an explicit signal, never image bytes. Don't scan a
        // gallery, infer an image from its timestamp, or request storage access.
        if (Build.VERSION.SDK_INT >= 34 || observer != null) return
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(application, permission) != PackageManager.PERMISSION_GRANTED) return
        val listener = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (!enabled || !active || resolver == null || selfChange || uri == null || lastUri == uri) return
                // Reject ambiguous collection notifications rather than guessing
                // which of the user's photos has just changed.
                if (uri.authority != MediaStore.AUTHORITY || uri.lastPathSegment?.toLongOrNull() == null ||
                    !uri.path.orEmpty().contains("/images/media/")) return
                scan?.cancel()
                scan = scope.launch {
                    val match = withContext(Dispatchers.IO) { recentScreenshot(application, uri) }
                    if (match && active && resolver != null && uri != lastUri) {
                        lastUri = uri
                        show(uri)
                    }
                }
            }
        }
        runCatching {
            application.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, listener)
            observer = listener
        }
    }

    private fun recentScreenshot(context: Context, uri: Uri): Boolean = runCatching {
        val paths = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val columns = mutableListOf(MediaStore.Images.Media.DISPLAY_NAME, paths, MediaStore.Images.Media.DATE_ADDED)
        if (Build.VERSION.SDK_INT >= 29) columns.add(MediaStore.Images.Media.IS_PENDING)
        context.contentResolver.query(uri, columns.toTypedArray(), null, null, null)?.use {
            if (!it.moveToFirst() || (it.columnCount > 3 && it.getInt(3) != 0)) return@use false
            val added = it.getLong(2) * 1_000
            val age = System.currentTimeMillis() - added
            added >= startedAt - 999 && age in 0..6_000 &&
                (it.getString(0).orEmpty().startsWith("screenshot", true) ||
                    it.getString(1).orEmpty().contains("/Screenshots/", true))
        } == true
    }.getOrDefault(false)

    fun stopObserving() {
        scan?.cancel()
        observer?.let { runCatching { resolver?.unregisterContentObserver(it) } }
        observer = null
        resolver = null
        dismissPopup()
    }

    fun onScreenCaptureTriggered() = show(null)

    private fun show(uri: Uri?) {
        if (!enabled || !active || resolver == null || !burst.accept(SystemClock.elapsedRealtime())) return
        events.value = DetectedScreenshot(uri, null, uri == null)
    }

    fun dismissPopup() { events.value = null }
}
