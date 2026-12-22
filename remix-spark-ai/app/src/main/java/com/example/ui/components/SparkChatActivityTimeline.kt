package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.gemini.WebSourceChip
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.delay
import kotlin.math.max

enum class ActivityUiStyle {
    INLINE,
    SHEET
}

object SparkActivityUiConfig {
    @Volatile
    var ACTIVITY_STYLE: ActivityUiStyle = ActivityUiStyle.INLINE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkChatActivityTimeline(
    message: ChatMessage,
    isDark: Boolean,
    reduceMotion: Boolean,
    onOpenUrl: (String) -> Unit = {},
    onRetrySearch: (() -> Unit)? = null,
    style: ActivityUiStyle = SparkActivityUiConfig.ACTIVITY_STYLE,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = remember(isDark) { SparkChatColorTokens.resolve(isDark) }
    var nowMs by remember(message.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(message.id, message.isStreaming) {
        while (message.isStreaming) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val elapsedMs = SparkActivityPresentationBuilder.duration(message, nowMs)
    val presentation = remember(
        message.id,
        message.persistedActivitySummary,
        message.isStreaming,
        message.isSearchingWeb,
        message.usedWebSearch,
        message.status,
        message.errorText,
        message.text.isNotBlank(),
        message.webSearchQueries,
        message.groundingSources,
        message.activityEvents,
        if (elapsedMs < 0) -1L else elapsedMs / 1000L
    ) {
        SparkActivityPresentationBuilder.build(message = message, elapsedMs = elapsedMs)
    }

    var isVisibleOnScreen by remember { mutableStateOf(true) }
    var showPlanSheet by rememberSaveable(message.id) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                isVisibleOnScreen = coords.isAttached && coords.size.height > 0
            }
            .testTag("spark_chat_activity_surface")
    ) {
        when (style) {
            ActivityUiStyle.INLINE -> {
                SparkInlineActivityView(
                    presentation = presentation,
                    palette = palette,
                    isExpanded = showPlanSheet,
                    isVisibleOnScreen = isVisibleOnScreen,
                    reduceMotion = reduceMotion,
                    onToggleExpanded = {
                        SparkHaptics.tick(context)
                        showPlanSheet = true
                    },
                    onOpenUrl = onOpenUrl,
                    onRetrySearch = onRetrySearch
                )
            }

            ActivityUiStyle.SHEET -> {
                SparkSheetPillActivityView(
                    presentation = presentation,
                    palette = palette,
                    isVisibleOnScreen = isVisibleOnScreen,
                    reduceMotion = reduceMotion,
                    onOpenSheet = {
                        SparkHaptics.tick(context)
                        showPlanSheet = true
                    },
                    onRetrySearch = onRetrySearch
                )
            }
        }
    }

    if (showPlanSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPlanSheet = false },
            sheetState = sheetState,
            containerColor = palette.bgApp,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.testTag("spark_activity_plan_sheet"),
            sheetMaxWidth = androidx.compose.ui.unit.Dp.Unspecified
        ) {
            SparkActivityPlanSheetContent(
                presentation = presentation,
                palette = palette,
                onOpenUrl = onOpenUrl,
                onDismiss = { showPlanSheet = false }
            )
        }
    }
}

@Composable
private fun SparkInlineActivityView(
    presentation: SparkActivityPresentation,
    palette: SparkChatColorTokens,
    isExpanded: Boolean,
    isVisibleOnScreen: Boolean,
    reduceMotion: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onRetrySearch: (() -> Unit)?
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.ICON_MORPH_MS, reduceMotion),
        label = "activity_chevron_rot"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Single compact inline status row (no card chrome while collapsed)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    role = Role.Button,
                    onClick = onToggleExpanded
                )
                .padding(vertical = 4.dp)
                .semantics {
                    contentDescription = if (presentation.isRunning) {
                        "${presentation.liveActionLabel}, ${presentation.elapsedSeconds} seconds"
                    } else {
                        presentation.collapsedSummaryLabel
                    }
                }
                .testTag("spark_activity_inline_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (presentation.isSearchFailedOffline) {
                Icon(
                    imageVector = Icons.Outlined.WifiOff,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
            } else if (presentation.isRunning) {
                SparkSubtleBreathingGlyph(
                    color = palette.textSecondary,
                    animate = isVisibleOnScreen && !reduceMotion
                )
            }

            AnimatedContent(
                targetState = if (presentation.isRunning) {
                    presentation.liveActionLabel
                } else {
                    presentation.collapsedSummaryLabel
                },
                transitionSpec = {
                    fadeIn(SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion)) togetherWith
                        fadeOut(SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion))
                },
                label = "activity_status_label",
                modifier = Modifier.weight(1f, fill = false)
            ) { label ->
                Text(
                    text = label,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("spark_activity_status_text")
                )
            }

            if (presentation.isRunning && presentation.durationKnown) {
                Text(
                    text = "${presentation.elapsedSeconds}s",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    color = palette.textMuted,
                    modifier = Modifier.testTag("spark_activity_elapsed_text")
                )
            }

            Icon(
                imageVector = if (presentation.isRunning || isExpanded) {
                    Icons.Outlined.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight
                },
                contentDescription = if (isExpanded) "Collapse activity" else "Expand activity",
                tint = palette.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        if (presentation.isRunning || isExpanded) {
                            rotationZ = chevronRotation
                        }
                    }
            )
        }

        // Inline Retry action if search failed / offline
        if (presentation.isSearchFailedOffline && onRetrySearch != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceTint)
                    .clickable(role = Role.Button, onClick = onRetrySearch)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("spark_activity_retry_search_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Retry web search",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Retry",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = palette.textPrimary
                )
            }
        }

        // Keep a short query and a few actual source domains beside the live status.
        val showInterleavedStrip = (presentation.isRunning && (presentation.narrationLine != null || presentation.sources.isNotEmpty())) ||
            (!presentation.isRunning && isExpanded && presentation.sources.isNotEmpty())
        if (showInterleavedStrip) {
            if (!presentation.narrationLine.isNullOrBlank()) {
                Text(
                    text = presentation.narrationLine,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = palette.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("spark_activity_narration_text")
                )
            }
            if (presentation.sources.isNotEmpty()) {
                SparkActivitySourceChipsRow(
                    sources = presentation.sources.distinctBy { it.domain }.take(5),
                    palette = palette,
                    reduceMotion = reduceMotion,
                    onOpenUrl = onOpenUrl
                )
            }
        }

    }
}

@Composable
private fun SparkSheetPillActivityView(
    presentation: SparkActivityPresentation,
    palette: SparkChatColorTokens,
    isVisibleOnScreen: Boolean,
    reduceMotion: Boolean,
    onOpenSheet: () -> Unit,
    onRetrySearch: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(palette.surfaceTint)
            .clickable(role = Role.Button, onClick = onOpenSheet)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag("spark_activity_sheet_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (presentation.isRunning) {
            SparkSubtleBreathingGlyph(
                color = palette.textSecondary,
                animate = isVisibleOnScreen && !reduceMotion
            )
        }
        val pillText = if (presentation.isRunning) {
            presentation.liveActionLabel
        } else {
            presentation.collapsedSummaryLabel
        }
        Text(
            text = pillText,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = "View research plan",
            tint = palette.textMuted,
            modifier = Modifier.size(15.dp)
        )
        if (presentation.isSearchFailedOffline && onRetrySearch != null) {
            Text(
                text = "Retry",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = palette.accent,
                modifier = Modifier
                    .clickable(onClick = onRetrySearch)
                    .padding(start = 4.dp)
            )
        }
    }
}

/**
 * Horizontally scrollable source chips with true `BlendMode.DstIn` alpha edge mask,
 * Short fade-in as sources arrive, favicon with domain-initial fallback, and ellipsis.
 */
@Composable
fun SparkActivitySourceChipsRow(
    sources: List<WebSourceChip>,
    palette: SparkChatColorTokens,
    reduceMotion: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalAlphaEdgeFade(rightEdge = 24.dp)
            .horizontalScroll(rememberScrollState())
            .testTag("spark_activity_source_chips_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sources.forEachIndexed { idx, src ->
            var appeared by remember(src.uri) { mutableStateOf(reduceMotion) }
            LaunchedEffect(src.uri, reduceMotion) {
                if (!reduceMotion && !appeared) {
                    
                    appeared = true
                }
            }
            val popAlpha by animateFloatAsState(
                targetValue = if (appeared) 1f else 0f,
                animationSpec = SparkChatMotion.microSpec(SparkChatMotion.STREAM_CHUNK_FADE_MS, reduceMotion),
                label = "src_chip_alpha_$idx"
            )
            val popScale by animateFloatAsState(
                targetValue = if (appeared) 1f else 0.94f,
                animationSpec = SparkChatMotion.microSpec(SparkChatMotion.STREAM_CHUNK_FADE_MS, reduceMotion),
                label = "src_chip_scale_$idx"
            )
            val domain = remember(src.domain, src.uri) {
                val raw = src.domain.ifBlank {
                    src.uri.substringAfter("://").substringBefore("/").removePrefix("www.")
                }
                SparkSourceFilter.middleEllipsizeDomain(raw, maxChars = 18)
            }
            val initialChar = domain.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "W"
            val faviconUrl = remember(src.domain, src.uri) {
                val host = src.domain.ifBlank {
                    src.uri.substringAfter("://").substringBefore("/")
                }
                if (host.isNotBlank()) "https://www.google.com/s2/favicons?domain=$host&sz=64" else null
            }

            Row(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = popAlpha
                        scaleX = popScale
                        scaleY = popScale
                    }
                    .heightIn(min = 44.dp)
                    .widthIn(max = 152.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceTint)
                    .border(0.75.dp, palette.hairline, RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button) {
                        SparkHaptics.tick(context)
                        if (src.uri.isNotBlank()) onOpenUrl(src.uri)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(palette.surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (faviconUrl != null) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(faviconUrl)
                                .crossfade(false)
                                .build(),
                            contentDescription = null,
                            loading = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(palette.surfaceTintActive)
                                )
                            },
                            error = {
                                Text(
                                    text = initialChar,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 9.sp,
                                    color = palette.textSecondary
                                )
                            },
                            modifier = Modifier.size(14.dp).clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = initialChar,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 9.sp,
                            color = palette.textSecondary
                        )
                    }
                }
                Text(
                    text = domain.ifBlank { src.title },
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
    }
}

/**
 * 14 dp subtle animated breathing ring/dot glyph (NOT a Spark logo).
 * Pauses automatically when off-screen or when Reduce Motion is enabled.
 */
@Composable
private fun SparkSubtleBreathingGlyph(
    color: Color,
    animate: Boolean
) {
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "activity_breath_glyph")
        val v by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "activity_breath_phase"
        )
        v
    } else {
        0.5f
    }

    Canvas(
        modifier = Modifier
            .size(14.dp)
            .testTag("spark_activity_breathing_glyph")
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerR = (size.minDimension / 2f) * (0.72f + 0.16f * phase)
        val innerR = (size.minDimension / 2f) * (0.28f + 0.08f * (1f - phase))
        drawCircle(
            color = color.copy(alpha = 0.25f + 0.28f * phase),
            radius = outerR,
            center = center,
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
        )
        drawCircle(
            color = color.copy(alpha = 0.72f + 0.22f * (1f - phase)),
            radius = innerR,
            center = center
        )
    }
}
