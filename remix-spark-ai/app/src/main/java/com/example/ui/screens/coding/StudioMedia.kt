package com.example.ui.screens.coding

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import com.example.data.coding.CodingProjectZipManager
import com.example.data.vibe.VibeBuildWorkspaceProject
import com.example.data.vibe.VibeProjectStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

internal class StudioInputError(message: String) : Exception(message)
internal class StudioActions(
    val importProject: () -> Unit, val source: () -> Unit, val screenshot: () -> Unit,
    val voice: () -> Unit, val download: () -> Unit, val logs: (String) -> Unit,
    val capture: (Bitmap) -> Unit, val blankProject: () -> Unit
)

internal fun validateStudioPath(raw: String): String {
    val safe = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(raw) }.getOrNull()
    if (safe == null || safe != raw || safe.length > 240 || CodingProjectZipManager.isExcludedSecretOrTempPath(safe) ||
        safe.split('/').let { parts -> parts.size > 25 || parts.any {
            it.length > 100 || it.trim() != it || it.endsWith('.') ||
                (it.startsWith('.') && it != ".gitignore" && it != ".editorconfig") ||
                it.any { c -> c.isISOControl() || c in "\\:*?\"<>|" }
        } } ||
        Regex("""(?i)(^|/)(google-services\.json|gradle\.properties|\.npmrc|\.ssh|\.aws|\.netrc|\.env|GoogleService-Info\.plist)(/|$)|credential|secret|password|auth[-_]?token|service[-_]?account|private[-_]?key|\.(db|log|csv|tsv|sqlite|key|jar|exe|zip|apk|bin|der|crt|class|so|bat|cmd)$""").containsMatchIn(safe))
        throw StudioInputError("Choose a safe, relative source file path.")
    screenStudioText(safe)
    return safe
}

internal fun InputStream.studioRead(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val count = read(buf)
        if (count < 0) break
        if (out.size() + count > limit) throw StudioInputError("The selected file is too large.")
        out.write(buf, 0, count)
    }
    return out.toByteArray()
}

private fun Context.studioName(uri: Uri, fallback: String): String = runCatching {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull()?.take(90) ?: fallback

private fun Context.selectedBytes(uri: Uri, max: Int) =
    contentResolver.openInputStream(uri)?.use { it.studioRead(max) } ?: throw StudioInputError("Couldn't open this file.")

private fun Bitmap.png(): ByteArray = ByteArrayOutputStream().use {
    if (!compress(Bitmap.CompressFormat.PNG, 100, it)) throw StudioInputError("Screenshot unavailable.")
    it.toByteArray()
}

internal fun resizedReference(bytes: ByteArray): String {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val max = maxOf(bounds.outWidth, bounds.outHeight)
    if (max !in 1..16000) throw StudioInputError("Choose a smaller screenshot.")
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (max > 1450 * inSampleSize) inSampleSize *= 2
    }
    var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        ?: throw StudioInputError("Couldn't decode the image.")
    try {
        repeat(5) {
            val png = bitmap.png()
            if (png.size < 1340000) return Base64.encodeToString(png, Base64.NO_WRAP)
            val next = Bitmap.createScaledBitmap(bitmap, (bitmap.width * .74f).toInt().coerceAtLeast(1),
                (bitmap.height * .74f).toInt().coerceAtLeast(1), true)
            if (next !== bitmap) bitmap.recycle()
            bitmap = next
        }
        throw StudioInputError("Crop the reference and try again.")
    } finally { bitmap.recycle() }
}

@Composable
internal fun rememberStudioActions(state: StudioWorkspace): StudioActions {
    val context = state.context
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.perform("Opening repository") {
            val project = withContext(Dispatchers.IO) {
                val name = context.studioName(uri, "Imported project").removeSuffix(".zip")
                val stream = context.contentResolver.openInputStream(uri) ?: throw StudioInputError("Cannot read ZIP.")
                stream.use { VibeProjectStore.importZipIntoProject(context, name, it) }
            }
            state.openLocal(project, keepPrompt = true)
            state.message = "${project.files.size} text files imported. Binary and sensitive paths are excluded. Review before sharing."
        }
    }
    val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) state.perform("Attaching files") {
            if (uris.size > 12) throw StudioInputError("Use a repository ZIP for more than 12 files.")
            val additions = withContext(Dispatchers.IO) {
                val out = linkedMapOf<String, String>()
                for (uri in uris) {
                    val path = validateStudioPath(context.studioName(uri, "source.txt"))
                    if (path in state.sourceFiles || path in out) throw StudioInputError("A file with that name already exists.")
                    val text = context.selectedBytes(uri, 320000).toString(Charsets.UTF_8)
                    if ('\u0000' in text || '\uFFFD' in text) throw StudioInputError("Only UTF-8 text source is supported.")
                    out[path] = text.replace("\r\n", "\n")
                }
                out
            }
            state.attached += additions
        }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) state.perform("Preparing screenshot") {
            state.reference = withContext(Dispatchers.IO) { resizedReference(context.selectedBytes(uri, 16000000)) }
        }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            val text = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) state.prompt = (state.prompt + " " + text).trim().take(if (state.acceptsInstructions) 3000 else 16000)
        }
    }
    var export by remember(state) { mutableStateOf<(suspend () -> ByteArray)?>(null) }
    val save: (Uri?) -> Unit = { uri ->
        val output = export
        if (uri != null && output != null) state.saveExport(uri, output)
        else if (uri != null) state.message = "Choose Download again to select the current project."
        export = null
    }
    val projectFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip"), save)
    val logFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), save)
    val image = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png"), save)
    return StudioActions(
        importProject = { zip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
        source = { source.launch(arrayOf("text/*", "application/json", "application/javascript", "application/xml", "application/octet-stream")) },
        screenshot = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        voice = {
            runCatching {
                voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe your changes"))
            }.onFailure { state.message = "No speech input service is installed." }
        },
        download = {
            val local = state.local
            val id = state.taskId
            export = {
                if (local != null) VibeProjectStore.exportProjectZipBytes(local.name, local.files, local.dependencies)
                else state.client.studioBytes(state.uid, "tasks/$id/download")
            }
            projectFile.launch(state.currentName.replace(Regex("[^A-Za-z0-9_-]"), "-").take(56) + ".zip")
        },
        logs = { text ->
            val id = state.taskId
            val preview = state.console.joinToString("\n") { "[Device preview] " + it.message }
            export = {
                if (id == null) text.toByteArray()
                else {
                    val output = state.client.studioBytes(state.uid, "tasks/$id/logs")
                    if (preview.isBlank()) output else output + ("\n" + preview).toByteArray()
                }
            }
            logFile.launch("spark-log.txt")
        },
        capture = { bitmap -> export = { bitmap.png() }; image.launch("spark-preview.png") },
        blankProject = {
            state.perform("Creating workspace") {
                val blank = VibeBuildWorkspaceProject("vibe_" + UUID.randomUUID(), "Untitled project")
                state.openLocal(VibeProjectStore.saveProjectState(context, blank), true)
            }
        }
    )
}
