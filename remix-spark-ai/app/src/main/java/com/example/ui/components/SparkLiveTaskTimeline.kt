package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.workspace.AttachmentQueueEntry
import com.example.data.workspace.AttachmentQueueStatus
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkAmbientPalette
import com.example.ui.theme.SparkRadius
import com.example.ui.theme.SparkTypographyScale
import com.example.ui.theme.sparkPressScale
import com.example.util.UiPrefs

enum class SparkTaskStage(val label: String) {
    REQUEST_RECEIVED("Request received"),
    PROCESSING("Processing"),
    TOOL_EXECUTION("Tool execution"),
    GENERATING("Generating response"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

enum class StageProgressState {
    PENDING,
    ACTIVE,
    DONE,
    FAILED
}

@Immutable
data class SparkTaskStageItem(
    val stage: SparkTaskStage,
    val state: StageProgressState,
    val detail: String? = null
)

/**
 * Pure deterministic stage derivation wired directly to real [ChatMessage] generation state.
 * Never fabricates fake tool stages when no web search or activity tool actually ran.
 */
fun deriveLiveTaskTimeline(
    message: ChatMessage,
    isGenerating: Boolean
): List<SparkTaskStageItem> {
    val hasError = !message.errorText.isNullOrBlank()
    val hasToolActivity = message.isSearchingWeb || message.usedWebSearch || message.activityEvents.isNotEmpty()
    val hasOutputText = message.text.isNotBlank()
    val isActivelyWorking = isGenerating || message.isStreaming

    val received = SparkTaskStageItem(
        stage = SparkTaskStage.REQUEST_RECEIVED,
        state = StageProgressState.DONE
    )

    val processingState = when {
        hasError && !hasToolActivity && !hasOutputText -> StageProgressState.FAILED
        !isActivelyWorking || hasToolActivity || hasOutputText -> StageProgressState.DONE
        else -> StageProgressState.ACTIVE
    }
    val processing = SparkTaskStageItem(
        stage = SparkTaskStage.PROCESSING,
        state = processingState,
        detail = message.thinkingStageText?.takeIf { it.isNotBlank() }
    )

    val items = mutableListOf(received, processing)

    if (hasToolActivity) {
        val toolState = when {
            hasError && !hasOutputText -> StageProgressState.FAILED
            message.isSearchingWeb || (isActivelyWorking && !hasOutputText) -> StageProgressState.ACTIVE
            else -> StageProgressState.DONE
        }
        val toolDetail = when {
            message.webSearchQueries.isNotEmpty() -> message.webSearchQueries.first().take(48)
            !message.activitySummaryTitle.isNullOrBlank() -> message.activitySummaryTitle.take(48)
            message.isSearchingWeb -> "Searching web sources"
            else -> "Tool step complete"
        }
        items += SparkTaskStageItem(
            stage = SparkTaskStage.TOOL_EXECUTION,
            state = toolState,
            detail = toolDetail
        )
    }

    val generatingState = when {
        hasError -> StageProgressState.FAILED
        isActivelyWorking && hasOutputText -> StageProgressState.ACTIVE
        !isActivelyWorking && hasOutputText -> StageProgressState.DONE
        else -> StageProgressState.PENDING
    }
    items += SparkTaskStageItem(
        stage = SparkTaskStage.GENERATING,
        state = generatingState
    )

    if (hasError) {
        items += SparkTaskStageItem(
            stage = SparkTaskStage.FAILED,
            state = StageProgressState.FAILED,
            detail = message.errorText?.take(72)
        )
    } else if (!isActivelyWorking && hasOutputText) {
        items += SparkTaskStageItem(
            stage = SparkTaskStage.COMPLETED,
            state = StageProgressState.DONE
        )
    }

    return items
}

/**
 * Compact expandable Live Task Timeline shown during active generation/tool execution or on error.
 */
@Composable
fun SparkLiveTaskTimelineStrip(
    message: ChatMessage,
    isGenerating: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val reduceMotion = remember(context) { UiPrefs.shouldReduceMotionOrBatterySaver(context) }
    val palette = remember(tokens.isDark) { SparkAmbientPalette.forTheme(tokens.isDark) }

    val stages = remember(
        message.id,
        message.isStreaming,
        message.isSearchingWeb,
        message.usedWebSearch,
        message.text.isNotBlank(),
        message.errorText,
        message.thinkingStageText,
        message.activityEvents.size,
        isGenerating
    ) {
        deriveLiveTaskTimeline(message, isGenerating)
    }

    val activeStage = stages.lastOrNull { it.state == StageProgressState.ACTIVE }
        ?: stages.lastOrNull { it.state == StageProgressState.FAILED }
        ?: stages.lastOrNull()
        ?: return

    val isLive = isGenerating || message.isStreaming
    var expanded by remember(message.id) { mutableStateOf(false) }

    val bg = if (tokens.isDark) Color(0xFF13151C) else Color(0xFFF6F7FB)
    val border = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E7EF)
    val primaryText = if (tokens.isDark) Color(0xFFEFF1F7) else Color(0xFF121318)
    val secondaryText = if (tokens.isDark) Color(0xFF9399A8) else Color(0xFF636875)

    val travelPhase = if (isLive && !reduceMotion) {
        val inf = rememberInfiniteTransition(label = "timeline_travel")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "travel_x"
        )
        p
    } else {
        0.5f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SparkRadius.chip))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(SparkRadius.chip))
            .sparkPressScale(pressedScale = 0.99f, enableHaptic = false, onClick = { expanded = !expanded })
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("live_task_timeline_${message.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val dotColor = when (activeStage.stage) {
                SparkTaskStage.TOOL_EXECUTION -> palette.cyan
                SparkTaskStage.FAILED -> palette.errorAccent
                SparkTaskStage.COMPLETED -> Color(0xFF22C55E)
                else -> palette.lavender
            }
            if (activeStage.stage == SparkTaskStage.TOOL_EXECUTION) {
                Icon(Icons.Outlined.Build, contentDescription = null, tint = dotColor, modifier = Modifier.size(14.dp))
            } else {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = dotColor, modifier = Modifier.size(14.dp))
            }
            Text(
                text = activeStage.stage.label,
                style = SparkTypographyScale.caption.copy(fontWeight = FontWeight.SemiBold),
                color = primaryText
            )
            if (!activeStage.detail.isNullOrBlank()) {
                Text(
                    text = "· ${activeStage.detail}",
                    style = SparkTypographyScale.caption,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse stages" else "Expand stages",
                tint = secondaryText,
                modifier = Modifier.size(16.dp)
            )
        }

        if (isLive) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(SparkRadius.pill))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                palette.lavender.copy(alpha = 0.45f + 0.35f * travelPhase),
                                palette.cyan.copy(alpha = 0.85f),
                                palette.peach.copy(alpha = 0.55f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                stages.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val indicatorColor = when (item.state) {
                            StageProgressState.DONE -> Color(0xFF22C55E)
                            StageProgressState.ACTIVE -> palette.cyan
                            StageProgressState.FAILED -> palette.errorAccent
                            StageProgressState.PENDING -> secondaryText.copy(alpha = 0.35f)
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(indicatorColor)
                        )
                        Text(
                            text = item.stage.label,
                            style = SparkTypographyScale.caption.copy(
                                fontWeight = if (item.state == StageProgressState.ACTIVE) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (item.state == StageProgressState.PENDING) secondaryText else primaryText
                        )
                        if (!item.detail.isNullOrBlank()) {
                            Text(
                                text = item.detail,
                                style = SparkTypographyScale.caption,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact status chip for a queued composer attachment with real lifecycle states
 * (Selected, Reading file, Preparing image, Uploading, Ready, Failed, Retrying, Canceled),
 * determinate progress ONLY when total byte size is known, and cancel/retry/remove controls.
 */
@Composable
fun SparkAttachmentQueueChip(
    attachment: HomeAttachment,
    queueEntry: AttachmentQueueEntry?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val status = queueEntry?.status ?: AttachmentQueueStatus.READY
    val progress = queueEntry?.progress ?: 0f
    val hasDeterminateProgress = queueEntry?.hasDeterminateProgress == true
    val error = queueEntry?.errorMessage

    val bg = when {
        status == AttachmentQueueStatus.FAILED -> if (tokens.isDark) Color(0xFF291718) else Color(0xFFFFF1F1)
        tokens.isDark -> Color(0xFF1A1C24)
        else -> Color(0xFFF3F4F8)
    }
    val borderColor = when {
        status == AttachmentQueueStatus.FAILED -> Color(0xFFEF7A6D).copy(alpha = 0.55f)
        status.isInProgress -> Color(0xFFA78BFA).copy(alpha = 0.45f)
        else -> if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E5EE)
    }
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F8) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9399A8) else Color(0xFF636875)

    val statusText = when (status) {
        AttachmentQueueStatus.SELECTED -> "Selected"
        AttachmentQueueStatus.QUEUED -> "Queued"
        AttachmentQueueStatus.READING_FILE -> if (hasDeterminateProgress && progress > 0f) {
            "Reading ${(progress * 100).toInt()}%"
        } else {
            "Reading file…"
        }
        AttachmentQueueStatus.PREPARING,
        AttachmentQueueStatus.PREPARING_IMAGE -> "Preparing image…"
        AttachmentQueueStatus.UPLOADING -> "Uploading…"
        AttachmentQueueStatus.RETRYING -> "Retrying…"
        AttachmentQueueStatus.READY,
        AttachmentQueueStatus.UPLOADED -> "Ready"
        AttachmentQueueStatus.FAILED -> error ?: "Could not prepare file"
        AttachmentQueueStatus.CANCELED -> "Canceled"
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(SparkRadius.chip))
            .background(bg)
            .border(0.85.dp, borderColor, RoundedCornerShape(SparkRadius.chip))
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("attachment_queue_chip_${attachment.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = when {
                    status == AttachmentQueueStatus.FAILED -> Icons.Filled.ErrorOutline
                    attachment.isImage -> Icons.Outlined.Image
                    else -> Icons.Outlined.Description
                },
                contentDescription = null,
                tint = when {
                    status == AttachmentQueueStatus.FAILED -> Color(0xFFEF7A6D)
                    status.isReadyForSend -> Color(0xFF22C55E)
                    else -> Color(0xFFA78BFA)
                },
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.width(126.dp)) {
                Text(
                    text = attachment.name,
                    style = SparkTypographyScale.caption.copy(fontWeight = FontWeight.Medium),
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusText,
                    style = SparkTypographyScale.caption.copy(fontSize = 10.5.sp),
                    color = if (status == AttachmentQueueStatus.FAILED) Color(0xFFEF7A6D) else secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (status == AttachmentQueueStatus.FAILED || status == AttachmentQueueStatus.CANCELED) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 32.dp, minHeight = 32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFA78BFA).copy(alpha = 0.16f))
                        .sparkPressScale(onClick = onRetry)
                        .testTag("attachment_retry_${attachment.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "Retry attachment",
                        tint = Color(0xFFA78BFA),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 32.dp, minHeight = 32.dp)
                    .clip(CircleShape)
                    .sparkPressScale(
                        onClick = {
                            if (status.isInProgress) {
                                onCancel()
                            } else {
                                onRemove()
                            }
                        }
                    )
                    .testTag("attachment_remove_${attachment.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (status.isInProgress) "Cancel preparation" else "Remove attachment",
                    tint = secondaryText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        if (status.isInProgress) {
            Spacer(modifier = Modifier.height(5.dp))
            if (hasDeterminateProgress && progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0.02f, 1f) },
                    modifier = Modifier
                        .width(178.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(SparkRadius.pill)),
                    color = Color(0xFFA78BFA),
                    trackColor = secondaryText.copy(alpha = 0.2f)
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .width(178.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(SparkRadius.pill)),
                    color = Color(0xFFA78BFA),
                    trackColor = secondaryText.copy(alpha = 0.2f)
                )
            }
        }
    }
}
