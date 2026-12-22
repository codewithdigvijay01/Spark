package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkPageMediaCache
import com.example.data.privacy.SparkPrivateSessionManager
import com.example.ui.screens.main.clearSparkMarkdownCaches
import com.example.ui.screens.main.output.SparkUiSnapshotCache
import com.example.ui.screens.main.output.SparkWebViewPool
import java.io.File

/**
 * Application entry point configuring a bounded Coil ImageLoader (14% heap RGB_565
 * memory cache + 64 MB disk cache) and memory-trim hooks across transient Chat caches
 * to avoid 256 MB heap bloat / OOM during LeakCanary heap analysis.
 */
class SparkApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Sweep before any session can start. Activity recreation can happen mid-session.
        SparkPrivateSessionManager.sweepOrphanedPrivateArtifacts(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.14)
                    .strongReferencesEnabled(true)
                    .weakReferencesEnabled(false)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "spark_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            clearTransientMemoryCaches()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        clearTransientMemoryCaches()
    }

    private fun clearTransientMemoryCaches() {
        runCatching { clearSparkMarkdownCaches() }
        runCatching { SparkUiSnapshotCache.clear() }
        runCatching { SparkWebViewPool.clearAll() }
        runCatching { SparkImageServiceClient.clearCaches() }
        runCatching { SparkPageMediaCache.clearAll() }
    }
}
