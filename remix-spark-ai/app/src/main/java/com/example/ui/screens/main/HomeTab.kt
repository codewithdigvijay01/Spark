package com.example.ui.screens.main

import android.Manifest
import com.example.ui.components.drawMonochromeSparkSymbol
import com.example.ui.theme.sparkLayeredShadow
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.example.ui.quickask.QuickAskActivity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.assistant.AssistSettingsActivity
import com.example.assistant.AssistantPreferences
import com.example.ui.components.GlassLevel
import com.example.ui.components.GlassSurface
import com.example.ui.components.OrbState
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.theme.PlusJakartaSans
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class QuickPromptChip(
    val id: String,
    val label: String,
    val prompt: String,
    val icon: ImageVector
)

data class DiscoverToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    @DrawableRes val imageResId: Int,
    val isFeaturedGoldStar: Boolean,
    val icon: ImageVector,
    val gradientColors: List<Color>,
    val accentColor: Color
)

private val ROTATING_PLACEHOLDERS = listOf(
    "Ask me anything...",
    "Explain black holes simply",
    "Plan my study week"
)

// Tracks whether the first-run staggered entrance has already played in this app launch
private var hasPlayedHomeFirstEntrance = false

internal fun resetHomeFirstEntranceForTest() {
    hasPlayedHomeFirstEntrance = false
}

@Composable
fun HomeTab(
    firstName: String,
    photoUrl: String?,
    initialLetter: String,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    selectedChipId: String?,
    onChipSelected: (QuickPromptChip) -> Unit,
    onSendToChat: (String) -> Unit,
    modifier: Modifier = Modifier,
    isGuest: Boolean = firstName.equals("Guest", ignoreCase = true),
    onUserSignedIn: () -> Unit = {},
    onOpenSidebar: () -> Unit = {},
    onSendPendingMessage: (String, List<HomeAttachment>, Boolean, SelectedTool?) -> Unit = { _, _, _, _ -> },
    onSheetVisibilityChanged: (Boolean) -> Unit = {},
    onOpenImageStudio: () -> Unit = {},
    onOpenExplore: () -> Unit = {},
    onOpenExploreWithSearch: () -> Unit = {},
    onScrollDirectionChanged: (Boolean) -> Unit = {},
    scrollToTopTrigger: Int = 0,
    isHomeTabActive: Boolean = true,
    homeViewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val prefs by com.example.util.UiPrefs.stateFlow.collectAsState()
    val reduceMotion = prefs.reduceMotion || com.example.util.UiPrefs.shouldReduceMotionOrBatterySaver(context)

    val scrollState = rememberScrollState()
    val chipsScrollState = rememberScrollState()
    val discoverListState = rememberLazyListState()
    val discoverSnapFling = rememberSnapFlingBehavior(lazyListState = discoverListState)

    // Scroll to top with a spring when the user re-taps the selected Home tab
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            scrollState.animateScrollTo(
                value = 0,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 300f)
            )
            onScrollDirectionChanged(false)
        }
    }

    // Track vertical scroll direction to minimize/expand the floating tab bar
    var previousScrollY by remember { mutableIntStateOf(0) }
    LaunchedEffect(scrollState.value, isHomeTabActive) {
        if (!isHomeTabActive) return@LaunchedEffect
        val currentY = scrollState.value
        val delta = currentY - previousScrollY
        if (currentY <= 12) {
            onScrollDirectionChanged(false)
        } else if (delta > 10) {
            onScrollDirectionChanged(true)
        } else if (delta < -10) {
            onScrollDirectionChanged(false)
        }
        previousScrollY = currentY
    }

    // Collect ViewModel state
    val selectedTool by homeViewModel.selectedTool.collectAsState()
    val isWebSearchEnabled by homeViewModel.isWebSearchEnabled.collectAsState()
    val attachments by homeViewModel.attachments.collectAsState()
    val isGuestNoticeDismissed by homeViewModel.isGuestNoticeDismissed.collectAsState()
    val showGuestSignInSheet by homeViewModel.showGuestSignInSheet.collectAsState()
    val showAttachSheet by homeViewModel.showAttachSheet.collectAsState()
    val isListening by homeViewModel.isListening.collectAsState()
    val voiceAmplitude by homeViewModel.voiceAmplitude.collectAsState()
    val statusMessage by homeViewModel.statusMessage.collectAsState()
    var showNotificationsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(prefs.customToolsEnabled) {
        if (prefs.customToolsEnabled) {
            com.example.data.tools.CustomToolsEngine.initializeIfNeeded(context)
        }
    }
    val customTools by com.example.data.tools.CustomToolsEngine.customTools.collectAsState()
    var pendingUntrustedHomeTool by remember { mutableStateOf<com.example.data.tools.CustomToolModel?>(null) }
    var activeHomeCustomTool by remember { mutableStateOf<com.example.data.tools.CustomToolModel?>(null) }

    val isAnyHomeSheetOpen = showAttachSheet ||
        showGuestSignInSheet ||
        showNotificationsSheet ||
        pendingUntrustedHomeTool != null ||
        activeHomeCustomTool != null
    LaunchedEffect(isAnyHomeSheetOpen) {
        onSheetVisibilityChanged(isAnyHomeSheetOpen)
    }

    // Close any open sheet in HomeTab first on Back
    BackHandler(enabled = isHomeTabActive && isAnyHomeSheetOpen) {
        when {
            showAttachSheet -> homeViewModel.setShowAttachSheet(false)
            showGuestSignInSheet -> homeViewModel.setShowGuestSignInSheet(false)
            showNotificationsSheet -> showNotificationsSheet = false
            pendingUntrustedHomeTool != null -> pendingUntrustedHomeTool = null
            activeHomeCustomTool != null -> activeHomeCustomTool = null
        }
    }

    // Maintain TextFieldValue so typewriter autofill places cursor cleanly at the end
    var textFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = inputText,
                selection = TextRange(inputText.length)
            )
        )
    }

    LaunchedEffect(inputText) {
        if (inputText != textFieldValue.text) {
            textFieldValue = TextFieldValue(
                text = inputText,
                selection = TextRange(inputText.length)
            )
        }
    }

    var isInputFocused by remember { mutableStateOf(false) }
    var borderPulseTrigger by remember { mutableStateOf(false) }
    var typewriterJob by remember { mutableStateOf<Job?>(null) }

    val borderPulseAlpha by animateFloatAsState(
        targetValue = if (borderPulseTrigger) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "input_border_pulse"
    )

    // Auto-reset border pulse after flashing once
    LaunchedEffect(borderPulseTrigger) {
        if (borderPulseTrigger) {
            delay(380)
            borderPulseTrigger = false
        }
    }

    // Auto-clear status toast after 3.2 seconds
    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(3200)
            homeViewModel.showStatusMessage(null)
        }
    }

    // 6) Clipboard chip on Home: check only clipboard description (do NOT read the data yet).
    var showClipboardChip by remember { mutableStateOf(false) }
    val clipboardManager = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("spark_app_prefs", Context.MODE_PRIVATE)
        val lastDismissed = prefs.getLong("clipboard_chip_dismissed_ms", 0L)
        val now = System.currentTimeMillis()
        val tenMinutesMs = 10 * 60 * 1000L

        if (now - lastDismissed > tenMinutesMs) {
            val hasText = clipboardManager?.hasPrimaryClip() == true &&
                (clipboardManager.primaryClipDescription?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                 clipboardManager.primaryClipDescription?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
            showClipboardChip = hasText
        }
    }

    // PART D: "Make Spark your assistant" card state (shown until ROLE_ASSISTANT is held or dismissed)
    val lifecycleOwner = LocalLifecycleOwner.current
    var showMakeAssistantCard by remember {
        mutableStateOf(
            !AssistantPreferences.isAssistantRoleHeld(context) &&
                !AssistantPreferences.isHomeCardDismissed(context)
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                showMakeAssistantCard =
                    !AssistantPreferences.isAssistantRoleHeld(context) &&
                        !AssistantPreferences.isHomeCardDismissed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 5) GUEST MODE: Show sign-in glass bottom sheet 1.5s after Home appears, once per launch (survives rotation)
    LaunchedEffect(isGuest, isHomeTabActive) {
        if (isGuest && isHomeTabActive) {
            delay(1500)
            if (isGuest && isHomeTabActive) {
                homeViewModel.triggerLaunchGuestSheetIfNeeded()
            }
        } else if (!isGuest) {
            homeViewModel.setShowGuestSignInSheet(false)
        }
    }

    // 6) Rotating input placeholder every 3s
    var placeholderIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(textFieldValue.text.isEmpty()) {
        while (textFieldValue.text.isEmpty()) {
            delay(3000)
            placeholderIndex = (placeholderIndex + 1) % ROTATING_PLACEHOLDERS.size
        }
    }

    // Time-based subtitle ("Good morning, how can I help you?")
    val timeBasedSubtitle = remember { resolveTimeBasedSubtitle() }

    // 3) Typewriter Autofill helper (max 400ms, cursor at end, keyboard opens, border pulses once)
    val triggerAutofill: (String, String, String) -> Unit = { id, label, prompt ->
        typewriterJob?.cancel()
        homeViewModel.selectTool(SelectedTool(id = id, label = label, prompt = prompt))
        borderPulseTrigger = true
        try {
            focusRequester.requestFocus()
            keyboardController?.show()
        } catch (_: Exception) {
        }
        typewriterJob = coroutineScope.launch {
            val steps = 14
            val stepDelay = 22L // 14 * 22ms = 308ms (< 400ms max)
            for (i in 1..steps) {
                val charCount = ((prompt.length * i) / steps).coerceAtMost(prompt.length)
                val partial = prompt.substring(0, charCount)
                textFieldValue = TextFieldValue(
                    text = partial,
                    selection = TextRange(partial.length)
                )
                onInputTextChange(partial)
                delay(stepDelay)
            }
            textFieldValue = TextFieldValue(
                text = prompt,
                selection = TextRange(prompt.length)
            )
            onInputTextChange(prompt)
        }
    }

    // 4) ATTACH Launchers: Photo Picker, Camera, File Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val validItems = mutableListOf<HomeAttachment>()
            var errorShown = false
            uris.forEachIndexed { idx, uri ->
                val (att, err) = resolvePickedAttachment(
                    context = context,
                    uri = uri,
                    fallbackName = "Photo ${idx + 1}",
                    isImageHint = true
                )
                if (att != null) {
                    validItems.add(att)
                } else if (!errorShown) {
                    errorShown = true
                    homeViewModel.showStatusMessage(err ?: "Unsupported file")
                }
            }
            if (validItems.isNotEmpty()) {
                homeViewModel.addAttachments(validItems)
            }
        }
    }

    val takePicturePreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            val savedUri = saveCameraBitmapToCache(context, bitmap)
            if (savedUri != null) {
                val (att, err) = resolvePickedAttachment(
                    context = context,
                    uri = savedUri,
                    fallbackName = "Camera Photo.jpg",
                    isImageHint = true
                )
                if (att != null) {
                    homeViewModel.addAttachments(listOf(att))
                } else {
                    homeViewModel.showStatusMessage(err ?: "Unsupported file")
                }
            } else {
                homeViewModel.showStatusMessage("Could not save camera photo.")
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            takePicturePreviewLauncher.launch(null)
        } else {
            homeViewModel.showStatusMessage("Camera permission is needed to take photos.")
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val (att, err) = resolvePickedAttachment(
                context = context,
                uri = uri,
                fallbackName = "Document",
                isImageHint = false
            )
            if (att != null) {
                homeViewModel.addAttachments(listOf(att))
            } else {
                homeViewModel.showStatusMessage(err ?: "Unsupported file")
            }
        }
    }

    // 4) MIC SpeechRecognizer setup with live partial results
    val speechRecognizer = remember(context) {
        try {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    val baseTextBeforeSpeech = remember { mutableStateOf("") }

    DisposableEffect(speechRecognizer) {
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                homeViewModel.setListening(true)
            }

            override fun onBeginningOfSpeech() {
                homeViewModel.setListening(true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                homeViewModel.updateVoiceAmplitude(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                homeViewModel.setListening(false)
            }

            override fun onError(error: Int) {
                homeViewModel.setListening(false)
                val friendlyError = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Tap the mic to try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network unavailable for voice recognition."
                    else -> "Voice input stopped."
                }
                homeViewModel.showStatusMessage(friendlyError)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    val combined = if (baseTextBeforeSpeech.value.isBlank()) {
                        spoken
                    } else {
                        "${baseTextBeforeSpeech.value.trimEnd()} $spoken"
                    }
                    textFieldValue = TextFieldValue(
                        text = combined,
                        selection = TextRange(combined.length)
                    )
                    onInputTextChange(combined)
                }
                homeViewModel.setListening(false)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partialMatches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = partialMatches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    val combined = if (baseTextBeforeSpeech.value.isBlank()) {
                        spoken
                    } else {
                        "${baseTextBeforeSpeech.value.trimEnd()} $spoken"
                    }
                    textFieldValue = TextFieldValue(
                        text = combined,
                        selection = TextRange(combined.length)
                    )
                    onInputTextChange(combined)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

        speechRecognizer?.setRecognitionListener(listener)
        onDispose {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
        }
    }

    val startVoiceListening: () -> Unit = {
        if (speechRecognizer == null) {
            homeViewModel.showStatusMessage("Speech recognition is not available on this device.")
        } else {
            try {
                baseTextBeforeSpeech.value = textFieldValue.text
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                homeViewModel.setListening(true)
                speechRecognizer.startListening(intent)
            } catch (_: Exception) {
                homeViewModel.setListening(false)
                homeViewModel.showStatusMessage("Unable to start voice input right now.")
            }
        }
    }

    val stopVoiceListening: () -> Unit = {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        homeViewModel.setListening(false)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startVoiceListening()
        } else {
            homeViewModel.showStatusMessage("Microphone permission denied. Enable it to use voice input.")
        }
    }

    // PART F: First entrance (once per launch) staggered by 60ms with spring(0.82, 300):
    // 1) avatar and bell (fade + scale 0.9)
    // 2) orb (scale 0.9 to 1)
    // 3) greeting (rise 12dp)
    // 4) assistant card
    // 5) input card
    // 6) chips
    // 7) section header
    // 8) cards
    // Returning to the tab (or reduceMotion/battery saver) only fades.
    val isFirstLaunchEntrance = remember { !hasPlayedHomeFirstEntrance }
    val shouldStaggerEntrance = isFirstLaunchEntrance && !reduceMotion

    var step1AvatarBellVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step2OrbVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step3GreetingVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step4AssistantCardVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step5InputCardVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step6ChipsVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step7SectionHeaderVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var step8DiscoverCardsVisible by remember { mutableStateOf(!shouldStaggerEntrance) }
    var returnTabFadeVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        returnTabFadeVisible = true
        if (shouldStaggerEntrance) {
            hasPlayedHomeFirstEntrance = true
            step1AvatarBellVisible = true
            delay(60)
            step2OrbVisible = true
            delay(60)
            step3GreetingVisible = true
            delay(60)
            step4AssistantCardVisible = true
            delay(60)
            step5InputCardVisible = true
            delay(60)
            step6ChipsVisible = true
            delay(60)
            step7SectionHeaderVisible = true
            delay(60)
            step8DiscoverCardsVisible = true
        } else {
            hasPlayedHomeFirstEntrance = true
            step1AvatarBellVisible = true
            step2OrbVisible = true
            step3GreetingVisible = true
            step4AssistantCardVisible = true
            step5InputCardVisible = true
            step6ChipsVisible = true
            step7SectionHeaderVisible = true
            step8DiscoverCardsVisible = true
        }
    }

    val entranceSpringFloat = remember {
        spring<Float>(dampingRatio = 0.82f, stiffness = 300f)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rise12Px = with(density) { 12.dp.toPx() }

    val returnTabAlpha by animateFloatAsState(
        targetValue = if (returnTabFadeVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "home_return_tab_alpha"
    )

    // 1. Avatar and bell: fade + scale 0.9 -> 1.0
    val topAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step1AvatarBellVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_top_alpha"
    )
    val topScale by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 1f else if (step1AvatarBellVisible) 1f else 0.9f,
        animationSpec = entranceSpringFloat,
        label = "home_top_scale"
    )

    // 2. Orb: fade + scale 0.9 -> 1.0
    val orbAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step2OrbVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_orb_alpha"
    )
    val orbScale by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 1f else if (step2OrbVisible) 1f else 0.9f,
        animationSpec = entranceSpringFloat,
        label = "home_orb_scale"
    )

    // 3. Greeting: fade + rise 12dp
    val greetingAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step3GreetingVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_greeting_alpha"
    )
    val greetingSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step3GreetingVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_greeting_slide"
    )

    // 4. Assistant card: fade + rise 12dp
    val assistantCardAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step4AssistantCardVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_assistant_alpha"
    )
    val assistantCardSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step4AssistantCardVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_assistant_slide"
    )

    // 5. Input card: fade + rise 12dp
    val inputAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step5InputCardVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_input_alpha"
    )
    val inputSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step5InputCardVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_input_slide"
    )

    // 6. Chips: fade + rise 12dp
    val chipsAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step6ChipsVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_chips_alpha"
    )
    val chipsSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step6ChipsVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_chips_slide"
    )

    // 7. Section header: fade + rise 12dp
    val sectionHeaderAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step7SectionHeaderVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_section_header_alpha"
    )
    val sectionHeaderSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step7SectionHeaderVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_section_header_slide"
    )

    // 8. Discover cards: fade + rise 12dp
    val toolsAlpha by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) returnTabAlpha else if (step8DiscoverCardsVisible) 1f else 0f,
        animationSpec = entranceSpringFloat,
        label = "home_tools_alpha"
    )
    val toolsSlide by animateFloatAsState(
        targetValue = if (!shouldStaggerEntrance) 0f else if (step8DiscoverCardsVisible) 0f else rise12Px,
        animationSpec = entranceSpringFloat,
        label = "home_tools_slide"
    )

    // 3) Quick Prompt Chips with short autofill prompts
    val chips = remember {
        listOf(
            QuickPromptChip(
                id = "image_edit",
                label = "Image edit",
                prompt = "Edit this image and enhance it with: ",
                icon = LucideIcons.Wand
            ),
            QuickPromptChip(
                id = "generate_prompt",
                label = "Generate prompt",
                prompt = "Write a detailed AI prompt for: ",
                icon = LucideIcons.Sparkles
            ),
            QuickPromptChip(
                id = "deep_research",
                label = "Deep research",
                prompt = "Do deep research and give a structured report on: ",
                icon = LucideIcons.Search
            ),
            QuickPromptChip(
                id = "rewrite",
                label = "Rewrite",
                prompt = "Rewrite this clearly and make it sound polished: ",
                icon = LucideIcons.PenLine
            ),
            QuickPromptChip(
                id = "translate",
                label = "Translate",
                prompt = "Translate the following text naturally into: ",
                icon = LucideIcons.Languages
            ),
            QuickPromptChip(
                id = "homework",
                label = "Homework",
                prompt = "Solve this step by step and explain simply: ",
                icon = LucideIcons.GraduationCap
            )
        )
    }

    // 2) 6 Discover Cards in exact requested order:
    // Image Generator, Homework Solver, Generate a prompt, Deep Research, Code Helper, Script Writer
    val discoverTools = remember {
        listOf(
            DiscoverToolItem(
                id = "image_generator",
                title = "Image Generator",
                subtitle = "Turn words into studio art",
                prompt = "Create a stunning image of ",
                imageResId = R.drawable.card_image_generator,
                isFeaturedGoldStar = true,
                icon = LucideIcons.Wand,
                gradientColors = listOf(
                    Color(0xFF0F4C5C),
                    Color(0xFF1B7A78),
                    Color(0xFF0A2438)
                ),
                accentColor = Color(0xFF5EEAD4)
            ),
            DiscoverToolItem(
                id = "homework_solver",
                title = "Homework Solver",
                subtitle = "Step-by-step explanations",
                prompt = "Solve this step by step and explain simply: ",
                imageResId = R.drawable.card_homework_solver,
                isFeaturedGoldStar = false,
                icon = LucideIcons.Calculator,
                gradientColors = listOf(
                    Color(0xFF312E81),
                    Color(0xFF4C1D95),
                    Color(0xFF0F172A)
                ),
                accentColor = Color(0xFFC084FC)
            ),
            DiscoverToolItem(
                id = "generate_prompt",
                title = "Generate a prompt",
                subtitle = "Craft powerful AI prompts",
                prompt = "Write a detailed AI prompt for: ",
                imageResId = R.drawable.card_generate_prompt,
                isFeaturedGoldStar = false,
                icon = LucideIcons.Terminal,
                gradientColors = listOf(
                    Color(0xFF064E3B),
                    Color(0xFF0D9488),
                    Color(0xFF071A1E)
                ),
                accentColor = Color(0xFF34D399)
            ),
            DiscoverToolItem(
                id = "deep_research",
                title = "Deep Research",
                subtitle = "In-depth structured reports",
                prompt = "Do deep research and give a structured report on: ",
                imageResId = R.drawable.card_deep_research,
                isFeaturedGoldStar = true,
                icon = LucideIcons.Search,
                gradientColors = listOf(
                    Color(0xFF0C4A6E),
                    Color(0xFF1D4ED8),
                    Color(0xFF071326)
                ),
                accentColor = Color(0xFF38BDF8)
            ),
            DiscoverToolItem(
                id = "code_helper",
                title = "Code Helper",
                subtitle = "Clean code & fast debugging",
                prompt = "Write clean working code and explain it for: ",
                imageResId = R.drawable.card_code_helper,
                isFeaturedGoldStar = false,
                icon = LucideIcons.Code,
                gradientColors = listOf(
                    Color(0xFF3B0764),
                    Color(0xFF4338CA),
                    Color(0xFF090D1A)
                ),
                accentColor = Color(0xFF818CF8)
            ),
            DiscoverToolItem(
                id = "script_writer",
                title = "Script Writer",
                subtitle = "Catchy hooks & video scripts",
                prompt = "Write a catchy script for: ",
                imageResId = R.drawable.card_script_writer,
                isFeaturedGoldStar = false,
                icon = LucideIcons.Clapperboard,
                gradientColors = listOf(
                    Color(0xFF701A75),
                    Color(0xFF9D174D),
                    Color(0xFF0F1021)
                ),
                accentColor = Color(0xFFF472B6)
            )
        )
    }

    // Keep Discover cards crisp and steady with zero continuous background zoom loops
    val slowCardZoom = 1.0f

    val isTypingActive = isInputFocused && textFieldValue.text.isNotEmpty()
    val canSend = textFieldValue.text.isNotBlank() || attachments.isNotEmpty()

    // Paper plane fly-out animation state on Send
    var sendFlyTrigger by remember { mutableStateOf(false) }
    val sendPlaneFlyProgress by animateFloatAsState(
        targetValue = if (sendFlyTrigger && !reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "send_plane_fly_progress"
    )
    LaunchedEffect(sendFlyTrigger) {
        if (sendFlyTrigger) {
            delay(200)
            sendFlyTrigger = false
        }
    }

    // Send action handler: fires CONFIRM haptic, animates paper plane flying out, collapses text with a spring,
    // creates PendingMessage(text, attachments, webSearch, selectedTool), hides keyboard, and hands off to Chat
    val performSendAction: () -> Unit = {
        if (canSend) {
            com.example.util.SparkHaptics.confirm(view, context)
            sendFlyTrigger = true
            if (isListening) {
                stopVoiceListening()
            }
            val rawText = textFieldValue.text.trim()
            val currentAttachments = attachments.toList()
            val currentWebSearch = isWebSearchEnabled
            val currentTool = selectedTool
            val effectiveText = when {
                rawText.isNotEmpty() -> rawText
                currentTool != null -> currentTool.prompt.trim()
                else -> ""
            }

            textFieldValue = TextFieldValue("", TextRange.Zero)
            onInputTextChange("")
            homeViewModel.clearAfterSend()
            coroutineScope.launch {
                kotlinx.coroutines.yield()
                keyboardController?.hide()
                focusManager.clearFocus()
            }
            onSendPendingMessage(effectiveText, currentAttachments, currentWebSearch, currentTool)
            onSendToChat(effectiveText)
        }
    }

    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val collapseThresholdPx = with(density) { 24.dp.toPx() }
    val isHeaderCollapsed by remember {
        derivedStateOf { scrollState.value > collapseThresholdPx }
    }
    val uiPrefsHome by com.example.util.UiPrefs.stateFlow.collectAsState()
    val homeStrings = com.example.util.sparkStrings()
    val greetingName = remember(uiPrefsHome.nickname, isGuest, firstName, homeStrings.guestName) {
        val nick = uiPrefsHome.nickname.trim()
        when {
            nick.isNotBlank() -> nick
            isGuest || firstName.isBlank() -> homeStrings.guestName
            else -> firstName
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bgGradient)
            .testTag("home_tab_root")
    ) {
        BlurBackdropBox(
            isBlurred = showAttachSheet || showGuestSignInSheet || showNotificationsSheet,
            modifier = Modifier.fillMaxSize()
        ) {
            // PART C (Step 1) & PART G: White/Dark base + 3 half-circle shapes cut by screen edges (only Haze source)
            SparkHalfCircleBackground(
                scrollY = scrollState.value,
                isTyping = isTypingActive,
                isListening = isListening
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
            ) {
                // Header (pinned at top; after 24dp of scroll turns into compact frosted header with hairline below)
                MainTopBar(
                    greetingName = greetingName,
                    isGuest = isGuest,
                    photoUrl = photoUrl,
                    initialLetter = initialLetter,
                    isScrolled = isHeaderCollapsed,
                    onGuestSignInClick = {
                        homeViewModel.setShowGuestSignInSheet(true)
                    },
                    onOpenSidebar = onOpenSidebar,
                    onBellClick = {
                        showNotificationsSheet = true
                    },
                    modifier = Modifier.graphicsLayer {
                        alpha = topAlpha
                        scaleX = topScale
                        scaleY = topScale
                    }
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(4.dp))

                    // Center 3D Glass Orb (Step 2 of stagger: scale 0.9 to 1)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.graphicsLayer {
                            alpha = orbAlpha
                            scaleX = orbScale
                            scaleY = orbScale
                        }
                    ) {
                        SparkHomeHeroOrb(
                            scrollY = scrollState.value,
                            isListening = isListening,
                            isTyping = isTypingActive,
                            voiceAmplitude = voiceAmplitude
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Greeting ("Hello, <first name>" 32sp semibold -0.6) + Time-Based Subtitle (17sp secondary) (Step 3 of stagger: rise 12dp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer {
                            alpha = greetingAlpha
                            translationY = greetingSlide
                        }
                    ) {
                        Text(
                            text = "${homeStrings.hello}, $greetingName",
                            style = com.example.ui.theme.SparkIosTypography.greetingHero,
                            color = if (tokens.isDark) tokens.text else tokens.iosPrimaryText,
                            modifier = Modifier.testTag("home_greeting_title")
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = timeBasedSubtitle,
                            style = com.example.ui.theme.SparkIosTypography.body,
                            color = if (tokens.isDark) tokens.secondary else tokens.iosSecondaryText,
                            modifier = Modifier.testTag("home_greeting_subtitle")
                        )

                        // Dismissible Guest Mode Notice under subtitle
                        AnimatedVisibility(
                            visible = isGuest && !isGuestNoticeDismissed,
                            enter = fadeIn(tween(250)) + slideInVertically { -it / 2 },
                            exit = fadeOut(tween(200)) + slideOutVertically { -it / 2 }
                        ) {
                            val pillShape = com.example.ui.theme.SquirclePill
                            Row(
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .sparkHomeGlass(
                                        tokens = tokens,
                                        shape = pillShape
                                    )
                                    .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                                    .testTag("guest_mode_notice"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(tokens.accentStart)
                                )
                                Text(
                                    text = "Guest mode: chats are temporary and won't be saved",
                                    style = com.example.ui.theme.SparkIosTypography.caption,
                                    fontWeight = FontWeight.Medium,
                                    color = tokens.secondary,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                PressScaleBox(
                                    onClick = {
                                        homeViewModel.dismissGuestNotice()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 36.dp)
                                        .testTag("dismiss_guest_notice_button")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(tokens.hairline),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = LucideIcons.Close,
                                                contentDescription = "Dismiss guest notice",
                                                tint = tokens.secondary,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Clipboard chip on Home: "Clipboard has text - Ask Spark" with an x
                    AnimatedVisibility(
                        visible = showClipboardChip,
                        enter = fadeIn(tween(250)) + slideInVertically { -it / 2 },
                        exit = fadeOut(tween(200)) + slideOutVertically { -it / 2 }
                    ) {
                        val pillShape = com.example.ui.theme.SquirclePill
                        Row(
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                                .sparkHomeGlass(
                                    tokens = tokens,
                                    shape = pillShape
                                )
                                .clickable {
                                    // Read clipboard ONLY when the chip is tapped!
                                    val clipText = try {
                                        clipboardManager?.primaryClip?.getItemAt(0)?.text?.toString()
                                    } catch (_: Exception) { null }

                                    if (!clipText.isNullOrBlank()) {
                                        showClipboardChip = false
                                        val quickIntent = Intent(context, QuickAskActivity::class.java).apply {
                                            putExtra(QuickAskActivity.EXTRA_SELECTED_TEXT, clipText)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        }
                                        context.startActivity(quickIntent)
                                    }
                                }
                                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                .testTag("home_clipboard_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(tokens.accentStart)
                            )
                            Text(
                                text = "Clipboard has text • Ask Spark",
                                style = com.example.ui.theme.SparkIosTypography.caption,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.text
                            )
                            PressScaleBox(
                                onClick = {
                                    showClipboardChip = false
                                    val appPrefs = context.getSharedPreferences("spark_app_prefs", Context.MODE_PRIVATE)
                                    appPrefs.edit().putLong("clipboard_chip_dismissed_ms", System.currentTimeMillis()).apply()
                                },
                                shape = CircleShape,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 36.dp)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(tokens.hairline),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = LucideIcons.Close,
                                            contentDescription = "Dismiss clipboard chip",
                                            tint = tokens.secondary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // PART A: ASSISTANT CARD
                    // "Make Spark your assistant" card: glass, 24dp squircle, height about 72dp.
                    // Left a 40dp squircle tile with the blue-to-violet gradient and a white sparkles icon
                    // (a soft shine sweeps across it every 8s). Title 17sp semibold, one-line subtitle
                    // 14sp secondary ("Hold the power button to summon Spark...").
                    // Right: a 28dp gray circle with an x. Tap opens the assistant setup;
                    // x or a swipe left dismisses it with a spring. Shown until the role is held.
                    AnimatedVisibility(
                        visible = showMakeAssistantCard,
                        enter = fadeIn(tween(260)) + slideInVertically { -it / 3 },
                        exit = slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 320f),
                            targetOffsetX = { -it }
                        ) + shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 320f)
                        ) + fadeOut(tween(180))
                    ) {
                        MakeSparkAssistantGlassCard(
                            reduceMotion = reduceMotion,
                            onCardClick = {
                                val setupIntent = Intent(context, AssistSettingsActivity::class.java)
                                context.startActivity(setupIntent)
                            },
                            onDismiss = {
                                AssistantPreferences.setHomeCardDismissed(context, true)
                                showMakeAssistantCard = false
                            },
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                                .graphicsLayer {
                                    alpha = assistantCardAlpha
                                    translationY = assistantCardSlide
                                }
                        )
                    }

                    // Friendly status message pill (e.g. voice error, permission notice, sign-in confirmation)
                    AnimatedVisibility(
                        visible = statusMessage != null,
                        enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f),
                        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f)
                    ) {
                        val pillShape = com.example.ui.theme.SquirclePill
                        Box(
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                                .sparkHomeGlass(
                                    tokens = tokens,
                                    shape = pillShape
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("home_status_message_banner")
                        ) {
                            Text(
                                text = statusMessage.orEmpty(),
                                style = com.example.ui.theme.SparkIosTypography.caption,
                                fontWeight = FontWeight.Medium,
                                color = tokens.text
                            )
                        }
                    }

                    // PART B: INPUT CARD (iOS 18 Redesigned Message Composer)
                    // - Pure #FFFFFF surface in Light mode, #E8E8ED border when unfocused, crisp 1.5dp #17171A border when focused (zero keyboard lag).
                    // - Inline height capped at 4 lines (96dp) with internal scroll so pasting long/heavy prompts never covers the screen.
                    // - Expand to Full-Screen button opens FullScreenPromptEditorDialog only when clicked.
                    val inputCardShape = com.example.ui.theme.SquircleInputCard
                    val isInputHighlighted = isInputFocused || isListening || borderPulseTrigger
                    var homeLineCount by remember { mutableIntStateOf(1) }
                    var showHomeFullScreenEditor by remember { mutableStateOf(false) }
                    val homeInlineScrollState = rememberScrollState()
                    val isHomeLongPrompt = remember(textFieldValue.text, homeLineCount) {
                        textFieldValue.text.length >= 100 ||
                            homeLineCount >= 3 ||
                            textFieldValue.text.count { it == '\n' } >= 2
                    }

                    if (showHomeFullScreenEditor) {
                        FullScreenPromptEditorDialog(
                            tokens = tokens,
                            textFieldValue = textFieldValue,
                            onTextFieldValueChange = { newValue ->
                                typewriterJob?.cancel()
                                textFieldValue = newValue
                                onInputTextChange(newValue.text)
                            },
                            canSend = canSend,
                            onDismiss = { showHomeFullScreenEditor = false },
                            onSend = {
                                showHomeFullScreenEditor = false
                                if (canSend) {
                                    performSendAction()
                                }
                            }
                        )
                    }

                    val homeCardBorderColor = when {
                        isInputHighlighted && tokens.isDark -> tokens.iosFocusBorder.copy(alpha = 0.72f)
                        isInputHighlighted -> tokens.iosFocusBorder
                        tokens.isDark -> tokens.hairline
                        else -> tokens.iosBorders
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 142.dp)
                            .graphicsLayer {
                                alpha = inputAlpha
                                translationY = inputSlide
                            }
                            .sparkHomeGlass(
                                tokens = tokens,
                                shape = inputCardShape
                            )
                            .border(
                                width = if (isInputHighlighted) 1.5.dp else 1.dp,
                                color = homeCardBorderColor,
                                shape = inputCardShape
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("home_input_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 114.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Removable Selected Tool Chip above the input (transparent/tint pill, no nested glass)
                                AnimatedVisibility(
                                    visible = selectedTool != null,
                                    enter = fadeIn(tween(200)) + slideInVertically { -it / 2 },
                                    exit = fadeOut(tween(160)) + slideOutVertically { -it / 2 }
                                ) {
                                    selectedTool?.let { tool ->
                                        val pillShape = com.example.ui.theme.SquirclePill
                                        Row(
                                            modifier = Modifier
                                                .padding(bottom = 10.dp)
                                                .clip(pillShape)
                                                .background(tokens.tintGradient)
                                                .border(
                                                    width = 1.dp,
                                                    color = tokens.glassBorder,
                                                    shape = pillShape
                                                )
                                                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                                .testTag("selected_tool_chip"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = LucideIcons.Sparkles,
                                                contentDescription = null,
                                                tint = tokens.tintIcon,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = tool.label,
                                                style = com.example.ui.theme.SparkIosTypography.caption,
                                                fontWeight = FontWeight.SemiBold,
                                                color = tokens.tintIcon
                                            )
                                            PressScaleBox(
                                                onClick = {
                                                    homeViewModel.clearSelectedTool()
                                                },
                                                modifier = Modifier
                                                    .sizeIn(minWidth = 32.dp, minHeight = 28.dp)
                                                    .testTag("remove_selected_tool_button")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .clip(CircleShape)
                                                        .background(tokens.tintIcon.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = LucideIcons.Close,
                                                        contentDescription = "Remove selected tool",
                                                        tint = tokens.tintIcon,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Attachment Thumbnails Row above the input with an 'x' button (Max 4)
                                AnimatedVisibility(
                                    visible = attachments.isNotEmpty(),
                                    enter = fadeIn(tween(200)) + slideInVertically { -it / 2 },
                                    exit = fadeOut(tween(160))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp)
                                            .horizontalScroll(rememberScrollState())
                                            .testTag("home_attachments_row"),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        attachments.forEach { item ->
                                            AttachmentThumbnailCard(
                                                attachment = item,
                                                onRemove = {
                                                    homeViewModel.removeAttachment(item.id)
                                                }
                                            )
                                        }
                                    }
                                }

                                // Input Box: capped at 4 lines (96dp) with internal scroll so long pasted prompts
                                // never cover the screen; includes Expand to Full-Screen button on the right.
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 50.dp, max = 96.dp)
                                    ) {
                                        if (textFieldValue.text.isEmpty()) {
                                            AnimatedContent(
                                                targetState = ROTATING_PLACEHOLDERS[placeholderIndex],
                                                transitionSpec = {
                                                    (slideInVertically { height -> height / 2 } + fadeIn(tween(260)))
                                                        .togetherWith(
                                                            slideOutVertically { height -> -height / 2 } + fadeOut(tween(220))
                                                        )
                                                },
                                                label = "rotating_placeholder"
                                            ) { placeholderText ->
                                                Text(
                                                    text = placeholderText,
                                                    style = com.example.ui.theme.SparkIosTypography.body,
                                                    color = if (tokens.isDark) tokens.tertiary else tokens.iosSecondaryText,
                                                    modifier = Modifier.testTag("home_rotating_placeholder")
                                                )
                                            }
                                        }

                                        BasicTextField(
                                            value = textFieldValue,
                                            onValueChange = { newValue ->
                                                typewriterJob?.cancel()
                                                textFieldValue = newValue
                                                onInputTextChange(newValue.text)
                                            },
                                            textStyle = com.example.ui.theme.SparkIosTypography.body.copy(
                                                color = if (tokens.isDark) tokens.text else tokens.iosPrimaryText
                                            ),
                                            maxLines = 4,
                                            onTextLayout = { layoutResult ->
                                                homeLineCount = layoutResult.lineCount.coerceIn(1, 5)
                                            },
                                            cursorBrush = SolidColor(if (tokens.isDark) tokens.accentStart else tokens.iosActiveIcon),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                            keyboardActions = KeyboardActions(
                                                onSend = { performSendAction() }
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 50.dp, max = 96.dp)
                                                .verticalScroll(homeInlineScrollState)
                                                .focusRequester(focusRequester)
                                                .onFocusChanged { focusState ->
                                                    isInputFocused = focusState.isFocused
                                                }
                                                .testTag("home_input_field")
                                        )
                                    }

                                    AnimatedVisibility(visible = isHomeLongPrompt) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.iosSecondarySurface)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (tokens.isDark) tokens.hairline else tokens.iosBorders,
                                                    shape = CircleShape
                                                )
                                                .clickable { showHomeFullScreenEditor = true }
                                                .testTag("home_expand_fullscreen_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = SfChatIcons.ExpandFullScreen,
                                                contentDescription = "Expand prompt to full screen",
                                                tint = if (tokens.isDark) tokens.text else tokens.iosActiveIcon,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Spacer(modifier = Modifier.height(10.dp))

                                // 1dp hairline divider above the button row
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(tokens.hairline)
                                        .testTag("home_input_hairline_divider")
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                // Bottom Action Row:
                                // Left: 40dp white circles with a soft shadow (attach, web, mic) inside 48dp touch targets
                                // Right: 40dp send button (pale blue gradient with navy plane icon, dim when empty, brighter when text)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // 1. ATTACH Button (40dp white circle with soft shadow inside 48dp touch target)
                                        PressScaleBox(
                                            onClick = {
                                                homeViewModel.setShowAttachSheet(true)
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("home_attach_button")
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .shadow(
                                                            elevation = if (tokens.isDark) 4.dp else 6.dp,
                                                            shape = CircleShape,
                                                            ambientColor = Color(0xFF283278).copy(alpha = 0.12f),
                                                            spotColor = Color(0xFF283278).copy(alpha = 0.16f)
                                                        )
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White
                                                        )
                                                        .border(
                                                            width = 1.dp,
                                                            color = if (tokens.isDark) tokens.glassBorder else tokens.hairline,
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = LucideIcons.Paperclip,
                                                        contentDescription = "Attach file or photo",
                                                        tint = tokens.secondary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }

                                        // 2. WEB (Globe) Toggle Button (40dp white circle with soft shadow; toggles to blue tint when on)
                                        WebSearchGlassToggleButton(
                                            isEnabled = isWebSearchEnabled,
                                            onClick = {
                                                homeViewModel.toggleWebSearch()
                                            }
                                        )

                                        // 3. MIC Button (40dp white circle with soft shadow; active tint + waveform when listening)
                                        VoiceMicGlassButton(
                                            isListening = isListening,
                                            voiceAmplitude = voiceAmplitude,
                                            onClick = {
                                                if (isListening) {
                                                    stopVoiceListening()
                                                } else {
                                                    val hasAudioPerm = ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.RECORD_AUDIO
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                    if (hasAudioPerm) {
                                                        startVoiceListening()
                                                    } else {
                                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    }
                                                }
                                            }
                                        )
                                    }

                                    // 4. SEND Button: Premium monochrome circle (#0B0B0F in Light, White in Dark) with white arrow when active
                                    val sendPopScale by animateFloatAsState(
                                        targetValue = if (canSend) 1.0f else 0.96f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        ),
                                        label = "send_pop_scale"
                                    )

                                    val activeAccent = com.example.ui.theme.LocalSparkAccent.current
                                    val animatedAccentFill by androidx.compose.animation.animateColorAsState(
                                        targetValue = activeAccent.fillColor(tokens.isDark),
                                        animationSpec = androidx.compose.animation.core.tween(220),
                                        label = "home_send_accent_fill"
                                    )
                                    val sendBgColor = when {
                                        canSend -> animatedAccentFill
                                        tokens.isDark -> Color.White.copy(alpha = 0.08f)
                                        else -> tokens.iosSecondarySurface
                                    }
                                    val sendIconTint = when {
                                        canSend -> activeAccent.onFillColor(tokens.isDark)
                                        else -> if (tokens.isDark) tokens.tertiary else tokens.iosSecondaryText
                                    }

                                    PressScaleBox(
                                        onClick = { performSendAction() },
                                        pressedScale = if (canSend) 0.92f else 1.0f,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .graphicsLayer {
                                                scaleX = sendPopScale
                                                scaleY = sendPopScale
                                            }
                                            .testTag("home_send_button")
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .shadow(
                                                        elevation = if (canSend) 6.dp else 0.dp,
                                                        shape = CircleShape,
                                                        ambientColor = Color.Black.copy(alpha = if (canSend) 0.16f else 0f),
                                                        spotColor = Color.Black.copy(alpha = if (canSend) 0.20f else 0f)
                                                    )
                                                    .clip(CircleShape)
                                                    .background(sendBgColor)
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (canSend) Color.Transparent else tokens.hairline,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = LucideIcons.SendArrow,
                                                    contentDescription = "Send to Chat",
                                                    tint = sendIconTint,
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .graphicsLayer {
                                                            translationX = sendPlaneFlyProgress * 16.dp.toPx()
                                                            translationY = -sendPlaneFlyProgress * 16.dp.toPx()
                                                            alpha = 1f - sendPlaneFlyProgress
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // PART C: CHIPS
                    // - Row of 6 chips: Image edit, Generate prompt, Deep research, Rewrite, Translate, Homework.
                    // - 42dp pills with icon + label 16sp, glass fill and a soft shadow, scrolling horizontally
                    //   with a fade mask on the right edge.
                    // - A pinned 42dp round search button on the right (outside the scroll) opens Explore with the search field focused.
                    // - Chip taps fill the prompt as before.
                    val canScrollChipsRight by remember {
                        derivedStateOf { chipsScrollState.canScrollForward }
                    }
                    val canScrollChipsLeft by remember {
                        derivedStateOf { chipsScrollState.value > 12 }
                    }
                    val pillShape = com.example.ui.theme.SquirclePill

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = chipsAlpha
                                translationY = chipsSlide
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    val fadeWidth = 28.dp.toPx()
                                    if (canScrollChipsLeft) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startX = 0f,
                                                endX = fadeWidth
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                    if (canScrollChipsRight) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startX = size.width - fadeWidth,
                                                endX = size.width
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                                .horizontalScroll(chipsScrollState)
                                .padding(vertical = 4.dp)
                                .testTag("home_chips_row"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            chips.forEach { chip ->
                                val isSelected = selectedChipId == chip.id || selectedTool?.id == chip.id
                                PressScaleBox(
                                    onClick = {
                                        onChipSelected(chip)
                                        triggerAutofill(chip.id, chip.label, chip.prompt)
                                    },
                                    pressedScale = 0.96f,
                                    shape = pillShape,
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("home_chip_${chip.id}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .heightIn(min = 42.dp)
                                                .sparkHomeGlass(
                                                    tokens = tokens,
                                                    shape = pillShape,
                                                    isSelected = isSelected
                                                )
                                                .padding(horizontal = 15.dp, vertical = 9.dp)
                                        ) {
                                            Icon(
                                                imageVector = chip.icon,
                                                contentDescription = chip.label,
                                                tint = if (isSelected) tokens.tintIcon else tokens.secondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = chip.label,
                                                style = com.example.ui.theme.SparkIosTypography.chip,
                                                color = if (isSelected) tokens.tintIcon else tokens.text
                                            )
                                        }
                                    }
                                }
                            }
                            if (prefs.customToolsEnabled && customTools.isNotEmpty()) {
                                customTools.forEach { customTool ->
                                    val customChipId = "custom_tool_${customTool.id}"
                                    val isSelected = selectedChipId == customChipId || selectedTool?.id == customChipId
                                    PressScaleBox(
                                        onClick = {
                                            if (customTool.isImported && !customTool.isTrusted) {
                                                pendingUntrustedHomeTool = customTool
                                            } else if (customTool.fields.isNotEmpty()) {
                                                activeHomeCustomTool = customTool
                                            } else {
                                                val fallbackPrompt = customTool.sampleInput.ifBlank { "${customTool.name}: " }
                                                triggerAutofill(customChipId, customTool.name, fallbackPrompt)
                                            }
                                        },
                                        pressedScale = 0.96f,
                                        shape = pillShape,
                                        modifier = Modifier
                                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("home_chip_custom_${customTool.id}")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .heightIn(min = 42.dp)
                                                    .sparkHomeGlass(
                                                        tokens = tokens,
                                                        shape = pillShape,
                                                        isSelected = isSelected
                                                    )
                                                    .padding(horizontal = 15.dp, vertical = 9.dp)
                                            ) {
                                                Icon(
                                                    imageVector = LucideIcons.Sparkles,
                                                    contentDescription = customTool.name,
                                                    tint = if (isSelected) tokens.tintIcon else tokens.accentStart,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = customTool.name,
                                                    style = com.example.ui.theme.SparkIosTypography.chip,
                                                    color = if (isSelected) tokens.tintIcon else tokens.text
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Pinned 42dp round search button on the right (outside the horizontal scroll)
                        // Opens Explore with the search field focused.
                        PressScaleBox(
                            onClick = {
                                onOpenExploreWithSearch()
                            },
                            pressedScale = 0.96f,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_chips_search_button")
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .sparkHomeGlass(
                                            tokens = tokens,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LucideIcons.Search,
                                        contentDescription = "Search AI tools in Explore",
                                        tint = tokens.text,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // PART D: DISCOVER AI TOOLS
                    // - Header: "Discover AI tools" 22sp semibold and "See all >" (15sp, accent) that opens Explore.
                    // - Horizontal snap list of cards 168x200dp, 24dp squircle, each with its image background,
                    //   a 40dp glass icon tile top-left, an optional golden star badge top-right (#F7C948),
                    //   and the title bottom-left in white on a dark gradient scrim.
                    // - Press scale 0.96 and a haptic. Tapping fills the input as before.
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = sectionHeaderAlpha
                                    translationY = sectionHeaderSlide
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Discover AI tools",
                                style = com.example.ui.theme.SparkIosTypography.title2,
                                color = tokens.text,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .testTag("discover_ai_tools_heading")
                            )

                            PressScaleBox(
                                onClick = {
                                    onOpenExplore()
                                },
                                pressedScale = 0.96f,
                                shape = com.example.ui.theme.SquirclePill,
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("discover_see_all_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "See all",
                                        style = com.example.ui.theme.SparkIosTypography.subheadline,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tokens.accentStart
                                    )
                                    Icon(
                                        imageVector = LucideIcons.ChevronRight,
                                        contentDescription = "See all AI tools in Explore",
                                        tint = tokens.accentStart,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val canScrollLeft by remember {
                            derivedStateOf {
                                discoverListState.firstVisibleItemIndex > 0 ||
                                    discoverListState.firstVisibleItemScrollOffset > 12
                            }
                        }
                        val canScrollRight by remember {
                            derivedStateOf { discoverListState.canScrollForward }
                        }

                        LazyRow(
                            state = discoverListState,
                            flingBehavior = discoverSnapFling,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = toolsAlpha
                                    translationY = toolsSlide
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    val edgeWidth = 26.dp.toPx()
                                    if (canScrollLeft) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startX = 0f,
                                                endX = edgeWidth
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                    if (canScrollRight) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startX = size.width - edgeWidth,
                                                endX = size.width
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                                .padding(vertical = 4.dp)
                                .testTag("discover_tools_row"),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(end = 16.dp)
                        ) {
                            itemsIndexed(
                                items = discoverTools,
                                key = { _, tool -> tool.id }
                            ) { index, tool ->
                                val parallaxFraction by remember(discoverListState, index) {
                                    derivedStateOf {
                                        val layoutInfo = discoverListState.layoutInfo
                                        val visibleItem = layoutInfo.visibleItemsInfo.find { it.index == index }
                                        if (visibleItem != null && layoutInfo.viewportEndOffset > 0) {
                                            val viewportCenter = layoutInfo.viewportEndOffset / 2f
                                            val itemCenter = visibleItem.offset + (visibleItem.size / 2f)
                                            ((itemCenter - viewportCenter) / viewportCenter).coerceIn(-1f, 1f)
                                        } else {
                                            0f
                                        }
                                    }
                                }

                                DiscoverToolCard(
                                    tool = tool,
                                    parallaxFraction = parallaxFraction,
                                    slowZoomScale = slowCardZoom,
                                    onClick = {
                                        if (tool.id == "image_generator") {
                                            onOpenImageStudio()
                                        } else {
                                            triggerAutofill(tool.id, tool.title, tool.prompt)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Bottom padding so the last row clears the tab bar (bar height 68dp + 10dp + 32dp = 110dp + navBar inset)
                    Spacer(modifier = Modifier.height(116.dp))
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }
            }
        }

        // 4) ATTACH Glass Bottom Sheet
        if (showAttachSheet) {
            AttachOptionsBottomSheet(
                onDismiss = { homeViewModel.setShowAttachSheet(false) },
                onPickPhotos = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onTakeCameraPhoto = {
                    val hasCameraPerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasCameraPerm) {
                        takePicturePreviewLauncher.launch(null)
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                onPickFile = {
                    filePickerLauncher.launch(
                        arrayOf("*/*")
                    )
                }
            )
        }

        // 5) GUEST MODE Sign-In Glass Bottom Sheet
        if (showGuestSignInSheet) {
            GuestSignInBottomSheet(
                onDismiss = { homeViewModel.setShowGuestSignInSheet(false) },
                onSignInSuccess = {
                    homeViewModel.setShowGuestSignInSheet(false)
                    onUserSignedIn()
                },
                onStatusMessage = { msg ->
                    homeViewModel.showStatusMessage(msg)
                }
            )
        }

        // 6) PART A: Single-Glass Notifications Bottom Sheet
        if (showNotificationsSheet) {
            NotificationsBottomSheet(
                onDismiss = { showNotificationsSheet = false }
            )
        }

        pendingUntrustedHomeTool?.let { untrusted ->
            com.example.ui.components.CustomToolImportTrustSheet(
                initialPayload = "",
                preParsedTool = untrusted,
                onDismiss = { pendingUntrustedHomeTool = null },
                onToolTrustedAndImported = { trusted ->
                    com.example.data.tools.CustomToolsEngine.saveCustomTool(context, trusted)
                    pendingUntrustedHomeTool = null
                    activeHomeCustomTool = trusted
                }
            )
        }

        activeHomeCustomTool?.let { customTool ->
            com.example.ui.components.GuidedToolFormSheet(
                builtInTool = null,
                customTool = customTool,
                onDismiss = { activeHomeCustomTool = null },
                onRunToolInChat = { promptText, selTool ->
                    activeHomeCustomTool = null
                    onSendPendingMessage(promptText, emptyList(), false, selTool)
                    onSendToChat(promptText)
                }
            )
        }
    }
}

@Composable
private fun AttachmentThumbnailCard(
    attachment: HomeAttachment,
    onRemove: () -> Unit
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val thumbShape = com.example.ui.theme.SquircleShape(cornerRadius = 16.dp)
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(thumbShape)
            .background(tokens.tintStart.copy(alpha = if (tokens.isDark) 0.16f else 0.55f))
            .border(
                width = 1.dp,
                color = tokens.glassBorder,
                shape = thumbShape
            )
            .testTag("attachment_thumb_${attachment.id}")
    ) {
        if (attachment.isImage) {
            SubcomposeAsyncImage(
                model = attachment.uri,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbShape)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = LucideIcons.FileText,
                    contentDescription = attachment.name,
                    tint = tokens.tintIcon,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = attachment.name,
                    fontFamily = com.example.ui.theme.InterFont,
                    fontSize = 9.5.sp,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Small 'x' remove button at top-right
        PressScaleBox(
            onClick = onRemove,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .testTag("remove_attachment_${attachment.id}")
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.Close,
                    contentDescription = "Remove attachment",
                    tint = Color.White,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

/**
 * PART A: ASSISTANT CARD
 * - "Make Spark your assistant" card: glass, 24dp squircle, height about 72dp.
 * - Left: a 40dp squircle tile with the blue-to-violet gradient and a white sparkles icon
 *   (a soft shine sweeps across it every 8s).
 * - Title 17sp semibold, one-line subtitle 14sp secondary ("Hold the power button to summon Spark...").
 * - Right: a 28dp gray circle with an x.
 * - Tap opens the assistant setup; x or a swipe left dismisses it with a spring.
 */
@Composable
private fun MakeSparkAssistantGlassCard(
    reduceMotion: Boolean,
    onCardClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val cardShape = RoundedCornerShape(22.dp)
    val tileShape = RoundedCornerShape(13.dp)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { -64.dp.toPx() }
    val dragOffsetX = remember { Animatable(0f) }

    val dragAlpha = (1f - (-dragOffsetX.value / (dismissThresholdPx * -2.2f))).coerceIn(0f, 1f)

    PressScaleBox(
        onClick = onCardClick,
        pressedScale = 0.97f,
        shape = cardShape,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragOffsetX.value
                alpha = dragAlpha
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragOffsetX.value <= dismissThresholdPx) {
                            scope.launch {
                                dragOffsetX.animateTo(
                                    targetValue = -size.width.toFloat(),
                                    animationSpec = spring(
                                        dampingRatio = 0.82f,
                                        stiffness = 380f
                                    )
                                )
                                onDismiss()
                            }
                        } else {
                            scope.launch {
                                dragOffsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = 0.78f,
                                        stiffness = 400f
                                    )
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = 400f
                                )
                            )
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = (dragOffsetX.value + dragAmount).coerceAtMost(18f)
                        if (kotlin.math.abs(dragAmount) > 0.5f) {
                            change.consume()
                        }
                        scope.launch {
                            dragOffsetX.snapTo(next)
                        }
                    }
                )
            }
            .testTag("home_make_spark_assistant_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 74.dp)
                .sparkHomeGlass(
                    tokens = tokens,
                    shape = cardShape
                )
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: 40dp monochrome Spark brand badge (black squircle with white geometric Spark symbol in Light mode)
            val tileBg = if (tokens.isDark) Color.White else Color(0xFF0B0B0F)
            val tileSymbolColor = if (tokens.isDark) Color(0xFF0B0B0F) else Color.White
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(tileShape)
                    .background(tileBg),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    drawMonochromeSparkSymbol(
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.minDimension * 0.46f,
                        symbolColor = tileSymbolColor,
                        cutoutColor = tileBg,
                        showSatellites = true
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Middle: Refined typography
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Make Spark your assistant",
                    fontFamily = com.example.ui.theme.InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    letterSpacing = (-0.2).sp,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Summon Spark anywhere on your screen",
                    fontFamily = com.example.ui.theme.InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    letterSpacing = (-0.1).sp,
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Clear & elegant Call-To-Action pill ("Activate")
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (tokens.isDark) Color.White else Color(0xFF0B0B0F))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Activate",
                    fontFamily = com.example.ui.theme.InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = if (tokens.isDark) Color(0xFF0B0B0F) else Color.White
                )
            }

            // Right: 28dp subtle circle with an x inside a 44dp touch target
            PressScaleBox(
                onClick = onDismiss,
                pressedScale = 0.92f,
                shape = CircleShape,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("dismiss_make_assistant_card_button")
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (tokens.isDark) {
                                    Color.White.copy(alpha = 0.12f)
                                } else {
                                    Color(0xFFF3F4F6)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LucideIcons.Close,
                            contentDescription = "Dismiss assistant setup card",
                            tint = tokens.secondary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 4) WEB (Globe) Toggle Button inside home_input_card:
 * 40dp white circle with a soft shadow when OFF; toggles to a blue tint when ON.
 */
@Composable
private fun WebSearchGlassToggleButton(
    isEnabled: Boolean,
    onClick: () -> Unit
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val pillShape = com.example.ui.theme.SquirclePill
    val buttonWidth by animateDpAsState(
        targetValue = if (isEnabled) 82.dp else 40.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "web_toggle_width"
    )

    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.96f,
        shape = pillShape,
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("home_globe_button")
    ) {
        Box(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(buttonWidth)
                    .height(40.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = pillShape,
                        ambientColor = Color(0xFF14183C).copy(alpha = if (tokens.isDark) 0.35f else 0.10f),
                        spotColor = Color(0xFF1E40AF).copy(alpha = if (tokens.isDark) 0.35f else 0.12f)
                    )
                    .clip(pillShape)
                    .then(
                        if (isEnabled) {
                            Modifier
                                .background(tokens.tintGradient)
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = if (tokens.isDark) 0.25f else 0.90f),
                                    shape = pillShape
                                )
                        } else {
                            Modifier
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White)
                                .border(
                                    width = 1.dp,
                                    color = if (tokens.isDark) tokens.glassBorder else tokens.hairline,
                                    shape = pillShape
                                )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Globe,
                        contentDescription = if (isEnabled) "Web search enabled" else "Enable web search",
                        tint = if (isEnabled) tokens.tintIcon else tokens.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (isEnabled) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Web",
                            style = com.example.ui.theme.SparkIosTypography.caption,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.tintIcon,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 4) MIC Button: 40dp white circle with soft shadow when idle; pulsing glow ring + live waveform when listening.
 */
@Composable
private fun VoiceMicGlassButton(
    isListening: Boolean,
    voiceAmplitude: Float,
    onClick: () -> Unit
) {
    val tokens = com.example.ui.theme.LocalSparkTokens.current
    val pillShape = com.example.ui.theme.SquirclePill
    val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse_ring")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mic_pulse_progress"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mic_wave_phase"
    )

    val buttonWidth by animateDpAsState(
        targetValue = if (isListening) 76.dp else 40.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "mic_button_width"
    )

    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.96f,
        shape = pillShape,
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("home_mic_button")
    ) {
        Box(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isListening) {
                Canvas(modifier = Modifier.size(width = buttonWidth + 12.dp, height = 52.dp)) {
                    val alpha = (1f - pulseProgress) * 0.55f
                    drawRoundRect(
                        color = tokens.accentStart.copy(alpha = alpha),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(buttonWidth)
                    .height(40.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = pillShape,
                        ambientColor = Color(0xFF14183C).copy(alpha = if (tokens.isDark) 0.35f else 0.10f),
                        spotColor = Color(0xFF1E40AF).copy(alpha = if (tokens.isDark) 0.35f else 0.12f)
                    )
                    .clip(pillShape)
                    .then(
                        if (isListening) {
                            Modifier
                                .background(tokens.tintGradient)
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = if (tokens.isDark) 0.25f else 0.90f),
                                    shape = pillShape
                                )
                        } else {
                            Modifier
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White)
                                .border(
                                    width = 1.dp,
                                    color = if (tokens.isDark) tokens.glassBorder else tokens.hairline,
                                    shape = pillShape
                                )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Mic,
                        contentDescription = if (isListening) "Stop voice input" else "Voice input",
                        tint = if (isListening) tokens.tintIcon else tokens.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (isListening) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Canvas(modifier = Modifier.size(width = 22.dp, height = 16.dp)) {
                            val bars = 4
                            val spacing = size.width / (bars + 1)
                            val centerY = size.height / 2f
                            for (i in 0 until bars) {
                                val dynamicAmp = (0.35f + voiceAmplitude * 0.65f) *
                                    (0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(wavePhase + i * 0.9f)))
                                val halfH = (size.height * dynamicAmp.coerceIn(0.22f, 0.95f)) / 2f
                                val x = spacing * (i + 1)
                                drawLine(
                                    color = tokens.tintIcon,
                                    start = Offset(x, centerY - halfH),
                                    end = Offset(x, centerY + halfH),
                                    strokeWidth = 2.2.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * PART D: HEADER
 * - Top row: avatar 44dp with a 2dp white border and a layered shadow (guest: the "Sign in" pill as before),
 *   bell 44dp frosted circle with an 8dp red dot (#FF3B30).
 * - Large title collapse: after 24dp of scroll the row turns into a compact frosted header (hairline below):
 *   avatar, a 28dp orb with "Hello, <name>" 17sp semibold centered, bell.
 */
@Composable
fun MainTopBar(
    photoUrl: String?,
    initialLetter: String,
    modifier: Modifier = Modifier,
    greetingName: String = "Guest",
    isGuest: Boolean = false,
    isScrolled: Boolean = false,
    onGuestSignInClick: () -> Unit = {},
    onOpenSidebar: () -> Unit = {},
    onBellClick: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val tokens = com.example.ui.theme.LocalSparkTokens.current

    val scrolledAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "top_bar_scrolled_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.glass.copy(alpha = tokens.glass.alpha * scrolledAlpha))
            .testTag("home_top_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            // Left: Guest "Sign in" pill OR 44dp Avatar with 2dp white border and layered shadow (inside 48dp touch target)
            Box(modifier = Modifier.align(Alignment.CenterStart)) {
                if (isGuest) {
                    GuestTopSignInPill(
                        onClick = onGuestSignInClick
                    )
                } else {
                    PressScaleBox(
                        onClick = onOpenSidebar,
                        pressedScale = 0.96f,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("top_avatar_button")
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .sparkLayeredShadow(
                                        shape = CircleShape,
                                        isDark = tokens.isDark
                                    )
                                    .clip(CircleShape)
                                    .border(
                                        width = 2.dp,
                                        color = Color.White,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!photoUrl.isNullOrBlank()) {
                                    SubcomposeAsyncImage(
                                        model = photoUrl,
                                        contentDescription = "User Profile Avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape),
                                        loading = {
                                            InitialsAvatarFallback(initialLetter = initialLetter)
                                        },
                                        error = {
                                            InitialsAvatarFallback(initialLetter = initialLetter)
                                        }
                                    )
                                } else {
                                    InitialsAvatarFallback(initialLetter = initialLetter)
                                }
                            }
                        }
                    }
                }
            }

            // Center: 28dp orb with "Hello, <name>" 17sp semibold centered when collapsed (after 24dp of scroll)
            androidx.compose.animation.AnimatedVisibility(
                visible = isScrolled,
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.92f, animationSpec = tween(160)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .padding(horizontal = 56.dp)
                        .testTag("home_collapsed_header_title")
                ) {
                    SparkMiniHeaderOrb(size = 28.dp)
                    Text(
                        text = "Hello, $greetingName",
                        style = com.example.ui.theme.SparkIosTypography.headline,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right: 44dp frosted circle bell with 8dp red dot (#FF3B30) inside 48dp touch target
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                PressScaleBox(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onBellClick()
                    },
                    pressedScale = 0.96f,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("top_bell_button")
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .sparkHomeGlass(
                                    tokens = tokens,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LucideIcons.Bell,
                                contentDescription = "Notifications",
                                tint = tokens.text,
                                modifier = Modifier.size(21.dp)
                            )

                            // 8dp red dot (#FF3B30)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 9.dp, end = 9.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(tokens.danger)
                                    .testTag("top_bell_red_dot")
                            )
                        }
                    }
                }
            }
        }

        // 1dp hairline below when collapsed into compact frosted header
        if (scrolledAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tokens.hairline.copy(alpha = tokens.hairline.alpha * scrolledAlpha))
                    .testTag("home_collapsed_header_hairline")
            )
        }
    }
}

@Composable
private fun InitialsAvatarFallback(initialLetter: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0EA5E9),
                        Color(0xFF2563EB),
                        Color(0xFF6366F1)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initialLetter,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = Color.White
        )
    }
}

@Composable
fun GlassCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    testTag: String? = null
) {
    PressScaleBox(
        onClick = onClick,
        modifier = if (testTag != null) modifier.testTag(testTag) else modifier
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .iosGlass(
                    shape = CircleShape,
                    cornerRadius = size / 2,
                    whiteTintAlpha = 0.10f,
                    borderTopLeftAlpha = 0.35f,
                    accentGlowColor = Color(0xFF38BDF8),
                    shadowElevation = 8.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

private fun saveCameraBitmapToCache(context: Context, bitmap: Bitmap): Uri? {
    return try {
        val dir = File(context.cacheDir, "spark_attachments").apply { mkdirs() }
        val file = File(dir, "camera_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        Uri.fromFile(file)
    } catch (_: Exception) {
        null
    }
}
