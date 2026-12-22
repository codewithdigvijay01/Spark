package com.example.assistant

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * RecognitionService required by Android's VoiceInteractionService contract.
 * Delegates speech recognition requests to the platform SpeechRecognizer when available.
 */
class SparkRecognitionService : RecognitionService() {

    private var delegateRecognizer: SpeechRecognizer? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                listener.error(SpeechRecognizer.ERROR_CLIENT)
                return
            }
            delegateRecognizer?.destroy()
            // Spark may itself be selected as the recognition service. Delegating
            // back to the default in that case would recurse indefinitely.
            val service = android.provider.Settings.Secure.getString(contentResolver, "voice_recognition_service")
                ?.let(android.content.ComponentName::unflattenFromString)
            val sr = if (service?.packageName == packageName) {
                if (android.os.Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                    listener.error(SpeechRecognizer.ERROR_CLIENT)
                    return
                }
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else SpeechRecognizer.createSpeechRecognizer(this)
            delegateRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    try { listener.readyForSpeech(params ?: Bundle()) } catch (_: Exception) {}
                }

                override fun onBeginningOfSpeech() {
                    try { listener.beginningOfSpeech() } catch (_: Exception) {}
                }

                override fun onRmsChanged(rmsdB: Float) {
                    try { listener.rmsChanged(rmsdB) } catch (_: Exception) {}
                }

                override fun onBufferReceived(buffer: ByteArray?) {
                    try { if (buffer != null) listener.bufferReceived(buffer) } catch (_: Exception) {}
                }

                override fun onEndOfSpeech() {
                    try { listener.endOfSpeech() } catch (_: Exception) {}
                }

                override fun onError(error: Int) {
                    try { listener.error(error) } catch (_: Exception) {}
                }

                override fun onResults(results: Bundle?) {
                    try { listener.results(results ?: Bundle()) } catch (_: Exception) {}
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    try { listener.partialResults(partialResults ?: Bundle()) } catch (_: Exception) {}
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            sr.startListening(recognizerIntent ?: Intent())
        } catch (_: Exception) {
            try { listener.error(SpeechRecognizer.ERROR_CLIENT) } catch (_: Exception) {}
        }
    }

    override fun onCancel(listener: Callback?) {
        try {
            delegateRecognizer?.cancel()
            delegateRecognizer?.destroy()
        } catch (_: Exception) {
        }
        delegateRecognizer = null
    }

    override fun onStopListening(listener: Callback?) {
        try {
            delegateRecognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        try {
            delegateRecognizer?.destroy()
        } catch (_: Exception) {
        }
        delegateRecognizer = null
        super.onDestroy()
    }
}
