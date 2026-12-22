package com.example.ui.screens.customize

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.customize.VoiceSettingsRepository
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import com.example.util.TtsVoiceManager
import com.example.util.rememberIsReduceMotion
import com.example.voice.VoiceCatalog
import com.example.voice.VoiceOption
import com.example.voice.VoicePreferences
import com.example.voice.VoiceToneOption
import kotlinx.coroutines.launch

/**
 * Pure Light iOS-inspired bottom sheet for Assistant Voice customization:
 * - Spark voices only (never exposes engine/model names), each with real ▶ preview + check
 * - Segmented Tone chips (Calm, Friendly, Energetic) that audibly alter TTS pitch/speed & live pacing
 * - Language chips (Hindi, Hinglish, English, Auto-detect)
 * - Syncs to Firestore `users/{uid}/settings/voice` and applies to TTS, Live mode, and Spark Everywhere.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantVoiceBottomSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberIsReduceMotion()
    val voiceSettings by VoicePreferences.state.collectAsStateWithLifecycle()
    val syncState by VoiceSettingsRepository.syncState.collectAsStateWithLifecycle()
    val ttsState by TtsVoiceManager.playerState.collectAsStateWithLifecycle()

    val repo = remember(context) { VoiceSettingsRepository(context.applicationContext) }
    var previewingVoiceId by remember { mutableStateOf<String?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        VoiceSettingsRepository.initializeIfNeeded(context)
        onDispose {
            TtsVoiceManager.stopPreviewSample()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun persistSelection(
        voiceId: String = voiceSettings.selectedVoiceId,
        toneId: String = voiceSettings.selectedToneId,
        languageId: String = voiceSettings.selectedLanguageId
    ) {
        scope.launch {
            repo.saveVoiceSettings(
                voiceId = voiceId,
                toneId = toneId,
                languageId = languageId
            )
        }
    }

    fun triggerVoicePreview(voice: VoiceOption) {
        SparkHaptics.tick(context)
        if (previewingVoiceId == voice.id) {
            previewingVoiceId = null
            TtsVoiceManager.stopPreviewSample()
            return
        }
        previewError = null
        previewingVoiceId = voice.id
        TtsVoiceManager.previewVoiceSample(
            context = context,
            voice = voice,
            tone = voiceSettings.selectedTone,
            language = voiceSettings.selectedLanguage,
            onFinished = {
                if (previewingVoiceId == voice.id) {
                    previewingVoiceId = null
                }
            },
            onError = { err ->
                previewingVoiceId = null
                previewError = err
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = {
            TtsVoiceManager.stopPreviewSample()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = CustomizeColors.MainBg,
        contentColor = CustomizeColors.PrimaryText,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD1D1D6))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("assistant_voice_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Centered Title + sync indicator
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Assistant voice",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CustomizeColors.PrimaryText
                    )
                )
                val subtitle = when {
                    syncState.isSaving -> "Saving..."
                    !previewError.isNullOrBlank() -> previewError!!
                    !syncState.errorMessage.isNullOrBlank() -> syncState.errorMessage!!
                    else -> "Applies to chat voice replies, Live mode, and Spark Everywhere"
                }
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = if (!previewError.isNullOrBlank()) Color(0xFFFF3B30) else CustomizeColors.SecondaryText
                    )
                )
            }

            // Section 1: Voices (2 Spark voices, ▶ preview + checkmark)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Voice",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CustomizeColors.SecondaryText
                    ),
                    modifier = Modifier.padding(start = 4.dp)
                )

                val cardShape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(CustomizeColors.GroupedBg, cardShape)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, cardShape)
                ) {
                    VoiceCatalog.voices.forEachIndexed { idx, voice ->
                        val isSelected = voiceSettings.selectedVoiceId.equals(voice.id, ignoreCase = true)
                        val isPreviewing = previewingVoiceId == voice.id

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .clickable(role = Role.Button) {
                                    SparkHaptics.tick(context)
                                    persistSelection(voiceId = voice.id)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("assistant_voice_option_${voice.displayName.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { triggerVoicePreview(voice) },
                                shape = CircleShape,
                                color = if (isPreviewing) CustomizeColors.PrimaryText else CustomizeColors.MainBg,
                                border = BorderStroke(0.75.dp, CustomizeColors.HairlineBorder),
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics {
                                        contentDescription = if (isPreviewing) {
                                            "Stop ${voice.displayName} preview"
                                        } else {
                                            "Preview ${voice.displayName}"
                                        }
                                    }
                                    .testTag("assistant_voice_preview_${voice.displayName.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = if (isPreviewing) Color.White else CustomizeColors.PrimaryText,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = voice.displayName,
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.5.sp,
                                        color = CustomizeColors.PrimaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = voice.description,
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontSize = 12.5.sp,
                                        color = CustomizeColors.SecondaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier.size(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = CustomizeColors.PrimaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        if (idx < VoiceCatalog.voices.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                                thickness = 0.75.dp,
                                color = CustomizeColors.HairlineBorder
                            )
                        }
                    }
                }
            }

            // Section 2: Tone segmented control (Calm, Friendly, Energetic)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tone",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CustomizeColors.SecondaryText
                    ),
                    modifier = Modifier.padding(start = 4.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CustomizeColors.GroupedBg)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(18.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VoiceToneOption.entries.forEach { tone ->
                        val selected = voiceSettings.selectedTone == tone
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) CustomizeColors.MainBg else Color.Transparent,
                            animationSpec = if (reduceMotion) tween(0) else spring(stiffness = 500f),
                            label = "tone_segment_bg"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .then(
                                    if (selected) {
                                        Modifier.shadow(
                                            elevation = 1.5.dp,
                                            shape = RoundedCornerShape(14.dp),
                                            ambientColor = Color.Black.copy(alpha = 0.06f)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    persistSelection(toneId = tone.id)
                                }
                                .testTag("assistant_voice_tone_${tone.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tone.label,
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = if (selected) CustomizeColors.PrimaryText else CustomizeColors.SecondaryText
                                )
                            )
                        }
                    }
                }
            }

            // Section 3: Language chips (Hindi, Hinglish, English, Auto-detect)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Language",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CustomizeColors.SecondaryText
                    ),
                    modifier = Modifier.padding(start = 4.dp)
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceCatalog.assistantSheetLanguages.forEach { lang ->
                        val selected = voiceSettings.selectedLanguageId == lang.id
                        Surface(
                            onClick = {
                                SparkHaptics.tick(context)
                                persistSelection(languageId = lang.id)
                            },
                            shape = CircleShape,
                            color = if (selected) CustomizeColors.PrimaryText else CustomizeColors.GroupedBg,
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = if (selected) CustomizeColors.PrimaryText else CustomizeColors.HairlineBorder
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("assistant_voice_lang_${lang.id}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lang.label,
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = if (selected) Color.White else CustomizeColors.PrimaryText
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
