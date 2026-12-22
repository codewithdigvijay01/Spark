package com.example.data.schedule

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Built-in and custom notification sound options for Spark AI Schedule (Section 6).
 */
enum class ScheduleSoundOption(
    val id: String,
    val displayName: String,
    val subtitle: String
) {
    DEFAULT("default", "Default", "System default notification tone"),
    SOFT_CHIME("soft_chime", "Soft Chime", "Warm two-note harmonic chime"),
    AURORA("aurora", "Aurora", "Gentle ascending crystalline shimmer"),
    GLASS("glass", "Glass", "Crisp iOS-inspired resonant glass ping"),
    CLASSIC_BELL("classic_bell", "Classic Bell", "Clean acoustic bell strike"),
    GENTLE_PULSE("gentle_pulse", "Gentle Pulse", "Calm double-pulse reminder"),
    DIGITAL_REMINDER("digital_reminder", "Digital Reminder", "Modern precision triad"),
    CUSTOM_IMPORTED("custom_imported", "Custom Imported Audio", "Local MP3, WAV, or M4A clip"),
    SILENT("silent", "Silent (Disabled)", "Visual notification only, no sound");

    val title: String get() = displayName

    companion object {
        fun fromId(id: String?): ScheduleSoundOption {
            if (id.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: DEFAULT
        }

        fun findByNaturalName(query: String): ScheduleSoundOption? {
            val lower = query.lowercase(Locale.US)
            return when {
                lower.contains("aurora") -> AURORA
                lower.contains("soft chime") || lower.contains("chime") -> SOFT_CHIME
                lower.contains("glass") -> GLASS
                lower.contains("classic bell") || lower.contains("bell") -> CLASSIC_BELL
                lower.contains("gentle pulse") || lower.contains("pulse") -> GENTLE_PULSE
                lower.contains("digital") -> DIGITAL_REMINDER
                lower.contains("custom") || lower.contains("import") -> CUSTOM_IMPORTED
                lower.contains("silent") || lower.contains("mute") ||
                    lower.contains("disable sound") || lower.contains("no sound") ||
                    lower.contains("off") -> SILENT
                lower.contains("default") || lower.contains("standard") -> DEFAULT
                else -> null
            }
        }
    }
}

data class ImportedAudioValidationResult(
    val isValid: Boolean,
    val persistedPath: String = "",
    val displayName: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val warningOrErrorMessage: String? = null
) {
    val localFileUri: String get() = persistedPath
}

/**
 * Smart Ringtone & Notification Sound Engine for Spark AI Schedule.
 *
 * - Provides 7 built-in tones + Custom Imported Audio + Silent mode.
 * - Synthesizes clean, musical 16-bit 44.1kHz PCM WAV files on-device for Soft Chime, Aurora, Glass,
 *   Classic Bell, Gentle Pulse, and Digital Reminder so previews and notifications always work reliably.
 * - Supports Play/Stop preview with reactive state (`playingSoundId`).
 * - Validates and safely persists user-imported MP3, WAV, and M4A audio files within Android platform limits.
 */
object ScheduleSoundEngine {

    const val SOUND_DEFAULT = "default"
    const val SOUND_SOFT_CHIME = "soft_chime"
    const val SOUND_AURORA = "aurora"
    const val SOUND_GLASS = "glass"
    const val SOUND_CLASSIC_BELL = "classic_bell"
    const val SOUND_GENTLE_PULSE = "gentle_pulse"
    const val SOUND_DIGITAL_REMINDER = "digital_reminder"
    const val SOUND_CUSTOM_IMPORTED = "custom_imported"
    const val SOUND_SILENT = "silent"

    val builtInOptions: List<ScheduleSoundOption> = ScheduleSoundOption.entries

    fun resolveDisplayName(prefs: NotificationPreferencesSpec): String {
        if (!prefs.soundEnabled || prefs.soundId.equals(SOUND_SILENT, ignoreCase = true)) {
            return "Silent"
        }
        val option = ScheduleSoundOption.fromId(prefs.soundId)
        if (option == ScheduleSoundOption.CUSTOM_IMPORTED && prefs.customAudioName.isNotBlank()) {
            return prefs.customAudioName
        }
        return option.displayName
    }

    private const val SAMPLE_RATE = 44100
    private const val MAX_IMPORT_BYTES = 10L * 1024L * 1024L // 10 MB max
    private const val MAX_RECOMMENDED_DURATION_MS = 30_000L // 30s notification clip cap

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaPlayer: MediaPlayer? = null
    private var autoStopJob: Job? = null

    private val _playingSoundId = MutableStateFlow<String?>(null)
    val playingSoundId: StateFlow<String?> = _playingSoundId.asStateFlow()

    fun stopPreview() {
        autoStopJob?.cancel()
        autoStopJob = null
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
            _playingSoundId.value = null
        }
    }

    fun previewSound(
        context: Context,
        soundId: String,
        customAudioUri: String? = null
    ) {
        previewSound(
            context = context,
            option = ScheduleSoundOption.fromId(soundId),
            customAudioPath = customAudioUri
        )
    }

    fun previewSound(
        context: Context,
        option: ScheduleSoundOption,
        customAudioPath: String? = null
    ) {
        val appCtx = context.applicationContext
        if (_playingSoundId.value == option.id) {
            stopPreview()
            return
        }
        stopPreview()
        if (option == ScheduleSoundOption.SILENT) {
            return
        }

        try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )

            when (option) {
                ScheduleSoundOption.DEFAULT -> {
                    val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    if (defaultUri != null) {
                        runCatching {
                            player.setDataSource(appCtx, defaultUri)
                        }.onFailure {
                            val fallbackFile = ensureToneWavFile(appCtx, ScheduleSoundOption.GLASS)
                            player.setDataSource(fallbackFile.absolutePath)
                        }
                    } else {
                        val fallbackFile = ensureToneWavFile(appCtx, ScheduleSoundOption.GLASS)
                        player.setDataSource(fallbackFile.absolutePath)
                    }
                }

                ScheduleSoundOption.CUSTOM_IMPORTED -> {
                    val file = customAudioPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                    if (file != null && file.exists() && file.canRead()) {
                        player.setDataSource(file.absolutePath)
                    } else {
                        // Graceful fallback if custom file was removed
                        val fallbackFile = ensureToneWavFile(appCtx, ScheduleSoundOption.SOFT_CHIME)
                        player.setDataSource(fallbackFile.absolutePath)
                    }
                }

                ScheduleSoundOption.SILENT -> return

                else -> {
                    val toneFile = ensureToneWavFile(appCtx, option)
                    player.setDataSource(toneFile.absolutePath)
                }
            }

            player.setOnCompletionListener {
                stopPreview()
            }
            player.setOnErrorListener { _, _, _ ->
                stopPreview()
                true
            }
            player.prepare()
            player.start()
            mediaPlayer = player
            _playingSoundId.value = option.id

            // Respect 15s preview cap for custom audio
            autoStopJob = engineScope.launch {
                delay(15_000L)
                if (_playingSoundId.value == option.id) {
                    stopPreview()
                }
            }
        } catch (_: Exception) {
            stopPreview()
        }
    }

    /**
     * Plays the configured task notification sound when a scheduled reminder or task fires.
     */
    fun playTaskNotificationSound(
        context: Context,
        prefs: NotificationPreferencesSpec
    ) {
        if (!prefs.soundEnabled) return
        val option = ScheduleSoundOption.fromId(prefs.soundId)
        if (option == ScheduleSoundOption.SILENT) return
        engineScope.launch {
            previewSound(
                context = context,
                option = option,
                customAudioPath = prefs.customAudioUri
            )
        }
    }

    /**
     * Validates and imports a user-selected audio file (MP3, WAV, M4A) from Android's system document picker.
     */
    fun importAndValidateCustomAudio(
        context: Context,
        sourceUri: Uri
    ): ImportedAudioValidationResult {
        val appCtx = context.applicationContext
        val resolver = appCtx.contentResolver

        var displayName = "custom_reminder.mp3"
        var sizeBytes = 0L

        try {
            resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx).ifBlank { displayName }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
        } catch (_: Exception) {
        }

        val mimeType = resolver.getType(sourceUri)?.lowercase(Locale.US).orEmpty()
        val lowerName = displayName.lowercase(Locale.US)
        val isSupportedFormat = mimeType in setOf(
            "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav", "audio/wave",
            "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac"
        ) || lowerName.endsWith(".mp3") || lowerName.endsWith(".wav") || lowerName.endsWith(".m4a") || lowerName.endsWith(".aac")

        if (!isSupportedFormat) {
            return ImportedAudioValidationResult(
                isValid = false,
                warningOrErrorMessage = "Unsupported audio format. Please select an MP3, WAV, or M4A file."
            )
        }

        if (sizeBytes > MAX_IMPORT_BYTES) {
            return ImportedAudioValidationResult(
                isValid = false,
                warningOrErrorMessage = "Audio file is too large (${sizeBytes / (1024 * 1024)} MB). Maximum supported size is 10 MB."
            )
        }

        return try {
            val destDir = File(appCtx.filesDir, "schedule_custom_sounds").apply { mkdirs() }
            val ext = lowerName.substringAfterLast('.', "mp3").take(4)
            val safeFileName = "custom_tone_${System.currentTimeMillis()}.$ext"
            val destFile = File(destDir, safeFileName)

            var copiedBytes = 0L
            resolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        copiedBytes += read
                        if (copiedBytes > MAX_IMPORT_BYTES) {
                            destFile.delete()
                            return ImportedAudioValidationResult(
                                isValid = false,
                                warningOrErrorMessage = "Audio file exceeds the 10 MB reminder limit."
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return ImportedAudioValidationResult(
                isValid = false,
                warningOrErrorMessage = "Unable to read the selected audio file."
            )

            // Inspect duration via MediaMetadataRetriever
            var durationMs = 0L
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                durationMs = durStr?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            val platformNote = if (durationMs > MAX_RECOMMENDED_DURATION_MS) {
                "Imported \"$displayName\". Note: Android notifications play up to 15–30 seconds of a custom reminder tone and respect system Do Not Disturb / channel settings."
            } else {
                null
            }

            ImportedAudioValidationResult(
                isValid = true,
                persistedPath = destFile.absolutePath,
                displayName = displayName,
                durationMs = durationMs,
                sizeBytes = copiedBytes,
                warningOrErrorMessage = platformNote
            )
        } catch (e: Exception) {
            ImportedAudioValidationResult(
                isValid = false,
                warningOrErrorMessage = "Could not import audio: ${e.localizedMessage ?: "File error"}"
            )
        }
    }

    /**
     * Synthesizes a clean 16-bit PCM WAV file for each built-in Spark AI tone.
     */
    fun ensureToneWavFile(context: Context, option: ScheduleSoundOption): File {
        val dir = File(context.cacheDir, "schedule_tones").apply { mkdirs() }
        val file = File(dir, "spark_tone_${option.id}.wav")
        if (file.exists() && file.length() > 100L) {
            return file
        }

        val samples: ShortArray = when (option) {
            ScheduleSoundOption.SOFT_CHIME -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 587.33, startSec = 0.0, durationSec = 0.45, amplitude = 0.55), // D5
                    NoteSpec(freqHz = 880.00, startSec = 0.18, durationSec = 0.65, amplitude = 0.60)  // A5
                ),
                totalDurationSec = 0.90
            )
            ScheduleSoundOption.AURORA -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 523.25, startSec = 0.0, durationSec = 0.35, amplitude = 0.45),  // C5
                    NoteSpec(freqHz = 659.25, startSec = 0.14, durationSec = 0.38, amplitude = 0.50), // E5
                    NoteSpec(freqHz = 783.99, startSec = 0.28, durationSec = 0.42, amplitude = 0.52), // G5
                    NoteSpec(freqHz = 987.77, startSec = 0.42, durationSec = 0.60, amplitude = 0.58)  // B5
                ),
                totalDurationSec = 1.10
            )
            ScheduleSoundOption.GLASS -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 1046.50, startSec = 0.0, durationSec = 0.55, amplitude = 0.60), // C6
                    NoteSpec(freqHz = 2093.00, startSec = 0.0, durationSec = 0.30, amplitude = 0.25)  // C7 harmonic
                ),
                totalDurationSec = 0.60
            )
            ScheduleSoundOption.CLASSIC_BELL -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 783.99, startSec = 0.0, durationSec = 0.70, amplitude = 0.58),  // G5
                    NoteSpec(freqHz = 1567.98, startSec = 0.0, durationSec = 0.45, amplitude = 0.28),
                    NoteSpec(freqHz = 783.99, startSec = 0.32, durationSec = 0.65, amplitude = 0.52)
                ),
                totalDurationSec = 1.00
            )
            ScheduleSoundOption.GENTLE_PULSE -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 440.00, startSec = 0.0, durationSec = 0.22, amplitude = 0.48),  // A4
                    NoteSpec(freqHz = 554.37, startSec = 0.26, durationSec = 0.35, amplitude = 0.54)  // C#5
                ),
                totalDurationSec = 0.68
            )
            ScheduleSoundOption.DIGITAL_REMINDER -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 659.25, startSec = 0.0, durationSec = 0.16, amplitude = 0.50),  // E5
                    NoteSpec(freqHz = 830.61, startSec = 0.16, durationSec = 0.16, amplitude = 0.52), // G#5
                    NoteSpec(freqHz = 987.77, startSec = 0.32, durationSec = 0.38, amplitude = 0.58)  // B5
                ),
                totalDurationSec = 0.75
            )
            else -> synthesizeNotes(
                notes = listOf(
                    NoteSpec(freqHz = 880.00, startSec = 0.0, durationSec = 0.50, amplitude = 0.55)
                ),
                totalDurationSec = 0.55
            )
        }

        writeWavFile(file, samples)
        return file
    }

    private data class NoteSpec(
        val freqHz: Double,
        val startSec: Double,
        val durationSec: Double,
        val amplitude: Double
    )

    private fun synthesizeNotes(
        notes: List<NoteSpec>,
        totalDurationSec: Double
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * totalDurationSec).toInt().coerceAtLeast(1)
        val buffer = DoubleArray(totalSamples)

        for (note in notes) {
            val startIdx = (note.startSec * SAMPLE_RATE).toInt().coerceIn(0, totalSamples - 1)
            val count = (note.durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1)
            val endIdx = (startIdx + count).coerceAtMost(totalSamples)

            for (i in startIdx until endIdx) {
                val localT = (i - startIdx).toDouble() / SAMPLE_RATE.toDouble()
                val attack = (localT / 0.012).coerceIn(0.0, 1.0)
                val decay = exp(-4.8 * (localT / note.durationSec))
                val env = attack * decay
                val fundamental = sin(2.0 * PI * note.freqHz * localT)
                val overtone = 0.22 * sin(2.0 * PI * (note.freqHz * 2.0) * localT)
                buffer[i] += (fundamental + overtone) * note.amplitude * env
            }
        }

        val out = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val clamped = buffer[i].coerceIn(-0.98, 0.98)
            out[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun writeWavFile(file: File, pcmSamples: ShortArray) {
        val byteRate = SAMPLE_RATE * 2
        val dataSize = pcmSamples.size * 2
        val totalDataLen = 36 + dataSize

        FileOutputStream(file).use { fos ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(totalDataLen)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM chunk size
            header.putShort(1) // AudioFormat = 1 (PCM)
            header.putShort(1) // NumChannels = 1 (Mono)
            header.putInt(SAMPLE_RATE)
            header.putInt(byteRate)
            header.putShort(2) // BlockAlign
            header.putShort(16) // BitsPerSample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            fos.write(header.array())

            val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcmSamples) {
                pcmBytes.putShort(s)
            }
            fos.write(pcmBytes.array())
        }
    }
}
