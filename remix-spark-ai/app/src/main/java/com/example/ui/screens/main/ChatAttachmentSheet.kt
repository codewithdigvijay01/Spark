package com.example.ui.screens.main

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.smartinput.SmartInputEngine
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatAttachmentSheet(
    chatViewModel: ChatViewModel,
    tools: ChatToolState,
    reduceMotion: Boolean
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val coroutineScope = rememberCoroutineScope()
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val selectedTool by chatViewModel.selectedTool.collectAsState()
    val isWebSearchEnabled by chatViewModel.isWebSearchEnabled.collectAsState()
    val showAttachPopup by chatViewModel.showAttachPopup.collectAsState()
    val currentSessionId by chatViewModel.currentSessionId.collectAsState()
    val thinkHarderState by com.example.data.context.SparkThinkHarderStore.state.collectAsState()

    // Providers can be remote. Read metadata and count PDF pages away from the UI thread.
    fun addPickedFiles(uris: List<Uri>, photos: Boolean) {
        if (uris.isEmpty()) return
        val session = currentSessionId
        val existing = chatViewModel.attachments.value
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                readAttachments(context, uris, existing, photos)
            }
            if (chatViewModel.currentSessionId.value != session) return@launch
            // Another picker or camera result may have arrived while the provider was reading.
            val current = chatViewModel.attachments.value
            val accepted = limitPickedFiles(current, result.items, photos)
            (accepted.warning ?: result.warning)?.let { chatViewModel.showStatusMessage(it) }
            if (accepted.items.isNotEmpty()) {
                chatViewModel.addAttachments(accepted.items)
                if (photos) accepted.items.forEach { SparkAttachmentQueueManager.enqueue(context, it) }
            }
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            SparkAttachmentQueueManager.cleanupStaleCache(context)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(6)
    ) { uris -> addPickedFiles(uris, photos = true) }

    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingCameraCapture
        pendingCameraCapture = null
        if (success && capture != null) {
            val (uri, file) = capture
            if (file.exists() && file.length() > 0L) {
                val item = HomeAttachment(
                    id = java.util.UUID.randomUUID().toString(),
                    uri = uri,
                    name = file.name.ifBlank { "Camera_Photo.jpg" },
                    isImage = true,
                    mimeType = "image/jpeg",
                    sizeBytes = file.length(),
                    localFilePath = file.absolutePath
                )
                chatViewModel.addAttachments(listOf(item))
                SparkAttachmentQueueManager.enqueue(context, item)
            } else {
                runCatching { if (file.exists()) file.delete() }
                chatViewModel.showStatusMessage("Camera photo was empty. Please try again.")
            }
        } else if (capture != null) {
            runCatching { if (capture.second.exists()) capture.second.delete() }
        }
    }

    fun takePhoto() {
        val capture = createTempCameraCapture(context)
        pendingCameraCapture = capture
        if (capture != null) {
            takePictureLauncher.launch(capture.first)
        } else {
            chatViewModel.showStatusMessage("Could not prepare camera storage")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            takePhoto()
        } else {
            chatViewModel.showStatusMessage("Camera permission is needed to take photos")
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> addPickedFiles(uris, photos = false) }

    val deepResearchAvailability = when {
        !com.example.data.family.ParentalControlsManager.isWebSearchAllowed(context) ->
            com.example.ui.components.DeepResearchAvailability.RESTRICTED
        !uiPrefs.deepResearchEnabled ->
            com.example.ui.components.DeepResearchAvailability.DISABLED_IN_SETTINGS
        else ->
            com.example.ui.components.DeepResearchAvailability.AVAILABLE
    }
    com.example.ui.components.SparkPlusWorkspaceSheet(
        visible = showAttachPopup,
        isDark = tokens.isDark,
        reduceMotion = reduceMotion,
        isDeepResearchSelected = selectedTool?.id == "deep_research",
        deepResearchAvailability = deepResearchAvailability,
        isThinkHarderSelected = thinkHarderState.isEffectiveForConversation(currentSessionId),
        onDismiss = { chatViewModel.setShowAttachPopup(false) },
        onPhotosClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onCameraClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                takePhoto()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        },
        onFilesClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            documentPickerLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/pdf",
                    "text/plain",
                    "text/markdown",
                    "text/csv",
                    "text/*"
                )
            )
        },
        onCreateImageClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            chatViewModel.selectTool(
                SelectedTool(
                    id = "image_generator",
                    label = "Create Image",
                    prompt = "1:1"
                )
            )
        },
        onDeepResearchClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            if (selectedTool?.id == "deep_research") {
                chatViewModel.clearSelectedTool()
                chatViewModel.showStatusMessage("Deep Research turned off")
            } else {
                chatViewModel.selectTool(
                    SelectedTool(
                        id = "deep_research",
                        label = "Deep Research",
                        prompt = "Run deep web-backed research with structured findings and citations."
                    )
                )
                if (!isWebSearchEnabled) {
                    chatViewModel.toggleWebSearch()
                }
                chatViewModel.showStatusMessage("Deep Research enabled for your next message")
            }
        },
        onThinkHarderClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            chatViewModel.toggleThinkHarderForCurrentTask(context)
        },
        onPluginsClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            coroutineScope.launch {
                val ownerId = try {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                        ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                } catch (_: Exception) {
                    com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                }
                tools.installedPluginsForComposer = com.example.data.plugins.PluginRepository(context)
                    .getPluginStatesOnce(ownerId)
                tools.showPluginPickerSheet = true
            }
        },
        onMoreToolsClick = {
            SparkHaptics.tick(context)
            chatViewModel.setShowAttachPopup(false)
            tools.showNewFeaturesSheet = true
        }
    )
}

internal data class PickedFiles(val items: List<HomeAttachment>, val warning: String? = null)

internal fun limitPickedFiles(
    existing: List<HomeAttachment>,
    picked: List<HomeAttachment>,
    photos: Boolean
): PickedFiles {
    var documents = existing.count { !it.isImage && !it.isAudio }
    var bytes = existing.sumOf { it.sizeBytes }
    for ((index, item) in picked.withIndex()) {
        val warning = when {
            existing.size + index >= 6 -> "Up to 6 attachments allowed"
            photos -> continue
            !item.isImage && documents >= SmartInputEngine.MAX_DOCUMENTS_PER_CHAT ->
                "Up to 3 documents allowed per chat"
            item.sizeBytes > SmartInputEngine.MAX_TOTAL_DOCUMENT_BYTES - bytes ->
                "Attachments exceed 20MB total limit"
            else -> null
        }
        if (warning != null) return PickedFiles(picked.take(index), warning)
        bytes += item.sizeBytes
        if (!item.isImage) documents++
    }
    return PickedFiles(picked)
}

private fun readAttachments(
    context: Context,
    uris: List<Uri>,
    existing: List<HomeAttachment>,
    photos: Boolean
): PickedFiles {
    val resolver = context.contentResolver
    val items = mutableListOf<HomeAttachment>()
    for (uri in uris) {
        if (items.size >= 6) return PickedFiles(items, "Up to 6 attachments allowed")
        if (photos) {
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        val (name, sizeBytes) = readFileInfo(context, uri)
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
            ?: if (photos) "image/jpeg" else "application/pdf"
        val isImage = photos || mime.startsWith("image/")
        val displayName = name ?: if (photos) "Photo_${System.currentTimeMillis() % 10000}.jpg" else "Document.pdf"
        val item = HomeAttachment(
            uri = uri,
            name = displayName,
            isImage = isImage,
            mimeType = mime,
            sizeBytes = sizeBytes
        )
        val allowed = limitPickedFiles(existing, items + item, photos)
        if (allowed.warning != null) return allowed
        items += if (isImage) item else item.copy(
            pageCount = SmartInputEngine.resolveDocumentPageCount(context, uri, displayName, mime, sizeBytes)
        )
    }
    return PickedFiles(items)
}

private fun readFileInfo(context: Context, uri: Uri): Pair<String?, Long> {
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    return runCatching {
        context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val size = cursor.getColumnIndex(OpenableColumns.SIZE)
            val displayName = if (name >= 0) cursor.getString(name) else null
            val bytes = if (size >= 0) cursor.getLong(size).coerceAtLeast(0L) else 0L
            displayName to bytes
        }
    }.getOrNull() ?: (null to 0L)
}

private fun createTempCameraCapture(context: Context): Pair<Uri, File>? {
    return try {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        uri to file
    } catch (_: Exception) {
        null
    }
}
