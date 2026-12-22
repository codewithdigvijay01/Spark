package com.example.ui.screens.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.components.GlassSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.SparkTokens
import kotlin.math.max

@Composable
internal fun DislikeFeedbackDialog(
    tokens: SparkTokens,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val reasons = listOf("Not accurate", "Too long", "Not helpful", "Formatting issue")
    var customReason by remember { mutableStateOf("") }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "dislike_feedback_sheet",
        testTag = "dislike_feedback_dialog"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "What went wrong?",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = tokens.text
            )
            Spacer(modifier = Modifier.height(12.dp))
            reasons.forEach { reason ->
                PressScaleBox(
                    onClick = { onSubmit(reason) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (tokens.isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF3F5FA))
                            .border(1.dp, tokens.hairline, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = reason,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = tokens.text
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            BasicTextField(
                value = customReason,
                onValueChange = { customReason = it },
                textStyle = TextStyle(
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    color = tokens.text
                ),
                cursorBrush = SolidColor(tokens.accentStart),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF3F5FA))
                    .border(1.dp, tokens.hairline, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                decorationBox = { inner ->
                    Box {
                        if (customReason.isEmpty()) {
                            Text(
                                text = "Additional details (optional)...",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = tokens.tertiary
                            )
                        }
                        inner()
                    }
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PressScaleBox(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                PressScaleBox(
                    onClick = { onSubmit(customReason.ifBlank { "General feedback" }) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(tokens.accentGradient)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Submit",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkedMessagePreviewDialog(
    tokens: SparkTokens,
    linkedMessage: ChatMessage,
    onDismiss: () -> Unit,
    onOpenOriginalChat: () -> Unit
) {
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "linked_message_preview_sheet",
        testTag = "linked_message_preview_dialog"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = linkedMessage.linkedChatTitle ?: "Linked Conversation",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = tokens.text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = linkedMessage.linkedFullText ?: linkedMessage.text,
                fontFamily = InterFont,
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = tokens.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PressScaleBox(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = "Close",
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                if (!linkedMessage.linkedChatId.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    PressScaleBox(onClick = onOpenOriginalChat, shape = RoundedCornerShape(12.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(tokens.accentGradient)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Open Original Chat",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FullscreenAttachmentLightbox(
    attachment: ResolvedInlineAttachment,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.90f))
            .clickable(onClick = onDismiss)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        val decodedBytes = remember(attachment.base64Data) {
            try {
                android.util.Base64.decode(attachment.base64Data, android.util.Base64.DEFAULT)
            } catch (_: Exception) {
                null
            }
        }
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(decodedBytes)
                .crossfade(true)
                .build(),
            contentDescription = attachment.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .clip(RoundedCornerShape(16.dp))
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SfChatIcons.Xmark,
                contentDescription = "Close preview",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun MessageLongPressContextMenu(
    tokens: SparkTokens,
    message: ChatMessage,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onSelectText: () -> Unit,
    onSpeak: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onContinueInNewChat: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    studyToolsEnabled: Boolean = true,
    onMakeFlashcards: () -> Unit = {},
    onMakeQuiz: () -> Unit = {},
    onMakeStudyNotes: () -> Unit = {}
) {
    val context = LocalContext.current
    val chatTier = com.example.ui.screens.customize.CustomizeMotionManager.resolveChatTier(context)
    var entered by remember { mutableStateOf(chatTier == com.example.ui.screens.customize.CustomizeMotionTier.OFF) }
    LaunchedEffect(Unit) { entered = true }
    val menuScale by animateFloatAsState(
        targetValue = if (entered) 1f else if (chatTier == com.example.ui.screens.customize.CustomizeMotionTier.OFF) 1f else 0.90f,
        animationSpec = com.example.ui.screens.customize.CustomizeMotionSpec.snappySpring(chatTier),
        label = "msg_long_press_scale"
    )
    val menuAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = com.example.ui.screens.customize.CustomizeMotionSpec.fadeSpec(chatTier),
        label = "msg_long_press_alpha"
    )
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "message_context_menu_sheet",
        testTag = "message_long_press_menu"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = menuScale
                    scaleY = menuScale
                    alpha = menuAlpha
                }
        ) {
            ChatPopoverRow(
                label = "Copy",
                icon = Icons.Default.ContentCopy,
                textColor = tokens.text,
                iconTint = tokens.secondary,
                testTag = "context_menu_copy",
                onClick = onCopy
            )
            if (!message.isUser) {
                ChatPopoverRow(
                    label = "Listen",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    textColor = tokens.text,
                    iconTint = tokens.secondary,
                    testTag = "context_menu_speak",
                    onClick = onSpeak
                )
                ChatPopoverRow(
                    label = "Share",
                    icon = SfChatIcons.Share,
                    textColor = tokens.text,
                    iconTint = tokens.secondary,
                    testTag = "context_menu_share",
                    onClick = onShare
                )
                ChatPopoverRow(
                    label = "Regenerate",
                    icon = Icons.Default.Refresh,
                    textColor = tokens.text,
                    iconTint = tokens.secondary,
                    testTag = "context_menu_regenerate",
                    onClick = onRegenerate
                )
                ChatPopoverRow(
                    label = "Export",
                    icon = SfChatIcons.Doc,
                    textColor = tokens.text,
                    iconTint = tokens.secondary,
                    testTag = "context_menu_export",
                    onClick = onExport
                )
                ChatPopoverRow(
                    label = "Continue in New Chat",
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    textColor = tokens.text,
                    iconTint = tokens.secondary,
                    testTag = "context_menu_continue",
                    onClick = onContinueInNewChat
                )
            }
        }
    }
}

internal fun copyToClipboard(context: Context, text: String) {
    val cleanText = text
        .replace(Regex("\\[STICKER:[^\\]]+\\]"), "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Spark AI Response", cleanText))
}

internal fun shareText(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val shareIntent = Intent.createChooser(sendIntent, "Share response")
    context.startActivity(shareIntent)
}
