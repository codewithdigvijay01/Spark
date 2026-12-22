package com.example.ui.screens.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.content.ContextCompat
import com.example.util.SparkHaptics
import java.util.Locale
import kotlinx.coroutines.launch

internal class ChatVoiceActions(
    val toggle: () -> Unit,
    val stop: () -> Unit,
    val openAdvanced: () -> Unit
)

@Composable
internal fun rememberChatVoiceActions(
    chatViewModel: ChatViewModel,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    isListening: Boolean,
    onOpenAdvanced: () -> Unit
): ChatVoiceActions {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var baseTextBeforeListening by remember { mutableStateOf("") }

    fun stopVoiceRecognition() {
        chatViewModel.setListening(false)
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun startVoiceRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            chatViewModel.showStatusMessage("Voice input is not available on this device")
            return
        }
        stopVoiceRecognition()
        baseTextBeforeListening = inputText.trim()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                chatViewModel.setListening(true)
            }

            override fun onBeginningOfSpeech() {
                chatViewModel.setListening(true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                chatViewModel.updateVoiceAmplitude(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                chatViewModel.setListening(false)
            }

            override fun onError(error: Int) {
                chatViewModel.setListening(false)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    val combined = if (baseTextBeforeListening.isEmpty()) {
                        spoken
                    } else {
                        "$baseTextBeforeListening $spoken"
                    }
                    onInputTextChange(combined)
                }
                chatViewModel.setListening(false)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    val combined = if (baseTextBeforeListening.isEmpty()) {
                        partial
                    } else {
                        "$baseTextBeforeListening $partial"
                    }
                    onInputTextChange(combined)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }
        try {
            chatViewModel.setListening(true)
            recognizer.startListening(intent)
        } catch (_: Exception) {
            chatViewModel.setListening(false)
            chatViewModel.showStatusMessage("Could not start voice input")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopVoiceRecognition()
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecognition()
        } else {
            chatViewModel.showStatusMessage("Microphone permission is required for voice input")
        }
    }

    val advancedVoicePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onOpenAdvanced()
        } else {
            chatViewModel.showStatusMessage("Microphone permission is needed for Advanced Voice Mode")
        }
    }

    val launchAdvancedVoiceMode: () -> Unit = {
        SparkHaptics.tick(context)
        if (isListening) {
            stopVoiceRecognition()
        }
        keyboardController?.hide()
        focusManager.clearFocus()
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            onOpenAdvanced()
        } else {
            advancedVoicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    return ChatVoiceActions(
        toggle = {
            SparkHaptics.tick(context)
            if (isListening) {
                stopVoiceRecognition()
            } else {
                val hasAudioPerm = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasAudioPerm) {
                    startVoiceRecognition()
                } else {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        stop = ::stopVoiceRecognition,
        openAdvanced = launchAdvancedVoiceMode
    )
}
