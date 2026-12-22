package com.example.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.example.MainActivity
import com.example.ui.theme.SparkTheme
import java.util.Locale

/**
 * Fallback Activity for ACTION_ASSIST / ACTION_VOICE_COMMAND and trampoline helper for:
 * 1) Attachment picker (ACTION_PICK_ATTACHMENTS)
 * 2) Microphone permission request (ACTION_REQUEST_MIC_PERMISSION)
 * 3) Single-frame MediaProjection screen capture for Snap / Retake (ACTION_CAPTURE_SCREEN_ONCE)
 */
class AssistFallbackActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TRAMPOLINE_ACTION = "extra_trampoline_action"
        const val ACTION_PICK_ATTACHMENTS = "action_pick_attachments"
        const val ACTION_REQUEST_MIC_PERMISSION = "action_request_mic_permission"
        const val ACTION_CAPTURE_SCREEN_ONCE = "action_capture_screen_once"
    }

    private var overlayHost: ComposeOverlayHost? = null
    private var assistantViewModel: SparkAssistantViewModel? = null
    private var blurController: SessionWindowBlurController? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var isTrampolineOnly = false
    private var isTemporarilyHiddenForSnap by mutableStateOf(false)

    private val documentPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            AssistantSessionBridge.publishPickedUris(uris)
            assistantViewModel?.addImportedUris(uris)
        }
        if (isTrampolineOnly) {
            finish()
            overridePendingTransition(0, 0)
        }
    }

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        AssistantSessionBridge.publishMicPermissionResult(granted)
        if (isTrampolineOnly) {
            finish()
            overridePendingTransition(0, 0)
        } else if (granted) {
            startVoiceRecognition()
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            captureSingleFrameWithMediaProjection(result.resultCode, result.data!!)
        } else {
            AssistantSessionBridge.publishCapturedScreenshot(null)
            isTemporarilyHiddenForSnap = false
            if (isTrampolineOnly) {
                finish()
                overridePendingTransition(0, 0)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val trampolineAction = intent?.getStringExtra(EXTRA_TRAMPOLINE_ACTION)
        if (!trampolineAction.isNullOrBlank()) {
            isTrampolineOnly = true
            dispatchTrampolineAction(trampolineAction)
            return
        }

        // If SparkSession (VoiceInteractionSession) is already showing the overlay,
        // finish immediately without attaching blur or creating a second query box on top of it!
        if (AssistantSessionBridge.isVoiceSessionShowing || AssistantSessionBridge.isFallbackOverlayShowing) {
            isTrampolineOnly = true
            finish()
            overridePendingTransition(0, 0)
            return
        }

        AssistantSessionBridge.isFallbackOverlayShowing = true

        // Standard ACTION_ASSIST / ACTION_VOICE_COMMAND fallback window hosted in ComposeOverlayHost
        blurController = SessionWindowBlurController(
            context = this,
            window = window,
            blurRadius = SessionWindowBlurController.DEFAULT_BLUR_RADIUS
        ).also { it.attach() }

        val host = ComposeOverlayHost(
            context = this,
            onDismiss = { finish() }
        )
        overlayHost = host

        val vm = ViewModelProvider(
            host.owners.viewModelStore,
            host.owners.defaultViewModelProviderFactory,
            host.owners.defaultViewModelCreationExtras
        )[SparkAssistantViewModel::class.java]
        assistantViewModel = vm
        vm.onSessionShown(expectingAssistOrScreenshot = false)

        val rootView = host.createView(extraRootViews = listOf(window?.decorView)) {
            SparkTheme(darkTheme = false) {
                SparkAssistantOverlayUI(
                    viewModel = vm,
                    isTemporarilyHiddenForSnap = isTemporarilyHiddenForSnap,
                    onDismiss = { finish() },
                    onRequestAttachmentPicker = {
                        documentPickerLauncher.launch(
                            arrayOf("image/*", "application/pdf", "text/plain")
                        )
                    },
                    onSnapScreenRequested = { forceRetake ->
                        handleSnapInFallback(forceRetake)
                    },
                    onToggleVoiceInput = { toggleVoiceRecognition() },
                    onGoLiveClick = {
                        try {
                            com.example.assistant.live.SparkLiveDiag.logLiveButtonHandler("AssistFallbackActivity.onGoLiveClick")
                            com.example.assistant.live.SparkLiveDiag.logSessionHide("AssistFallbackActivity.finish")
                            val liveIntent = com.example.assistant.live.LiveConsentActivity.createLaunchIntent(this@AssistFallbackActivity)
                            com.example.assistant.live.SparkLiveDiag.logStartActivity("AssistFallbackActivity", liveIntent)
                            startActivity(liveIntent)
                            finish()
                            overridePendingTransition(0, 0)
                        } catch (e: Exception) {
                            com.example.assistant.live.SparkLiveDiag.logError("AssistFallbackActivity.onGoLiveClick", e)
                            vm.showStatusToast("Unable to start Spark Live: ${e.localizedMessage ?: "unknown error"}")
                        }
                    },
                    onOpenInChat = { sessionId, prompt, answer ->
                        val openChatIntent = Intent(this@AssistFallbackActivity, MainActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            data = if (!sessionId.isNullOrBlank()) {
                                Uri.parse("spark://chat/session?id=$sessionId")
                            } else {
                                Uri.parse("spark://chat/new")
                            }
                            putExtra("extra_quick_ask_session_id", sessionId)
                            putExtra("extra_quick_ask_prompt", prompt)
                            putExtra("extra_quick_ask_answer", answer)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(openChatIntent)
                        finish()
                    }
                )
            }
        }

        setContentView(rootView)
        host.onShow(extraRootViews = listOf(window?.decorView))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val trampolineAction = intent.getStringExtra(EXTRA_TRAMPOLINE_ACTION)
        if (!trampolineAction.isNullOrBlank()) {
            dispatchTrampolineAction(trampolineAction)
            return
        }
        // Duplicate ACTION_ASSIST / ACTION_VOICE_COMMAND while already open -> keep single overlay
        assistantViewModel?.onSessionRefreshed(expectingAssistOrScreenshot = false)
    }

    private fun dispatchTrampolineAction(trampolineAction: String) {
        when (trampolineAction) {
            ACTION_PICK_ATTACHMENTS -> {
                documentPickerLauncher.launch(
                    arrayOf("image/*", "application/pdf", "text/plain")
                )
            }
            ACTION_REQUEST_MIC_PERMISSION -> {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            ACTION_CAPTURE_SCREEN_ONCE -> {
                launchMediaProjectionConsent()
            }
            else -> {
                if (isTrampolineOnly) {
                    finish()
                }
            }
        }
    }

    private fun handleSnapInFallback(forceRetake: Boolean) {
        val vm = assistantViewModel ?: return
        if (vm.attachExistingAssistScreenshotOrNeedsCapture(forceRetake)) {
            return
        }
        // Hide overlay for 300ms and grab one frame via MediaProjection
        isTemporarilyHiddenForSnap = true
        mainHandler.postDelayed({
            launchMediaProjectionConsent()
        }, 300L)
    }

    private fun launchMediaProjectionConsent() {
        try {
            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mpManager != null) {
                mediaProjectionLauncher.launch(mpManager.createScreenCaptureIntent())
            } else {
                AssistantSessionBridge.publishCapturedScreenshot(null)
                isTemporarilyHiddenForSnap = false
                if (isTrampolineOnly) finish()
            }
        } catch (_: Exception) {
            AssistantSessionBridge.publishCapturedScreenshot(null)
            isTemporarilyHiddenForSnap = false
            if (isTrampolineOnly) finish()
        }
    }

    /**
     * Grabs a single frame from MediaProjection after hiding the overlay for 300ms,
     * publishes the Bitmap to [AssistantSessionBridge], and releases all projection resources.
     */
    private fun captureSingleFrameWithMediaProjection(resultCode: Int, data: Intent) {
        val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mpManager == null) {
            AssistantSessionBridge.publishCapturedScreenshot(null)
            isTemporarilyHiddenForSnap = false
            if (isTrampolineOnly) finish()
            return
        }

        // Wait 300ms so the consent dialog / overlay is completely off-screen before grabbing the frame
        mainHandler.postDelayed({
            var projection: MediaProjection? = null
            var virtualDisplay: VirtualDisplay? = null
            var imageReader: ImageReader? = null
            var frameCaptured = false

            try {
                val metrics = resources.displayMetrics
                val width = metrics.widthPixels.coerceAtLeast(360)
                val height = metrics.heightPixels.coerceAtLeast(640)
                val densityDpi = metrics.densityDpi

                projection = mpManager.getMediaProjection(resultCode, data)
                projection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        try { virtualDisplay?.release() } catch (_: Exception) {}
                        try { imageReader?.close() } catch (_: Exception) {}
                    }
                }, mainHandler)

                imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                virtualDisplay = projection?.createVirtualDisplay(
                    "SparkSnapOneFrame",
                    width,
                    height,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.surface,
                    null,
                    mainHandler
                )

                imageReader.setOnImageAvailableListener({ reader ->
                    if (frameCaptured) return@setOnImageAvailableListener
                    val image = try { reader.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                    frameCaptured = true
                    try {
                        val plane = image.planes.firstOrNull()
                        if (plane != null) {
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * width
                            val paddedWidth = width + (rowPadding / pixelStride).coerceAtLeast(0)

                            val rawBitmap = Bitmap.createBitmap(
                                paddedWidth,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            rawBitmap.copyPixelsFromBuffer(buffer)
                            val cropped = if (paddedWidth != width) {
                                Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
                            } else {
                                rawBitmap
                            }
                            AssistantSessionBridge.publishCapturedScreenshot(cropped)
                            assistantViewModel?.onScreenshotReceived(cropped, isSnapRetake = true)
                        } else {
                            AssistantSessionBridge.publishCapturedScreenshot(null)
                        }
                    } catch (_: Exception) {
                        AssistantSessionBridge.publishCapturedScreenshot(null)
                    } finally {
                        try { image.close() } catch (_: Exception) {}
                        try { virtualDisplay?.release() } catch (_: Exception) {}
                        try { imageReader?.close() } catch (_: Exception) {}
                        try { projection?.stop() } catch (_: Exception) {}
                        isTemporarilyHiddenForSnap = false
                        if (isTrampolineOnly) {
                            finish()
                            overridePendingTransition(0, 0)
                        }
                    }
                }, mainHandler)

                // Safety timeout if no frame arrives within 1200ms
                mainHandler.postDelayed({
                    if (!frameCaptured) {
                        frameCaptured = true
                        try { virtualDisplay?.release() } catch (_: Exception) {}
                        try { imageReader?.close() } catch (_: Exception) {}
                        try { projection?.stop() } catch (_: Exception) {}
                        AssistantSessionBridge.publishCapturedScreenshot(null)
                        isTemporarilyHiddenForSnap = false
                        if (isTrampolineOnly) {
                            finish()
                            overridePendingTransition(0, 0)
                        }
                    }
                }, 1200L)
            } catch (_: Exception) {
                try { virtualDisplay?.release() } catch (_: Exception) {}
                try { imageReader?.close() } catch (_: Exception) {}
                try { projection?.stop() } catch (_: Exception) {}
                AssistantSessionBridge.publishCapturedScreenshot(null)
                isTemporarilyHiddenForSnap = false
                if (isTrampolineOnly) {
                    finish()
                    overridePendingTransition(0, 0)
                }
            }
        }, 300L)
    }

    private fun toggleVoiceRecognition() {
        val vm = assistantViewModel ?: return
        if (vm.isListening.value) {
            stopVoiceRecognition()
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                startVoiceRecognition()
            }
        }
    }

    private fun startVoiceRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            assistantViewModel?.showStatusToast("Voice recognition is unavailable on this device.")
            return
        }
        stopVoiceRecognition()
        try {
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    assistantViewModel?.setListening(true)
                }

                override fun onBeginningOfSpeech() {
                    assistantViewModel?.setListening(true)
                }

                override fun onRmsChanged(rmsdB: Float) {
                    assistantViewModel?.updateVoiceAmplitude(rmsdB)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    assistantViewModel?.setListening(false)
                }

                override fun onError(error: Int) {
                    assistantViewModel?.setListening(false)
                }

                override fun onResults(results: Bundle?) {
                    assistantViewModel?.setListening(false)
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isNotEmpty()) {
                        assistantViewModel?.updateLiveVoiceDraft(spoken)
                        assistantViewModel?.submitQuery(chipLabel = null, customInput = spoken)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        assistantViewModel?.updateLiveVoiceDraft(partial)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            }
            assistantViewModel?.setListening(true)
            sr.startListening(recIntent)
        } catch (_: Exception) {
            assistantViewModel?.setListening(false)
        }
    }

    private fun stopVoiceRecognition() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        assistantViewModel?.setListening(false)
    }

    override fun onStop() {
        stopVoiceRecognition()
        overlayHost?.onHide()
        super.onStop()
    }

    override fun onDestroy() {
        stopVoiceRecognition()
        if (!isTrampolineOnly) {
            AssistantSessionBridge.isFallbackOverlayShowing = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        blurController?.detach()
        blurController = null
        assistantViewModel?.clearAllInMemoryContextOnHide()
        overlayHost?.onDestroy()
        overlayHost = null
        assistantViewModel = null
        super.onDestroy()
    }
}
