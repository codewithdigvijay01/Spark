package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight, zero-asset PCM synthesizer for subtle iOS-inspired acoustic feedback chimes
 * (mode open, mode close, soft button tick, mute/unmute pulse).
 * Respects both user preference and Android system ringer mode.
 */
object VoiceSoundEngine {
    private const val SAMPLE_RATE = 24_000
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "SparkVoiceSound").apply { isDaemon = true }
    }

    fun playOpenChime(context: Context) {
        if (!canPlay(context)) return
        playAsync {
            // Subtle warm rising shimmer (C5 -> G5)
            buildChordSweep(
                freqsHz = listOf(523.25 to 783.99, 659.25 to 987.77),
                durationMs = 175,
                peakAmplitude = 0.14f
            )
        }
    }

    fun playCloseChime(context: Context) {
        if (!canPlay(context)) return
        playAsync {
            // Soft descending fade (G5 -> C5)
            buildChordSweep(
                freqsHz = listOf(783.99 to 523.25),
                durationMs = 140,
                peakAmplitude = 0.12f
            )
        }
    }

    fun playTapTick(context: Context) {
        if (!canPlay(context)) return
        playAsync {
            buildSoftTap(freqHz = 920.0, durationMs = 24, peakAmplitude = 0.08f)
        }
    }

    fun playMutePulse(context: Context, muted: Boolean) {
        if (!canPlay(context)) return
        playAsync {
            buildChordSweep(
                freqsHz = if (muted) listOf(587.33 to 440.0) else listOf(440.0 to 587.33),
                durationMs = 95,
                peakAmplitude = 0.10f
            )
        }
    }

    private fun canPlay(context: Context): Boolean {
        if (!VoicePreferences.state.value.soundEffectsEnabled) return false
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return true
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    private fun playAsync(generator: () -> ShortArray) {
        try {
            executor.execute {
                var track: AudioTrack? = null
                try {
                    val samples = generator()
                    if (samples.isEmpty()) return@execute
                    val bufferBytes = samples.size * 2
                    track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(SAMPLE_RATE)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(bufferBytes)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()

                    track.write(samples, 0, samples.size)
                    track.play()
                    val sleepMs = (samples.size * 1000L / SAMPLE_RATE) + 30L
                    Thread.sleep(sleepMs)
                    track.stop()
                } catch (_: Throwable) {
                    // Fail silently on restricted devices/emulators
                } finally {
                    try {
                        track?.release()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun buildChordSweep(
        freqsHz: List<Pair<Double, Double>>,
        durationMs: Int,
        peakAmplitude: Float
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)
        val out = ShortArray(count)
        val phases = DoubleArray(freqsHz.size)
        for (i in 0 until count) {
            val t = i.toDouble() / count.toDouble()
            // Smooth attack and exponential release
            val attack = (t / 0.08).coerceIn(0.0, 1.0)
            val decay = exp(-3.4 * t)
            val env = attack * decay
            var mix = 0.0
            for (idx in freqsHz.indices) {
                val (f0, f1) = freqsHz[idx]
                val freq = f0 + (f1 - f0) * t
                phases[idx] += 2.0 * PI * freq / SAMPLE_RATE
                mix += sin(phases[idx])
            }
            val normalized = (mix / freqsHz.size.coerceAtLeast(1)) * env * peakAmplitude
            out[i] = (normalized * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    private fun buildSoftTap(
        freqHz: Double,
        durationMs: Int,
        peakAmplitude: Float
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count.toDouble()
            val env = sin(PI * t) * exp(-4.5 * t)
            phase += 2.0 * PI * freqHz / SAMPLE_RATE
            val sample = sin(phase) * env * peakAmplitude
            out[i] = (sample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }
}
