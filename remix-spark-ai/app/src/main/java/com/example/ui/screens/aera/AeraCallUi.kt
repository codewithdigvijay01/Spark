package com.example.ui.screens.aera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.aera.AeraCallPresentation
import com.example.data.aera.AeraCallState
import com.example.data.aera.AeraProfile
import com.example.data.aera.AeraRepository

/**
 * Single-session Aera Call UI with smooth AnimatedContent switching across three presentations:
 * 1. FULL: animated blue gradient call screen (matches 1000275804.jpg)
 * 2. COMPACT_CARD: dark rounded floating card over chat/Hub (matches 1000275802.jpg)
 * 3. TOP_PILL: minimal status-inset pill
 */
@Composable
fun AeraCallOverlayHost(
    isActive: Boolean,
    presentation: AeraCallPresentation,
    profile: AeraProfile,
    callState: AeraCallState,
    elapsedSeconds: Int,
    isMuted: Boolean,
    isSpeakerOn: Boolean,
    audioLevel: Float,
    statusDetail: String,
    reduceMotion: Boolean,
    onSetPresentation: (AeraCallPresentation) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onTapListen: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isActive) return

    AnimatedContent(
        targetState = presentation,
        transitionSpec = {
            if (reduceMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.94f)) togetherWith fadeOut(tween(150))
            }
        },
        label = "aera_call_presentation"
    ) { mode ->
        when (mode) {
            AeraCallPresentation.FULL -> {
                AeraFullCallScreen(
                    profile = profile,
                    callState = callState,
                    elapsedSeconds = elapsedSeconds,
                    isMuted = isMuted,
                    isSpeakerOn = isSpeakerOn,
                    audioLevel = audioLevel,
                    statusDetail = statusDetail,
                    reduceMotion = reduceMotion,
                    onCollapse = { onSetPresentation(AeraCallPresentation.COMPACT_CARD) },
                    onToggleSpeaker = onToggleSpeaker,
                    onToggleMute = onToggleMute,
                    onTapListen = onTapListen,
                    onEndCall = onEndCall,
                    modifier = modifier
                )
            }
            AeraCallPresentation.COMPACT_CARD -> {
                AeraCompactCallCard(
                    profile = profile,
                    callState = callState,
                    elapsedSeconds = elapsedSeconds,
                    isMuted = isMuted,
                    isSpeakerOn = isSpeakerOn,
                    reduceMotion = reduceMotion,
                    onExpand = { onSetPresentation(AeraCallPresentation.FULL) },
                    onCollapseToPill = { onSetPresentation(AeraCallPresentation.TOP_PILL) },
                    onToggleSpeaker = onToggleSpeaker,
                    onToggleMute = onToggleMute,
                    onEndCall = onEndCall,
                    modifier = modifier
                )
            }
            AeraCallPresentation.TOP_PILL -> {
                AeraTopCallPill(
                    profile = profile,
                    callState = callState,
                    elapsedSeconds = elapsedSeconds,
                    reduceMotion = reduceMotion,
                    onExpand = { onSetPresentation(AeraCallPresentation.COMPACT_CARD) },
                    modifier = modifier
                )
            }
        }
    }
}

@Composable
private fun AeraFullCallScreen(
    profile: AeraProfile,
    callState: AeraCallState,
    elapsedSeconds: Int,
    isMuted: Boolean,
    isSpeakerOn: Boolean,
    audioLevel: Float,
    statusDetail: String,
    reduceMotion: Boolean,
    onCollapse: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onTapListen: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glowPulse = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "call_glow")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "call_glow_val"
        ).value
    } else 0.5f

    val midColor = Color(
        red = 0.03f + glowPulse * 0.02f + audioLevel * 0.03f,
        green = 0.34f + glowPulse * 0.07f + audioLevel * 0.06f,
        blue = 0.54f + glowPulse * 0.09f + audioLevel * 0.08f
    )

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0A4D7C),
            midColor,
            Color(0xFF054B86),
            Color(0xFF033564)
        )
    )
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(top = topPad + 12.dp, bottom = 36.dp, start = 20.dp, end = 20.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(onClick = onCollapse)
                .semantics { contentDescription = "Minimize call" },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.CloseFullscreen, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AeraCharacterAvatar(
                spec = profile.character,
                size = 90.dp,
                animate = callState != AeraCallState.PAUSED && callState != AeraCallState.ENDED,
                reduceMotion = reduceMotion,
                showLightbulbBadge = true,
                onTap = onTapListen
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(profile.displayName, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = AeraRepository.formatDuration(elapsedSeconds),
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = statusDetail.ifBlank { callState.label },
                color = Color.White.copy(alpha = 0.84f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
            Spacer(modifier = Modifier.height(22.dp))
            // Real audio-level reactive waveform
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val weights = listOf(0.45f, 0.8f, 1.0f, 0.82f, 0.48f)
                weights.forEach { w ->
                    val barH = (7f + (audioLevel * 32f * w) + (if (!reduceMotion && callState == AeraCallState.LISTENING) glowPulse * 4f else 0f)).dp
                    Box(
                        modifier = Modifier
                            .width(5.5.dp)
                            .height(barH)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = if (audioLevel > 0.04f) 0.92f else 0.40f))
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (callState == AeraCallState.SPEAKING) "Tap avatar to interrupt" else "Tap avatar to speak now",
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 11.sp
            )
        }

        // Bottom controls: Speaker, End, Mute
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            CallRoundButton(
                label = "Speaker",
                bg = if (isSpeakerOn) Color.White else Color.White.copy(alpha = 0.22f),
                iconTint = if (isSpeakerOn) Color(0xFF0A0A0C) else Color.White,
                icon = Icons.Rounded.VolumeUp,
                desc = if (isSpeakerOn) "Speaker on" else "Speaker off",
                onClick = onToggleSpeaker
            )
            CallRoundButton(
                label = "End",
                bg = Color(0xFFEF3E36),
                iconTint = Color.White,
                icon = Icons.Rounded.CallEnd,
                desc = "End call",
                onClick = onEndCall
            )
            CallRoundButton(
                label = if (isMuted) "Muted" else "Mute",
                bg = if (isMuted) Color.White else Color.White.copy(alpha = 0.22f),
                iconTint = if (isMuted) Color(0xFF0A0A0C) else Color.White,
                icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                desc = if (isMuted) "Unmute microphone" else "Mute microphone",
                onClick = onToggleMute
            )
        }
    }
}

@Composable
private fun CallRoundButton(
    label: String,
    bg: Color,
    iconTint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable(onClick = onClick)
                .semantics { contentDescription = desc },
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(29.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AeraCompactCallCard(
    profile: AeraProfile,
    callState: AeraCallState,
    elapsedSeconds: Int,
    isMuted: Boolean,
    isSpeakerOn: Boolean,
    reduceMotion: Boolean,
    onExpand: () -> Unit,
    onCollapseToPill: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPad + 8.dp, start = 12.dp, end = 12.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onExpand),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF061621),
            shadowElevation = 10.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onExpand),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.OpenInFull, "Expand call", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    AeraCharacterAvatar(
                        spec = profile.character,
                        size = 46.dp,
                        animate = callState != AeraCallState.PAUSED,
                        reduceMotion = reduceMotion,
                        showLightbulbBadge = true
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.displayName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${AeraRepository.formatDuration(elapsedSeconds)} · ${callState.label}",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onCollapseToPill),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.CloseFullscreen, "Collapse to pill", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (isSpeakerOn) Color.White else Color.White.copy(alpha = 0.18f))
                            .clickable(onClick = onToggleSpeaker),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.VolumeUp, "Speaker", tint = if (isSpeakerOn) Color(0xFF0A0A0C) else Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF3E36))
                            .clickable(onClick = onEndCall),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (isMuted) Color.White else Color.White.copy(alpha = 0.18f))
                            .clickable(onClick = onToggleMute),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", tint = if (isMuted) Color(0xFF0A0A0C) else Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AeraTopCallPill(
    profile: AeraProfile,
    callState: AeraCallState,
    elapsedSeconds: Int,
    reduceMotion: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPad + 6.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier.clickable(onClick = onExpand),
            shape = RoundedCornerShape(50),
            color = Color(0xFF061621),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AeraCharacterAvatar(
                    spec = profile.character,
                    size = 24.dp,
                    animate = false,
                    reduceMotion = reduceMotion
                )
                Text(
                    text = "${profile.displayName} · ${AeraRepository.formatDuration(elapsedSeconds)}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (callState == AeraCallState.LISTENING || callState == AeraCallState.SPEAKING)
                                Color(0xFF34D399)
                            else
                                Color(0xFFFBBF24)
                        )
                )
            }
        }
    }
}
