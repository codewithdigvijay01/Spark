package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages real Android AudioManager session state, transient communication focus,
 * Speaker / Phone (earpiece) / Bluetooth routing, and live Bluetooth device detection.
 */
class VoiceAudioRouter(context: Context) {

    companion object {
        private const val TAG = "SparkVoiceRouter"
    }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _availableRoutes = MutableStateFlow(listOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.PHONE))
    val availableRoutes: StateFlow<List<AudioOutputRoute>> = _availableRoutes.asStateFlow()

    private var focusRequest: AudioFocusRequest? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var hasSessionFocus = false
    private var bluetoothScoStarted = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshAvailableRoutes()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshAvailableRoutes()
        }
    }

    init {
        refreshAvailableRoutes()
        try {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        } catch (e: Exception) {
            Log.w(TAG, "AudioDeviceCallback registration warning: ${e.message}")
        }
    }

    fun startAudioSession(preferredRoute: AudioOutputRoute) {
        try {
            if (!hasSessionFocus) {
                previousAudioMode = audioManager.mode
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAcceptsDelayedFocusGain(true)
                        .setWillPauseWhenDucked(false)
                        .build()
                    focusRequest = req
                    audioManager.requestAudioFocus(req)
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.requestAudioFocus(
                        null,
                        AudioManager.STREAM_VOICE_CALL,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                    )
                }
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                hasSessionFocus = true
            }
            refreshAvailableRoutes()
            applyRoute(preferredRoute)
        } catch (e: Exception) {
            Log.w(TAG, "startAudioSession warning: ${e.message}")
        }
    }

    fun applyRoute(requestedRoute: AudioOutputRoute) {
        refreshAvailableRoutes()
        val effectiveRoute = if (requestedRoute == AudioOutputRoute.BLUETOOTH &&
            !_availableRoutes.value.contains(AudioOutputRoute.BLUETOOTH)
        ) {
            AudioOutputRoute.SPEAKER
        } else {
            requestedRoute
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = audioManager.availableCommunicationDevices
                val targetDevice: AudioDeviceInfo? = when (effectiveRoute) {
                    AudioOutputRoute.BLUETOOTH -> commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                            it.type == AudioDeviceInfo.TYPE_HEARING_AID
                    }
                    AudioOutputRoute.SPEAKER -> commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    AudioOutputRoute.PHONE -> commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    } ?: commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                }
                if (targetDevice != null) {
                    val ok = audioManager.setCommunicationDevice(targetDevice)
                    Log.i(TAG, "setCommunicationDevice(${effectiveRoute.name}, type=${targetDevice.type}) -> $ok")
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                when (effectiveRoute) {
                    AudioOutputRoute.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        if (!bluetoothScoStarted) {
                            audioManager.startBluetoothSco()
                            audioManager.isBluetoothScoOn = true
                            bluetoothScoStarted = true
                        }
                    }
                    AudioOutputRoute.SPEAKER -> {
                        stopLegacyBluetoothSco()
                        audioManager.isSpeakerphoneOn = true
                    }
                    AudioOutputRoute.PHONE -> {
                        stopLegacyBluetoothSco()
                        audioManager.isSpeakerphoneOn = false
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "applyRoute(${effectiveRoute.name}) warning: ${e.message}")
        }
    }

    fun refreshAvailableRoutes() {
        val hasBluetooth = try {
            val devices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.availableCommunicationDevices
            } else {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
            }
            devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                        ))
            }
        } catch (_: Exception) {
            false
        }

        _availableRoutes.value = if (hasBluetooth) {
            listOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.PHONE, AudioOutputRoute.BLUETOOTH)
        } else {
            listOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.PHONE)
        }
    }

    fun stopAudioSession() {
        try {
            stopLegacyBluetoothSco()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            if (hasSessionFocus) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.abandonAudioFocus(null)
                }
                audioManager.mode = previousAudioMode
                hasSessionFocus = false
            }
        } catch (e: Exception) {
            Log.w(TAG, "stopAudioSession warning: ${e.message}")
        }
    }

    fun release() {
        stopAudioSession()
        try {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun stopLegacyBluetoothSco() {
        if (bluetoothScoStarted) {
            try {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
            } catch (_: Exception) {
            }
            bluetoothScoStarted = false
        }
    }
}
