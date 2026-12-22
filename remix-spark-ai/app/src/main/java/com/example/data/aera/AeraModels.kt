package com.example.data.aera

import androidx.compose.runtime.Immutable

/**
 * Explicitly selectable Aera voice transport modes.
 * Cloud Live requires an authorized real-time streaming provider.
 * Google Voice uses Android/Google STT + existing Spark reply engine + local Android TTS.
 */
enum class AeraVoiceMode(val id: String, val label: String, val subtitle: String) {
    CLOUD_LIVE(
        id = "cloud_live",
        label = "Cloud Live",
        subtitle = "Streaming voice with interruption when authorized live backend is configured"
    ),
    GOOGLE_VOICE(
        id = "google_voice",
        label = "Google Voice",
        subtitle = "Turn-by-turn Android STT + Spark reply + local TTS (prefers offline voices)"
    );

    companion object {
        fun fromId(id: String?): AeraVoiceMode =
            entries.firstOrNull { it.id == id } ?: GOOGLE_VOICE
    }
}

/** Real lifecycle states for a single Aera voice call session. */
enum class AeraCallState(val label: String) {
    CONNECTING("Connecting"),
    LISTENING("Listening"),
    PROCESSING("Processing"),
    SPEAKING("Speaking"),
    MUTED("Muted"),
    PAUSED("Paused"),
    RECONNECTING("Reconnecting"),
    FAILED("Failed"),
    ENDED("Ended")
}

/** Three presentations sharing one single Aera call session, timer, and audio stream. */
enum class AeraCallPresentation {
    FULL,
    COMPACT_CARD,
    TOP_PILL
}

/** Original character shapes for Aera (Spark-native, no copied brand mascot). */
enum class AeraCharacterShape(val id: String, val label: String) {
    CLOUD("cloud", "Cloud"),
    CIRCLE("circle", "Sun"),
    TRIANGLE("triangle", "Peak"),
    PEBBLE("pebble", "Pebble"),
    PET("pet", "Bunny"),
    SCALLOP("scallop", "Bloom"),
    HEART("heart", "Heart"),
    DIAMOND("diamond", "Kite"),
    HEXAGON("hexagon", "Gem"),
    MOON("moon", "Moon"),
    DROP("drop", "Drop"),
    BOT("bot", "Bot");

    companion object {
        fun fromId(id: String?): AeraCharacterShape =
            entries.firstOrNull { it.id == id } ?: CLOUD
    }
}

enum class AeraEyeStyle(val id: String, val label: String) {
    OVAL("oval", "Oval"),
    HAPPY("happy", "Happy"),
    CLOSED("closed", "Calm"),
    DOT("dot", "Dot"),
    WINK("wink", "Wink");

    companion object {
        fun fromId(id: String?): AeraEyeStyle =
            entries.firstOrNull { it.id == id } ?: OVAL
    }
}

enum class AeraGlassesStyle(val id: String, val label: String) {
    NONE("none", "None"),
    ROUND("round", "Round"),
    SUNGLASSES("sun", "Shades"),
    MONOCLE("monocle", "Monocle");

    companion object {
        fun fromId(id: String?): AeraGlassesStyle =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class AeraExtraStyle(val id: String, val label: String) {
    NONE("none", "None"),
    BOWTIE("bowtie", "Bowtie"),
    HEADPHONES("headphones", "Phones"),
    BERET("beret", "Beret"),
    LIGHTBULB("bulb", "Idea");

    companion object {
        fun fromId(id: String?): AeraExtraStyle =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class AeraTextureStyle(val id: String, val label: String) {
    SOFT_3D("soft_3d", "Soft 3D"),
    MATTE("matte", "Matte"),
    FUZZY("fuzzy", "Fuzzy");

    companion object {
        fun fromId(id: String?): AeraTextureStyle =
            entries.firstOrNull { it.id == id } ?: SOFT_3D
    }
}

@Immutable
data class AeraCharacterSpec(
    val shape: AeraCharacterShape = AeraCharacterShape.CLOUD,
    val bodyColorHex: Long = 0xFFE8EDFA,
    val eyes: AeraEyeStyle = AeraEyeStyle.OVAL,
    val glasses: AeraGlassesStyle = AeraGlassesStyle.NONE,
    val extras: AeraExtraStyle = AeraExtraStyle.NONE,
    val texture: AeraTextureStyle = AeraTextureStyle.SOFT_3D,
    val presetId: String = "preset_cloud"
)

@Immutable
data class AeraCharacterPreset(
    val id: String,
    val label: String,
    val isCustom: Boolean = false,
    val spec: AeraCharacterSpec
)

val AeraDefaultPresets: List<AeraCharacterPreset> = listOf(
    AeraCharacterPreset(
        id = "preset_cloud",
        label = "Cloud",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.CLOUD,
            bodyColorHex = 0xFFE8EDFA,
            eyes = AeraEyeStyle.OVAL,
            glasses = AeraGlassesStyle.NONE,
            extras = AeraExtraStyle.NONE,
            texture = AeraTextureStyle.SOFT_3D,
            presetId = "preset_cloud"
        )
    ),
    AeraCharacterPreset(
        id = "preset_heart",
        label = "Heart",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.HEART,
            bodyColorHex = 0xFFD946EF,
            eyes = AeraEyeStyle.OVAL,
            glasses = AeraGlassesStyle.SUNGLASSES,
            extras = AeraExtraStyle.NONE,
            texture = AeraTextureStyle.FUZZY,
            presetId = "preset_heart"
        )
    ),
    AeraCharacterPreset(
        id = "preset_peak",
        label = "Peak",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.TRIANGLE,
            bodyColorHex = 0xFFF4B400,
            eyes = AeraEyeStyle.CLOSED,
            glasses = AeraGlassesStyle.ROUND,
            extras = AeraExtraStyle.BOWTIE,
            texture = AeraTextureStyle.FUZZY,
            presetId = "preset_peak"
        )
    ),
    AeraCharacterPreset(
        id = "preset_beat",
        label = "Beat",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.PET,
            bodyColorHex = 0xFFDB2777,
            eyes = AeraEyeStyle.CLOSED,
            glasses = AeraGlassesStyle.NONE,
            extras = AeraExtraStyle.HEADPHONES,
            texture = AeraTextureStyle.FUZZY,
            presetId = "preset_beat"
        )
    ),
    AeraCharacterPreset(
        id = "preset_frog",
        label = "Pebble",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.PEBBLE,
            bodyColorHex = 0xFF53B83E,
            eyes = AeraEyeStyle.DOT,
            glasses = AeraGlassesStyle.NONE,
            extras = AeraExtraStyle.BOWTIE,
            texture = AeraTextureStyle.FUZZY,
            presetId = "preset_frog"
        )
    ),
    AeraCharacterPreset(
        id = "preset_bloom",
        label = "Bloom",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.SCALLOP,
            bodyColorHex = 0xFFDC3545,
            eyes = AeraEyeStyle.DOT,
            glasses = AeraGlassesStyle.MONOCLE,
            extras = AeraExtraStyle.NONE,
            texture = AeraTextureStyle.FUZZY,
            presetId = "preset_bloom"
        )
    ),
    AeraCharacterPreset(
        id = "preset_kite",
        label = "Kite",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.DIAMOND,
            bodyColorHex = 0xFFF5C518,
            eyes = AeraEyeStyle.OVAL,
            glasses = AeraGlassesStyle.SUNGLASSES,
            extras = AeraExtraStyle.NONE,
            texture = AeraTextureStyle.MATTE,
            presetId = "preset_kite"
        )
    ),
    AeraCharacterPreset(
        id = "preset_gem",
        label = "Gem",
        spec = AeraCharacterSpec(
            shape = AeraCharacterShape.HEXAGON,
            bodyColorHex = 0xFF2563EB,
            eyes = AeraEyeStyle.OVAL,
            glasses = AeraGlassesStyle.NONE,
            extras = AeraExtraStyle.BERET,
            texture = AeraTextureStyle.MATTE,
            presetId = "preset_gem"
        )
    )
)

val AeraColorSwatches: List<Long> = listOf(
    0xFFF06292,
    0xFFCE54D9,
    0xFF9159F6,
    0xFF3E6CF0,
    0xFF00A8F3,
    0xFF00A896,
    0xFF9AC912
)

@Immutable
data class AeraAttachment(
    val id: String,
    val name: String,
    val uriString: String,
    val mimeType: String,
    val uploadState: String = "Attached"
)

enum class AeraTranscriptStatus(val label: String) {
    COMPLETE("Transcript available"),
    PARTIAL("Partial transcript"),
    UNAVAILABLE("Transcript unavailable")
}

enum class AeraSummaryState(val label: String) {
    PREPARING("Preparing"),
    READY("Ready"),
    FAILED("Couldn't summarize")
}

@Immutable
data class AeraCallSummary(
    val sessionId: String,
    val durationSeconds: Int,
    val keyPoints: List<String>,
    val decisions: List<String>,
    val nextSteps: List<String>,
    val actionOutcomes: List<String>,
    val transcriptStatus: AeraTranscriptStatus,
    val summaryState: AeraSummaryState,
    val errorNote: String? = null
)

@Immutable
data class AeraProjectStatus(
    val projectId: String,
    val name: String,
    val branchOrCommit: String,
    val sourcesCount: Int,
    val buildStatus: String,
    val currentStep: String,
    val latestTestEvidence: String,
    val apkLink: String?,
    val lastCheckedMs: Long,
    val isOfflineCached: Boolean = false
)

@Immutable
data class AeraResumeBriefing(
    val title: String,
    val lastBuild: String,
    val nextWork: String,
    val dueReminders: Int,
    val pendingBlockers: String,
    val checkedAtLabel: String
)

enum class AeraMessageStatus { SENDING, STREAMING, SENT, FAILED }

@Immutable
data class AeraMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long,
    val status: AeraMessageStatus = AeraMessageStatus.SENT,
    val attachments: List<AeraAttachment> = emptyList(),
    val summaryCard: AeraCallSummary? = null,
    val briefingCard: AeraResumeBriefing? = null,
    val isLocalOnly: Boolean = false
)

enum class AeraTaskStatus(val label: String) {
    QUEUED("Queued"),
    STARTED("Started"),
    WORKING("Working"),
    WAITING("Waiting"),
    BLOCKED("Needs attention"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

@Immutable
data class AeraTaskStep(
    val id: String,
    val title: String,
    val detail: String,
    val status: AeraTaskStatus,
    val timestampLabel: String
)

@Immutable
data class AeraTaskItem(
    val id: String,
    val title: String,
    val status: AeraTaskStatus,
    val summary: String,
    val lastCheckedLabel: String,
    val source: String,
    val artifactLink: String? = null,
    val steps: List<AeraTaskStep> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class AeraReminder(
    val id: String,
    val title: String,
    val triggerAtMs: Long,
    val repeatRule: String = "Once",
    val timezoneId: String = "Asia/Kolkata",
    val enabled: Boolean = true,
    val lastDeliveryLabel: String = "Local only · scheduler opt-in"
)

@Immutable
data class AeraPluginState(
    val id: String,
    val name: String,
    val provider: String,
    val connected: Boolean,
    val scopes: List<String>,
    val statusLabel: String,
    val lastError: String? = null
)

@Immutable
data class AeraMemoryItem(
    val id: String,
    val text: String,
    val createdAtMs: Long
)

@Immutable
data class AeraVoiceOption(
    val id: String,
    val displayName: String,
    val localeTag: String,
    val isOfflineInstalled: Boolean,
    val styleHint: String
)

@Immutable
data class AeraAssetManifest(
    val version: Int = 1,
    val hostAuthorized: Boolean = false,
    val statusLabel: String = "Local development assets (cloud gallery blocked — no authorized HTTPS host)",
    val assets: List<AeraAssetEntry> = emptyList()
)

@Immutable
data class AeraAssetEntry(
    val id: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val fallbackPresetId: String
)

@Immutable
data class AeraCapabilityResult(
    val action: String,
    val succeeded: Boolean,
    val verified: Boolean,
    val message: String,
    val requiresUserAction: Boolean = false
)

@Immutable
data class AeraProfile(
    val accountId: String = "guest",
    val displayName: String = "Aera",
    val character: AeraCharacterSpec = AeraDefaultPresets.first().spec,
    val voiceMode: AeraVoiceMode = AeraVoiceMode.GOOGLE_VOICE,
    val cloudVoiceId: String = "",
    val googleVoiceId: String = "",
    val startScreen: String = "chat",
    val onboardingComplete: Boolean = false,
    val onboardingDeclined: Boolean = false,
    val transcriptRetentionEnabled: Boolean = true,
    val memoryEnabled: Boolean = true,
    val askAboutScreenOptIn: Boolean = false,
    val syncStatus: String = "Saved locally on device (account-isolated)"
)
