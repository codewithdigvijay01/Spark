package com.example.voice

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.screens.main.SfChatIcons
import com.example.ui.theme.InterFont

private enum class VoiceSheetPage {
    SETTINGS,
    CHOOSE_VOICE
}

/**
 * Full-overlay modal Settings + Choose a Voice bottom sheet matching the minimal iOS screenshots.
 * Renders above the orb canvas so the centered orb stays completely locked in size and position.
 */
@Composable
fun VoiceSettingsBottomSheetOverlay(
    visible: Boolean,
    isDark: Boolean,
    settings: VoiceSettingsState,
    availableRoutes: List<AudioOutputRoute>,
    previewingVoiceId: String?,
    previewErrorMessage: String?,
    onDismiss: () -> Unit,
    onSelectVoice: (VoiceOption) -> Unit,
    onPreviewVoice: (VoiceOption) -> Unit,
    onDismissPreviewError: () -> Unit,
    onSelectLanguage: (VoiceLanguageOption) -> Unit,
    onSelectAudioOutput: (AudioOutputRoute) -> Unit,
    onToggleInterrupt: (Boolean) -> Unit,
    onToggleAutoListen: (Boolean) -> Unit,
    onToggleNoiseSuppression: (Boolean) -> Unit,
    onToggleSoundEffects: (Boolean) -> Unit
) {
    var activePage by remember(visible) { mutableStateOf(VoiceSheetPage.SETTINGS) }
    var showLanguagePopup by remember(visible) { mutableStateOf(false) }
    var showAudioOutputPopup by remember(visible) { mutableStateOf(false) }

    BackHandler(enabled = visible) {
        when {
            showLanguagePopup -> showLanguagePopup = false
            showAudioOutputPopup -> showAudioOutputPopup = false
            activePage == VoiceSheetPage.CHOOSE_VOICE -> activePage = VoiceSheetPage.SETTINGS
            else -> onDismiss()
        }
    }

    // Dimmed backdrop covering entire screen & orb (zero orb resize!)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        when {
                            showLanguagePopup -> showLanguagePopup = false
                            showAudioOutputPopup -> showAudioOutputPopup = false
                            else -> onDismiss()
                        }
                    }
                )
                .testTag("voice_settings_dim_backdrop")
        )
    }

    // Rounded white/dark bottom sheet
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 260)
            ) + fadeIn(animationSpec = tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 210)
            ) + fadeOut(animationSpec = tween(160))
        ) {
            val sheetBg = if (isDark) Color(0xFF1A1C23) else Color(0xFFFFFFFF)
            val cardBg = if (isDark) Color(0xFF23262F) else Color(0xFFFFFFFF)
            val borderColor = if (isDark) Color.White.copy(alpha = 0.11f) else Color(0xFFE7E7EC)
            val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF0F0F5)
            val primaryText = if (isDark) Color(0xFFF5F6FA) else Color(0xFF171717)
            val secondaryText = if (isDark) Color(0xFF9CA3AF) else Color(0xFF777777)
            val handleColor = if (isDark) Color.White.copy(alpha = 0.24f) else Color(0xFFDCDCE2)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("voice_settings_sheet"),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = sheetBg,
                shadowElevation = 18.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 22.dp)
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(handleColor)
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    AnimatedContent(
                        targetState = activePage,
                        transitionSpec = {
                            if (targetState == VoiceSheetPage.CHOOSE_VOICE) {
                                (slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(150)))
                            } else {
                                (slideInHorizontally(tween(240)) { -it / 3 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(150)))
                            }
                        },
                        label = "voice_settings_page_switch"
                    ) { page ->
                        when (page) {
                            VoiceSheetPage.SETTINGS -> {
                                SettingsMainSheetContent(
                                    isDark = isDark,
                                    cardBg = cardBg,
                                    borderColor = borderColor,
                                    dividerColor = dividerColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    settings = settings,
                                    availableRoutes = availableRoutes,
                                    showLanguagePopup = showLanguagePopup,
                                    onToggleLanguagePopup = {
                                        showAudioOutputPopup = false
                                        showLanguagePopup = !showLanguagePopup
                                    },
                                    onDismissLanguagePopup = { showLanguagePopup = false },
                                    showAudioOutputPopup = showAudioOutputPopup,
                                    onToggleAudioOutputPopup = {
                                        showLanguagePopup = false
                                        showAudioOutputPopup = !showAudioOutputPopup
                                    },
                                    onDismissAudioOutputPopup = { showAudioOutputPopup = false },
                                    onOpenChooseVoice = {
                                        showLanguagePopup = false
                                        showAudioOutputPopup = false
                                        activePage = VoiceSheetPage.CHOOSE_VOICE
                                    },
                                    onSelectLanguage = {
                                        showLanguagePopup = false
                                        onSelectLanguage(it)
                                    },
                                    onSelectAudioOutput = {
                                        showAudioOutputPopup = false
                                        onSelectAudioOutput(it)
                                    },
                                    onToggleInterrupt = onToggleInterrupt,
                                    onToggleAutoListen = onToggleAutoListen,
                                    onToggleNoiseSuppression = onToggleNoiseSuppression,
                                    onToggleSoundEffects = onToggleSoundEffects
                                )
                            }

                            VoiceSheetPage.CHOOSE_VOICE -> {
                                ChooseVoiceSheetContent(
                                    isDark = isDark,
                                    cardBg = cardBg,
                                    borderColor = borderColor,
                                    dividerColor = dividerColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    selectedVoiceId = settings.selectedVoiceId,
                                    previewingVoiceId = previewingVoiceId,
                                    previewErrorMessage = previewErrorMessage,
                                    onBack = { activePage = VoiceSheetPage.SETTINGS },
                                    onSelectVoice = onSelectVoice,
                                    onPreviewVoice = onPreviewVoice,
                                    onDismissPreviewError = onDismissPreviewError
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMainSheetContent(
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    dividerColor: Color,
    primaryText: Color,
    secondaryText: Color,
    settings: VoiceSettingsState,
    availableRoutes: List<AudioOutputRoute>,
    showLanguagePopup: Boolean,
    onToggleLanguagePopup: () -> Unit,
    onDismissLanguagePopup: () -> Unit,
    showAudioOutputPopup: Boolean,
    onToggleAudioOutputPopup: () -> Unit,
    onDismissAudioOutputPopup: () -> Unit,
    onOpenChooseVoice: () -> Unit,
    onSelectLanguage: (VoiceLanguageOption) -> Unit,
    onSelectAudioOutput: (AudioOutputRoute) -> Unit,
    onToggleInterrupt: (Boolean) -> Unit,
    onToggleAutoListen: (Boolean) -> Unit,
    onToggleNoiseSuppression: (Boolean) -> Unit,
    onToggleSoundEffects: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Settings",
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            color = primaryText
        )
        Spacer(modifier = Modifier.height(16.dp))

        // Main grouped card matching Screenshot 2, 3, 4
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(20.dp))
        ) {
            // 1. Voice -> pushes Choose a voice
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button, onClick = onOpenChooseVoice)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("voice_settings_row_voice"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.Waveform,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Voice",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.5.sp,
                    color = primaryText,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = settings.selectedVoice.displayName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    color = secondaryText
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = SfChatIcons.ChevronRightThin,
                    contentDescription = "Choose a voice",
                    tint = secondaryText,
                    modifier = Modifier.size(16.dp)
                )
            }

            HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))

            // 2. Language -> floating white dropdown popup (Screenshot 3 style)
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClick = onToggleLanguagePopup)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("voice_settings_row_language"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = SfChatIcons.Globe,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Language",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.5.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = settings.selectedLanguage.label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.sp,
                        color = secondaryText
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = SfChatIcons.ChevronDown,
                        contentDescription = "Select language",
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (showLanguagePopup) {
                    Popup(
                        alignment = Alignment.BottomEnd,
                        offset = IntOffset(0, -12),
                        onDismissRequest = onDismissLanguagePopup,
                        properties = PopupProperties(focusable = true)
                    ) {
                        FloatingSelectionMenuCard(
                            isDark = isDark,
                            width = 248.dp,
                            maxHeight = 320.dp,
                            testTag = "voice_language_dropdown_card"
                        ) {
                            VoiceCatalog.languages.forEach { lang ->
                                val selected = lang.id == settings.selectedLanguageId
                                FloatingMenuOptionRow(
                                    label = lang.label,
                                    selected = selected,
                                    primaryText = primaryText,
                                    onClick = { onSelectLanguage(lang) }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))

            // 3. Change audio output -> floating white popup (Screenshot 2 style)
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClick = onToggleAudioOutputPopup)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("voice_settings_row_audio_output"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = SfChatIcons.SpeakerBoldOutline,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Change audio output",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.5.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = settings.audioOutputRoute.label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.sp,
                        color = secondaryText
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = SfChatIcons.ChevronDown,
                        contentDescription = "Change audio output",
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (showAudioOutputPopup) {
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(0, -140),
                        onDismissRequest = onDismissAudioOutputPopup,
                        properties = PopupProperties(focusable = true)
                    ) {
                        FloatingSelectionMenuCard(
                            isDark = isDark,
                            width = 216.dp,
                            maxHeight = 240.dp,
                            testTag = "voice_audio_output_popup_card"
                        ) {
                            availableRoutes.forEach { route ->
                                val selected = route == settings.audioOutputRoute
                                FloatingMenuOptionRow(
                                    label = route.label,
                                    selected = selected,
                                    primaryText = primaryText,
                                    leadingIcon = when (route) {
                                        AudioOutputRoute.SPEAKER -> Icons.Rounded.VolumeUp
                                        AudioOutputRoute.PHONE -> Icons.Rounded.PhoneInTalk
                                        AudioOutputRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                                    },
                                    onClick = { onSelectAudioOutput(route) }
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Conversation settings card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(20.dp))
        ) {
            SettingsToggleRow(
                title = "Interrupt assistant",
                subtitle = "Speak anytime to pause Spark mid-sentence",
                checked = settings.interruptAssistant,
                primaryText = primaryText,
                secondaryText = secondaryText,
                isDark = isDark,
                testTag = "voice_toggle_interrupt",
                onCheckedChange = onToggleInterrupt
            )
            HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsToggleRow(
                title = "Automatic listening",
                subtitle = "Keep listening automatically between replies",
                checked = settings.automaticListening,
                primaryText = primaryText,
                secondaryText = secondaryText,
                isDark = isDark,
                testTag = "voice_toggle_auto_listen",
                onCheckedChange = onToggleAutoListen
            )
            HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsToggleRow(
                title = "Noise & echo suppression",
                subtitle = "Hardware echo cancellation when supported",
                checked = settings.noiseSuppression,
                primaryText = primaryText,
                secondaryText = secondaryText,
                isDark = isDark,
                testTag = "voice_toggle_noise",
                onCheckedChange = onToggleNoiseSuppression
            )
            HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsToggleRow(
                title = "Sound effects",
                subtitle = "Subtle audio chimes for voice states",
                checked = settings.soundEffectsEnabled,
                primaryText = primaryText,
                secondaryText = secondaryText,
                isDark = isDark,
                testTag = "voice_toggle_sounds",
                onCheckedChange = onToggleSoundEffects
            )
        }
    }
}

@Composable
private fun ChooseVoiceSheetContent(
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    dividerColor: Color,
    primaryText: Color,
    secondaryText: Color,
    selectedVoiceId: String,
    previewingVoiceId: String?,
    previewErrorMessage: String?,
    onBack: () -> Unit,
    onSelectVoice: (VoiceOption) -> Unit,
    onPreviewVoice: (VoiceOption) -> Unit,
    onDismissPreviewError: () -> Unit
) {
    val pillBg = if (isDark) Color(0xFF2B2E38) else Color(0xFFF5F5F7)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        // Header with circular back arrow + Choose a voice title
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(pillBg)
                    .clickable(role = Role.Button, onClick = onBack)
                    .testTag("choose_voice_back_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SfChatIcons.ChevronLeft,
                    contentDescription = "Back to Settings",
                    tint = primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = "Choose a voice",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                color = primaryText
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Natural Spark voices · Instant switch",
            fontFamily = InterFont,
            fontSize = 12.sp,
            color = secondaryText,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        if (!previewErrorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEF4444).copy(alpha = 0.10f))
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onDismissPreviewError)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = previewErrorMessage,
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = Color(0xFFDC2626),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        VoiceCategory.entries.forEach { category ->
            val categoryVoices = VoiceCatalog.voices.filter { it.category == category }
            Text(
                text = category.headerTitle,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = secondaryText,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            ) {
                categoryVoices.forEachIndexed { idx, voice ->
                    val isSelected = voice.id.equals(selectedVoiceId, ignoreCase = true)
                    val isPreviewing = voice.id.equals(previewingVoiceId, ignoreCase = true)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = { onSelectVoice(voice) })
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("choose_voice_row_${voice.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = voice.displayName,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.5.sp,
                                    color = primaryText
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(pillBg)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = voice.languageBadge,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 10.5.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = voice.description,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Working Preview button
                        Surface(
                            onClick = { onPreviewVoice(voice) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPreviewing) primaryText else pillBg,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("preview_voice_${voice.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isPreviewing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.6.dp,
                                        color = if (isDark) Color(0xFF171717) else Color.White
                                    )
                                    Text(
                                        text = "Stop",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = if (isDark) Color(0xFF171717) else Color.White
                                    )
                                } else {
                                    Icon(
                                        imageVector = SfChatIcons.PlayTriangleFilled,
                                        contentDescription = "Preview ${voice.displayName}",
                                        tint = primaryText,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Preview",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier.size(22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = SfChatIcons.CheckBold,
                                    contentDescription = "Selected",
                                    tint = primaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (idx < categoryVoices.lastIndex) {
                        HorizontalDivider(thickness = 0.8.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun FloatingSelectionMenuCard(
    isDark: Boolean,
    width: androidx.compose.ui.unit.Dp,
    maxHeight: androidx.compose.ui.unit.Dp,
    testTag: String,
    content: @Composable () -> Unit
) {
    val bg = if (isDark) Color(0xFF252833) else Color(0xFFFFFFFF)
    val border = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E5EA)

    Surface(
        modifier = Modifier
            .width(width)
            .heightIn(max = maxHeight)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .testTag(testTag),
        shape = RoundedCornerShape(22.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun FloatingMenuOptionRow(
    label: String,
    selected: Boolean,
    primaryText: Color,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = primaryText.copy(alpha = 0.82f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 15.sp,
            color = primaryText,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = SfChatIcons.CheckBold,
                contentDescription = "Selected",
                tint = primaryText,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    primaryText: Color,
    secondaryText: Color,
    isDark: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                color = primaryText
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (isDark) Color(0xFF171717) else Color.White,
                checkedTrackColor = if (isDark) Color.White else Color(0xFF171717),
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = if (isDark) Color(0xFF393C47) else Color(0xFFD1D1D6),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}
