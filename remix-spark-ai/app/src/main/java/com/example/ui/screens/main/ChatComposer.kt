package com.example.ui.screens.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.data.smartinput.SmartInputEngine
import com.example.data.workspace.AttachmentQueueEntry
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkComposerMetrics
import com.example.ui.components.SparkComposerState
import com.example.ui.components.SparkComposerStateController
import com.example.ui.components.SparkHomeEmptyStatePolicy
import com.example.ui.components.SparkPlusButton
import com.example.ui.components.rememberSparkComposerStateController
import com.example.ui.theme.InterFont
import com.example.ui.theme.NotoSansDevanagariFont
import com.example.ui.theme.SparkTokens
import kotlin.math.sin

internal enum class ComposerSizeState {
    MINI,
    COMPACT,
    EXPANDED,
    FULL
}

@Composable
internal fun ChatMinimalIosQueryBox(
    tokens: SparkTokens,
    reduceMotion: Boolean,
    composerController: SparkComposerStateController = rememberSparkComposerStateController(),
    onCollapseComposer: () -> Unit = {},
    textFieldValue: TextFieldValue,
    onTextFieldValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    isInputFocused: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    selectedTool: SelectedTool?,
    selectedModel: SparkAiModel = SparkAiModel.SPARK_PRO,
    reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
    isWebSearchEnabled: Boolean,
    isSparkProModeTagActive: Boolean = false,
    onClearSparkProModeTag: () -> Unit = {},
    onToggleThinkHarder: () -> Unit = {},
    attachments: List<HomeAttachment>,
    isGenerating: Boolean,
    isListening: Boolean,
    voiceAmplitude: State<Float>,
    isEditingMessage: Boolean,
    onCancelEditing: () -> Unit,
    onPlusClick: () -> Unit,
    onToggleWebSearch: () -> Unit,
    onClearTool: () -> Unit,
    onUpdateTool: (SelectedTool) -> Unit = {},
    onRemoveAttachment: (String) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onVoiceModeClick: () -> Unit = {},
    onModelChipClick: (IntRect) -> Unit = {},
    smartInputToolsEnabled: Boolean = true,
    onReadLinkClick: (String) -> Unit = {},
    isAttachPopupOpen: Boolean = false,
    hasActiveInlineCodingTask: Boolean = false,
    attachmentQueueEntries: Map<String, AttachmentQueueEntry> = emptyMap(),
    onCancelAttachment: (String) -> Unit = {},
    onRetryAttachment: (HomeAttachment) -> Unit = {},
    onTextBoundsChanged: (Rect) -> Unit = {},
    onTextBaselineChanged: (Float) -> Unit = {},
    onHeightChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val inputText = textFieldValue.text
    val hasNewline = remember(inputText) { inputText.contains('\n') }
    val canSend = (inputText.isNotBlank() || attachments.isNotEmpty()) && (!isGenerating || hasActiveInlineCodingTask)
    val detectedUrl = remember(inputText, smartInputToolsEnabled) {
        if (smartInputToolsEnabled &&
            (inputText.contains("http://", ignoreCase = true) ||
                inputText.contains("https://", ignoreCase = true) ||
                inputText.contains("www.", ignoreCase = true))
        ) {
            SmartInputEngine.extractFirstUrl(inputText)
        } else {
            null
        }
    }
    val hasTopChips = isEditingMessage || selectedTool != null || attachments.isNotEmpty() || detectedUrl != null

    var lineCount by remember { mutableIntStateOf(1) }
    var showFullScreenEditor by rememberSaveable { mutableStateOf(false) }
    var previewImageAttachment by remember { mutableStateOf<HomeAttachment?>(null) }
    var inspectFileAttachment by remember { mutableStateOf<HomeAttachment?>(null) }
    var lastSendTapMs by remember { mutableLongStateOf(0L) }

    val safeSend: () -> Unit = {
        val now = System.currentTimeMillis()
        if (canSend && now - lastSendTapMs >= 350L) {
            lastSendTapMs = now
            onSendClick()
        }
    }

    // Content-driven COMPACT <-> EXPANDED updates (configurable FIRST_INPUT vs FOCUS trigger)
    LaunchedEffect(composerController, lineCount, hasNewline, inputText.isNotEmpty(), hasTopChips) {
        composerController.onContentMetricsChanged(
            lineCount = lineCount,
            hasNewline = hasNewline,
            hasAttachmentsOrTool = hasTopChips,
            hasTypedText = inputText.isNotEmpty()
        )
    }

    // Auto-activate EXPANDED when attachments or a tool are staged from Plus while idle
    LaunchedEffect(hasTopChips) {
        if (hasTopChips && composerController.isMiniIdle) {
            composerController.activateFromMini(
                hasMultilineOrAttachments = true,
                hasTypedText = inputText.isNotEmpty()
            )
        }
    }

    val maxComposerHeightDp = SparkComposerMetrics.MAX_COMPOSER_HEIGHT

    // Long / heavy prompt detection for optional fullscreen editor affordance
    val isLongPrompt = remember(inputText, lineCount) {
        inputText.length >= 100 || lineCount >= 3 || inputText.count { it == '\n' } >= 2
    }

    val composerState = composerController.state
    val isMiniState = composerState == SparkComposerState.MINI ||
        composerState == SparkComposerState.COLLAPSING
    val isExpandedCard = composerState == SparkComposerState.EXPANDED
    val isInteractiveEditing = composerController.isInteractiveEditing

    val targetCornerRadius by animateDpAsState(
        targetValue = when (composerState) {
            SparkComposerState.MINI,
            SparkComposerState.COLLAPSING ->
                SparkComposerMetrics.MINI_CORNER_RADIUS
            SparkComposerState.COMPACT ->
                SparkComposerMetrics.COMPACT_CORNER_RADIUS
            SparkComposerState.EXPANDED ->
                SparkComposerMetrics.EXPANDED_CORNER_RADIUS
        },
        animationSpec = SparkChatMotion.entranceSpec(
            SparkChatMotion.COMPOSER_MORPH_MS,
            reduceMotion
        ),
        label = "composer_corner_radius"
    )
    val composerShape = RoundedCornerShape(targetCornerRadius)

    val chatColorTokens = remember(tokens.isDark) {
        SparkChatColorTokens.resolve(tokens.isDark)
    }
    val primaryTextColor = chatColorTokens.textPrimary

    val hasDevanagari = remember(inputText) {
        inputText.any { it in '\u0900'..'\u097F' }
    }
    val inlineScrollState = rememberScrollState()

    if (showFullScreenEditor) {
        FullScreenPromptEditorDialog(
            tokens = tokens,
            textFieldValue = textFieldValue,
            onTextFieldValueChange = onTextFieldValueChange,
            canSend = canSend,
            onDismiss = { showFullScreenEditor = false },
            onSend = {
                showFullScreenEditor = false
                safeSend()
            }
        )
    }

    previewImageAttachment?.let { image ->
        ComposerImagePreview(image, onDismiss = { previewImageAttachment = null })
    }
    inspectFileAttachment?.let { file ->
        ComposerFileInfo(file, chatColorTokens, onDismiss = { inspectFileAttachment = null })
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                onHeightChanged(size.height)
            }
            .testTag("chat_input_glass_bar"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ComposerActiveMode(chatColorTokens)
        ComposerOfflineChart(inputText, chatColorTokens)

        // Keep one text field mounted across layout changes to preserve focus and selection.
        val composerMinHeight = when (composerState) {
            SparkComposerState.MINI,
            SparkComposerState.COLLAPSING ->
                SparkComposerMetrics.MINI_MIN_HEIGHT
            SparkComposerState.COMPACT ->
                SparkComposerMetrics.COMPACT_MIN_HEIGHT
            SparkComposerState.EXPANDED ->
                SparkComposerMetrics.EXPANDED_MIN_HEIGHT
        }
        val activeControlSize = if (isMiniState) {
            SparkComposerMetrics.MINI_CONTROL_SIZE
        } else {
            SparkComposerMetrics.ACTIVE_CONTROL_SIZE
        }
        com.example.ui.components.BottomInputDock.Frame(shape = composerShape,
            focused = isInputFocused || isInteractiveEditing) {
        Column(
            modifier = com.example.ui.components.BottomInputDock.bounds(Modifier, composerMinHeight, maxComposerHeightDp)
                .animateContentSize(
                    animationSpec = SparkChatMotion.entranceSpec(
                        SparkChatMotion.COMPOSER_MORPH_MS,
                        reduceMotion
                    )
                )
                .padding(
                    start = when {
                        isExpandedCard -> 12.dp
                        isMiniState -> 6.dp
                        else -> 9.dp
                    },
                    end = if (isMiniState) 6.dp else 9.dp,
                    top = when {
                        isExpandedCard -> 10.dp
                        isMiniState -> 4.dp
                        else -> 8.dp
                    },
                    bottom = when {
                        isExpandedCard -> 8.dp
                        isMiniState -> 4.dp
                        else -> 8.dp
                    }
                )
                .testTag(if (isMiniState) "chat_minimized_composer_pill" else "chat_adaptive_composer_card"),
            verticalArrangement = Arrangement.spacedBy(if (isExpandedCard) 7.dp else 0.dp)
        ) {
            ComposerModeTag(
                chatColorTokens = chatColorTokens,
                isWebSearchEnabled = isWebSearchEnabled,
                isSparkProModeTagActive = isSparkProModeTagActive,
                reduceMotion = reduceMotion,
                onToggleWebSearch = onToggleWebSearch,
                onClearSparkProModeTag = onClearSparkProModeTag
            )

            AnimatedVisibility(visible = hasTopChips && !isMiniState) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isEditingMessage) ComposerEditingBanner(chatColorTokens, onCancelEditing)
                    if (detectedUrl != null) ComposerLinkChip(chatColorTokens) { onReadLinkClick(detectedUrl) }

                    if (selectedTool != null || attachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            selectedTool?.let { tool ->
                                ComposerToolChips(tool, chatColorTokens, onClearTool, onUpdateTool)
                            }
                            attachments.forEach { item ->
                                key(item.id) {
                                    ComposerAttachmentChip(
                                        item = item,
                                        queueEntry = attachmentQueueEntries[item.id],
                                        chatColorTokens = chatColorTokens,
                                        onCancel = { onCancelAttachment(item.id) },
                                        onRetry = { onRetryAttachment(item) },
                                        onRemove = { onRemoveAttachment(item.id) },
                                        onImagePreview = { previewImageAttachment = item },
                                        onFileInfo = { inspectFileAttachment = item }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ComposerContentLayout(isExpandedCard) {
                SparkPlusButton(
                    isOpen = isAttachPopupOpen,
                    isDark = tokens.isDark,
                    reduceMotion = reduceMotion,
                    onClick = onPlusClick,
                    buttonSize = activeControlSize
                )

                val inputBoxMinHeight = when {
                    isExpandedCard -> SparkComposerMetrics.EXPANDED_INPUT_MIN_HEIGHT
                    isMiniState -> SparkComposerMetrics.MINI_INPUT_MIN_HEIGHT
                    else -> SparkComposerMetrics.COMPACT_INPUT_MIN_HEIGHT
                }
                val inputBoxMaxHeight = when {
                    isExpandedCard -> SparkComposerMetrics.EXPANDED_INPUT_MAX_HEIGHT
                    isMiniState -> 34.dp
                    else -> 56.dp
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isListening) {
                        LiveVoiceMiniWaveform(
                            amplitude = voiceAmplitude,
                            color = primaryTextColor,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("chat_listening_waveform")
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(
                                min = inputBoxMinHeight,
                                max = inputBoxMaxHeight
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                composerController.activateFromMini(
                                    hasMultilineOrAttachments = lineCount >= 2 || hasNewline || hasTopChips,
                                    hasTypedText = inputText.isNotEmpty()
                                )
                                try {
                                    focusRequester.requestFocus()
                                } catch (_: Exception) {}
                            }
                            .padding(vertical = if (isMiniState) 1.dp else 3.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = onTextFieldValueChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached) {
                                        onTextBoundsChanged(coords.boundsInWindow())
                                    }
                                }
                                .defaultMinSize(minHeight = inputBoxMinHeight)
                                .heightIn(
                                    min = inputBoxMinHeight,
                                    max = inputBoxMaxHeight
                                )
                                .verticalScroll(inlineScrollState)
                                .focusRequester(focusRequester)
                                .onFocusChanged { onFocusChanged(it.isFocused) }
                                .testTag("chat_message_input"),
                            textStyle = TextStyle(
                                fontFamily = if (hasDevanagari) NotoSansDevanagariFont else InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = if (isMiniState) 14.5.sp else 15.5.sp,
                                lineHeight = if (hasDevanagari) 24.sp else 21.sp,
                                color = primaryTextColor
                            ),
                            cursorBrush = SolidColor(primaryTextColor),
                            singleLine = isMiniState,
                            maxLines = if (isMiniState) 1 else Int.MAX_VALUE,
                            onTextLayout = { layoutResult ->
                                onTextBaselineChanged(layoutResult.firstBaseline)
                                val measured = if (layoutResult.hasVisualOverflow && layoutResult.lineCount <= 1) {
                                    2
                                } else {
                                    layoutResult.lineCount.coerceAtLeast(1)
                                }
                                if (measured != lineCount) {
                                    lineCount = measured
                                }
                                composerController.onContentMetricsChanged(
                                    lineCount = measured,
                                    hasNewline = hasNewline,
                                    hasAttachmentsOrTool = hasTopChips,
                                    hasTypedText = inputText.isNotEmpty()
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = if (!isExpandedCard) ImeAction.Send else ImeAction.Default
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = { safeSend() }
                            ),
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (inputText.isEmpty()) {
                                        ComposerPlaceholder(
                                            selectedTool = selectedTool,
                                            isListening = isListening,
                                            isMiniState = isMiniState,
                                            attachmentCount = attachments.size,
                                            isWebSearchEnabled = isWebSearchEnabled,
                                            isSparkProModeTagActive = isSparkProModeTagActive,
                                            reduceMotion = reduceMotion,
                                            secondaryTextColor = chatColorTokens.textSecondary
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                    }
                }

                // Keep both action rows mounted so the layout always has four children.
                ComposerExpandedActions(
                    chatColorTokens = chatColorTokens,
                    reduceMotion = reduceMotion,
                    isExpandedCard = isExpandedCard,
                    isLongPrompt = isLongPrompt,
                    selectedModel = selectedModel,
                    reasoningIntensity = reasoningIntensity,
                    onModelChipClick = onModelChipClick,
                    onToggleThinkHarder = onToggleThinkHarder,
                    onCollapseComposer = onCollapseComposer,
                    onExpandEditor = { showFullScreenEditor = true }
                )
                ComposerTrailingActions(
                    tokens = tokens,
                    reduceMotion = reduceMotion,
                    isMiniState = isMiniState,
                    activeControlSize = activeControlSize,
                    isListening = isListening,
                    canSend = canSend,
                    isGenerating = isGenerating,
                    hasActiveInlineCodingTask = hasActiveInlineCodingTask,
                    isSubmitting = composerController.isSubmitting,
                    onMicClick = onMicClick,
                    onSendClick = safeSend,
                    onStopClick = onStopClick,
                    onVoiceModeClick = onVoiceModeClick
                )
            }
        }
    }
}
}

@Composable
private fun ComposerPlaceholder(
    selectedTool: SelectedTool?,
    isListening: Boolean,
    isMiniState: Boolean,
    attachmentCount: Int,
    isWebSearchEnabled: Boolean,
    isSparkProModeTagActive: Boolean,
    reduceMotion: Boolean,
    secondaryTextColor: Color
) {
    val isImageCreateMode = selectedTool?.isComposerImageTool == true
    val activeRatio = selectedTool?.composerImageRatio ?: "1:1"
    val placeholderText = when {
        isListening -> "Listening..."
        isMiniState && attachmentCount > 0 ->
            if (attachmentCount == 1) "1 attachment · Ask anything" else "$attachmentCount attachments · Ask anything"
        isImageCreateMode -> "Describe image to create ($activeRatio)…"
        else -> SparkHomeEmptyStatePolicy.resolveComposerPlaceholder(
            isLearnActive = selectedTool?.id == GeminiConstants.TOOL_ID_EXPLAIN_LEVEL,
            isWebSearchActive = isWebSearchEnabled,
            isSparkProExplicitlySelected = isSparkProModeTagActive
        )
    }
    AnimatedContent(
        targetState = placeholderText,
        transitionSpec = {
            fadeIn(
                SparkChatMotion.microSpec(
                    SparkChatMotion.TITLE_CROSSFADE_MS,
                    reduceMotion
                )
            ) togetherWith fadeOut(
                SparkChatMotion.microSpec(
                    SparkChatMotion.TITLE_CROSSFADE_MS,
                    reduceMotion
                )
            )
        },
        label = "composer_placeholder_crossfade"
    ) { targetPlaceholder ->
        Text(
            text = targetPlaceholder,
            fontFamily = InterFont,
            fontWeight = FontWeight.Normal,
            fontSize = if (isMiniState) 14.5.sp else 15.5.sp,
            lineHeight = 21.sp,
            color = secondaryTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Children, in order, are the attachment button, text field, tools and trailing actions. */
@Composable
private fun ComposerContentLayout(isExpandedCard: Boolean, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val maxWidth = constraints.maxWidth
        val gapPx = 6.dp.roundToPx()

        val plusPlaceable = measurables[0].measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val toolsPlaceable = measurables[2].measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val trailingPlaceable = measurables[3].measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )

        if (!isExpandedCard) {
            // Mini and compact states share one row.
            val toolsExtra = if (toolsPlaceable.width > 0) toolsPlaceable.width + gapPx else 0
            val textAvailableWidth = (maxWidth - plusPlaceable.width - trailingPlaceable.width - toolsExtra - gapPx * 2)
                .coerceAtLeast(0)
            val textPlaceable = measurables[1].measure(
                constraints.copy(
                    minWidth = textAvailableWidth,
                    maxWidth = textAvailableWidth,
                    minHeight = 0
                )
            )
            val rowHeight = maxOf(
                plusPlaceable.height,
                textPlaceable.height,
                toolsPlaceable.height,
                trailingPlaceable.height
            )
            layout(maxWidth, rowHeight) {
                plusPlaceable.placeRelative(
                    x = 0,
                    y = (rowHeight - plusPlaceable.height) / 2
                )
                textPlaceable.placeRelative(
                    x = plusPlaceable.width + gapPx,
                    y = (rowHeight - textPlaceable.height) / 2
                )
                val trailingX = maxWidth - trailingPlaceable.width
                if (toolsPlaceable.width > 0) {
                    toolsPlaceable.placeRelative(
                        x = (trailingX - toolsPlaceable.width - gapPx).coerceAtLeast(plusPlaceable.width + gapPx),
                        y = (rowHeight - toolsPlaceable.height) / 2
                    )
                }
                trailingPlaceable.placeRelative(
                    x = trailingX,
                    y = (rowHeight - trailingPlaceable.height) / 2
                )
            }
        } else {
            // In expanded mode the text field occupies its own row.
            val textPlaceable = measurables[1].measure(
                constraints.copy(
                    minWidth = maxWidth,
                    maxWidth = maxWidth,
                    minHeight = 0
                )
            )
            val bottomRowHeight = maxOf(
                plusPlaceable.height,
                toolsPlaceable.height,
                trailingPlaceable.height
            )
            val totalHeight = textPlaceable.height + gapPx + bottomRowHeight
            val bottomRowTop = textPlaceable.height + gapPx

            layout(maxWidth, totalHeight) {
                textPlaceable.placeRelative(x = 0, y = 0)
                plusPlaceable.placeRelative(
                    x = 0,
                    y = bottomRowTop + (bottomRowHeight - plusPlaceable.height) / 2
                )
                val trailingX = maxWidth - trailingPlaceable.width
                if (toolsPlaceable.width > 0) {
                    toolsPlaceable.placeRelative(
                        x = plusPlaceable.width + gapPx,
                        y = bottomRowTop + (bottomRowHeight - toolsPlaceable.height) / 2
                    )
                }
                trailingPlaceable.placeRelative(
                    x = trailingX,
                    y = bottomRowTop + (bottomRowHeight - trailingPlaceable.height) / 2
                )
            }
        }
    }
}

@Composable
private fun LiveVoiceMiniWaveform(
    amplitude: State<Float>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "mini_waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mini_waveform_phase"
    )

    // Read both rapidly changing values during drawing to avoid remeasuring the composer.
    Canvas(modifier = modifier.width(22.5.dp).height(20.dp)) {
        val level = amplitude.value.coerceIn(0.15f, 1f)
        val barWidth = size.width / 9f
        for (i in 0 until 5) {
            val wave = (sin(phase + i * 0.9f) + 1f) * 0.5f
            val fraction = (0.28f + wave * level * 0.72f).coerceIn(0.25f, 1f)
            val height = size.height * fraction
            val index = if (layoutDirection == LayoutDirection.Ltr) i else 4 - i
            drawRoundRect(
                color = color,
                topLeft = Offset(index * 2f * barWidth, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}
