package com.example.ui.screens.main

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.google.firebase.auth.FirebaseUser
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SelectedTool(
    val id: String,
    val label: String,
    val prompt: String,
    val subOption: String? = null
)

data class HomeAttachment(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val isImage: Boolean = true,
    val sizeBytes: Long = 0L,
    val mimeType: String = if (isImage) "image/jpeg" else "application/octet-stream",
    val pageCount: Int = 0,
    val isAudio: Boolean = false,
    val localFilePath: String? = null,
    val deleteAfterSend: Boolean = false
)

data class HomeSendPayload(
    val text: String,
    val attachments: List<HomeAttachment>,
    val isWebSearchEnabled: Boolean,
    val selectedTool: SelectedTool?
)

/**
 * PART B: PendingMessage handoff model created when sending from Home and consumed
 * exactly once by the Chat screen (survives rotation) to auto-send.
 */
data class PendingMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val attachments: List<HomeAttachment>,
    val webSearch: Boolean,
    val selectedTool: SelectedTool?
)

enum class DeepLinkType {
    NEW_CHAT,
    OPEN_SESSION,
    VOICE_INPUT,
    CAMERA_INPUT,
    IMPORT_TOOL,
    OPEN_SCHEDULE_TASK,
    OPEN_PLUGIN_MARKETPLACE,
    OPEN_PARENTAL_CONTROLS,
    OPEN_MODES,
    OPEN_PROJECTS
}

data class DeepLinkAction(
    val type: DeepLinkType,
    val sessionId: String? = null,
    val prompt: String? = null,
    val answer: String? = null,
    val toolPayload: String? = null,
    val pluginId: String? = null
)

/**
 * Activity-scoped shared ViewModel coordinating the Home -> Chat PendingMessage handoff,
 * deep link routing from Quick Ask/shortcuts/widget, and preventing duplicate sends.
 */
class SharedAppViewModel : ViewModel() {

    private val _pendingMessage = MutableStateFlow<PendingMessage?>(null)
    val pendingMessage: StateFlow<PendingMessage?> = _pendingMessage.asStateFlow()

    private val _deepLinkAction = MutableStateFlow<DeepLinkAction?>(null)
    val deepLinkAction: StateFlow<DeepLinkAction?> = _deepLinkAction.asStateFlow()

    private val _triggerVoiceInput = MutableStateFlow<Boolean>(false)
    val triggerVoiceInput: StateFlow<Boolean> = _triggerVoiceInput.asStateFlow()

    private val _triggerCameraInput = MutableStateFlow<Boolean>(false)
    val triggerCameraInput: StateFlow<Boolean> = _triggerCameraInput.asStateFlow()

    private val consumedIds = mutableSetOf<String>()
    private var lastEnqueueTimestampMs: Long = 0L

    fun postDeepLink(action: DeepLinkAction) {
        _deepLinkAction.value = action
    }

    fun consumeDeepLink(): DeepLinkAction? {
        val current = _deepLinkAction.value
        _deepLinkAction.value = null
        return current
    }

    fun triggerVoiceInput() {
        _triggerVoiceInput.value = true
    }

    fun consumeVoiceTrigger(): Boolean {
        val wasTriggered = _triggerVoiceInput.value
        _triggerVoiceInput.value = false
        return wasTriggered
    }

    fun triggerCameraInput() {
        _triggerCameraInput.value = true
    }

    fun consumeCameraTrigger(): Boolean {
        val wasTriggered = _triggerCameraInput.value
        _triggerCameraInput.value = false
        return wasTriggered
    }

    @Synchronized
    fun submitPendingMessage(
        text: String,
        attachments: List<HomeAttachment>,
        webSearch: Boolean,
        selectedTool: SelectedTool?
    ): Boolean {
        val now = System.currentTimeMillis()
        // Prevent rapid double-tap / double-send within 450ms or while an unconsumed message is queued
        if (_pendingMessage.value != null || (now - lastEnqueueTimestampMs) < 450L) {
            return false
        }
        val finalPrompt = when {
            text.isNotBlank() -> text.trim()
            selectedTool != null -> selectedTool.prompt.trim()
            else -> ""
        }
        if (finalPrompt.isEmpty() && attachments.isEmpty()) {
            return false
        }
        lastEnqueueTimestampMs = now
        _pendingMessage.value = PendingMessage(
            text = finalPrompt,
            attachments = attachments,
            webSearch = webSearch,
            selectedTool = selectedTool
        )
        return true
    }

    @Synchronized
    fun consumePendingMessage(id: String): PendingMessage? {
        val current = _pendingMessage.value ?: return null
        if (current.id != id || consumedIds.contains(id)) {
            return null
        }
        consumedIds.add(id)
        _pendingMessage.value = null
        return current
    }
}

fun formatAttachmentSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "12 KB"
    val kb = sizeBytes / 1024.0
    return if (kb < 1024.0) {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    } else {
        val mb = kb / 1024.0
        String.format(Locale.US, "%.1f MB", mb)
    }
}

/**
 * Inspects a picked URI for display name, byte size, page count, and supported MIME type
 * (images, PDF, TXT, MD, CSV, audio). Returns null with an error string if unsupported.
 */
fun resolvePickedAttachment(
    context: Context,
    uri: Uri,
    fallbackName: String,
    isImageHint: Boolean
): Pair<HomeAttachment?, String?> {
    var displayName = fallbackName
    var sizeBytes = 0L

    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) {
                    val queriedName = cursor.getString(nameIdx)
                    if (!queriedName.isNullOrBlank()) {
                        displayName = queriedName
                    }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }
    } catch (_: Exception) {
    }

    if (sizeBytes <= 0L) {
        sizeBytes = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    val rawMime = try {
        context.contentResolver.getType(uri).orEmpty()
    } catch (_: Exception) {
        ""
    }

    val lowerName = displayName.lowercase()
    val effectiveMime = when {
        rawMime.isNotBlank() && rawMime != "application/octet-stream" -> rawMime
        isImageHint -> "image/jpeg"
        lowerName.endsWith(".pdf") -> "application/pdf"
        lowerName.endsWith(".txt") -> "text/plain"
        lowerName.endsWith(".md") || lowerName.endsWith(".markdown") -> "text/markdown"
        lowerName.endsWith(".csv") -> "text/csv"
        lowerName.endsWith(".m4a") || lowerName.endsWith(".mp4") -> "audio/mp4"
        lowerName.endsWith(".mp3") -> "audio/mpeg"
        lowerName.endsWith(".wav") -> "audio/wav"
        lowerName.endsWith(".aac") -> "audio/aac"
        lowerName.endsWith(".ogg") -> "audio/ogg"
        rawMime.isNotBlank() -> rawMime
        else -> ""
    }

    if (!GeminiRestClient.isSupportedMimeType(effectiveMime, displayName)) {
        return null to "Unsupported file. Attach PDF, TXT, MD, CSV, images, or audio."
    }

    if (sizeBytes > GeminiConstants.MAX_TOTAL_ATTACHMENT_BYTES) {
        return null to "Attachments exceed 20MB limit"
    }

    val isImg = effectiveMime.startsWith("image/", ignoreCase = true) || isImageHint
    val isAud = effectiveMime.startsWith("audio/", ignoreCase = true) ||
        lowerName.endsWith(".m4a") || lowerName.endsWith(".mp3") || lowerName.endsWith(".wav")

    val pageCount = if (!isImg && !isAud) {
        com.example.data.smartinput.SmartInputEngine.resolveDocumentPageCount(
            context = context,
            uri = uri,
            fileName = displayName,
            mimeType = effectiveMime,
            sizeBytes = sizeBytes
        )
    } else {
        0
    }

    return HomeAttachment(
        uri = uri,
        name = displayName,
        isImage = isImg,
        sizeBytes = sizeBytes.coerceAtLeast(1024L),
        mimeType = effectiveMime,
        pageCount = pageCount,
        isAudio = isAud
    ) to null
}

/**
 * Shared displayName helper used by both HomeTab ("Hello, <name>") and ChatTab ("Hello <name>").
 * Returns "Guest" when no authenticated user is signed in, or the user's capitalized first name.
 */
fun resolveUserDisplayName(user: FirebaseUser?): String {
    if (user == null || user.isAnonymous) return "Guest"
    val display = user.displayName?.trim()
    val emailPrefix = user.email?.substringBefore("@")?.trim()
    val raw = when {
        !display.isNullOrEmpty() -> display.split(" ").firstOrNull().orEmpty()
        !emailPrefix.isNullOrEmpty() -> emailPrefix
        else -> "User"
    }
    return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        .ifEmpty { "User" }
}

/**
 * Returns a friendly time-based subtitle for the Home greeting.
 */
fun resolveTimeBasedSubtitle(
    hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
): String {
    val greetingPrefix = when (hourOfDay) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good evening"
    }
    return "$greetingPrefix, how can I help you?"
}

class HomeViewModel : ViewModel() {

    private val _selectedTool = MutableStateFlow<SelectedTool?>(null)
    val selectedTool: StateFlow<SelectedTool?> = _selectedTool.asStateFlow()

    private val _isWebSearchEnabled = MutableStateFlow(false)
    val isWebSearchEnabled: StateFlow<Boolean> = _isWebSearchEnabled.asStateFlow()

    private val _attachments = MutableStateFlow<List<HomeAttachment>>(emptyList())
    val attachments: StateFlow<List<HomeAttachment>> = _attachments.asStateFlow()

    private val _isGuestNoticeDismissed = MutableStateFlow(false)
    val isGuestNoticeDismissed: StateFlow<Boolean> = _isGuestNoticeDismissed.asStateFlow()

    private val _hasShownLaunchGuestSheet = MutableStateFlow(false)
    val hasShownLaunchGuestSheet: StateFlow<Boolean> = _hasShownLaunchGuestSheet.asStateFlow()

    private val _showGuestSignInSheet = MutableStateFlow(false)
    val showGuestSignInSheet: StateFlow<Boolean> = _showGuestSignInSheet.asStateFlow()

    private val _showAttachSheet = MutableStateFlow(false)
    val showAttachSheet: StateFlow<Boolean> = _showAttachSheet.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun selectTool(tool: SelectedTool?) {
        _selectedTool.value = tool
    }

    fun clearSelectedTool() {
        _selectedTool.value = null
    }

    fun toggleWebSearch() {
        _isWebSearchEnabled.update { !it }
    }

    fun addAttachments(newItems: List<HomeAttachment>) {
        if (newItems.isEmpty()) return
        val current = _attachments.value
        val combined = current + newItems
        val docCount = combined.count { !it.isImage && !it.isAudio }
        if (docCount > 3) {
            _statusMessage.value = "Maximum 3 documents per chat."
            return
        }
        val candidateList = combined.take(4)
        val totalBytes = candidateList.sumOf { it.sizeBytes }
        if (totalBytes > GeminiConstants.MAX_TOTAL_ATTACHMENT_BYTES) {
            _statusMessage.value = "Attachments exceed 20MB total limit."
            return
        }
        if (combined.size > 4) {
            _statusMessage.value = "Maximum 4 attachments allowed."
        }
        _attachments.value = candidateList
    }

    fun removeAttachment(id: String) {
        _attachments.update { current -> current.filterNot { it.id == id } }
    }

    fun clearAfterSend() {
        _selectedTool.value = null
        _attachments.value = emptyList()
    }

    fun dismissGuestNotice() {
        _isGuestNoticeDismissed.value = true
    }

    fun triggerLaunchGuestSheetIfNeeded() {
        if (!_hasShownLaunchGuestSheet.value) {
            _hasShownLaunchGuestSheet.value = true
            _showGuestSignInSheet.value = true
        }
    }

    fun setShowGuestSignInSheet(show: Boolean) {
        _showGuestSignInSheet.value = show
    }

    fun setShowAttachSheet(show: Boolean) {
        _showAttachSheet.value = show
    }

    fun setListening(listening: Boolean) {
        _isListening.value = listening
        if (!listening) {
            _voiceAmplitude.value = 0f
        }
    }

    fun updateVoiceAmplitude(rmsDb: Float) {
        val normalized = ((rmsDb + 2f) / 12f).coerceIn(0.08f, 1f)
        _voiceAmplitude.value = normalized
    }

    fun showStatusMessage(message: String?) {
        _statusMessage.value = message
    }
}
