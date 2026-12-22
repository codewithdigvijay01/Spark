package com.example.data.imagegen

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class GeneratedImageItem(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val aspectRatio: String = "1:1",
    val styleName: String = "Studio",
    val filePath: String,
    val createdAt: Long = System.currentTimeMillis(),
    val width: Int = 1024,
    val height: Int = 1024,
    val styleId: String? = null
) {
    val aspectRatioFloat: Float
        get() = AspectRatio.fromId(aspectRatio).ratioFloat

    val style: String
        get() = styleName

    val timestamp: Long
        get() = createdAt
}

class ImageGalleryRepository(private val context: Context) {

    private val galleryDir: File by lazy {
        File(context.filesDir, "image_gallery").apply { mkdirs() }
    }

    private val metaFile: File by lazy {
        File(galleryDir, "gallery_meta.json")
    }

    private val _gallery = MutableStateFlow<List<GeneratedImageItem>>(emptyList())
    val gallery: StateFlow<List<GeneratedImageItem>> = _gallery.asStateFlow()

    init {
        loadGallery()
    }

    @Synchronized
    private fun loadGallery() {
        // Purge any legacy geometric-shape seed files from older builds
        runCatching {
            galleryDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("seed_showcase_")) {
                    file.delete()
                }
            }
        }

        val items = mutableListOf<GeneratedImageItem>()
        var purgedLegacyEntries = false

        if (metaFile.exists()) {
            runCatching {
                val jsonStr = metaFile.readText()
                val array = JSONArray(jsonStr)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val filePath = obj.optString("filePath")
                    val file = File(filePath)
                    if (file.name.startsWith("seed_showcase_")) {
                        runCatching { file.delete() }
                        purgedLegacyEntries = true
                        continue
                    }
                    if (filePath.isNotBlank() && file.exists()) {
                        val rawStyleName = obj.optString("styleName", "Studio")
                        val cleanStyleName = if (
                            rawStyleName.contains("Imagen", ignoreCase = true) ||
                            rawStyleName.contains("Gemini", ignoreCase = true) ||
                            rawStyleName.contains("Pollinations", ignoreCase = true)
                        ) {
                            "Studio"
                        } else {
                            rawStyleName
                        }
                        items.add(
                            GeneratedImageItem(
                                id = obj.optString("id", UUID.randomUUID().toString()),
                                prompt = obj.optString("prompt"),
                                aspectRatio = obj.optString("aspectRatio", "1:1"),
                                styleName = cleanStyleName,
                                filePath = filePath,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                width = obj.optInt("width", 1024),
                                height = obj.optInt("height", 1024),
                                styleId = obj.optString("styleId").takeIf { it.isNotBlank() }
                            )
                        )
                    } else {
                        purgedLegacyEntries = true
                    }
                }
            }
        }

        val sorted = items.sortedByDescending { it.createdAt }
        _gallery.value = sorted
        if (purgedLegacyEntries) {
            persistMeta(sorted)
        }
    }

    suspend fun addImage(item: GeneratedImageItem) = withContext(Dispatchers.IO) {
        val current = _gallery.value.toMutableList()
        current.removeAll { it.id == item.id || it.filePath == item.filePath }
        current.add(0, item)
        _gallery.value = current
        persistMeta(current)
    }

    suspend fun deleteImage(id: String) = withContext(Dispatchers.IO) {
        val current = _gallery.value.toMutableList()
        val found = current.find { it.id == id }
        if (found != null) {
            current.remove(found)
            runCatching { File(found.filePath).delete() }
            _gallery.value = current
            persistMeta(current)
        }
    }

    private fun persistMeta(items: List<GeneratedImageItem>) {
        runCatching {
            val array = JSONArray()
            for (item in items) {
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("prompt", item.prompt)
                    put("aspectRatio", item.aspectRatio)
                    put("styleName", item.styleName)
                    put("filePath", item.filePath)
                    put("createdAt", item.createdAt)
                    put("width", item.width)
                    put("height", item.height)
                    if (!item.styleId.isNullOrBlank()) {
                        put("styleId", item.styleId)
                    }
                }
                array.put(obj)
            }
            metaFile.writeText(array.toString())
        }
    }

    fun getUriForItem(item: GeneratedImageItem): Uri {
        val file = File(item.filePath)
        return try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (_: IllegalArgumentException) {
            Uri.fromFile(file)
        }
    }

    suspend fun exportToDownloads(item: GeneratedImageItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(item.filePath)
            if (!file.exists()) error("Image file not found")

            val fileName = "spark_imagine_${System.currentTimeMillis()}.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }

                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Couldn't save image to device")

                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                }

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                "Downloads/SparkAI/$fileName"
            } else {
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SparkAI"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, fileName)
                file.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }

    fun shareImage(item: GeneratedImageItem) {
        val uri = getUriForItem(item)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Created with Spark AI: \"${item.prompt}\"")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share image").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
