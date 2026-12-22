package com.example.ui.screens.builder

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.builder.BuilderModelTier
import com.example.data.builder.BuilderPreferencesStore
import com.example.data.builder.BuilderSlashCommand
import com.example.data.builder.BuilderStyleVibe
import com.example.data.builder.BuilderThinkingLevel
import com.example.data.builder.BuilderUsageQuota
import com.example.data.builder.ProjectAgentConfig
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkPremiumIcon
import com.example.ui.components.SparkPremiumIconType
import com.example.ui.components.captureAnchorBounds
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import kotlin.math.roundToInt

/**
 * PART C: QUERY BOX (premium)
 * - Light glass rounded box (radius 24.dp), grows 1 to 6 lines, docked above the keyboard.
 * - Top row inside: attachment thumbnails, @file chips, and the style chip.
 * - Bottom row: [+ attach image or file] [Enhance prompt wand] [model chip "Pro - High"] ... [mic] [send or stop].
 * - Typing "/" opens a command menu (/plan, /fix, /explain, /undo).
 * - Typing "@" opens a project file picker.
 * - Mic: live transcript with the orb pulse.
 */
@Composable
fun BuilderPremiumQueryBox(
    inputPrompt: String,
    onInputPromptChange: (String) -> Unit,
    inputFocusRequester: FocusRequester,
    agentConfig: ProjectAgentConfig,
    attachedImages: List<Uri>,
    contextFileChips: List<String>,
    projectFilePaths: List<String>,
    isRunning: Boolean,
    isEnhancingPrompt: Boolean,
    isListeningMic: Boolean,
    liveMicTranscript: String,
    onPickImageClick: () -> Unit,
    onRemoveImageAttachment: (Uri) -> Unit,
    onAddContextFileChip: (String) -> Unit,
    onRemoveContextFileChip: (String) -> Unit,
    onEnhancePromptClick: () -> Unit,
    onOpenModelSheet: () -> Unit,
    onMicClick: () -> Unit,
    onSendOrStopClick: () -> Unit,
    onExecuteSlashCommand: (BuilderSlashCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReduceMotion = rememberIsReduceMotion()

    var queryBoxBounds by remember { mutableStateOf<IntRect?>(null) }
    var attachButtonBounds by remember { mutableStateOf<IntRect?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showManualFilePicker by remember { mutableStateOf(false) }

    // Detect "/" slash command trigger at start or after whitespace
    val slashQuery: String? = remember(inputPrompt) {
        val trimmed = inputPrompt.trimStart()
        if (trimmed.startsWith("/") && !trimmed.contains(" ")) {
            trimmed.lowercase()
        } else {
            null
        }
    }
    val matchingSlashCommands = remember(slashQuery) {
        if (slashQuery == null) {
            emptyList()
        } else {
            BuilderSlashCommand.entries.filter {
                it.command.startsWith(slashQuery) || slashQuery == "/"
            }
        }
    }

    // Detect "@" file picker trigger at the active trailing token
    val atTokenQuery: String? = remember(inputPrompt) {
        val lastAt = inputPrompt.lastIndexOf('@')
        if (lastAt >= 0 && (lastAt == 0 || inputPrompt[lastAt - 1].isWhitespace())) {
            val afterAt = inputPrompt.substring(lastAt + 1)
            if (!afterAt.contains(' ') && !afterAt.contains('\n')) {
                afterAt.lowercase()
            } else {
                null
            }
        } else {
            null
        }
    }
    val matchingProjectFiles = remember(atTokenQuery, projectFilePaths, showManualFilePicker) {
        when {
            showManualFilePicker -> projectFilePaths
            atTokenQuery != null -> projectFilePaths.filter {
                it.lowercase().contains(atTokenQuery)
            }
            else -> emptyList()
        }
    }

    val canSend = inputPrompt.isNotBlank() || attachedImages.isNotEmpty() || contextFileChips.isNotEmpty()
    val sendScale by animateFloatAsState(
        targetValue = if (canSend || isRunning) 1.0f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "query_box_send_scale"
    )

    // "/" Slash Command Popover (GlassPopover, light)
    GlassPopover(
        visible = matchingSlashCommands.isNotEmpty(),
        onDismiss = {
            if (inputPrompt.trim() == "/") {
                onInputPromptChange("")
            }
        },
        anchorBounds = queryBoxBounds,
        preferAbove = true,
        width = 276.dp,
        isLightTheme = true,
        shape = RoundedCornerShape(20.dp),
        testTag = "builder_slash_command_popover"
    ) {
        Text(
            text = "Commands",
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = BuilderTextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        matchingSlashCommands.forEach { cmd ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onExecuteSlashCommand(cmd)
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("slash_cmd_${cmd.command.removePrefix("/")}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFEFF6FF))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = cmd.command,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = BuilderAccentBlue,
                        maxLines = 1
                    )
                }
                Text(
                    text = cmd.title,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = BuilderTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // "@" Project File Picker Popover (GlassPopover, light)
    GlassPopover(
        visible = (atTokenQuery != null || showManualFilePicker) && matchingProjectFiles.isNotEmpty(),
        onDismiss = {
            showManualFilePicker = false
            if (atTokenQuery != null && inputPrompt.endsWith("@")) {
                onInputPromptChange(inputPrompt.dropLast(1))
            }
        },
        anchorBounds = queryBoxBounds,
        preferAbove = true,
        width = 280.dp,
        isLightTheme = true,
        shape = RoundedCornerShape(20.dp),
        testTag = "builder_file_picker_popover"
    ) {
        Text(
            text = "Attach project file (@file)",
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = BuilderTextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState())
        ) {
            matchingProjectFiles.take(10).forEach { filePath ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onAddContextFileChip(filePath)
                            showManualFilePicker = false
                            val lastAt = inputPrompt.lastIndexOf('@')
                            if (lastAt >= 0) {
                                onInputPromptChange(inputPrompt.substring(0, lastAt).trimEnd())
                            }
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("at_file_option_$filePath"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = BuilderAccentBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = filePath,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = BuilderTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // "[+ attach image or file]" Popover menu
    GlassPopover(
        visible = showAttachMenu,
        onDismiss = { showAttachMenu = false },
        anchorBounds = attachButtonBounds ?: queryBoxBounds,
        preferAbove = true,
        width = 216.dp,
        isLightTheme = true,
        shape = RoundedCornerShape(20.dp),
        testTag = "builder_attach_menu_popover"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    SparkHaptics.tick(context)
                    showAttachMenu = false
                    onPickImageClick()
                }
                .padding(horizontal = 12.dp)
                .testTag("attach_menu_image"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = BuilderAccentBlue,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Attach reference image",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    SparkHaptics.tick(context)
                    showAttachMenu = false
                    showManualFilePicker = true
                }
                .padding(horizontal = 12.dp)
                .testTag("attach_menu_file"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = BuilderAccentViolet,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Reference @file from project",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    // ========================================================================
    // MAIN PREMIUM QUERY BOX (Light glass rounded box, radius 24.dp)
    // ========================================================================
    Column(
        modifier = modifier
            .fillMaxWidth()
            .captureAnchorBounds { queryBoxBounds = it }
            .shadow(
                elevation = 12.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = Color.Black.copy(alpha = 0.07f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.94f))
            .border(1.dp, BuilderBorder, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("builder_input_pill"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. TOP ROW INSIDE: attachment thumbnails, @file chips, and the style chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("query_box_top_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Style chip (always visible inside the top row so user sees active vibe and can tap to adjust)
            Row(
                modifier = Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(agentConfig.style.surfaceHex))
                    .border(
                        1.dp,
                        Color(agentConfig.style.primaryHex).copy(alpha = 0.28f),
                        RoundedCornerShape(50)
                    )
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenModelSheet()
                    }
                    .padding(horizontal = 9.dp)
                    .testTag("query_box_style_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(agentConfig.style.primaryHex))
                )
                Text(
                    text = "Style · ${agentConfig.style.label}",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = if (agentConfig.style == BuilderStyleVibe.DARK) Color.White else BuilderTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // @file chips
            contextFileChips.forEach { filePath ->
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFEFF6FF))
                        .border(1.dp, BuilderAccentBlue.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(start = 9.dp, end = 5.dp)
                        .testTag("query_box_context_chip_$filePath"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "@${filePath.substringAfterLast('/')}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = BuilderAccentBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .clickable {
                                SparkHaptics.tick(context)
                                onRemoveContextFileChip(filePath)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove @file chip",
                            tint = BuilderAccentBlue,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            // Attachment thumbnails
            attachedImages.forEach { uri ->
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, BuilderBorder, RoundedCornerShape(10.dp))
                ) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Attached image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .clickable {
                                SparkHaptics.tick(context)
                                onRemoveImageAttachment(uri)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove attachment",
                            tint = Color.White,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
            }
        }

        // 2. LIVE MIC ORB PULSE + TRANSCRIPT OR TEXT FIELD (grows 1 to 6 lines)
        if (isListeningMic) {
            MicLiveTranscriptOrbRow(
                transcript = liveMicTranscript.ifBlank { inputPrompt },
                isReduceMotion = isReduceMotion
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputPrompt.isEmpty()) {
                    Text(
                        text = "Describe what to build... (type / for commands, @ for files)",
                        fontFamily = PlusJakartaSans,
                        fontSize = 14.5.sp,
                        color = BuilderTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = inputPrompt,
                    onValueChange = onInputPromptChange,
                    minLines = 1,
                    maxLines = 6,
                    textStyle = TextStyle(
                        fontFamily = PlusJakartaSans,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        color = BuilderTextPrimary
                    ),
                    cursorBrush = SolidColor(BuilderAccentBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocusRequester)
                        .testTag("builder_prompt_input")
                )
            }
        }

        // 3. BOTTOM ROW: [+ attach image or file] [Enhance prompt wand] [model chip "Pro - High"] ... [mic] [send or stop]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("query_box_bottom_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // [+ attach image or file]
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .captureAnchorBounds { attachButtonBounds = it }
                    .clip(CircleShape)
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, CircleShape)
                    .clickable {
                        SparkHaptics.tick(context)
                        showAttachMenu = true
                    }
                    .testTag("builder_attach_image_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Attach image or file",
                    tint = BuilderTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // [Enhance prompt wand]
            val wandAlpha = if (isEnhancingPrompt && !isReduceMotion) {
                val transition = rememberInfiniteTransition(label = "wand_pulse")
                val a by transition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(420),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "wand_alpha"
                )
                a
            } else {
                1f
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer { alpha = wandAlpha }
                    .clip(CircleShape)
                    .background(Color(0xFFF5F3FF))
                    .border(1.dp, BuilderAccentViolet.copy(alpha = 0.30f), CircleShape)
                    .clickable(enabled = !isEnhancingPrompt) {
                        SparkHaptics.tick(context)
                        onEnhancePromptClick()
                    }
                    .testTag("builder_enhance_wand_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = "Enhance prompt",
                    tint = BuilderAccentViolet,
                    modifier = Modifier.size(16.dp)
                )
            }

            // [model chip "Pro - High"]
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(50))
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenModelSheet()
                    }
                    .padding(horizontal = 10.dp)
                    .testTag("builder_model_chip_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SparkPremiumIcon(
                    type = SparkPremiumIconType.WAND,
                    size = 13.dp,
                    primaryColor = BuilderAccentBlue
                )
                Text(
                    text = agentConfig.badgeText,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = BuilderTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = BuilderTextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // [mic]
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isListeningMic) BuilderAccentBlue.copy(alpha = 0.16f) else Color.Transparent
                    )
                    .clickable {
                        SparkHaptics.tick(context)
                        onMicClick()
                    }
                    .testTag("builder_mic_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Voice input",
                    tint = if (isListeningMic) BuilderAccentBlue else BuilderTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // [send or stop]
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = sendScale
                        scaleY = sendScale
                    }
                    .clip(CircleShape)
                    .background(
                        when {
                            isRunning -> Brush.linearGradient(
                                listOf(BuilderTextPrimary, BuilderTextPrimary)
                            )
                            canSend -> Brush.linearGradient(
                                listOf(BuilderAccentBlue, BuilderAccentViolet)
                            )
                            else -> Brush.linearGradient(
                                listOf(BuilderSurface, BuilderSurface)
                            )
                        }
                    )
                    .clickable(enabled = isRunning || canSend) {
                        SparkHaptics.tick(context)
                        onSendOrStopClick()
                    }
                    .testTag("builder_send_or_stop_button"),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isRunning,
                    transitionSpec = {
                        (scaleIn() + fadeIn()).togetherWith(scaleOut() + fadeOut())
                    },
                    label = "send_stop_morph"
                ) { runningNow ->
                    if (runningNow) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop build",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = "Send prompt",
                            tint = if (canSend) Color.White else BuilderTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MicLiveTranscriptOrbRow(
    transcript: String,
    isReduceMotion: Boolean
) {
    val pulseScale = if (!isReduceMotion) {
        val transition = rememberInfiniteTransition(label = "mic_orb_pulse")
        val s by transition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "mic_orb_scale"
        )
        s
    } else {
        1f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFEFF6FF))
            .border(1.dp, BuilderAccentBlue.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("builder_mic_orb_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Pulsing luminous orb
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = 0.35f
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(BuilderAccentBlue, BuilderAccentViolet)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(BuilderAccentBlue, BuilderAccentViolet)
                        )
                    )
            )
        }

        Text(
            text = transcript.ifBlank { "Listening... speak your build instructions" },
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.5.sp,
            color = BuilderAccentBlue,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

// ============================================================================
// PART C: MODEL SHEET (GlassSheet, light)
// - Model: Fast, Balanced, Pro. Each row shows a name, one-line description,
//   quality dots, speed dots, and an estimated time (ETA).
// - Thinking: Off, Low, High.
// - Switches: Plan first, Turbo (parallel files), Auto-fix errors (default on),
//   plus debug switch ("Simulate build error once").
// - Style (vibe) row: Minimal, Glass, Editorial, Playful, Dark, with mini thumbnails.
// - Usage line: from GET /v1/usage ("Pro: 3 left today").
// ============================================================================

@Composable
fun BuilderModelGlassSheet(
    visible: Boolean,
    config: ProjectAgentConfig,
    rollingEtaMap: Map<String, Long>,
    usageQuota: BuilderUsageQuota,
    onUpdateConfig: (ProjectAgentConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        isLightTheme = true,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        testTag = "builder_model_glass_sheet"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header + Usage Line ("Pro: 3 left today")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Agent & Mode",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = BuilderTextPrimary
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFEFF6FF))
                        .border(1.dp, BuilderAccentBlue.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("model_sheet_usage_badge")
                ) {
                    Text(
                        text = usageQuota.statusLine,
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = BuilderAccentBlue,
                        maxLines = 1
                    )
                }
            }

            // 1. MODEL ROWS: Fast, Balanced, Pro
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BuilderModelTier.entries.forEach { tier ->
                    val isSelected = config.model == tier
                    val etaKey = "${tier.id}_${config.thinking.id}"
                    val etaMs = rollingEtaMap[etaKey]
                        ?: BuilderPreferencesStore.defaultEtaMs(tier, config.thinking)
                    val etaSec = (etaMs / 1000.0).roundToInt().coerceAtLeast(8)

                    ModelTierRow(
                        tier = tier,
                        isSelected = isSelected,
                        etaSeconds = etaSec,
                        onClick = {
                            SparkHaptics.tick(context)
                            onUpdateConfig(config.copy(model = tier))
                        }
                    )
                }
            }

            // 2. THINKING LEVEL: Off, Low, High
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Thinking",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = BuilderTextPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .padding(4.dp)
                        .testTag("model_sheet_thinking_row"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BuilderThinkingLevel.entries.forEach { level ->
                        val selected = config.thinking == level
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Color.White else Color.Transparent)
                                .then(
                                    if (selected) {
                                        Modifier.border(1.dp, BuilderBorder, RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onUpdateConfig(config.copy(thinking = level))
                                }
                                .testTag("thinking_option_${level.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = level.label,
                                fontFamily = PlusJakartaSans,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (selected) BuilderAccentBlue else BuilderTextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 3. STYLE (VIBE) ROW: Minimal, Glass, Editorial, Playful, Dark, with mini thumbnails
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Style (vibe)",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = BuilderTextPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("model_sheet_style_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BuilderStyleVibe.entries.forEach { style ->
                        val isSelected = config.style == style
                        StyleVibeCardItem(
                            style = style,
                            isSelected = isSelected,
                            onClick = {
                                SparkHaptics.tick(context)
                                onUpdateConfig(config.copy(style = style))
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = BuilderBorder, thickness = 0.8.dp)

            // 4. SWITCHES: Plan first, Turbo (parallel files), Auto-fix errors (default on),
            //    plus debug switch to demo Auto-fix
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AgentConfigSwitchRow(
                    title = "Plan first",
                    subtitle = "Create a checklist of tasks before writing files",
                    checked = config.planFirst,
                    testTag = "switch_plan_first",
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onUpdateConfig(config.copy(planFirst = it))
                    }
                )
                AgentConfigSwitchRow(
                    title = "Turbo (parallel files)",
                    subtitle = "Stream multiple TypeScript modules concurrently",
                    checked = config.parallel,
                    testTag = "switch_turbo_parallel",
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onUpdateConfig(config.copy(parallel = it))
                    }
                )
                AgentConfigSwitchRow(
                    title = "Auto-fix errors",
                    subtitle = "Automatically resolve TypeScript build errors (up to 2 attempts)",
                    checked = config.autoFix,
                    testTag = "switch_auto_fix",
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onUpdateConfig(config.copy(autoFix = it))
                    }
                )
                AgentConfigSwitchRow(
                    title = "Simulate build error once (Debug)",
                    subtitle = "Trigger a TS2322 compiler error on next run to demo Auto-fix",
                    checked = config.simulateBuildErrorOnce,
                    testTag = "switch_simulate_error_debug",
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onUpdateConfig(config.copy(simulateBuildErrorOnce = it))
                    }
                )
            }
        }
    }
}

@Composable
private fun ModelTierRow(
    tier: BuilderModelTier,
    isSelected: Boolean,
    etaSeconds: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) Color(0xFFEFF6FF) else BuilderSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) BuilderAccentBlue else BuilderBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("model_row_${tier.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tier.title,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = BuilderTextPrimary,
                    maxLines = 1
                )
                Text(
                    text = "~${etaSeconds}s",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = BuilderAccentBlue,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = tier.description,
                fontFamily = PlusJakartaSans,
                fontSize = 11.5.sp,
                color = BuilderTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RatingDotsIndicator(
                    label = "Quality",
                    filled = tier.qualityDots,
                    activeColor = BuilderAccentViolet
                )
                RatingDotsIndicator(
                    label = "Speed",
                    filled = tier.speedDots,
                    activeColor = BuilderAccentBlue
                )
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(BuilderAccentBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun RatingDotsIndicator(
    label: String,
    filled: Int,
    activeColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            color = BuilderTextSecondary
        )
        Spacer(modifier = Modifier.width(2.dp))
        for (i in 1..5) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (i <= filled) activeColor else BuilderBorder)
            )
        }
    }
}

@Composable
private fun StyleVibeCardItem(
    style: BuilderStyleVibe,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) Color(0xFFEFF6FF) else BuilderSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) BuilderAccentBlue else BuilderBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp)
            .testTag("style_vibe_${style.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Mini visual thumbnail
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
        ) {
            drawRect(color = Color(style.surfaceHex))
            // Mini header bar
            drawRoundRect(
                color = Color(style.primaryHex),
                topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                size = Size(size.width - 12.dp.toPx(), 7.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            // Mini two bento cards
            val cardW = (size.width - 16.dp.toPx()) / 2f
            drawRoundRect(
                color = Color(style.secondaryHex).copy(alpha = 0.75f),
                topLeft = Offset(6.dp.toPx(), 17.dp.toPx()),
                size = Size(cardW, 14.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            drawRoundRect(
                color = Color(style.primaryHex).copy(alpha = 0.25f),
                topLeft = Offset(10.dp.toPx() + cardW, 17.dp.toPx()),
                size = Size(cardW, 14.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }

        Text(
            text = style.label,
            fontFamily = PlusJakartaSans,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = if (isSelected) BuilderAccentBlue else BuilderTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AgentConfigSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaSans,
                fontSize = 11.sp,
                color = BuilderTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        com.example.ui.components.SparkSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
