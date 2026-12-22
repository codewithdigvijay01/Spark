package com.example.assistant

import android.Manifest
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.example.MainActivity
import com.example.ui.theme.SparkTheme
import java.util.Locale
import java.util.function.Consumer

/**
 * PART A: Android 12+ Cross-Window Blur Controller for VoiceInteractionSession and Fallback windows.
 * - Tries Window.setBackgroundBlurRadius(12) first (requires a translucent window background).
 * - Also configures LayoutParams.blurBehindRadius = 12 (with FLAG_BLUR_BEHIND) as fallback when
 *   setBackgroundBlurRadius has no effect on a VoiceInteractionSession window.
 * - Applies blur ONLY while WindowManager.isCrossWindowBlurEnabled is true and listens live via
 *   addCrossWindowBlurEnabledListener so the translucent frosted fallback takes over immediately
 *   when battery saver or system settings disable cross-window blur.
 */
class SessionWindowBlurController(
    private val context: Context,
    private val window: Window?,
    private val blurRadius: Int = DEFAULT_BLUR_RADIUS,
    private val onBlurEnabledChanged: ((Boolean) -> Unit)? = null
) {
    companion object {
        const val DEFAULT_BLUR_RADIUS = 12
    }

    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var blurListener: Consumer<Boolean>? = null
    var isBlurCurrentlyActive: Boolean = false
        private set

    fun attach() {
        val w = window ?: return
        com.example.util.UiPrefs.init(context)
        // Always ensure a translucent window background with zero OS dim
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            attachApi31(w)
        } else {
            isBlurCurrentlyActive = false
            onBlurEnabledChanged?.invoke(false)
        }
    }

    fun refreshBlurPreference() {
        val w = window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wm = windowManager
            val systemBlurEnabled = try {
                wm?.isCrossWindowBlurEnabled == true
            } catch (_: Exception) {
                false
            }
            applyBlurStateApi31(w, systemBlurEnabled)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun attachApi31(w: Window) {
        val wm = windowManager
        val initialEnabled = try {
            wm?.isCrossWindowBlurEnabled == true
        } catch (_: Exception) {
            false
        }
        applyBlurStateApi31(w, initialEnabled)

        if (wm != null && blurListener == null) {
            val listener = Consumer<Boolean> { enabled ->
                applyBlurStateApi31(w, enabled)
            }
            blurListener = listener
            try {
                wm.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
            } catch (_: Exception) {
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    fun applyBlurStateApi31(w: Window, crossWindowBlurEnabled: Boolean) {
        val glassBlurPrefEnabled = com.example.util.UiPrefs.stateFlow.value.glassBlur
        val shouldBlur = glassBlurPrefEnabled && crossWindowBlurEnabled
        isBlurCurrentlyActive = shouldBlur

        try {
            if (!shouldBlur) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.setBackgroundBlurRadius(0)
                val lp = w.attributes
                lp.blurBehindRadius = 0
                w.attributes = lp
                onBlurEnabledChanged?.invoke(false)
                return
            }

            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val targetRadius = blurRadius.coerceIn(8, 24)
            w.setBackgroundBlurRadius(targetRadius)
            val lp = w.attributes
            lp.blurBehindRadius = targetRadius
            w.attributes = lp
        } catch (_: Exception) {
        }
        onBlurEnabledChanged?.invoke(shouldBlur)
    }

    fun detach() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wm = windowManager
            val listener = blurListener
            if (wm != null && listener != null) {
                try {
                    wm.removeCrossWindowBlurEnabledListener(listener)
                } catch (_: Exception) {
                }
            }
            blurListener = null
        }
    }
}

/**
 * Spark Everywhere VoiceInteractionSession:
 * Hosted in ComposeOverlayHost (never crashes on BackHandler, viewModel, rememberSaveable, or lifecycle).
 * Implements full-screen transparent window with live cross-window blur listener, concentric iOS light card,
 * Dynamic Glass luminance adaptation, voice input, and 300ms Snap screen capture.
 */
class SparkSession(context: Context) : VoiceInteractionSession(context) {

    private var overlayHost: ComposeOverlayHost? = null
    private var viewModel: SparkAssistantViewModel? = null
    private var blurController: SessionWindowBlurController? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastShowTimestampMs: Long = 0L
    private var isWindowConfigured: Boolean = false
    private var isSessionCurrentlyShowing: Boolean = false
    private var suppressedBecauseFallbackActive: Boolean = false

    private var isTemporarilyHiddenForSnap by mutableStateOf(false)

    override fun onCreate() {
        super.onCreate()
        if (!AssistantSessionBridge.isFallbackOverlayShowing) {
            AssistantSessionBridge.isVoiceSessionShowing = true
        }
        val host = ComposeOverlayHost(
            context = context,
            onDismiss = { finish() }
        )
        overlayHost = host
        viewModel = ViewModelProvider(
            host.owners.viewModelStore,
            host.owners.defaultViewModelProviderFactory,
            host.owners.defaultViewModelCreationExtras
        )[SparkAssistantViewModel::class.java]
    }

    override fun onCreateContentView(): View {
        // If AssistFallbackActivity is already visible, do not create or blur a second overlay on top
        if (AssistantSessionBridge.isFallbackOverlayShowing) {
            suppressedBecauseFallbackActive = true
            return View(context).apply {
                layoutParams = ViewGroup.LayoutParams(0, 0)
                visibility = View.GONE
            }
        }

        val host = overlayHost ?: ComposeOverlayHost(
            context = context,
            onDismiss = { finish() }
        ).also { overlayHost = it }

        val vm = viewModel ?: ViewModelProvider(
            host.owners.viewModelStore,
            host.owners.defaultViewModelProviderFactory,
            host.owners.defaultViewModelCreationExtras
        )[SparkAssistantViewModel::class.java].also { viewModel = it }

        configureSessionWindowIfNeeded()

        val sessionDecor = window?.window?.decorView
        return host.createView(extraRootViews = listOf(sessionDecor)) {
            SparkTheme(darkTheme = false) {
                SparkAssistantOverlayUI(
                    viewModel = vm,
                    isTemporarilyHiddenForSnap = isTemporarilyHiddenForSnap,
                    onDismiss = { hide() },
                    onRequestAttachmentPicker = { launchAttachmentPickerTrampoline() },
                    onSnapScreenRequested = { forceRetake -> handleSnapRequest(forceRetake) },
                    onToggleVoiceInput = { toggleVoiceRecognition() },
                    onGoLiveClick = { launchGoLiveInMainApp() },
                    onOpenInChat = { sessionId, prompt, answer ->
                        openConversationInMainApp(sessionId, prompt, answer)
                    }
                )
            }
        }
    }

    private fun configureSessionWindowIfNeeded() {
        if (isWindowConfigured && blurController != null) return
        val sessionWindow = window?.window ?: return
        sessionWindow.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        sessionWindow.setFormat(PixelFormat.TRANSLUCENT)
        sessionWindow.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        sessionWindow.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        sessionWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        blurController?.detach()
        blurController = SessionWindowBlurController(
            context = context,
            window = sessionWindow,
            blurRadius = SessionWindowBlurController.DEFAULT_BLUR_RADIUS
        ).also { it.attach() }
        isWindowConfigured = true
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Prevent double-open if AssistFallbackActivity is already showing
        if (AssistantSessionBridge.isFallbackOverlayShowing) {
            suppressedBecauseFallbackActive = true
            hide()
            return
        }

        suppressedBecauseFallbackActive = false
        AssistantSessionBridge.isVoiceSessionShowing = true
        val now = System.currentTimeMillis()
        val expectingContext = (showFlags and (SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT)) != 0

        configureSessionWindowIfNeeded()
        blurController?.refreshBlurPreference()

        // If onShow() is called again by the OS while already showing, do NOT re-trigger blur or launch animation
        if (isSessionCurrentlyShowing || (now - lastShowTimestampMs < 600L && lastShowTimestampMs > 0L)) {
            lastShowTimestampMs = now
            viewModel?.onSessionRefreshed(expectingContext)
            return
        }

        isSessionCurrentlyShowing = true
        lastShowTimestampMs = now
        isTemporarilyHiddenForSnap = false

        val sessionDecor = window?.window?.decorView
        overlayHost?.onShow(extraRootViews = listOf(sessionDecor))
        viewModel?.onSessionShown(expectingContext)

        if (AssistantPreferences.isStartWithMicEnabled(context)) {
            mainHandler.postDelayed({
                if (overlayHost != null && isSessionCurrentlyShowing) {
                    startVoiceRecognitionIfPermitted()
                }
            }, 220L)
        }
    }

    override fun onHandleAssist(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        super.onHandleAssist(data, structure, content)
        if (suppressedBecauseFallbackActive || AssistantSessionBridge.isFallbackOverlayShowing) {
            AssistantSessionBridge.publishForwardedAssistStructure(structure)
        } else {
            viewModel?.onAssistStructureReceived(structure)
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (suppressedBecauseFallbackActive || AssistantSessionBridge.isFallbackOverlayShowing) {
            AssistantSessionBridge.publishForwardedAssistScreenshot(screenshot)
        } else {
            viewModel?.onScreenshotReceived(screenshot, isSnapRetake = false)
        }
    }

    /**
     * PART E: Snap attaches the screen:
     * - The assist screenshot if present;
     * - Otherwise, or on "Retake", hide the overlay for 300ms and grab one frame with MediaProjection
     *   (consent through the trampoline activity).
     */
    private fun handleSnapRequest(forceRetake: Boolean) {
        val vm = viewModel ?: return
        val attachedFromAssist = vm.attachExistingAssistScreenshotOrNeedsCapture(forceRetake)
        if (attachedFromAssist) {
            return
        }

        // Hide the overlay for 300ms and launch the MediaProjection single-frame capture trampoline
        isTemporarilyHiddenForSnap = true
        mainHandler.postDelayed({
            try {
                val intent = Intent(context, AssistFallbackActivity::class.java).apply {
                    putExtra(
                        AssistFallbackActivity.EXTRA_TRAMPOLINE_ACTION,
                        AssistFallbackActivity.ACTION_CAPTURE_SCREEN_ONCE
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                isTemporarilyHiddenForSnap = false
                vm.showStatusToast("Unable to start screen capture.")
            }
            // Restore the overlay visibility after the 300ms window
            mainHandler.postDelayed({
                isTemporarilyHiddenForSnap = false
            }, 350L)
        }, 300L)
    }

    private fun launchAttachmentPickerTrampoline() {
        try {
            val intent = Intent(context, AssistFallbackActivity::class.java).apply {
                putExtra(
                    AssistFallbackActivity.EXTRA_TRAMPOLINE_ACTION,
                    AssistFallbackActivity.ACTION_PICK_ATTACHMENTS
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun launchGoLiveInMainApp() {
        try {
            com.example.assistant.live.SparkLiveDiag.logLiveButtonHandler("SparkSession.onGoLiveClick")
            com.example.assistant.live.SparkLiveDiag.logSessionHide("SparkSession.launchGoLiveInMainApp")
            hide()
            val intent = com.example.assistant.live.LiveConsentActivity.createLaunchIntent(context)
            com.example.assistant.live.SparkLiveDiag.logStartActivity("SparkSession", intent)
            context.startActivity(intent)
        } catch (e: Exception) {
            com.example.assistant.live.SparkLiveDiag.logError("SparkSession.launchGoLiveInMainApp", e)
            viewModel?.showStatusToast("Unable to start Spark Live: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun openConversationInMainApp(sessionId: String?, prompt: String?, answer: String?) {
        try {
            val openChatIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = if (!sessionId.isNullOrBlank()) {
                    Uri.parse("spark://chat/session?id=$sessionId")
                } else {
                    Uri.parse("spark://chat/new")
                }
                putExtra("extra_quick_ask_session_id", sessionId)
                putExtra("extra_quick_ask_prompt", prompt)
                putExtra("extra_quick_ask_answer", answer)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(openChatIntent)
            hide()
        } catch (_: Exception) {
        }
    }

    private fun toggleVoiceRecognition() {
        val vm = viewModel ?: return
        if (vm.isListening.value) {
            stopVoiceRecognition()
        } else {
            startVoiceRecognitionIfPermitted()
        }
    }

    private fun startVoiceRecognitionIfPermitted() {
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMicPerm) {
            try {
                val intent = Intent(context, AssistFallbackActivity::class.java).apply {
                    putExtra(
                        AssistFallbackActivity.EXTRA_TRAMPOLINE_ACTION,
                        AssistFallbackActivity.ACTION_REQUEST_MIC_PERMISSION
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
            }
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            viewModel?.showStatusToast("Voice recognition is unavailable on this device.")
            return
        }

        stopVoiceRecognition()

        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    viewModel?.setListening(true)
                }

                override fun onBeginningOfSpeech() {
                    viewModel?.setListening(true)
                }

                override fun onRmsChanged(rmsdB: Float) {
                    viewModel?.updateVoiceAmplitude(rmsdB)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    viewModel?.setListening(false)
                }

                override fun onError(error: Int) {
                    viewModel?.setListening(false)
                }

                override fun onResults(results: Bundle?) {
                    viewModel?.setListening(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isNotEmpty()) {
                        viewModel?.updateLiveVoiceDraft(spoken)
                        viewModel?.submitQuery(chipLabel = null, customInput = spoken)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        viewModel?.updateLiveVoiceDraft(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            }
            viewModel?.setListening(true)
            recognizer.startListening(recognizerIntent)
        } catch (_: Exception) {
            viewModel?.setListening(false)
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
        viewModel?.setListening(false)
    }

    override fun onHide() {
        stopVoiceRecognition()
        isSessionCurrentlyShowing = false
        suppressedBecauseFallbackActive = false
        AssistantSessionBridge.isVoiceSessionShowing = false
        isTemporarilyHiddenForSnap = false
        viewModel?.clearAllInMemoryContextOnHide()
        overlayHost?.onHide()
        super.onHide()
    }

    override fun onDestroy() {
        stopVoiceRecognition()
        isSessionCurrentlyShowing = false
        suppressedBecauseFallbackActive = false
        isWindowConfigured = false
        AssistantSessionBridge.isVoiceSessionShowing = false
        mainHandler.removeCallbacksAndMessages(null)
        blurController?.detach()
        blurController = null
        viewModel?.clearAllInMemoryContextOnHide()
        overlayHost?.onDestroy()
        overlayHost = null
        viewModel = null
        super.onDestroy()
    }
}
