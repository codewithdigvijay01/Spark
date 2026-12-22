package com.example.ui.screens.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.workspace.AttachmentQueueEntry
import com.example.data.workspace.AttachmentQueueStatus
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkAttachmentQueueChip
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.CustomizeMotionSpec
import com.example.ui.theme.InterFont
import java.io.File

@Composable
internal fun ComposerImagePreview(previewItem: HomeAttachment, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
                .testTag("composer_image_lightbox_dialog")
        ) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(previewItem.uri)
                    .crossfade(true)
                    .build(),
                contentDescription = previewItem.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 72.dp)
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = previewItem.name,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatComposerAttachmentSize(previewItem.sizeBytes),
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable { onDismiss() }
                        .testTag("composer_image_lightbox_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close preview",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ComposerFileInfo(fileItem: HomeAttachment, chatColorTokens: SparkChatColorTokens, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = chatColorTokens.surface,
            border = BorderStroke(1.dp, chatColorTokens.composerBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("composer_file_info_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Attachment details",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = chatColorTokens.textPrimary
                )
                Text(
                    text = fileItem.name,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = chatColorTokens.textPrimary
                )
                Text(
                    text = buildString {
                        append(formatComposerAttachmentSize(fileItem.sizeBytes))
                        if (fileItem.pageCount > 0) append(" · ${fileItem.pageCount} pages")
                        if (fileItem.mimeType.isNotBlank()) append(" · ${fileItem.mimeType}")
                    },
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = chatColorTokens.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(chatColorTokens.surfaceTint)
                            .clickable { onDismiss() }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Done",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = chatColorTokens.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ComposerAttachmentChip(
    item: HomeAttachment,
    queueEntry: AttachmentQueueEntry?,
    chatColorTokens: SparkChatColorTokens,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onImagePreview: () -> Unit,
    onFileInfo: () -> Unit
) {
    if (queueEntry != null && (
            queueEntry.status == AttachmentQueueStatus.FAILED ||
                (!item.isImage && !queueEntry.status.isReadyForSend)
            )
    ) {
        SparkAttachmentQueueChip(
            attachment = item,
            queueEntry = queueEntry,
            onCancel = onCancel,
            onRetry = onRetry,
            onRemove = onRemove
        )
        return
    }
    val modeContext = LocalContext.current
    var chipEntered by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) { chipEntered = true }
    val chipScale by animateFloatAsState(
        targetValue = if (chipEntered) 1f else 0.88f,
        animationSpec = CustomizeMotionSpec.bouncyIconSpring(
            CustomizeMotionManager.resolveChatTier(modeContext)
        ),
        label = "attachment_chip_pop_${item.id}"
    )

    if (item.isImage) {
        val stagedPreviewModel = remember(item.uri, item.localFilePath, queueEntry?.stagedFilePath) {
            queueEntry?.stagedFilePath?.let { File(it) }?.takeIf { it.exists() }
                ?: item.localFilePath?.let { File(it) }?.takeIf { it.exists() }
                ?: item.uri
        }
        val request = remember(modeContext, stagedPreviewModel) {
            ImageRequest.Builder(modeContext).data(stagedPreviewModel).crossfade(true).build()
        }
        val thumbFrameBg = if (chatColorTokens.isDark) Color(0xFF1E1E22) else Color(0xFFF2F2F7)
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = chipScale
                    scaleY = chipScale
                    alpha = chipScale.coerceIn(0f, 1f)
                }
                .height(62.dp)
                .widthIn(min = 54.dp, max = 96.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(thumbFrameBg)
                .border(0.9.dp, chatColorTokens.composerBorder, RoundedCornerShape(13.dp))
                .clickable(onClick = onImagePreview)
                .testTag("chat_attachment_preview_chip")
        ) {
            SubcomposeAsyncImage(
                model = request,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(min = 54.dp, max = 96.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            // Crisp floating top-right remove X button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.70f))
                    .clickable(onClick = onRemove)
                    .testTag("chat_remove_attachment_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SfChatIcons.XmarkFilled,
                    contentDescription = "Remove attachment",
                    tint = Color.White,
                    modifier = Modifier.size(9.5.dp)
                )
            }
        }
    } else {
        val extLabel = remember(item.name, item.mimeType, item.isAudio) {
            val ext = item.name.substringAfterLast('.', "").uppercase()
            when {
                item.isAudio || item.mimeType.startsWith("audio/") -> "AUDIO"
                ext == "PDF" || item.mimeType.contains("pdf", ignoreCase = true) -> "PDF"
                ext in listOf("DOC", "DOCX") -> "DOC"
                ext in listOf("TXT", "MD", "CSV", "JSON") -> ext
                ext.isNotBlank() && ext.length <= 4 -> ext
                else -> "FILE"
            }
        }
        val fileIcon = when (extLabel) {
            "PDF" -> Icons.Outlined.PictureAsPdf
            "AUDIO" -> Icons.Outlined.AudioFile
            else -> Icons.Outlined.Description
        }
        val badgeTint = when (extLabel) {
            "PDF" -> Color(0xFFEF4444)
            "AUDIO" -> Color(0xFF8B5CF6)
            else -> chatColorTokens.accent
        }
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = chipScale
                    scaleY = chipScale
                    alpha = chipScale.coerceIn(0f, 1f)
                }
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (chatColorTokens.isDark) Color(0xFF1D1D21) else Color(0xFFF5F5F7))
                .border(1.dp, chatColorTokens.composerBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onFileInfo)
                .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                .testTag("chat_attachment_preview_chip"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeTint.copy(alpha = if (chatColorTokens.isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fileIcon,
                    contentDescription = extLabel,
                    tint = badgeTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.widthIn(min = 72.dp, max = 148.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = item.name,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = chatColorTokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$extLabel · ${formatComposerAttachmentSize(item.sizeBytes)}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    color = chatColorTokens.textSecondary,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (chatColorTokens.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E5EA)
                    )
                    .clickable(onClick = onRemove)
                    .testTag("chat_remove_attachment_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SfChatIcons.XmarkFilled,
                    contentDescription = "Remove attachment",
                    tint = chatColorTokens.textPrimary,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

private fun formatComposerAttachmentSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "Ready"
    val kb = sizeBytes / 1024.0
    if (kb < 1024.0) return "${kb.coerceAtLeast(1.0).toInt()} KB"
    val mb = kb / 1024.0
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}
