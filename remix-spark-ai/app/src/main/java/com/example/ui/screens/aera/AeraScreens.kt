package com.example.ui.screens.aera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.data.aera.AeraAiClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.aera.AeraCallSummary
import com.example.data.aera.AeraCapabilityRegistry
import com.example.data.aera.AeraCharacterPreset
import com.example.data.aera.AeraCharacterShape
import com.example.data.aera.AeraCharacterSpec
import com.example.data.aera.AeraColorSwatches
import com.example.data.aera.AeraDefaultPresets
import com.example.data.aera.AeraExtraStyle
import com.example.data.aera.AeraEyeStyle
import com.example.data.aera.AeraGlassesStyle
import com.example.data.aera.AeraMemoryItem
import com.example.data.aera.AeraMessage
import com.example.data.aera.AeraMessageStatus
import com.example.data.aera.AeraPluginState
import com.example.data.aera.AeraProfile
import com.example.data.aera.AeraRepository
import com.example.data.aera.AeraTaskItem
import com.example.data.aera.AeraTaskStatus
import com.example.data.aera.AeraTextureStyle
import com.example.data.aera.AeraVoiceMode
import com.example.data.aera.AeraVoiceOption
import com.example.ui.theme.SparkStyle
import java.util.UUID
import kotlin.math.roundToInt

private val AeraBlue = Color(0xFF00A3F5)
private val AeraWarnAmber = Color(0xFF9E7B1C)

private enum class AeraSubScreen {
    CHAT,
    ONBOARDING,
    PROFILE,
    CHARACTER_PICKER,
    CUSTOM_BUILDER,
    TASK_TIMELINE,
    SETTINGS
}

@Composable
fun AeraRootScreen(
    isDark: Boolean,
    reduceMotion: Boolean,
    profile: AeraProfile,
    messages: List<AeraMessage>,
    draft: String,
    tasks: List<AeraTaskItem>,
    customPresets: List<AeraCharacterPreset>,
    memories: List<AeraMemoryItem>,
    plugins: List<AeraPluginState>,
    availableVoices: List<AeraVoiceOption>,
    bottomNavClearanceDp: Dp,
    repository: AeraRepository,
    capabilities: AeraCapabilityRegistry,
    onOpenSidebar: () -> Unit,
    onUpdateProfile: (AeraProfile) -> Unit,
    onDraftChange: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onSaveCustomPreset: (AeraCharacterPreset) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onTogglePlugin: (String) -> Unit,
    onStartCall: () -> Unit,
    onPreviewVoice: (String, String) -> Unit,
    onDeclineOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    var subScreen by remember(profile.onboardingComplete, profile.onboardingDeclined) {
        mutableStateOf(
            if (!profile.onboardingComplete && !profile.onboardingDeclined) {
                AeraSubScreen.ONBOARDING
            } else {
                AeraSubScreen.CHAT
            }
        )
    }
    var selectedTask by remember { mutableStateOf<AeraTaskItem?>(tasks.firstOrNull()) }
    var editingCharacter by remember { mutableStateOf(profile.character) }

    val canvas = if (isDark) SparkStyle.Night else SparkStyle.Snow
    val card = if (isDark) SparkStyle.Charcoal else SparkStyle.Paper
    val ink = if (isDark) SparkStyle.Snow else SparkStyle.Ink
    val muted = if (isDark) SparkStyle.Mist else SparkStyle.Muted

    Box(modifier = modifier.fillMaxSize().background(canvas)) {
        AnimatedContent(
            targetState = subScreen,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.96f)) togetherWith
                        fadeOut(tween(140))
                }
            },
            label = "aera_subscreen_transition"
        ) { currentSubScreen ->
        when (currentSubScreen) {
            AeraSubScreen.ONBOARDING -> {
                AeraOnboardingScreen(
                    profile = profile,
                    isDark = isDark,
                    reduceMotion = reduceMotion,
                    onContinue = {
                        onUpdateProfile(profile.copy(onboardingComplete = true, onboardingDeclined = false))
                        subScreen = AeraSubScreen.CHAT
                    },
                    onNotNow = {
                        onUpdateProfile(profile.copy(onboardingDeclined = true))
                        onDeclineOnboarding()
                    }
                )
            }
            AeraSubScreen.CHAT -> {
                AeraChatScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    reduceMotion = reduceMotion,
                    profile = profile,
                    messages = messages,
                    draft = draft,
                    bottomNavClearanceDp = bottomNavClearanceDp,
                    onOpenSidebar = onOpenSidebar,
                    onTapAvatar = { subScreen = AeraSubScreen.PROFILE },
                    onTapCall = onStartCall,
                    onDraftChange = onDraftChange,
                    onSend = onSendMessage,
                    onQuickStatus = {
                        val res = capabilities.readProjectStatusSummary()
                        onSendMessage(res.message)
                    }
                )
            }
            AeraSubScreen.PROFILE -> {
                AeraProfileScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    reduceMotion = reduceMotion,
                    profile = profile,
                    tasks = tasks,
                    onClose = { subScreen = AeraSubScreen.CHAT },
                    onEditCharacter = {
                        editingCharacter = profile.character
                        subScreen = AeraSubScreen.CHARACTER_PICKER
                    },
                    onOpenSettings = { subScreen = AeraSubScreen.SETTINGS },
                    onOpenTask = { task ->
                        selectedTask = task
                        subScreen = AeraSubScreen.TASK_TIMELINE
                    }
                )
            }
            AeraSubScreen.CHARACTER_PICKER -> {
                AeraCharacterPickerScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    reduceMotion = reduceMotion,
                    profile = profile,
                    customPresets = customPresets,
                    assetStatusLabel = repository.getAssetManifest().statusLabel,
                    onCancel = { subScreen = AeraSubScreen.PROFILE },
                    onConfirm = { newName, newSpec ->
                        onUpdateProfile(
                            profile.copy(
                                displayName = newName.trim().ifBlank { "Aera" },
                                character = newSpec
                            )
                        )
                        subScreen = AeraSubScreen.PROFILE
                    },
                    onOpenCustomBuilder = { seed ->
                        editingCharacter = seed
                        subScreen = AeraSubScreen.CUSTOM_BUILDER
                    }
                )
            }
            AeraSubScreen.CUSTOM_BUILDER -> {
                AeraCustomBuilderScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    reduceMotion = reduceMotion,
                    initialSpec = editingCharacter,
                    onBack = { subScreen = AeraSubScreen.CHARACTER_PICKER },
                    onSave = { built ->
                        val preset = AeraCharacterPreset(
                            id = "custom_${UUID.randomUUID().toString().take(8)}",
                            label = "Custom",
                            isCustom = true,
                            spec = built.copy(presetId = "custom_${System.currentTimeMillis()}")
                        )
                        onSaveCustomPreset(preset)
                        onUpdateProfile(profile.copy(character = built))
                        subScreen = AeraSubScreen.CHARACTER_PICKER
                    }
                )
            }
            AeraSubScreen.TASK_TIMELINE -> {
                AeraTaskTimelineScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    agentName = profile.displayName,
                    task = selectedTask ?: tasks.firstOrNull(),
                    bottomNavClearanceDp = bottomNavClearanceDp,
                    onBack = { subScreen = AeraSubScreen.PROFILE },
                    onReply = { replyText ->
                        onSendMessage(replyText)
                        subScreen = AeraSubScreen.CHAT
                    }
                )
            }
            AeraSubScreen.SETTINGS -> {
                AeraSettingsScreen(
                    isDark = isDark,
                    canvas = canvas,
                    card = card,
                    ink = ink,
                    muted = muted,
                    profile = profile,
                    availableVoices = availableVoices,
                    memories = memories,
                    plugins = plugins,
                    onBack = { subScreen = AeraSubScreen.PROFILE },
                    onUpdateProfile = onUpdateProfile,
                    onPreviewVoice = onPreviewVoice,
                    onDeleteMemory = onDeleteMemory,
                    onTogglePlugin = onTogglePlugin,
                    repository = repository
                )
            }
        }
        }
    }
}

@Composable
private fun AeraOnboardingScreen(
    profile: AeraProfile,
    isDark: Boolean,
    reduceMotion: Boolean,
    onContinue: () -> Unit,
    onNotNow: () -> Unit
) {
    val bg = Brush.verticalGradient(
        if (isDark) listOf(Color(0xFF0E1B2A), Color(0xFF141416))
        else listOf(Color(0xFFE7F3FF), Color(0xFFF6F4EF))
    )
    val ink = if (isDark) SparkStyle.Snow else SparkStyle.Ink
    val muted = if (isDark) SparkStyle.Mist else SparkStyle.Muted

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AeraCharacterAvatar(
            spec = profile.character,
            size = 132.dp,
            animate = true,
            reduceMotion = reduceMotion
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "Meet your ${profile.displayName}",
            color = ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Your personal companion for voice conversations, real project status checks, reminders, and quick phone actions.",
            color = muted,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isDark) SparkStyle.Charcoal else Color.White,
            shadowElevation = 2.dp
        ) {
            Text(
                text = "Privacy: Microphone permission is asked only when you start your first call. Notifications, memory, and connected apps remain separate opt-ins. Skipping Aera never blocks Spark.",
                color = muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(14.dp)
            )
        }
        Spacer(modifier = Modifier.height(28.dp))
        Button(
            onClick = onContinue,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = AeraBlue),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text("Continue", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        TextButton(onClick = onNotNow) {
            Text("Not now", color = muted, fontSize = 15.sp)
        }
    }
}

@Composable
private fun AeraChatScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    reduceMotion: Boolean,
    profile: AeraProfile,
    messages: List<AeraMessage>,
    draft: String,
    bottomNavClearanceDp: Dp,
    onOpenSidebar: () -> Unit,
    onTapAvatar: () -> Unit,
    onTapCall: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onQuickStatus: () -> Unit
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(canvas)
            .imePadding()
            .padding(bottom = bottomNavClearanceDp)
    ) {
        // Header: round drawer left, centered animated avatar + pill name, call right (1000275819.jpg)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topPad + 10.dp, start = 16.dp, end = 16.dp, bottom = 6.dp)
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(44.dp)
                    .clickable(onClick = onOpenSidebar)
                    .semantics { contentDescription = "Open menu" },
                shape = CircleShape,
                color = card,
                shadowElevation = 3.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Menu, null, tint = ink, modifier = Modifier.size(22.dp))
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clickable(onClick = onTapAvatar)
                    .semantics { contentDescription = "Open ${profile.displayName} profile" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AeraCharacterAvatar(
                    spec = profile.character,
                    size = 64.dp,
                    animate = true,
                    reduceMotion = reduceMotion,
                    onTap = onTapAvatar
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = card,
                    shadowElevation = 2.dp
                ) {
                    Text(
                        text = profile.displayName,
                        color = ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(44.dp)
                    .clickable(onClick = onTapCall)
                    .semantics { contentDescription = "Start ${profile.displayName} voice call" },
                shape = CircleShape,
                color = card,
                shadowElevation = 3.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Call, null, tint = ink, modifier = Modifier.size(21.dp))
                }
            }
        }

        // Messages area
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    AeraResumeBriefingBanner(
                        card = card,
                        ink = ink,
                        muted = muted,
                        agentName = profile.displayName,
                        onCheckStatus = onQuickStatus
                    )
                }
            }
            items(messages, key = { it.id }) { msg ->
                if (msg.summaryCard != null) {
                    AeraCallSummaryCard(
                        summary = msg.summaryCard,
                        card = card,
                        ink = ink,
                        muted = muted
                    )
                } else {
                    AeraSwipeableMessageBubble(
                        message = msg,
                        isDark = isDark,
                        card = card,
                        ink = ink,
                        muted = muted
                    )
                }
            }
        }

        // Shared-geometry rounded composer card (matches 1000275819.jpg)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            shape = RoundedCornerShape(26.dp),
            color = card,
            shadowElevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    if (draft.isBlank()) {
                        Text(
                            text = "Message ${profile.displayName}",
                            color = muted,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        textStyle = TextStyle(color = ink, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(AeraBlue),
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 5
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onQuickStatus),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, "Attach or quick status", tint = ink, modifier = Modifier.size(23.dp))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTapCall),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Mic, "Voice call", tint = ink, modifier = Modifier.size(21.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    val canSend = draft.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (canSend) AeraBlue else Color(0xFFCCE8FA))
                            .clickable(enabled = canSend) {
                                val text = draft.trim()
                                if (text.isNotEmpty()) onSend(text)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AeraResumeBriefingBanner(
    card: Color,
    ink: Color,
    muted: Color,
    agentName: String,
    onCheckStatus: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = card,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Resume Briefing",
                color = ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$agentName is ready. Ask about your active Spark project, start a Google Voice call, or run safe phone actions like torch, alarms, or WhatsApp drafts.",
                color = muted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Check active project status",
                color = AeraBlue,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onCheckStatus)
            )
        }
    }
}

@Composable
private fun AeraSwipeableMessageBubble(
    message: AeraMessage,
    isDark: Boolean,
    card: Color,
    ink: Color,
    muted: Color
) {
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val timeLabel = remember(message.timestampMs) { AeraRepository.formatClockTime(message.timestampMs) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { dragOffsetX = 0f },
                    onDragCancel = { dragOffsetX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-160f, 0f)
                    }
                )
            }
    ) {
        if (dragOffsetX < -12f) {
            Text(
                text = timeLabel,
                color = muted,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragOffsetX.roundToInt(), 0) },
            horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 290.dp),
                shape = RoundedCornerShape(22.dp),
                color = if (message.isUser) AeraBlue else if (isDark) SparkStyle.NightTint else Color(0xFFECECEE)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = message.text,
                        color = if (message.isUser) Color.White else ink,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    )
                    if (message.status == AeraMessageStatus.STREAMING) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Streaming...", color = muted, fontSize = 11.sp)
                    } else if (message.status == AeraMessageStatus.FAILED) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Couldn't deliver", color = Color(0xFFEF4444), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AeraCallSummaryCard(
    summary: AeraCallSummary,
    card: Color,
    ink: Color,
    muted: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = card,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Call Summary", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    AeraRepository.formatDuration(summary.durationSeconds),
                    color = muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                "${summary.summaryState.label} · ${summary.transcriptStatus.label}",
                color = muted,
                fontSize = 12.sp
            )
            summary.errorNote?.let {
                Text(it, color = AeraWarnAmber, fontSize = 12.sp)
            }
            if (summary.keyPoints.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text("Key points", color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                summary.keyPoints.forEach { pt ->
                    Text("• $pt", color = muted, fontSize = 13.sp)
                }
            }
            if (summary.actionOutcomes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text("Action outcomes", color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                summary.actionOutcomes.forEach { act ->
                    Text("• $act", color = muted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun AeraProfileScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    reduceMotion: Boolean,
    profile: AeraProfile,
    tasks: List<AeraTaskItem>,
    onClose: () -> Unit,
    onEditCharacter: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTask: (AeraTaskItem) -> Unit
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) SparkStyle.Night else Color.White)
            .padding(top = topPad + 10.dp, start = 16.dp, end = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp).clickable(onClick = onClose),
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close profile", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
            Box {
                Surface(
                    modifier = Modifier.size(42.dp).clickable { menuExpanded = true },
                    shape = CircleShape,
                    color = card,
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.MoreVert, "More options", tint = ink, modifier = Modifier.size(20.dp))
                    }
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit name & avatar") },
                        onClick = { menuExpanded = false; onEditCharacter() }
                    )
                    DropdownMenuItem(
                        text = { Text("Voice & Aera settings") },
                        onClick = { menuExpanded = false; onOpenSettings() }
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                AeraCharacterAvatar(
                    spec = profile.character,
                    size = 92.dp,
                    animate = true,
                    reduceMotion = reduceMotion,
                    onTap = onEditCharacter
                )
                Surface(
                    modifier = Modifier
                        .size(30.dp)
                        .offset(x = (-2).dp, y = (-2).dp)
                        .clickable(onClick = onEditCharacter),
                    shape = CircleShape,
                    color = card,
                    shadowElevation = 3.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Edit, "Edit character", tint = ink, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = profile.displayName,
                color = ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = profile.syncStatus,
                color = muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        tasks.forEach { task ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpenTask(task) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(task.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(3.dp))
                    Row {
                        Text(
                            text = task.status.label,
                            color = if (task.status == AeraTaskStatus.BLOCKED) AeraWarnAmber else muted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = " · ${task.lastCheckedLabel}",
                            color = muted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = Color(0xFFF5B400),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AeraCharacterPickerScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    reduceMotion: Boolean,
    profile: AeraProfile,
    customPresets: List<AeraCharacterPreset>,
    assetStatusLabel: String,
    onCancel: () -> Unit,
    onConfirm: (String, AeraCharacterSpec) -> Unit,
    onOpenCustomBuilder: (AeraCharacterSpec) -> Unit
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var name by remember { mutableStateOf(profile.displayName) }
    var selectedSpec by remember { mutableStateOf(profile.character) }
    var showDiscard by remember { mutableStateOf(false) }

    val hasChanges = name.trim() != profile.displayName || selectedSpec != profile.character

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your unsaved name or character changes will be lost.") },
            confirmButton = {
                TextButton(onClick = { showDiscard = false; onCancel() }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) SparkStyle.Night else Color.White)
            .padding(top = topPad + 10.dp, start = 16.dp, end = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp).clickable {
                    if (hasChanges) showDiscard = true else onCancel()
                },
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Cancel", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
            Surface(
                modifier = Modifier.size(44.dp).clickable { onConfirm(name, selectedSpec) },
                shape = CircleShape,
                color = AeraBlue
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, "Save", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AeraCharacterAvatar(
                spec = selectedSpec,
                size = 136.dp,
                animate = true,
                reduceMotion = reduceMotion
            )
            Spacer(modifier = Modifier.height(6.dp))
            BasicTextField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                textStyle = TextStyle(
                    color = ink,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    textDecoration = TextDecoration.Underline
                ),
                singleLine = true,
                cursorBrush = SolidColor(AeraBlue),
                modifier = Modifier.widthIn(min = 120.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text("Characters", color = muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(10.dp))

        val tiles: List<AeraCharacterPreset?> = listOf(null) + AeraDefaultPresets + customPresets
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(tiles) { preset ->
                if (preset == null) {
                    Surface(
                        modifier = Modifier
                            .height(104.dp)
                            .clickable { onOpenCustomBuilder(selectedSpec) },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, "Create custom character", tint = ink, modifier = Modifier.size(30.dp))
                        }
                    }
                } else {
                    val isSelected = selectedSpec.presetId == preset.id
                    Surface(
                        modifier = Modifier
                            .height(104.dp)
                            .then(
                                if (isSelected) Modifier.border(2.dp, Color(0xFF0A668A), RoundedCornerShape(20.dp))
                                else Modifier
                            )
                            .clickable { selectedSpec = preset.spec },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) SparkStyle.NightTint else Color(0xFFF5F5F7)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AeraCharacterAvatar(
                                spec = preset.spec,
                                size = 76.dp,
                                animate = false,
                                reduceMotion = true
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = assetStatusLabel,
            color = muted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun AeraCustomBuilderScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    reduceMotion: Boolean,
    initialSpec: AeraCharacterSpec,
    onBack: () -> Unit,
    onSave: (AeraCharacterSpec) -> Unit
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var spec by remember { mutableStateOf(initialSpec) }
    var activeTab by remember { mutableStateOf("Shape") }
    val tabs = listOf("Shape", "Eyes", "Glasses", "Extras")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) SparkStyle.Night else Color.White)
            .padding(top = topPad + 10.dp, start = 16.dp, end = 16.dp, bottom = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                modifier = Modifier.size(44.dp).clickable(onClick = onBack),
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
            Surface(
                modifier = Modifier.size(44.dp).clickable { onSave(spec) },
                shape = CircleShape,
                color = AeraBlue
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, "Save custom", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            AeraCharacterAvatar(
                spec = spec,
                size = 176.dp,
                animate = true,
                reduceMotion = reduceMotion
            )
        }

        // Tabs: Shape, Eyes, Glasses, Extras (1000275824.jpg)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            tabs.forEach { t ->
                val selected = t == activeTab
                Text(
                    text = t,
                    color = if (selected) ink else muted,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { activeTab = t }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (activeTab) {
            "Shape" -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(AeraCharacterShape.entries) { shape ->
                        val isSel = spec.shape == shape
                        Surface(
                            modifier = Modifier
                                .height(86.dp)
                                .then(if (isSel) Modifier.border(2.dp, ink, RoundedCornerShape(18.dp)) else Modifier)
                                .clickable { spec = spec.copy(shape = shape) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                AeraCharacterAvatar(
                                    spec = spec.copy(shape = shape, bodyColorHex = 0xFF6B7280),
                                    size = 52.dp,
                                    animate = false,
                                    reduceMotion = true
                                )
                                Text(shape.label, color = muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            "Eyes" -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(AeraEyeStyle.entries) { eye ->
                        val isSel = spec.eyes == eye
                        Surface(
                            modifier = Modifier
                                .height(80.dp)
                                .then(if (isSel) Modifier.border(2.dp, ink, RoundedCornerShape(18.dp)) else Modifier)
                                .clickable { spec = spec.copy(eyes = eye) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                AeraCharacterAvatar(
                                    spec = spec.copy(eyes = eye),
                                    size = 48.dp,
                                    animate = false,
                                    reduceMotion = true
                                )
                                Text(eye.label, color = muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            "Glasses" -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(AeraGlassesStyle.entries) { gl ->
                        val isSel = spec.glasses == gl
                        Surface(
                            modifier = Modifier
                                .height(72.dp)
                                .then(if (isSel) Modifier.border(2.dp, ink, RoundedCornerShape(18.dp)) else Modifier)
                                .clickable { spec = spec.copy(glasses = gl) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                AeraCharacterAvatar(
                                    spec = spec.copy(glasses = gl),
                                    size = 46.dp,
                                    animate = false,
                                    reduceMotion = true
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(gl.label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(AeraExtraStyle.entries) { ex ->
                        val isSel = spec.extras == ex
                        Surface(
                            modifier = Modifier
                                .height(72.dp)
                                .then(if (isSel) Modifier.border(2.dp, ink, RoundedCornerShape(18.dp)) else Modifier)
                                .clickable { spec = spec.copy(extras = ex) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                AeraCharacterAvatar(
                                    spec = spec.copy(extras = ex),
                                    size = 46.dp,
                                    animate = false,
                                    reduceMotion = true
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(ex.label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        // Surface texture selector (Soft 3D, Matte, Fuzzy)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            AeraTextureStyle.entries.forEach { tx ->
                val sel = spec.texture == tx
                Surface(
                    modifier = Modifier.clickable { spec = spec.copy(texture = tx) },
                    shape = RoundedCornerShape(50),
                    color = if (sel) ink else Color.Transparent,
                    border = BorderStroke(1.dp, if (sel) ink else Color(0xFFDCDCE0))
                ) {
                    Text(
                        text = tx.label,
                        color = if (sel) (if (isDark) SparkStyle.Night else Color.White) else muted,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom color swatch row (1000275824.jpg)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            items(AeraColorSwatches) { hex ->
                val isSel = spec.bodyColorHex == hex
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (isSel) 2.5.dp else 1.dp,
                            color = if (isSel) ink else Color(0xFFE0E0E5),
                            shape = CircleShape
                        )
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .clickable { spec = spec.copy(bodyColorHex = hex) }
                )
            }
        }
    }
}

@Composable
private fun AeraTaskTimelineScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    agentName: String,
    task: AeraTaskItem?,
    bottomNavClearanceDp: Dp,
    onBack: () -> Unit,
    onReply: (String) -> Unit
) {
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var replyText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) SparkStyle.Night else Color.White)
            .padding(top = topPad + 10.dp, bottom = bottomNavClearanceDp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp).clickable(onClick = onBack),
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) SparkStyle.NightTint else Color(0xFFF3F3F5)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Bolt, null, tint = Color(0xFFF5B400), modifier = Modifier.size(30.dp))
                }
            }
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MoreVert, "More", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            if (task == null) {
                Text("No active tasks yet.", color = muted, fontSize = 15.sp)
            } else {
                Text(
                    text = task.title,
                    color = ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = task.status.label,
                    color = if (task.status == AeraTaskStatus.BLOCKED) AeraWarnAmber else muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(task.summary, color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = Color(0xFFE5E5EA))
                Spacer(modifier = Modifier.height(18.dp))
                Text("Progress", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(14.dp))

                task.steps.forEachIndexed { idx, step ->
                    val isLast = idx == task.steps.lastIndex
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(26.dp)
                        ) {
                        Box(
                            modifier = Modifier.size(26.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when (step.status) {
                                AeraTaskStatus.COMPLETED -> {
                                    Box(
                                        modifier = Modifier.size(22.dp).clip(CircleShape).background(ink),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                                AeraTaskStatus.WORKING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = ink
                                    )
                                }
                                AeraTaskStatus.BLOCKED, AeraTaskStatus.FAILED -> {
                                    Box(
                                        modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(0xFFC9A010)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.PriorityHigh, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .border(1.8.dp, Color(0xFFCCCCCC), CircleShape)
                                    )
                                }
                            }
                        }
                        if (!isLast) {
                            Box(
                                modifier = Modifier
                                    .width(1.6.dp)
                                    .height(44.dp)
                                    .background(Color(0xFFE0E0E5))
                            )
                        }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f).padding(bottom = 16.dp)) {
                            Text(step.title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(step.detail, color = muted, fontSize = 13.sp, lineHeight = 18.sp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(step.timestampLabel, color = muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom "Reply to baby" bar (1000275828.jpg)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(28.dp),
            color = card,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = ink, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (replyText.isBlank()) {
                        Text("Reply to $agentName", color = muted, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        textStyle = TextStyle(color = ink, fontSize = 15.sp),
                        cursorBrush = SolidColor(AeraBlue),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (replyText.isNotBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Send reply",
                        tint = AeraBlue,
                        modifier = Modifier.size(22.dp).clickable {
                            onReply(replyText.trim())
                            replyText = ""
                        }
                    )
                } else {
                    Icon(Icons.Rounded.Mic, null, tint = ink, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun AeraSettingsScreen(
    isDark: Boolean,
    canvas: Color,
    card: Color,
    ink: Color,
    muted: Color,
    profile: AeraProfile,
    availableVoices: List<AeraVoiceOption>,
    memories: List<AeraMemoryItem>,
    plugins: List<AeraPluginState>,
    onBack: () -> Unit,
    onUpdateProfile: (AeraProfile) -> Unit,
    onPreviewVoice: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onTogglePlugin: (String) -> Unit,
    repository: AeraRepository
) {
    var apiKeyDraft by remember { mutableStateOf(repository.loadApiKey()) }
    var selectedModel by remember { mutableStateOf(repository.loadAiModel()) }
    var keySavedNote by remember { mutableStateOf(if (apiKeyDraft.isNotBlank()) "Key saved locally on device" else "No API key saved yet") }
    val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(canvas)
            .padding(top = topPad + 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp).clickable(onClick = onBack),
                shape = CircleShape,
                color = card,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text("Aera Settings", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // External AI Backend (on-device key, never hardcoded in APK)
            Surface(shape = RoundedCornerShape(20.dp), color = card, shadowElevation = 1.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI Backend & API Key", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Stored privately on this device only (never hardcoded inside the app APK). Used for fast Aera chat & live voice answers.",
                        color = muted,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AeraAiClient.SUGGESTED_MODELS.forEach { m ->
                            val isSel = selectedModel == m
                            Surface(
                                modifier = Modifier.clickable {
                                    selectedModel = m
                                    repository.saveAiModel(m)
                                },
                                shape = RoundedCornerShape(50),
                                color = if (isSel) AeraBlue.copy(alpha = 0.16f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (isSel) AeraBlue else Color(0xFFDCDCE0))
                            ) {
                                Text(
                                    text = m.removePrefix("gemini-"),
                                    color = if (isSel) AeraBlue else muted,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(keySavedNote, color = muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            repository.clearApiKey()
                            apiKeyDraft = ""
                            keySavedNote = "Key cleared"
                        }) { Text("Clear", fontSize = 12.sp) }
                        Button(
                            onClick = {
                                repository.saveApiKey(apiKeyDraft)
                                repository.saveAiModel(selectedModel)
                                keySavedNote = if (apiKeyDraft.isNotBlank()) "Saved locally" else "Cleared"
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = AeraBlue)
                        ) { Text("Save", color = Color.White, fontSize = 12.sp) }
                    }
                }
            }

            // Voice mode
            Surface(shape = RoundedCornerShape(20.dp), color = card, shadowElevation = 1.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Voice mode", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    AeraVoiceMode.entries.forEach { mode ->
                        val selected = profile.voiceMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUpdateProfile(profile.copy(voiceMode = mode)) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) AeraBlue.copy(alpha = 0.12f) else Color.Transparent,
                            border = BorderStroke(1.dp, if (selected) AeraBlue else Color(0xFFDCDCE0))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(mode.label, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(mode.subtitle, color = muted, fontSize = 12.sp)
                            }
                        }
                    }
                    if (availableVoices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Installed Google/Android voices", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        availableVoices.take(6).forEach { v ->
                            val isSel = profile.googleVoiceId == v.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdateProfile(profile.copy(googleVoiceId = v.id))
                                        onPreviewVoice(v.id, profile.displayName)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(v.displayName, color = if (isSel) AeraBlue else ink, fontSize = 13.sp, fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                                    Text(v.styleHint, color = muted, fontSize = 11.sp)
                                }
                                Text("Test", color = AeraBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Privacy & Memory
            Surface(shape = RoundedCornerShape(20.dp), color = card, shadowElevation = 1.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Privacy & Memory", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save call transcripts", color = ink, fontSize = 14.sp)
                            Text("Raw audio is never stored by default.", color = muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = profile.transcriptRetentionEnabled,
                            onCheckedChange = { onUpdateProfile(profile.copy(transcriptRetentionEnabled = it)) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Aera memory", color = ink, fontSize = 14.sp)
                            Text("${memories.size} saved preference(s)", color = muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = profile.memoryEnabled,
                            onCheckedChange = { onUpdateProfile(profile.copy(memoryEnabled = it)) }
                        )
                    }
                    memories.forEach { m ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(m.text, color = muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Rounded.Delete,
                                "Delete memory",
                                tint = muted,
                                modifier = Modifier.size(18.dp).clickable { onDeleteMemory(m.id) }
                            )
                        }
                    }
                }
            }

            // Connected plugins
            Surface(shape = RoundedCornerShape(20.dp), color = card, shadowElevation = 1.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Connected apps & plugins", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    plugins.forEach { pl ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(pl.statusLabel, color = muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { onTogglePlugin(pl.id) }) {
                                Text(if (pl.connected) "Revoke" else "Connect", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
