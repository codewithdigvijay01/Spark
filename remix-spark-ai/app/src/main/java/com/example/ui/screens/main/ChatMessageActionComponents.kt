package com.example.ui.screens.main

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import com.example.util.ExportResult
import com.example.util.SparkHaptics
import com.example.util.TtsVoiceManager
import com.example.util.VoicePlayerState
import java.util.Locale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext

/**
 * PART C: Reusable `Listen` pill placed at the top of each AI answer (in Spark Everywhere and Chat).
 * - Paused by default with a play icon and the label "Listen".
 * - States:
 *   - Preparing: small spinner + "Preparing"
 *   - Ready: play icon + "Listen"
 *   - Playing: pause icon, thin progress bar, time (and speed indicator)
 *   - Error: retry icon + "Retry"
 * - Tap toggles play and pause; long-press cycles speed 1x, 1.25x, 1.5x.
 * - Background pre-generates audio at low priority when [isAnswerComplete] is true and text <= 2500 chars.
 * - Never auto-plays audio.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkListenPill(
    messageId: String,
    fullText: String,
    isAnswerComplete: Boolean = true,
    isDark: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerState by TtsVoiceManager.playerState.collectAsState()

    // Background prepare WAV at low priority ONLY after answer completes and if <= 2500 chars
    LaunchedEffect(messageId, isAnswerComplete) {
        if (isAnswerComplete && fullText.isNotBlank() && fullText.length <= TtsVoiceManager.MAX_AUTO_PREPARE_CHARS) {
            TtsVoiceManager.prepareAudioInBackground(
                context = context,
                messageId = messageId,
                fullText = fullText
            )
        }
    }

    val isThisActive = playerState.activeMessageId == messageId
    val isPreparing = isThisActive && playerState.isPreparing
    val isError = (playerState.errorMessageId == messageId && playerState.hasError)
    val isPlaying = isThisActive && playerState.isPlaying
    val isPausedMidTrack = isThisActive && !playerState.isPlaying && !isPreparing && !isError && playerState.currentPositionMs > 0L

    val pillShape = SquircleShape(percent = 50, smoothing = 0.6f)
    val pillFill = if (isDark) Color(0xFF161619) else Color(0xFFF5F5F7)
    val pillBorderColor = if (isDark) Color(0xFF26262B) else Color(0xFFE6E6EB)
    val contentColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF0A0A0D)
    val secondaryColor = if (isDark) Color(0xFF9A9AA3) else Color(0xFF6B6E76)

    Row(
        modifier = modifier
            .height(26.dp)
            .surface(
                shape = pillShape,
                fill = pillFill,
                border = BorderStroke(1.dp, pillBorderColor)
            )
            .combinedClickable(
                onClick = {
                    SparkHaptics.tick(context)
                    TtsVoiceManager.speakMessage(
                        context = context,
                        messageId = messageId,
                        fullText = fullText
                    )
                },
                onLongClick = {
                    SparkHaptics.tick(context)
                    TtsVoiceManager.cycleListenPillSpeed()
                }
            )
            .padding(horizontal = 9.dp)
            .testTag("spark_listen_pill_$messageId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        when {
            isPreparing -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.5.dp,
                    color = contentColor
                )
                Text(
                    text = "Preparing",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = contentColor,
                    maxLines = 1
                )
            }
            isError -> {
                Icon(
                    imageVector = Icons.Default.Replay10,
                    contentDescription = "Retry",
                    tint = Color(0xFFDC2626),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "Retry",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = Color(0xFFDC2626),
                    maxLines = 1
                )
            }
            isPlaying || isPausedMidTrack -> {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
                val progress = if (playerState.durationMs > 0L) {
                    (playerState.currentPositionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(secondaryColor.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(50))
                            .background(contentColor)
                    )
                }
                Text(
                    text = "${TtsVoiceManager.formatDurationMmSs(playerState.currentPositionMs)} / ${TtsVoiceManager.formatDurationMmSs(playerState.durationMs)}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    color = secondaryColor,
                    maxLines = 1
                )
                val speedLabel = TtsVoiceManager.formatSpeedLabel(playerState.playbackSpeed)
                Text(
                    text = speedLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = contentColor,
                    maxLines = 1
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Listen",
                    tint = secondaryColor,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "Listen",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = contentColor,
                    maxLines = 1
                )
                if (kotlin.math.abs(playerState.playbackSpeed - 1.0f) > 0.04f) {
                    Text(
                        text = TtsVoiceManager.formatSpeedLabel(playerState.playbackSpeed),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        color = secondaryColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Animated 3-bar equalizer indicating active voice playback inside the speaker button.
 */
@Composable
fun AnimatedEqualizer(
    modifier: Modifier = Modifier,
    barColor: Color = LocalSparkTokens.current.accentStart
) {
    val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
    val h1 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq1"
    )
    val h2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(360, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq2"
    )
    val h3 by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(510, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq3"
    )

    Row(
        modifier = modifier.size(18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h1)
                .clip(RoundedCornerShape(1.5.dp))
                .background(barColor)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h2)
                .clip(RoundedCornerShape(1.5.dp))
                .background(barColor)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h3)
                .clip(RoundedCornerShape(1.5.dp))
                .background(barColor)
        )
    }
}

/**
 * Top slide-down glass pill shown while TTS prepares voice.
 */
@Composable
fun PreparingVoicePill(
    progress: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val pillShape = SquircleShape(20.dp)
    Box(
        modifier = modifier
            .sparkHomeGlass(tokens = tokens, shape = pillShape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("preparing_voice_pill")
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.VolumeUp,
                    contentDescription = null,
                    tint = tokens.accentStart,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Preparing voice... $progress%",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = tokens.text
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .width(160.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp)),
                color = tokens.accentStart,
                trackColor = tokens.secondary.copy(alpha = 0.2f)
            )
        }
    }
}

/**
 * Top slide-down music-player card for Spark AI voice with seek bar, -10s/+10s, speed chip, close x, and save to downloads.
 */
@Composable
fun TopVoicePlayerCard(
    playerState: VoicePlayerState,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipBy: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onClose: () -> Unit,
    onSaveToDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardShape = SquircleShape(20.dp)
    val subButtonBg = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.tintStart.copy(alpha = 0.7f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .sparkHomeGlass(tokens = tokens, shape = cardShape)
            .padding(14.dp)
            .testTag("voice_player_card")
    ) {
        Column {
            // Header row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.VolumeUp,
                    contentDescription = null,
                    tint = tokens.accentStart,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Spark AI voice",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = tokens.text
                    )
                    if (playerState.activeSnippet.isNotBlank()) {
                        Text(
                            text = "\"${playerState.activeSnippet}...\"",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = tokens.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Save to downloads
                PressScaleBox(
                    onClick = onSaveToDownloads,
                    shape = CircleShape,
                    modifier = Modifier.testTag("voice_download_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(subButtonBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Save to Downloads",
                            tint = tokens.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Close player button
                PressScaleBox(
                    onClick = onClose,
                    shape = CircleShape,
                    modifier = Modifier.testTag("voice_close_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(subButtonBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close player",
                            tint = tokens.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Seek Bar
            val currentMs = playerState.currentPositionMs
            val durationMs = playerState.durationMs.coerceAtLeast(1000L)
            val progressFraction = (currentMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

            com.example.ui.components.SparkSlider(
                value = progressFraction,
                onValueChange = { frac ->
                    onSeekTo((frac * durationMs).toLong())
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDuration(currentMs),
                    fontFamily = InterFont,
                    fontSize = 10.5.sp,
                    color = tokens.tertiary
                )
                Text(
                    text = formatDuration(durationMs),
                    fontFamily = InterFont,
                    fontSize = 10.5.sp,
                    color = tokens.tertiary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Controls Row: -10s, Play/Pause, +10s, Speed chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // -10s
                PressScaleBox(
                    onClick = { onSkipBy(-10_000L) },
                    shape = CircleShape,
                    modifier = Modifier.testTag("voice_skip_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(subButtonBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = tokens.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Play / Pause
                PressScaleBox(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    modifier = Modifier.testTag("voice_play_pause_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(tokens.accentGradient)
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // +10s
                PressScaleBox(
                    onClick = { onSkipBy(10_000L) },
                    shape = CircleShape,
                    modifier = Modifier.testTag("voice_skip_forward_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(subButtonBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = tokens.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Speed chip
                PressScaleBox(
                    onClick = onCycleSpeed,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("voice_speed_chip")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(tokens.tintStart)
                            .border(1.dp, tokens.accentStart.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${playerState.playbackSpeed}x",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = tokens.tintIcon
                        )
                    }
                }
            }
        }
    }
}

/**
 * Linked reference card shown when a conversation continues from a specific answer in an earlier session.
 */
@Composable
fun LinkedMessageCard(
    message: ChatMessage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    GlassCard(
        shape = RoundedCornerShape(18.dp),
        backgroundColor = if (tokens.isDark) Color(0x1F0284C7) else tokens.tintStart.copy(alpha = 0.65f),
        borderColor = tokens.accentStart.copy(alpha = 0.40f),
        borderWidth = 1.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("linked_reference_card")
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = null,
                    tint = tokens.accentStart,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "from ${message.linkedChatTitle ?: "Previous chat"}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = tokens.accentStart
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message.text,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                lineHeight = 18.5.sp,
                color = tokens.text.copy(alpha = 0.88f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Export choice dialog: This answer vs Whole chat, TXT vs PDF.
 */
@Composable
fun ExportChoiceDialog(
    targetMessage: ChatMessage?,
    isBookMode: Boolean = false,
    onDismiss: () -> Unit,
    onExport: (isSingleAnswer: Boolean, isPdf: Boolean) -> Unit,
    onExportAsBook: (() -> Unit)? = null
) {
    val tokens = LocalSparkTokens.current
    var isSingle by remember { mutableStateOf(targetMessage != null) }
    var isPdf by remember { mutableStateOf(true) }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "export_choice_dialog",
        testTag = "export_choice_dialog"
    ) {
        Column {
            Text(
                text = "Export Conversation",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = tokens.text
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (isBookMode && onExportAsBook != null) {
                PressScaleBox(
                    onClick = {
                        onDismiss()
                        onExportAsBook()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_as_book_button")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(tokens.accentGradient)
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.35f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Export as book",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "PDF with cover page, table of contents & chapters",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.86f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }

            // Scope Choice
            Text(
                text = "CONTENT TO EXPORT",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = tokens.secondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (targetMessage != null) {
                    ChoiceChip(
                        label = "This answer",
                        isSelected = isSingle,
                        onClick = { isSingle = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                ChoiceChip(
                    label = "Whole chat",
                    isSelected = !isSingle || targetMessage == null,
                    onClick = { isSingle = false },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Format Choice
            Text(
                text = "FORMAT",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = tokens.secondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = "PDF Document",
                    isSelected = isPdf,
                    onClick = { isPdf = true },
                    modifier = Modifier.weight(1f)
                )
                ChoiceChip(
                    label = "Plain Text (.txt)",
                    isSelected = !isPdf,
                    onClick = { isPdf = false },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PressScaleBox(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                PressScaleBox(
                    onClick = {
                        onDismiss()
                        onExport(isSingle && targetMessage != null, isPdf)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("confirm_export_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(tokens.accentGradient)
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Export",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    PressScaleBox(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (isSelected) tokens.tintStart else if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F5FA)
                )
                .border(
                    1.dp,
                    if (isSelected) tokens.accentStart else tokens.hairline,
                    RoundedCornerShape(12.dp)
                )
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = InterFont,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.5.sp,
                color = if (isSelected) tokens.tintIcon else tokens.secondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Snackbar displayed after exporting to Downloads/SparkAI offering Open and Share actions.
 */
@Composable
fun ExportResultSnackbar(
    result: ExportResult,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val snackShape = SquircleShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .sparkHomeGlass(tokens = tokens, shape = snackShape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("export_result_snackbar")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Export saved to Downloads/SparkAI",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = tokens.text
                )
                Text(
                    text = result.fileName,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Open Action
            PressScaleBox(
                onClick = onOpen,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("export_open_button")
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(tokens.tintStart)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Open",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = tokens.tintIcon
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Share Action
            PressScaleBox(
                onClick = onShare,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("export_share_button")
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.tintStart)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share",
                        tint = tokens.tintIcon,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Dismiss
            PressScaleBox(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = tokens.secondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Dialog shown when TTS voice data is missing on the device.
 */
@Composable
fun MissingVoiceDataDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    val tokens = LocalSparkTokens.current
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "missing_voice_data_dialog",
        testTag = "missing_voice_data_dialog"
    ) {
        Column {
            Text(
                text = "Text-to-Speech Voice Missing",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = tokens.text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Voice data for Hindi/English speech synthesis is not installed or enabled. You can enable or install it in Android settings.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = tokens.secondary
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PressScaleBox(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                PressScaleBox(
                    onClick = {
                        onDismiss()
                        try {
                            val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            try {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                })
                            } catch (_: Exception) {}
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(tokens.accentGradient)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Open Settings",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
}
