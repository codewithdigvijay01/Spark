package com.example.voice

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.assistant.live.LiveConsentActivity
import com.example.assistant.live.SparkLiveService
import com.example.ui.screens.main.SfChatIcons
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics

/**
 * Full-screen iOS-inspired Advanced Voice Mode modal.
 * Keeps the central grayscale smoky orb permanently fixed at center coordinates even when
 * Settings / Choose a Voice bottom sheets open above it.
 */
@Composable
fun AdvancedVoiceModeScreen(
    visible: Boolean,
    onClose: () -> Unit,
    onCommitTurnToChat: (isUser: Boolean, text: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    val keyboardController = LocalSoftwareKeyboardController.current

    val voiceState by RealTimeVoiceEngine.state.collectAsState()
    val voiceSettings by VoicePreferences.state.collectAsState()

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showTopLeftMenu by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showTranscriptOverlay by remember { mutableStateOf(false) }
    var askSparkText by remember { mutableStateOf("") }

    LaunchedEffect(visible) {
        if (visible) {
            RealTimeVoiceEngine.setTurnCommittedListener { isUser, text ->
                onCommitTurnToChat(isUser, text)
            }
            RealTimeVoiceEngine.startSession(context)
        } else {
            showSettingsSheet = false
            showTopLeftMenu = false
            showPlusMenu = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            RealTimeVoiceEngine.setTurnCommittedListener(null)
        }
    }

    BackHandler(enabled = visible) {
        when {
            showSettingsSheet -> showSettingsSheet = false
            showTopLeftMenu -> showTopLeftMenu = false
            showPlusMenu -> showPlusMenu = false
            else -> {
                if (voiceState.isScreenSharing) {
                    SparkLiveService.stop(context)
                }
                RealTimeVoiceEngine.closeSession(playChime = true)
                onClose()
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(240)) + scaleIn(
            initialScale = 0.96f,
            animationSpec = tween(260)
        ),
        exit = fadeOut(animationSpec = tween(200)) + scaleOut(
            targetScale = 0.97f,
            animationSpec = tween(200)
        )
    ) {
        val bgColor = if (isDark) Color(0xFF0B0D12) else Color(0xFFFFFFFF)
        val circleBtnBg = if (isDark) Color(0xFF1F222B) else Color(0xFFF5F5F7)
        val primaryText = if (isDark) Color(0xFFF5F6FA) else Color(0xFF171717)
        val secondaryText = if (isDark) Color(0xFF9CA3AF) else Color(0xFF777777)
        val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("advanced_voice_mode_screen")
        ) {
            // 1. CENTER LAYER — Fixed circular grayscale cloud orb (never scales down or shifts when sheets open)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = (-18).dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                SparkHaptics.tick(context)
                                RealTimeVoiceEngine.onOrbTapped()
                            }
                        )
                        .semantics { contentDescription = "Spark AI Voice Orb. ${voiceState.statusHint}" },
                    contentAlignment = Alignment.Center
                ) {
                    AdvancedVoiceOrb(
                        visualState = voiceState.toOrbVisualState(),
                        micLevel = voiceState.micLevel,
                        speakerLevel = voiceState.speakerLevel,
                        size = 220.dp
                    )
                }
            }

            // 2. SUBTLE STATUS / TRANSCRIPT / ERROR LAYER BELOW ORB (Non-intrusive, never displaces orb)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 92.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showTranscriptOverlay &&
                    (voiceState.transcriptTurns.isNotEmpty() ||
                        voiceState.partialInputTranscript.isNotBlank() ||
                        voiceState.partialOutputTranscript.isNotBlank())
                ) {
                    LiveTranscriptCard(
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        turns = voiceState.transcriptTurns,
                        partialInput = voiceState.partialInputTranscript,
                        partialOutput = voiceState.partialOutputTranscript
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                if (!voiceState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isDark) Color(0xFF28191C) else Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.28f)),
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .testTag("voice_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = voiceState.errorMessage.orEmpty(),
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = {
                                    SparkHaptics.tick(context)
                                    RealTimeVoiceEngine.retryConnection()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = primaryText,
                                modifier = Modifier.testTag("voice_retry_button")
                            ) {
                                Text(
                                    text = "Retry",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = if (isDark) Color(0xFF171717) else Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    // Clean minimal status caption
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (voiceState.isScreenSharing) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (voiceState.isScreenPaused) Color(0xFFF59E0B) else Color(0xFF10B981))
                            )
                        }
                        Text(
                            text = voiceState.statusHint,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = secondaryText.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // 3. TOP BAR — Top-left minimal 2-line button & Top-right Customization sliders icon button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Top-left minimal navigation / live screen menu button
                Box {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    SparkHaptics.tick(context)
                                    VoiceSoundEngine.playTapTick(context)
                                    showTopLeftMenu = !showTopLeftMenu
                                }
                            )
                            .testTag("voice_top_left_menu_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(circleBtnBg),
                            contentAlignment = Alignment.Center
                        ) {
                            TwoLineMinimalIcon(color = primaryText)
                            if (voiceState.isScreenSharing) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                            }
                        }
                    }

                    if (showTopLeftMenu) {
                        Popup(
                            alignment = Alignment.TopStart,
                            offset = IntOffset(0, 140),
                            onDismissRequest = { showTopLeftMenu = false },
                            properties = PopupProperties(focusable = true)
                        ) {
                            VoicePopupActionMenu(
                                isDark = isDark,
                                primaryText = primaryText,
                                borderColor = borderColor,
                                isScreenSharing = voiceState.isScreenSharing,
                                isTranscriptVisible = showTranscriptOverlay,
                                onToggleScreenShare = {
                                    showTopLeftMenu = false
                                    if (voiceState.isScreenSharing) {
                                        SparkLiveService.stop(context)
                                    } else {
                                        context.startActivity(
                                            LiveConsentActivity.createLaunchIntent(
                                                context = context,
                                                voiceBridgeMode = true
                                            )
                                        )
                                    }
                                },
                                onToggleTranscript = {
                                    showTopLeftMenu = false
                                    showTranscriptOverlay = !showTranscriptOverlay
                                },
                                onOpenSettings = {
                                    showTopLeftMenu = false
                                    showSettingsSheet = true
                                },
                                onClearTranscript = {
                                    showTopLeftMenu = false
                                    RealTimeVoiceEngine.clearTranscript()
                                }
                            )
                        }
                    }
                }

                // Top-right Customization sliders icon button
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                SparkHaptics.tick(context)
                                VoiceSoundEngine.playTapTick(context)
                                showSettingsSheet = true
                            }
                        )
                        .testTag("voice_customization_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(circleBtnBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SfChatIcons.HeaderActionControlIcon,
                            contentDescription = "Voice settings",
                            tint = primaryText,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // 4. BOTTOM FLOATING INPUT + MIC MUTE + SOLID CLOSE BAR (Screenshot 1 exact geometry)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Compact floating input pill: [ +  Ask Spark (Send↑ when typed) ]
                Box(modifier = Modifier.weight(1f)) {
                    val pillBg = if (isDark) Color(0xFF1A1C23) else Color(0xFFFFFFFF)
                    val hasTypedText = askSparkText.trim().isNotEmpty()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .shadow(
                                elevation = if (isDark) 0.dp else 4.dp,
                                shape = RoundedCornerShape(999.dp),
                                ambientColor = Color.Black.copy(alpha = 0.06f),
                                spotColor = Color.Black.copy(alpha = 0.08f)
                            )
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
                            .padding(start = 6.dp, end = if (hasTypedText) 6.dp else 14.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("voice_bottom_ask_pill"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = {
                                        SparkHaptics.tick(context)
                                        showPlusMenu = !showPlusMenu
                                    }
                                )
                                .testTag("voice_plus_action_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = SfChatIcons.PlusBoldCute,
                                contentDescription = "Voice tools and screen share",
                                tint = primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (askSparkText.isEmpty()) {
                                Text(
                                    text = "Ask Spark",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 15.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = askSparkText,
                                onValueChange = { askSparkText = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("voice_ask_spark_input"),
                                textStyle = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 15.5.sp,
                                    color = primaryText
                                ),
                                singleLine = true,
                                cursorBrush = SolidColor(primaryText),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Send
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        val msg = askSparkText.trim()
                                        if (msg.isNotEmpty()) {
                                            askSparkText = ""
                                            keyboardController?.hide()
                                            RealTimeVoiceEngine.sendTypedMessage(msg)
                                        }
                                    }
                                )
                            )
                        }

                        if (hasTypedText) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(primaryText)
                                    .clickable(
                                        role = Role.Button,
                                        onClick = {
                                            val msg = askSparkText.trim()
                                            if (msg.isNotEmpty()) {
                                                SparkHaptics.tick(context)
                                                askSparkText = ""
                                                keyboardController?.hide()
                                                RealTimeVoiceEngine.sendTypedMessage(msg)
                                            }
                                        }
                                    )
                                    .testTag("voice_send_typed_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = SfChatIcons.SendUpBoldCute,
                                    contentDescription = "Send prompt to voice assistant",
                                    tint = if (isDark) Color(0xFF171717) else Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (showPlusMenu) {
                        Popup(
                            alignment = Alignment.BottomStart,
                            offset = IntOffset(0, -160),
                            onDismissRequest = { showPlusMenu = false },
                            properties = PopupProperties(focusable = true)
                        ) {
                            VoicePopupActionMenu(
                                isDark = isDark,
                                primaryText = primaryText,
                                borderColor = borderColor,
                                isScreenSharing = voiceState.isScreenSharing,
                                isTranscriptVisible = showTranscriptOverlay,
                                onToggleScreenShare = {
                                    showPlusMenu = false
                                    if (voiceState.isScreenSharing) {
                                        SparkLiveService.stop(context)
                                    } else {
                                        context.startActivity(
                                            LiveConsentActivity.createLaunchIntent(
                                                context = context,
                                                voiceBridgeMode = true
                                            )
                                        )
                                    }
                                },
                                onToggleTranscript = {
                                    showPlusMenu = false
                                    showTranscriptOverlay = !showTranscriptOverlay
                                },
                                onOpenSettings = {
                                    showPlusMenu = false
                                    showSettingsSheet = true
                                },
                                onClearTranscript = {
                                    showPlusMenu = false
                                    RealTimeVoiceEngine.clearTranscript()
                                }
                            )
                        }
                    }
                }

                // Mic Mute / Unmute circular button
                val muteBg = when {
                    voiceState.isMuted -> if (isDark) Color(0xFF332024) else Color(0xFFF3F3F5)
                    else -> circleBtnBg
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(muteBg)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                SparkHaptics.tick(context)
                                RealTimeVoiceEngine.toggleMute()
                            }
                        )
                        .testTag("voice_mute_toggle_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (voiceState.isMuted) SfChatIcons.MicOffBoldCute else SfChatIcons.MicBoldCute,
                        contentDescription = if (voiceState.isMuted) "Unmute microphone" else "Mute microphone",
                        tint = primaryText,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Solid black circular Close (X) button
                val closeCircleBg = if (isDark) Color.White else Color(0xFF171717)
                val closeIconTint = if (isDark) Color(0xFF171717) else Color.White
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(closeCircleBg)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                SparkHaptics.tick(context)
                                if (voiceState.isScreenSharing) {
                                    SparkLiveService.stop(context)
                                }
                                RealTimeVoiceEngine.closeSession(playChime = true)
                                onClose()
                            }
                        )
                        .testTag("voice_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = SfChatIcons.XmarkFilled,
                        contentDescription = "Close voice mode",
                        tint = closeIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 5. MODAL CUSTOMIZATION PANEL + CHOOSE A VOICE SUBMENU (Dimmed backdrop + Bottom sheet)
            VoiceSettingsBottomSheetOverlay(
                visible = showSettingsSheet,
                isDark = isDark,
                settings = voiceSettings,
                availableRoutes = voiceState.availableRoutes,
                previewingVoiceId = voiceState.previewingVoiceId,
                previewErrorMessage = voiceState.previewErrorMessage,
                onDismiss = {
                    VoiceSoundEngine.playTapTick(context)
                    RealTimeVoiceEngine.stopPreview()
                    showSettingsSheet = false
                },
                onSelectVoice = { voice ->
                    SparkHaptics.tick(context)
                    VoiceSoundEngine.playTapTick(context)
                    val changed = voiceSettings.selectedVoiceId != voice.id
                    VoicePreferences.setVoice(context, voice.id)
                    if (changed && voiceState.isSessionOpen) {
                        RealTimeVoiceEngine.reconnectWithCurrentSettings()
                    }
                },
                onPreviewVoice = { voice ->
                    SparkHaptics.tick(context)
                    RealTimeVoiceEngine.previewVoice(context, voice)
                },
                onDismissPreviewError = {
                    RealTimeVoiceEngine.clearPreviewError()
                },
                onSelectLanguage = { lang ->
                    SparkHaptics.tick(context)
                    VoiceSoundEngine.playTapTick(context)
                    val changed = voiceSettings.selectedLanguageId != lang.id
                    VoicePreferences.setLanguage(context, lang.id)
                    if (changed && voiceState.isSessionOpen) {
                        RealTimeVoiceEngine.reconnectWithCurrentSettings()
                    }
                },
                onSelectAudioOutput = { route ->
                    SparkHaptics.tick(context)
                    VoiceSoundEngine.playTapTick(context)
                    RealTimeVoiceEngine.applyAudioOutputRoute(route)
                },
                onToggleInterrupt = { enabled ->
                    SparkHaptics.tick(context)
                    VoicePreferences.setInterruptAssistant(context, enabled)
                    if (voiceState.isSessionOpen) {
                        RealTimeVoiceEngine.reconnectWithCurrentSettings()
                    }
                },
                onToggleAutoListen = { enabled ->
                    SparkHaptics.tick(context)
                    VoicePreferences.setAutomaticListening(context, enabled)
                    if (voiceState.isSessionOpen) {
                        RealTimeVoiceEngine.reconnectWithCurrentSettings()
                    }
                },
                onToggleNoiseSuppression = { enabled ->
                    SparkHaptics.tick(context)
                    VoicePreferences.setNoiseSuppression(context, enabled)
                    if (voiceState.isSessionOpen) {
                        RealTimeVoiceEngine.reconnectWithCurrentSettings()
                    }
                },
                onToggleSoundEffects = { enabled ->
                    SparkHaptics.tick(context)
                    VoicePreferences.setSoundEffectsEnabled(context, enabled)
                }
            )
        }
    }
}

@Composable
private fun TwoLineMinimalIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 2.1.dp.toPx()
        drawLine(
            color = color,
            start = Offset(size.width * 0.18f, size.height * 0.36f),
            end = Offset(size.width * 0.82f, size.height * 0.36f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.18f, size.height * 0.64f),
            end = Offset(size.width * 0.56f, size.height * 0.64f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun VoicePopupActionMenu(
    isDark: Boolean,
    primaryText: Color,
    borderColor: Color,
    isScreenSharing: Boolean,
    isTranscriptVisible: Boolean,
    onToggleScreenShare: () -> Unit,
    onToggleTranscript: () -> Unit,
    onOpenSettings: () -> Unit,
    onClearTranscript: () -> Unit
) {
    val bg = if (isDark) Color(0xFF23262F) else Color(0xFFFFFFFF)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF0F0F5)

    Surface(
        modifier = Modifier
            .width(224.dp)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.20f)
            )
            .testTag("voice_popup_action_menu"),
        shape = RoundedCornerShape(20.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleScreenShare)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("voice_menu_screen_share"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.ScreenShareOutline,
                    contentDescription = null,
                    tint = if (isScreenSharing) Color(0xFF10B981) else primaryText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (isScreenSharing) "Stop sharing screen" else "Share screen",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    color = if (isScreenSharing) Color(0xFF10B981) else primaryText
                )
            }

            HorizontalDivider(thickness = 0.7.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleTranscript)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("voice_menu_transcript"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.Doc,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (isTranscriptVisible) "Hide transcript" else "Show transcript",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.5.sp,
                    color = primaryText
                )
            }

            HorizontalDivider(thickness = 0.7.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("voice_menu_settings"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.HeaderActionControlIcon,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Voice settings",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.5.sp,
                    color = primaryText
                )
            }

            HorizontalDivider(thickness = 0.7.dp, color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onClearTranscript)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("voice_menu_clear"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = SfChatIcons.Trash,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Clear transcript",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.5.sp,
                    color = primaryText
                )
            }
        }
    }
}

@Composable
private fun LiveTranscriptCard(
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    turns: List<VoiceTranscriptTurn>,
    partialInput: String,
    partialOutput: String
) {
    val cardBg = if (isDark) Color(0xFF171920).copy(alpha = 0.92f) else Color(0xFFF9F9FB).copy(alpha = 0.95f)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .heightIn(max = 150.dp)
            .testTag("voice_live_transcript_card"),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            turns.takeLast(4).forEach { turn ->
                Text(
                    text = "${if (turn.isUser) "You" else "Spark"}: ${turn.text}",
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = if (turn.isUser) secondaryText else primaryText
                )
            }
            if (partialInput.isNotBlank()) {
                Text(
                    text = "You: $partialInput",
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = secondaryText.copy(alpha = 0.8f)
                )
            }
            if (partialOutput.isNotBlank()) {
                Text(
                    text = "Spark: $partialOutput",
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = primaryText
                )
            }
        }
    }
}
