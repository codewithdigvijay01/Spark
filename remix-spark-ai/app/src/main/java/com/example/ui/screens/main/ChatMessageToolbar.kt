package com.example.ui.screens.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.CleanedSparkSource
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.horizontalAlphaEdgeFade
import com.example.ui.screens.customize.sparkListEntryStagger
import com.example.ui.screens.main.output.SparkMediaExportUtil
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.VoicePlayerState
import com.example.util.glassPress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ChatMessageToolbar(
    message: ChatMessage,
    isLatestMessage: Boolean,
    isBookmarked: Boolean,
    isResumeToolActive: Boolean,
    reduceMotion: Boolean,
    voicePlayerState: VoicePlayerState,
    lastUserPrompt: String,
    cleanedSources: List<CleanedSparkSource>,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onSpeak: (ChatMessage) -> Unit,
    onLike: (ChatMessage) -> Unit,
    onDislike: (ChatMessage) -> Unit,
    onContinueInNewChat: (ChatMessage) -> Unit,
    onExport: (ChatMessage) -> Unit,
    onRetry: () -> Unit,
    onToggleBookmark: (ChatMessage) -> Unit,
    onFollowUpChipClick: (String) -> Unit,
    onToast: (String) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val rowContext = LocalContext.current
    val cards = com.example.ui.sharing.LocalShareCards.current
    val coroutineScope = rememberCoroutineScope()
    val isActionRowReady = !message.isStreaming && message.text.isNotBlank()
    val toolbarAlpha by animateFloatAsState(
        targetValue = if (isActionRowReady) 1f else 0f,
        animationSpec = SparkChatMotion.microSpec(
            SparkChatMotion.ACTION_ROW_FADE_MS,
            reduceMotion
        ),
        label = "ai_action_toolbar_alpha"
    )

    val isSpeakingThis = voicePlayerState.activeMessageId == message.id &&
        (voicePlayerState.isPlaying || voicePlayerState.isPreparing)
    var justCopied by remember { mutableStateOf(false) }
    var showMoreActionsMenu by remember { mutableStateOf(false) }
    val chatPalette = remember(tokens.isDark) {
        SparkChatColorTokens.resolve(tokens.isDark)
    }
    val actionIconTint = chatPalette.iconMuted
    val activeIconTint = chatPalette.iconPrimary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (isActionRowReady) {
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = toolbarAlpha }
                    .testTag("ai_action_toolbar"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Copy
                AiActionIconButton(
                    icon = if (justCopied) Icons.Default.Check else SfChatIcons.CopyBoldOutline,
                    contentDescription = if (justCopied) "Copied" else "Copy response",
                    label = if (justCopied) "Copied" else null,
                    isActive = justCopied,
                    tint = if (justCopied) activeIconTint else actionIconTint,
                    testTag = "ai_copy_button",
                    onClick = {
                        justCopied = true
                        onCopy(message.text)
                        coroutineScope.launch {
                            delay(1800)
                            justCopied = false
                        }
                    }
                )
                // 2. Listen
                AiActionIconButton(
                    icon = SfChatIcons.SpeakerBoldOutline,
                    contentDescription = "Listen",
                    isActive = isSpeakingThis,
                    tint = if (isSpeakingThis) activeIconTint else actionIconTint,
                    testTag = "ai_speak_button",
                    onClick = { onSpeak(message) }
                )
                // 3. Like
                AiActionIconButton(
                    icon = if (message.rating == "up") Icons.Filled.ThumbUp else SfChatIcons.ThumbUpBoldOutline,
                    contentDescription = "Like response",
                    isActive = message.rating == "up",
                    tint = if (message.rating == "up") activeIconTint else actionIconTint,
                    testTag = "ai_like_button",
                    onClick = { onLike(message) }
                )
                // 4. Dislike
                AiActionIconButton(
                    icon = if (message.rating == "down") Icons.Filled.ThumbDown else SfChatIcons.ThumbDownBoldOutline,
                    contentDescription = "Dislike response",
                    isActive = message.rating == "down",
                    tint = if (message.rating == "down") activeIconTint else actionIconTint,
                    testTag = "ai_dislike_button",
                    onClick = { onDislike(message) }
                )
                // 5. Regenerate
                AiActionIconButton(
                    icon = SfChatIcons.RegenerateBoldOutline,
                    contentDescription = "Regenerate response",
                    isActive = false,
                    tint = actionIconTint,
                    testTag = "ai_regenerate_button",
                    onClick = onRetry
                )
                // 6. More
                Box {
                    AiActionIconButton(
                        icon = SfChatIcons.ContextualMoreEllipsisIcon,
                        contentDescription = "More response actions",
                        isActive = showMoreActionsMenu,
                        tint = if (showMoreActionsMenu) activeIconTint else actionIconTint,
                        testTag = "ai_more_actions_button",
                        onClick = { showMoreActionsMenu = true }
                    )

                    val menuPrimaryText = if (tokens.isDark) Color(0xFFF8FAFC) else Color(0xFF171717)
                    val menuSecondaryIcon = if (tokens.isDark) Color(0xFF94A3B8) else Color(0xFF171717)
                    val menuDividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E5EA)
                    val dangerRed = Color(0xFFDC2626)

                    DropdownMenu(
                        expanded = showMoreActionsMenu,
                        onDismissRequest = { showMoreActionsMenu = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = if (tokens.isDark) Color(0xFF11131A) else Color(0xFFFFFFFF),
                        border = BorderStroke(1.dp, menuDividerColor),
                        tonalElevation = 0.dp,
                        shadowElevation = 10.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .width(212.dp)
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            AiOverflowMenuItem(
                                icon = if (isBookmarked) SfChatIcons.BookmarkFilled else SfChatIcons.BookmarkBoldOutline,
                                label = if (isBookmarked) "Saved" else "Save Response",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_overflow_bookmark_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onToggleBookmark(message)
                                }
                            )
                            if (cards != null && isActionRowReady) AiOverflowMenuItem(
                                icon = SfChatIcons.Share, label = "Create share card",
                                textColor = menuPrimaryText, iconTint = menuSecondaryIcon, testTag = "ai_share_card",
                                onClick = { showMoreActionsMenu = false; cards.fromMessage(message.text) }
                            )
                            AiOverflowMenuItem(
                                icon = SfChatIcons.Share,
                                label = "Share",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_share_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onShare(message.text)
                                }
                            )
                            AiOverflowMenuItem(
                                icon = SfChatIcons.RegenerateBoldOutline,
                                label = "Regenerate",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_regenerate_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onRetry()
                                }
                            )
                            AiOverflowMenuItem(
                                icon = SfChatIcons.Doc,
                                label = "Share as PDF",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_export_pdf_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    coroutineScope.launch {
                                        val titleHint = lastUserPrompt.take(48).ifBlank { "Spark Answer" }
                                        val res = SparkMediaExportUtil.exportAnswerAsPdf(
                                            context = rowContext,
                                            title = titleHint,
                                            rawMarkdown = message.text,
                                            sourceDomains = cleanedSources.map { it.domain }
                                        )
                                        res.onSuccess { uri ->
                                            SparkMediaExportUtil.shareUri(
                                                rowContext,
                                                uri,
                                                "application/pdf",
                                                "Share Answer PDF"
                                            )
                                        }.onFailure {
                                            onToast("Could not export PDF")
                                        }
                                    }
                                }
                            )
                            AiOverflowMenuItem(
                                icon = SfChatIcons.Share,
                                label = "Share as PNG",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_export_png_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    coroutineScope.launch {
                                        val titleHint = lastUserPrompt.take(48).ifBlank { "Spark Answer" }
                                        val res = SparkMediaExportUtil.exportAnswerAsPng(
                                            context = rowContext,
                                            title = titleHint,
                                            rawMarkdown = message.text,
                                            sourceDomains = cleanedSources.map { it.domain },
                                            isDark = tokens.isDark
                                        )
                                        res.onSuccess { uri ->
                                            SparkMediaExportUtil.shareUri(
                                                rowContext,
                                                uri,
                                                "image/png",
                                                "Share Answer PNG"
                                            )
                                        }.onFailure {
                                            onToast("Could not export PNG")
                                        }
                                    }
                                }
                            )
                            AiOverflowMenuItem(
                                icon = SfChatIcons.Doc,
                                label = "Export",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_export_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onExport(message)
                                }
                            )
                            AiOverflowMenuItem(
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                label = "Continue in New Chat",
                                textColor = menuPrimaryText,
                                iconTint = menuSecondaryIcon,
                                testTag = "ai_continue_chat_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onContinueInNewChat(message)
                                }
                            )
                            if (isResumeToolActive) {
                                AiOverflowMenuItem(
                                    icon = SfChatIcons.Doc,
                                    label = "Export Resume PDF",
                                    textColor = menuPrimaryText,
                                    iconTint = menuSecondaryIcon,
                                    testTag = "ai_export_resume_pdf_button",
                                    onClick = {
                                        showMoreActionsMenu = false
                                        onExport(message)
                                    }
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = menuDividerColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                            AiOverflowMenuItem(
                                icon = if (message.rating == "down") Icons.Filled.ThumbDown else SfChatIcons.ThumbDownBoldOutline,
                                label = if (message.rating == "down") "Disliked" else "Dislike",
                                textColor = if (message.rating == "down") dangerRed else menuPrimaryText,
                                iconTint = if (message.rating == "down") dangerRed else menuSecondaryIcon,
                                testTag = "ai_dislike_button",
                                onClick = {
                                    showMoreActionsMenu = false
                                    onDislike(message)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Follow-up suggestion pills: compact horizontally scrollable warm-grey strip (isolated from message taps)
    if (isActionRowReady && isLatestMessage && message.followUpQuestions.isNotEmpty() && message.text.length >= 120) {
        Spacer(modifier = Modifier.height(10.dp))
        val followUpScroll = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalAlphaEdgeFade(rightEdge = 24.dp)
                .horizontalScroll(followUpScroll)
                .padding(horizontal = 16.dp)
                .testTag("ai_followup_strip"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            message.followUpQuestions.take(4).forEachIndexed { chipIdx, q ->
                Row(
                    modifier = Modifier
                        .sparkListEntryStagger(
                            index = chipIdx,
                            isScrollingFast = false,
                            maxItems = 4
                        )
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(
                            if (tokens.isDark) Color(0xFF17181E)
                            else Color(0xFFF4F3F0)
                        )
                        .border(
                            0.8.dp,
                            if (tokens.isDark) Color.White.copy(alpha = 0.11f) else Color(0xFFE3E2DD),
                            RoundedCornerShape(17.dp)
                        )
                        .glassPress(pressedScale = 0.96f, onClick = { onFollowUpChipClick(q) })
                        .padding(start = 11.dp, end = 9.dp)
                        .testTag("ai_followup_chip_$chipIdx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (tokens.isDark) Color(0xFFA9B1C2) else Color(0xFF707070),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = q,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (tokens.isDark) Color(0xFFEFF2F8) else Color(0xFF252525),
                        modifier = Modifier.widthIn(max = 220.dp)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = if (tokens.isDark) Color(0xFF7C8394) else Color(0xFF8C8C8C),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    testTag: String,
    label: String? = null,
    isActive: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalSparkTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = SparkChatMotion.microSpec(
            SparkChatMotion.PRESS_MS,
            reduceMotion = false
        ),
        label = "ai_action_btn_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) 0.65f else 1f,
        animationSpec = tween(100),
        label = "ai_action_btn_alpha"
    )

    val hoverPillBg = when {
        isPressed && tokens.isDark -> Color.White.copy(alpha = 0.08f)
        isPressed -> Color(0xFFF4F4F5)
        isActive && label != null && !tokens.isDark -> Color(0xFFF5F5F7)
        isActive && label != null && tokens.isDark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .widthIn(min = 40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(RoundedCornerShape(10.dp))
            .background(hoverPillBg)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = if (label != null) 10.dp else 8.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val iconMorphProgress by animateFloatAsState(
            targetValue = if (isActive) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
            label = "ai_action_icon_morph"
        )
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    val popScale = 1f + (0.18f * kotlin.math.sin(iconMorphProgress * Math.PI.toFloat()))
                    scaleX = popScale
                    scaleY = popScale
                    rotationZ = if (testTag == "ai_copy_button") (1f - iconMorphProgress) * if (isActive) -18f else 0f else 0f
                }
        )
        if (label != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = tint
            )
        }
    }
}

@Composable
private fun AiOverflowMenuItem(
    icon: ImageVector,
    label: String,
    textColor: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.5.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
