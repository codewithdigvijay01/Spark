package com.example.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.ResearchVisualCaptureKind
import com.example.data.engine.ResearchVisualEvidence
import com.example.data.gemini.WebSourceChip
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay

/**
 * Monotonic elapsed-time registry keyed by task/message ID.
 * Never resets on recomposition or stage transition, and freezes at exact completion time.
 */
object SparkResearchTimerRegistry {
    private data class TimerEntry(
        val startedAtMs: Long,
        var finishedAtMs: Long? = null
    )

    private val entries = ConcurrentHashMap<String, TimerEntry>()

    fun elapsedMs(
        taskKey: String,
        isRunning: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime()
    ): Long {
        val entry = entries.computeIfAbsent(taskKey) { TimerEntry(startedAtMs = nowMs) }
        return if (isRunning) {
            entry.finishedAtMs = null
            (nowMs - entry.startedAtMs).coerceAtLeast(0L)
        } else {
            val end = entry.finishedAtMs ?: nowMs.also { entry.finishedAtMs = it }
            (end - entry.startedAtMs).coerceAtLeast(0L)
        }
    }

    fun clearAll() {
        entries.clear()
    }
}

data class UnifiedResearchSurfaceModel(
    val headline: String,
    val subtitle: String,
    val queries: List<String>,
    val openedSources: List<WebSourceChip>,
    val unreachableCount: Int,
    val isRunning: Boolean,
    val isError: Boolean,
    val errorText: String?,
    val visualEvidence: List<ResearchVisualEvidence> = emptyList(),
    val visualCapabilityNotice: String? = null,
    val analyzedVisualCount: Int = 0
)

object SparkUnifiedResearchPresenter {
    fun buildModel(
        message: ChatMessage,
        isLiveGenerating: Boolean,
        elapsedMs: Long
    ): UnifiedResearchSurfaceModel {
        val queries = message.webSearchQueries.filter { it.isNotBlank() }.distinct()
        val openedSources = message.groundingSources.distinctBy { it.uri }
        val visualEvidence = message.visualEvidence.distinctBy {
            it.sha256.ifBlank { it.localFilePath.ifBlank { it.id } }
        }
        val analyzedVisualCount = visualEvidence.count {
            it.visualSummary.isNotBlank() || it.extractedFacts.isNotEmpty()
        }
        val unreachableCount = message.activityEvents.count { ev ->
            ev.status == ExecutionStatus.FAILED &&
                (ev.toolName.contains("browser", ignoreCase = true) ||
                    ev.toolName.contains("search", ignoreCase = true) ||
                    ev.toolName.contains("fetch", ignoreCase = true) ||
                    ev.operation.contains("open", ignoreCase = true))
        }
        val isError = !message.errorText.isNullOrBlank() && !isLiveGenerating
        val isRunning = isLiveGenerating || message.isStreaming

        val seconds = (elapsedMs / 1000L).coerceAtLeast(0L)
        val durationLabel = if (seconds < 60L) "${seconds}s" else "${seconds / 60L}m ${seconds % 60L}s"

        val headline = when {
            isError -> "Web research interrupted"
            isRunning && openedSources.isEmpty() -> "Searching the web…"
            isRunning -> "Reading ${openedSources.size} source${if (openedSources.size == 1) "" else "s"}…"
            openedSources.isNotEmpty() -> "Searched ${openedSources.size} source${if (openedSources.size == 1) "" else "s"}"
            queries.isNotEmpty() -> "Web search finished"
            else -> "Research activity"
        }

        val subtitle = buildString {
            append(durationLabel)
            if (queries.isNotEmpty()) {
                append(" · ${queries.size} quer${if (queries.size == 1) "y" else "ies"}")
            }
            if (visualEvidence.isNotEmpty()) {
                val hasRenderedShots = visualEvidence.any {
                    it.captureKind == ResearchVisualCaptureKind.CLOUD_BROWSER_SCREENSHOT ||
                        it.captureKind == ResearchVisualCaptureKind.ON_DEVICE_WEBVIEW_SCREENSHOT
                }
                val noun = if (hasRenderedShots) {
                    if (visualEvidence.size == 1) "screenshot" else "screenshots"
                } else {
                    if (visualEvidence.size == 1) "visual" else "visuals"
                }
                append(" · ${visualEvidence.size} $noun")
            }
            if (unreachableCount > 0) {
                append(" · $unreachableCount unreachable")
            }
        }

        return UnifiedResearchSurfaceModel(
            headline = headline,
            subtitle = subtitle,
            queries = queries,
            openedSources = openedSources,
            unreachableCount = unreachableCount,
            isRunning = isRunning,
            isError = isError,
            errorText = message.errorText,
            visualEvidence = visualEvidence,
            visualCapabilityNotice = message.visualCapabilityNotice,
            analyzedVisualCount = analyzedVisualCount
        )
    }
}

/**
 * Single authoritative, compact expandable Web Research Activity Surface.
 * Updates smoothly in-place with monotonic elapsed duration, real queries, real opened links,
 * real captured visual evidence thumbnails + inspector dialog, truthful capability notice,
 * real unreachable counts, and error + retry recovery.
 */
@Composable
fun SparkUnifiedResearchActivitySurface(
    message: ChatMessage,
    isLiveGenerating: Boolean,
    onOpenUrl: (String) -> Unit = {},
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    val taskKey = message.researchTaskId ?: message.id
    val running = isLiveGenerating || message.isStreaming

    var expanded by remember(taskKey) { mutableStateOf(false) }
    var inspectedVisual by remember(taskKey) { mutableStateOf<ResearchVisualEvidence?>(null) }
    var elapsedMs by remember(taskKey) {
        mutableLongStateOf(SparkResearchTimerRegistry.elapsedMs(taskKey, running))
    }

    LaunchedEffect(taskKey, running) {
        elapsedMs = SparkResearchTimerRegistry.elapsedMs(taskKey, running)
        while (running) {
            delay(500L)
            elapsedMs = SparkResearchTimerRegistry.elapsedMs(taskKey, true)
        }
    }

    val model = remember(message, isLiveGenerating, elapsedMs) {
        SparkUnifiedResearchPresenter.buildModel(
            message = message,
            isLiveGenerating = isLiveGenerating,
            elapsedMs = elapsedMs
        )
    }

    val cardBg = SparkDesignTokens2.elevated(isDark)
    val subtleBg = SparkDesignTokens2.subtle(isDark)
    val borderCol = if (model.isError) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    } else {
        SparkDesignTokens2.border(isDark)
    }
    val textPrimary = SparkDesignTokens2.textPrimary(isDark)
    val textSecondary = SparkDesignTokens2.textSecondary(isDark)
    val linkTint = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(0.85.dp, borderCol, RoundedCornerShape(14.dp))
            .testTag("unified_research_surface")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("unified_research_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(subtleBg),
                contentAlignment = Alignment.Center
            ) {
                when {
                    model.isError -> Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Research error",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                    model.isRunning -> CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = linkTint,
                        modifier = Modifier.size(14.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = "Web research",
                        tint = linkTint,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = model.headline,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = model.subtitle,
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse research details" else "Expand research details",
                tint = textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    .testTag("unified_research_details"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(thickness = 0.75.dp, color = borderCol)

                if (model.visualEvidence.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = buildString {
                                append("VISUAL EVIDENCE (${model.visualEvidence.size})")
                                if (model.analyzedVisualCount > 0) {
                                    append(" · ${model.analyzedVisualCount} ANALYZED")
                                }
                            },
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp,
                            color = textSecondary
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(
                                items = model.visualEvidence,
                                key = { idx, ev -> "${ev.id}_$idx" }
                            ) { idx, ev ->
                                ResearchVisualEvidenceCard(
                                    evidence = ev,
                                    subtleBg = subtleBg,
                                    borderCol = borderCol,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    linkTint = linkTint,
                                    onClick = { inspectedVisual = ev },
                                    modifier = Modifier.testTag("unified_research_visual_$idx")
                                )
                            }
                        }
                    }
                }

                if (!model.visualCapabilityNotice.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(subtleBg)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("unified_research_visual_notice"),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Visual capture status",
                            tint = textSecondary,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(14.dp)
                        )
                        Text(
                            text = model.visualCapabilityNotice,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = textSecondary,
                            lineHeight = 16.sp
                        )
                    }
                }

                if (model.queries.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "QUERIES",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp,
                            color = textSecondary
                        )
                        model.queries.forEach { query ->
                            Text(
                                text = "• $query",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = textPrimary
                            )
                        }
                    }
                }

                if (model.openedSources.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "OPENED SOURCES (${model.openedSources.size})",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp,
                            color = textSecondary
                        )
                        model.openedSources.take(8).forEachIndexed { idx, source ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenUrl(source.uri) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("unified_research_source_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = source.title.ifBlank { source.domain.ifBlank { source.uri } },
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    color = linkTint,
                                    textDecoration = TextDecoration.Underline,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Outlined.OpenInNew,
                                    contentDescription = "Open source",
                                    tint = textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                if (model.isError && !model.errorText.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(subtleBg)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = model.errorText,
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (onRetry != null) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onRetry)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("unified_research_retry_btn"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Retry research",
                                    tint = linkTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Retry search",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = linkTint
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val activeVisual = inspectedVisual
    if (activeVisual != null) {
        ResearchVisualInspectorDialog(
            evidence = activeVisual,
            onDismiss = { inspectedVisual = null },
            onOpenSource = {
                inspectedVisual = null
                onOpenUrl(activeVisual.sourceUrl)
            }
        )
    }
}

@Composable
private fun ResearchVisualEvidenceCard(
    evidence: ResearchVisualEvidence,
    subtleBg: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    linkTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fileModel = remember(evidence.localFilePath) {
        val f = File(evidence.localFilePath)
        if (f.exists() && f.length() > 0L) f else null
    }
    Column(
        modifier = modifier
            .width(176.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(subtleBg)
            .border(0.75.dp, borderCol, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (fileModel != null) {
                AsyncImage(
                    model = fileModel,
                    contentDescription = evidence.altText.ifBlank { "${evidence.captureKind.badgeLabel} from ${evidence.domain}" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = "Visual evidence placeholder",
                    tint = textSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = evidence.captureKind.badgeLabel,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                color = linkTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = evidence.domain,
                fontFamily = InterFont,
                fontSize = 10.sp,
                color = textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        val caption = evidence.visualSummary.ifBlank { evidence.altText.ifBlank { evidence.pageTitle } }
        Text(
            text = caption,
            fontFamily = InterFont,
            fontSize = 11.5.sp,
            color = textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun ResearchVisualInspectorDialog(
    evidence: ResearchVisualEvidence,
    onDismiss: () -> Unit,
    onOpenSource: () -> Unit
) {
    val fileModel = remember(evidence.localFilePath) {
        val f = File(evidence.localFilePath)
        if (f.exists() && f.length() > 0L) f else null
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("unified_research_visual_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = evidence.captureKind.badgeLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = evidence.pageTitle.ifBlank { evidence.domain },
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("unified_research_visual_dialog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close visual inspector"
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (fileModel != null) {
                        AsyncImage(
                            model = fileModel,
                            contentDescription = evidence.altText.ifBlank { evidence.pageTitle },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "Visual preview unavailable",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                if (evidence.visualSummary.isNotBlank()) {
                    Text(
                        text = evidence.visualSummary,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 18.sp
                    )
                }

                if (evidence.extractedFacts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "VISIBLE FINDINGS",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        evidence.extractedFacts.forEach { fact ->
                            Text(
                                text = "• $fact",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onOpenSource,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("unified_research_visual_open_source")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open source",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
