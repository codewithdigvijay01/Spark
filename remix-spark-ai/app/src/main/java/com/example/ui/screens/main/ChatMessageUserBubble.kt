package com.example.ui.screens.main

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.smartinput.SmartInputEngine
import com.example.ui.components.DocumentThreadCard
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkSendFlightController
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatMessageUserBubble(
    message: ChatMessage,
    visibleUserText: String,
    isHighlighted: Boolean,
    isLastUserMessage: Boolean,
    rootWindowTopLeft: Offset,
    sendFlightController: SparkSendFlightController?,
    onLastUserHeightMeasured: (Int) -> Unit,
    onOpenAttachmentFullscreen: (ResolvedInlineAttachment) -> Unit,
    onFollowUpChipClick: (String) -> Unit,
    onLongPressMessage: (ChatMessage) -> Unit,
    onRetryQueuedUserMessage: (ChatMessage) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 0.22f else 0f,
        animationSpec = tween(400),
        label = "msg_highlight_alpha"
    )
    val hasDevanagari = remember(visibleUserText) {
        visibleUserText.any { it in '\u0900'..'\u097F' }
    }
    val userBubbleShape = SquircleShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomEnd = 6.dp,
        bottomStart = 20.dp,
        smoothing = 0.6f
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(
                if (highlightAlpha > 0f) {
                    Modifier
                        .clip(userBubbleShape)
                        .background(tokens.accentStart.copy(alpha = highlightAlpha))
                        .padding(4.dp)
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = Alignment.End
    ) {
        UserMessageAttachments(message, onOpenAttachmentFullscreen)

        // Suite 1 Part C: Document Card(s) in the thread (name, pages, size, and action chips)
        val parsedDocCards = remember(message.attachmentsMetaJson) {
            SmartInputEngine.parseDocumentCardsFromMeta(message.attachmentsMetaJson)
        }
        if (parsedDocCards.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                parsedDocCards.forEach { docMeta ->
                    DocumentThreadCard(
                        doc = docMeta,
                        onActionChipClick = onFollowUpChipClick
                    )
                }
            }
        }

        if (message.text.isNotBlank()) {
            val chatPalette = remember(tokens.isDark) {
                SparkChatColorTokens.resolve(tokens.isDark)
            }
            val userBubbleBg = chatPalette.userBubbleBg
            val userBubbleTextCol = chatPalette.textPrimary
            val displayBubbleText = visibleUserText.ifBlank { message.text }
            val reducedFadeId = sendFlightController?.consumeReducedMotionFade(
                messageText = displayBubbleText,
                isLastUserMessage = isLastUserMessage
            ) ?: 0L
            val reducedFadeAnim = remember(message.id) { Animatable(1f) }
            LaunchedEffect(reducedFadeId) {
                if (reducedFadeId != 0L) {
                    reducedFadeAnim.snapTo(0f)
                    reducedFadeAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = SparkChatMotion.REDUCED_MOTION_CAP_MS,
                            easing = SparkChatMotion.StandardEasing
                        )
                    )
                    sendFlightController?.clearReducedMotionFade(reducedFadeId)
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (isLastUserMessage) onLastUserHeightMeasured(size.height)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .wrapContentWidth(Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                if (isLastUserMessage && coords.isAttached) {
                                    sendFlightController?.bindTargetBubble(
                                        messageId = message.id,
                                        messageText = displayBubbleText,
                                        rectInRoot = coords.boundsInWindow().translate(
                                            -rootWindowTopLeft.x,
                                            -rootWindowTopLeft.y
                                        )
                                    )
                                }
                            }
                            .graphicsLayer {
                                val flightAlpha = sendFlightController?.realBubbleAlpha(
                                    messageId = message.id,
                                    messageText = displayBubbleText,
                                    isLastUserMessage = isLastUserMessage
                                ) ?: 1f
                                alpha = (flightAlpha * reducedFadeAnim.value).coerceIn(0f, 1f)
                            }
                            .clip(RoundedCornerShape(22.dp))
                            .background(userBubbleBg, RoundedCornerShape(22.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { onLongPressMessage(message) }
                            )
                            .padding(horizontal = 16.dp, vertical = 11.dp)
                            .testTag("user_message_bubble")
                    ) {
                        val sparkTypography = com.example.ui.theme.LocalSparkTypography.current
                        Text(
                            text = displayBubbleText,
                            fontFamily = sparkTypography.primaryFontFamily,
                            fontWeight = sparkTypography.weightPreference.bodyWeight,
                            fontSize = sparkTypography.userMessageSizeSp.sp,
                            lineHeight = if (hasDevanagari) {
                                (sparkTypography.userMessageSizeSp * 1.62f).sp
                            } else {
                                (sparkTypography.userMessageSizeSp * 1.45f).sp
                            },
                            color = userBubbleTextCol
                        )
                    }
                }
            }

            // Step 2 Offline send: show clock icon + Queued offline + Retry button when status == "sending"
            if (message.status == "sending") {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .testTag("user_message_offline_pending_row")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = "Pending offline",
                        tint = tokens.secondary,
                        modifier = Modifier
                            .size(14.dp)
                            .testTag("user_message_pending_clock_icon")
                    )
                    Text(
                        text = "Queued offline",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = tokens.secondary
                    )
                    PressScaleBox(
                        onClick = { onRetryQueuedUserMessage(message) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("retry_queued_user_message_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tokens.accentStart.copy(alpha = 0.14f))
                                .border(1.dp, tokens.accentStart.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Retry",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = tokens.accentStart
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserMessageAttachments(
    message: ChatMessage,
    onOpenAttachmentFullscreen: (ResolvedInlineAttachment) -> Unit
) {
    if (message.inlineAttachments.isEmpty() && message.attachments.isEmpty()) return
    val tokens = LocalSparkTokens.current
    val palette = remember(tokens.isDark) { SparkChatColorTokens.resolve(tokens.isDark) }
    Row(
        modifier = Modifier.padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (message.inlineAttachments.isNotEmpty()) {
            message.inlineAttachments.forEach { attachment ->
                if (attachment.mimeType.startsWith("image/") && attachment.base64Data.isNotBlank()) {
                    // Use the data as the effect key to avoid hashing large images on the UI thread.
                    AttachmentThumbnail(
                        name = attachment.name,
                        source = attachment.base64Data,
                        palette = palette,
                        onClick = { onOpenAttachmentFullscreen(attachment) }
                    ) {
                        val bytes = Base64.decode(attachment.base64Data, Base64.DEFAULT)
                        decodeThumbnail { options ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        }
                    }
                } else {
                    AttachmentFilePill(attachment.name, palette)
                }
            }
        } else {
            val resolver = LocalContext.current.contentResolver
            message.attachments.forEach { attachment ->
                if (attachment.isImage) {
                    AttachmentThumbnail(attachment.name, attachment.uri, palette) {
                        decodeThumbnail { options ->
                            resolver.openInputStream(attachment.uri)?.use { stream ->
                                BitmapFactory.decodeStream(stream, null, options)
                            }
                        }
                    }
                } else {
                    AttachmentFilePill(attachment.name, palette)
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumbnail(
    name: String,
    source: Any,
    palette: SparkChatColorTokens,
    onClick: (() -> Unit)? = null,
    load: () -> Bitmap?
) {
    var bitmap by remember(source) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(source) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                load()
            } catch (_: Exception) {
                null
            }
        }
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(shape)
            .background(palette.userBubbleBg, shape)
            .border(1.dp, palette.hairline, shape)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun decodeThumbnail(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    var sample = 1
    while (bounds.outWidth / sample > 504 || bounds.outHeight / sample > 504) {
        sample *= 2
    }
    return decode(BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    })
}

@Composable
private fun AttachmentFilePill(name: String, palette: SparkChatColorTokens) {
    val tokens = LocalSparkTokens.current
    val shape = SquircleShape(14.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(palette.userBubbleBg)
            .border(1.dp, tokens.hairline, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = name,
            fontFamily = InterFont,
            fontSize = 12.sp,
            color = tokens.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
