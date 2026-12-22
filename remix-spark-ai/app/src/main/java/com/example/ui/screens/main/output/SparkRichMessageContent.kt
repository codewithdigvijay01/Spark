package com.example.ui.screens.main.output

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.chat.output.CleanedSparkSource
import com.example.data.chat.output.SparkArtifactLibrary
import com.example.data.chat.output.SparkAskPayload
import com.example.data.chat.output.SparkBlockParser
import com.example.data.chat.output.SparkBlockRecovery
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkComparePayload
import com.example.data.chat.output.SparkContentSegment
import com.example.data.chat.output.SparkFileTreePayload
import com.example.data.chat.output.SparkForkPayload
import com.example.data.chat.output.SparkImagesPayload
import com.example.data.chat.output.SparkLinksPayload
import com.example.data.chat.output.SparkSuggestPayload
import com.example.data.chat.output.SparkUiPreviewPayload
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.SparkCitations
import com.example.ui.screens.main.SparkMarkdownRevealState
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs

/**
 * Unified Chat Output Update v1 + v1.1 Renderer (`chat_output_v1` + `blocks_v11`).
 *
 * - Renders mixed plain Markdown + all rich `<spark-block>` types (Ask, Fork, Images, Chart,
 *   Compare, FileTree, Live UI Preview, Links, Suggest), streaming skeletons, self-healing
 *   deterministic fallbacks, and Sources v2 strips.
 * - SH5 / E8: Never renders raw red error cards to end users in release builds (`blocks_v11`).
 *   In debug / Playground mode, shows clean 2-row layout (single-line ellipsized title + buttons below).
 */
@Composable
fun SparkRichMessageContent(
    rawText: String,
    isStreaming: Boolean,
    enhancedAnimation: Boolean,
    isLightTheme: Boolean,
    textColor: Color,
    selectionClearNonce: Int,
    sources: List<CleanedSparkSource> = emptyList(),
    applyInternalTextPadding: Boolean = false,
    isLastMessage: Boolean = false,
    isUserTyping: Boolean = false,
    lastUserPrompt: String = "",
    allowAutoOpenUi: Boolean = true,
    forceShowDebugErrors: Boolean = false,
    onAskSelection: ((String) -> Unit)? = null,
    onSendStructuredReply: ((visible: String, wire: String) -> Unit)? = null,
    onOpenUrl: (String) -> Unit = {},
    onOpenSourcesSheet: ((highlightIndex: Int?) -> Unit)? = null,
    onFocusComposerWithPrompt: ((String) -> Unit)? = null,
    onRetryMessage: (() -> Unit)? = null,
    onHasRecoverableBlockError: (() -> Unit)? = null,
    onToast: (String) -> Unit = {},
    messageId: String = "",
    revealState: SparkMarkdownRevealState? = null,
    allowCodeToggleInUiPreview: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val chatOutputV1 = uiPrefs.chatOutputV1Enabled
    val blocksV11 = uiPrefs.blocksV11Enabled
    val textPadModifier = if (applyInternalTextPadding) Modifier.padding(horizontal = 16.dp) else Modifier
    val richPadModifier = if (applyInternalTextPadding) Modifier.padding(horizontal = 8.dp) else Modifier

    if (!chatOutputV1 || !SparkBlockParser.containsSparkBlock(rawText)) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SparkCitations(sources, onOpenSourcesSheet) {
                MarkdownTextContent(
                    markdown = rawText,
                    isStreaming = isStreaming,
                    enhancedAnimation = enhancedAnimation,
                    isLightTheme = isLightTheme,
                    textColor = textColor,
                    onAskSelection = onAskSelection,
                    selectionClearNonce = selectionClearNonce,
                    onToast = onToast,
                    messageId = messageId,
                    revealState = revealState,
                    modifier = textPadModifier.fillMaxWidth()
                )
            }
            if (chatOutputV1 && !isStreaming && sources.isNotEmpty() && onOpenSourcesSheet != null) {
                SparkAnswerSourcesStrip(
                    sources = sources,
                    onOpenSourcesSheet = onOpenSourcesSheet,
                    onOpenUrl = onOpenUrl,
                    modifier = textPadModifier
                )
            }
        }
        return
    }

    val segments = remember(rawText, isStreaming, blocksV11, lastUserPrompt, allowCodeToggleInUiPreview) {
        val parsed = SparkBlockParser.parse(rawText, isStreaming = isStreaming)
        if (blocksV11) {
            SparkBlockRecovery.recoverSegments(
                rawMessageText = rawText,
                segments = parsed,
                lastUserPrompt = lastUserPrompt,
                isStreaming = isStreaming,
                allowCodeFallback = allowCodeToggleInUiPreview
            )
        } else {
            parsed
        }
    }

    val hasAnyMalformed = remember(segments) {
        segments.any { it is SparkContentSegment.MalformedBlock }
    }
    LaunchedEffect(hasAnyMalformed) {
        if (hasAnyMalformed) onHasRecoverableBlockError?.invoke()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        segments.forEachIndexed { idx, segment ->
            when (segment) {
                is SparkContentSegment.Markdown -> {
                    if (segment.text.isNotBlank()) {
                        SparkCitations(sources, onOpenSourcesSheet) {
                            MarkdownTextContent(
                                markdown = segment.text,
                                isStreaming = isStreaming && idx == segments.lastIndex,
                                enhancedAnimation = enhancedAnimation,
                                isLightTheme = isLightTheme,
                                textColor = textColor,
                                onAskSelection = onAskSelection,
                                selectionClearNonce = selectionClearNonce,
                                onToast = onToast,
                                messageId = if (messageId.isNotBlank()) "${messageId}_seg_$idx" else "",
                                revealState = revealState,
                                modifier = textPadModifier.fillMaxWidth()
                            )
                        }
                    }
                }

                is SparkContentSegment.StreamingSkeleton -> {
                    val label = (segment.title ?: segment.type.loadingLabel).trim()
                    if (label.isNotEmpty()) {
                        SparkBlockStreamingSkeletonCard(
                            label = label,
                            modifier = richPadModifier
                        )
                    }
                }

                is SparkContentSegment.MalformedBlock -> {
                    // SH5 / E8: Never show red error card in production when blocks_v11 is active
                    val showDebugCard = !blocksV11 || BuildConfig.DEBUG || forceShowDebugErrors
                    if (showDebugCard) {
                        SparkMalformedBlockFallbackCard(
                            block = segment,
                            onRetry = onRetryMessage,
                            modifier = richPadModifier
                        )
                    }
                }

                is SparkContentSegment.RenderedBlock -> {
                    when (val p = segment.payload) {
                        is SparkAskPayload -> {
                            SparkAskBlock(
                                payload = p,
                                onSendStructuredReply = { vis, wire -> onSendStructuredReply?.invoke(vis, wire) },
                                modifier = richPadModifier
                            )
                        }

                        is SparkForkPayload -> {
                            SparkForkBlock(
                                payload = p,
                                onSendStructuredReply = { vis, wire -> onSendStructuredReply?.invoke(vis, wire) },
                                onFocusComposerWithPrompt = onFocusComposerWithPrompt,
                                modifier = richPadModifier
                            )
                        }

                        is SparkImagesPayload -> {
                            SparkImagesBlock(
                                payload = p,
                                onOpenUrl = onOpenUrl,
                                onAskPrompt = { q -> onSendStructuredReply?.invoke(q, q) },
                                onToast = onToast,
                                contextSources = sources,
                                modifier = richPadModifier
                            )
                        }

                        is SparkChartPayload -> {
                            LaunchedEffect(p.title, p.labels.size) {
                                SparkArtifactLibrary.upsertChartArtifact(context, p)
                            }
                            SparkChartBlock(
                                payload = p,
                                onToast = onToast,
                                onSendStructuredReply = onSendStructuredReply,
                                messageId = messageId,
                                blockIndex = idx,
                                modifier = richPadModifier
                            )
                        }

                        is SparkComparePayload -> {
                            SparkCompareBlock(
                                payload = p,
                                onToast = onToast,
                                modifier = richPadModifier
                            )
                        }

                        is SparkFileTreePayload -> {
                            LaunchedEffect(p.title, p.phases.size) {
                                SparkArtifactLibrary.upsertFileTreeArtifact(context, p)
                            }
                            SparkFileTreeBlock(
                                payload = p,
                                onToast = onToast,
                                modifier = richPadModifier
                            )
                        }

                        is SparkUiPreviewPayload -> {
                            SparkLiveUiPreviewBlock(
                                payload = p,
                                onToast = onToast,
                                onSendStructuredReply = onSendStructuredReply,
                                isStreaming = isStreaming,
                                isUserTyping = isUserTyping,
                                allowAutoOpen = allowAutoOpenUi,
                                messageId = messageId,
                                blockIndex = idx,
                                allowCodeToggle = allowCodeToggleInUiPreview,
                                modifier = richPadModifier
                            )
                        }

                        is SparkLinksPayload -> {
                            SparkLinksBlockCard(
                                payload = p,
                                allowedSources = sources,
                                onOpenUrl = onOpenUrl,
                                modifier = richPadModifier
                            )
                        }

                        is SparkSuggestPayload -> {
                            // §7 N4: Follow-up chips show ONLY on the last message while user isn't typing
                            if (blocksV11 && isLastMessage && !isUserTyping && !isStreaming && p.items.isNotEmpty()) {
                                SparkSuggestChipsRow(
                                    items = p.items,
                                    onTapSuggestion = { text ->
                                        onSendStructuredReply?.invoke(text, text)
                                    },
                                    modifier = textPadModifier
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!isStreaming && sources.isNotEmpty() && onOpenSourcesSheet != null) {
            SparkAnswerSourcesStrip(
                sources = sources,
                onOpenSourcesSheet = onOpenSourcesSheet,
                onOpenUrl = onOpenUrl,
                modifier = textPadModifier
            )
        }
    }
}

/**
 * §7 N4 — Tappable follow-up suggestion chips (2–4 concise pills on the latest reply).
 * Tapping sends the suggestion as a normal user message; hides as soon as user starts typing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SparkSuggestChipsRow(
    items: List<String>,
    onTapSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val chipBg = if (tokens.isDark) Color(0xFF151720) else Color(0xFFF3F5FA)
    val chipBorder = if (tokens.isDark) Color(0xFF282C3A) else Color(0xFFE2E6F0)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F8) else Color(0xFF14161D)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(items) { visible = true }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "suggest_alpha"
    )
    val translateY by animateFloatAsState(
        targetValue = if (visible) 0f else 10f,
        animationSpec = tween(durationMillis = 180),
        label = "suggest_ty"
    )

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                this.translationY = translateY
            }
            .testTag("spark_suggest_chips_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.take(4).forEachIndexed { idx, suggestion ->
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chipBg)
                    .border(0.8.dp, chipBorder, RoundedCornerShape(999.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onTapSuggestion(suggestion)
                    }
                    .padding(horizontal = 13.dp, vertical = 8.dp)
                    .testTag("spark_suggest_chip_$idx"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = accentBlue,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = suggestion,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SparkBlockStreamingSkeletonCard(
    label: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val bg = if (tokens.isDark) Color(0xFF141418) else Color(0xFFF5F6F9)
    val shimmerBar = if (tokens.isDark) Color(0xFF22222A) else Color(0xFFE7E9EF)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("spark_block_streaming_skeleton"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = secondaryText
        )
        Box(modifier = Modifier.fillMaxWidth(0.75f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(shimmerBar))
        Box(modifier = Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp)).background(shimmerBar))
    }
}

/**
 * E8 Fix — Single-line ellipsized title on row 1, action buttons in a dedicated row below
 * (shown only in debug builds or Block Playground when `blocks_v11` is active).
 */
@Composable
private fun SparkMalformedBlockFallbackCard(
    block: SparkContentSegment.MalformedBlock,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    var showRaw by remember(block) { mutableStateOf(false) }

    val bg = if (tokens.isDark) Color(0xFF161314) else Color(0xFFFFF8F6)
    val borderColor = if (tokens.isDark) Color(0xFF3A2525) else Color(0xFFF5D0C5)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val warnTint = Color(0xFFF59E0B)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("spark_malformed_block_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Single-line ellipsized title + concise reason (never squeezed by buttons)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = warnTint, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Couldn't render ${block.rawType} block",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = block.reason,
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Row 2: Dedicated action button bar below
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                    .clickable { showRaw = !showRaw }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.Code, contentDescription = "View raw", tint = primaryText, modifier = Modifier.size(14.dp))
                Text(if (showRaw) "Hide raw" else "Raw", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = primaryText)
            }
            if (onRetry != null) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(warnTint.copy(alpha = 0.16f))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Try again", tint = warnTint, modifier = Modifier.size(14.dp))
                    Text("Try again", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = warnTint)
                }
            }
        }

        AnimatedVisibility(visible = showRaw) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (tokens.isDark) Color(0xFF0C0C0E) else Color.White)
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(
                    text = block.rawPayload.take(2500),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    color = secondaryText
                )
            }
        }
    }
}
