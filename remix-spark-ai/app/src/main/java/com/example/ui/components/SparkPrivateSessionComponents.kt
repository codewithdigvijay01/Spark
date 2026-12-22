package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.privacy.SparkPrivateSessionState
import com.example.ui.screens.customize.rememberBatchedStreamingText
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.SparkMarkdownRevealState
import com.example.ui.theme.InterFont
import kotlinx.coroutines.launch

/**
 * Refined custom vector incognito emblem (minimalist brimmed silhouette + paired lenses)
 * designed for Spark Design System 2.0.
 */
@Composable
fun SparkIncognitoIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = (w * 0.085f).coerceAtLeast(1.4f)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

        val hatPath = Path().apply {
            moveTo(w * 0.24f, h * 0.44f)
            lineTo(w * 0.34f, h * 0.16f)
            lineTo(w * 0.66f, h * 0.16f)
            lineTo(w * 0.76f, h * 0.44f)
        }
        drawPath(path = hatPath, color = tint, style = stroke)

        drawLine(
            color = tint,
            start = Offset(w * 0.10f, h * 0.45f),
            end = Offset(w * 0.90f, h * 0.45f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        val lensRadius = w * 0.145f
        val lensY = h * 0.70f
        val leftX = w * 0.31f
        val rightX = w * 0.69f
        drawCircle(color = tint, radius = lensRadius, center = Offset(leftX, lensY), style = stroke)
        drawCircle(color = tint, radius = lensRadius, center = Offset(rightX, lensY), style = stroke)
        drawLine(
            color = tint,
            start = Offset(leftX + lensRadius, lensY),
            end = Offset(rightX - lensRadius, lensY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Controlled upward pull-up trigger anchored in the empty region below latest chat content.
 */
@Composable
fun SparkPrivateSessionPullTrigger(
    isDark: Boolean,
    onActivatePrivateSession: () -> Unit,
    modifier: Modifier = Modifier,
    activationThresholdDp: Dp = 84.dp
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { activationThresholdDp.toPx() }
    val pullProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var triggeredInGesture by remember { mutableStateOf(false) }

    val textSecondary = if (isDark) SparkDesignTokens2.DarkTextSecondary else SparkDesignTokens2.LightTextSecondary
    val textPrimary = if (isDark) SparkDesignTokens2.DarkTextPrimary else SparkDesignTokens2.LightTextPrimary
    val trackColor = if (isDark) SparkDesignTokens2.DarkBorder else SparkDesignTokens2.LightBorder
    val activeAccent = if (isDark) Color(0xFFA5ADFF) else Color(0xFF3E497A)
    val surfaceColor = if (isDark) SparkDesignTokens2.DarkSurfaceSubtle else SparkDesignTokens2.LightSurfaceSubtle

    val currentProgress = pullProgress.value.coerceIn(0f, 1f)
    val statusText = when {
        currentProgress >= 0.98f -> "Release to open Private Session"
        currentProgress > 0.12f -> "Keep pulling up for Private Session"
        else -> "Pull up or tap for Private Session"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceColor.copy(alpha = 0.65f + (currentProgress * 0.35f)))
            .border(
                width = 0.85.dp,
                color = if (currentProgress > 0.15f) activeAccent.copy(alpha = 0.45f + currentProgress * 0.4f) else trackColor,
                shape = RoundedCornerShape(16.dp)
            )
            .defaultMinSize(minHeight = 56.dp)
            .pointerInput(thresholdPx) {
                var accumulatedUpPx = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        accumulatedUpPx = 0f
                        triggeredInGesture = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (dragAmount < 0f) {
                            accumulatedUpPx += -dragAmount
                            val ratio = (accumulatedUpPx / thresholdPx).coerceIn(0f, 1f)
                            scope.launch { pullProgress.snapTo(ratio) }
                            if (ratio > 0.1f) {
                                change.consume()
                            }
                        } else if (accumulatedUpPx > 0f) {
                            accumulatedUpPx = (accumulatedUpPx - dragAmount).coerceAtLeast(0f)
                            val ratio = (accumulatedUpPx / thresholdPx).coerceIn(0f, 1f)
                            scope.launch { pullProgress.snapTo(ratio) }
                        }
                    },
                    onDragEnd = {
                        val shouldActivate = pullProgress.value >= 0.96f && !triggeredInGesture
                        if (shouldActivate) {
                            triggeredInGesture = true
                            onActivatePrivateSession()
                        }
                        scope.launch {
                            pullProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = SparkChatMotion.entranceSpec(SparkChatMotion.COMPOSER_MORPH_MS, reduceMotion = false)
                            )
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            pullProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = SparkChatMotion.entranceSpec(SparkChatMotion.COMPOSER_MORPH_MS, reduceMotion = false)
                            )
                        }
                    }
                )
            }
            .clickable(
                role = Role.Button,
                onClick = onActivatePrivateSession
            )
            .semantics {
                contentDescription = "Open Private Session (not saved to history)"
            }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("private_session_pull_trigger"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                        size = Size(size.width, size.height)
                    )
                    if (currentProgress > 0.02f) {
                        drawArc(
                            color = activeAccent,
                            startAngle = -90f,
                            sweepAngle = 360f * currentProgress,
                            useCenter = false,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                            size = Size(size.width, size.height)
                        )
                    }
                }
                SparkIncognitoIcon(
                    tint = if (currentProgress > 0.2f) activeAccent else textSecondary,
                    size = 15.dp
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = statusText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = if (currentProgress > 0.25f) textPrimary else textSecondary
                )
                Text(
                    text = "Not saved to history · Ends when you close",
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = textSecondary.copy(alpha = 0.85f)
                )
            }
        }
    }
}

/**
 * Full-screen OLED-black stateless Private Session UI.
 *
 * - OLED black `#000000` canvas with quiet dark-neutral containers (`#121214`, `#1A1A1D`)
 * - Minimal header: ONLY left Close (`X`) and right Info (`i`) modal trigger
 * - Smooth expand & fade entrance + predictive back confirmation when messages exist
 * - Streams real stateless Gemini responses rendered via [MarkdownTextContent] + [SparkSendFlyingBubbleOverlay]
 * - Honest privacy disclosure inside the `(i)` sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkPrivateSessionOverlay(
    state: SparkPrivateSessionState,
    onSendMessage: (String) -> Unit,
    onExitPrivateSession: () -> Unit,
    onStopGeneration: () -> Unit = {},
    onRetryLast: () -> Unit = {},
    onDismissExitConfirmation: () -> Unit = {},
    onConfirmExit: () -> Unit = onExitPrivateSession,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val backDragOffset = remember { Animatable(0f) }
    val backScope = rememberCoroutineScope()
    SparkPredictiveBackProgressHandler(
        enabled = state.isActive,
        onProgressChanged = { progress ->
            backScope.launch {
                if (progress <= 0.001f) {
                    backDragOffset.animateTo(0f, SparkChatMotion.moveSpec(SparkChatMotion.POPUP_EXIT_MS, reduceMotion))
                } else {
                    backDragOffset.snapTo(progress)
                }
            }
        },
        onBackCommitted = onExitPrivateSession
    )

    val enterAnim = remember(state.sessionId) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(state.sessionId, reduceMotion) {
        if (reduceMotion) {
            enterAnim.snapTo(1f)
        } else {
            enterAnim.snapTo(0f)
            enterAnim.animateTo(
                targetValue = 1f,
                animationSpec = SparkChatMotion.entranceSpec(SparkChatMotion.COMPOSER_MORPH_MS, reduceMotion = false)
            )
        }
    }

    var draft by remember(state.sessionId) { mutableStateOf("") }
    var showPrivacyInfoSheet by remember { mutableStateOf(false) }

    val sendFlightController = remember(state.sessionId) { SparkSendFlightController() }
    val revealState = remember(state.sessionId) { SparkMarkdownRevealState() }
    val listState = rememberLazyListState()

    var overlayRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var composerTextRect by remember { mutableStateOf(Rect.Zero) }
    var composerBaselinePx by remember { mutableFloatStateOf(0f) }
    var containerWidthPx by remember { mutableStateOf(0) }
    var viewportHeightPx by remember { mutableStateOf(0) }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    val canvasBg = Color(0xFF000000)
    val surfaceBg = Color(0xFF121214)
    val bubbleUserBg = Color(0xFF1A1A1D)
    val borderCol = Color(0xFF26262A)
    val textPrimary = Color(0xFFECECEF)
    val textSecondary = Color(0xFF8E8E96)
    val accentCol = Color(0xFFA5ADFF)
    val dangerCol = Color(0xFFEF4444)

    val submitDraft: () -> Unit = {
        val textToSend = draft.trim()
        if (textToSend.isNotEmpty() && !state.isGenerating) {
            sendFlightController.startFlight(
                text = textToSend,
                sourceRect = composerTextRect,
                reduceMotion = reduceMotion,
                sourceBaselineOffsetPx = composerBaselinePx,
                isFromEmptyHome = state.messages.isEmpty()
            )
            onSendMessage(textToSend)
            draft = ""
        }
    }

    val emptyHeroAlpha by animateFloatAsState(
        targetValue = if (state.messages.isEmpty()) 1f else 0f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion),
        label = "private_empty_hero_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerWidthPx = it.width }
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    overlayRootTopLeft = coords.boundsInWindow().topLeft
                }
            }
            .graphicsLayer {
                val e = enterAnim.value.coerceIn(0f, 1f)
                val back = backDragOffset.value.coerceIn(0f, 1f)
                alpha = e * (1f - back * 0.25f)
                val enterScale = if (reduceMotion) 1f else 0.96f + 0.04f * e
                val s = enterScale * (1f - back * 0.04f)
                scaleX = s
                scaleY = s
                translationY = (back * 28.dp.toPx())
            }
            .background(canvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("private_session_overlay")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal OLED Header: ONLY Close (X) and Info (i)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = onExitPrivateSession
                        )
                        .testTag("private_session_exit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close Private Session",
                        tint = textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = { showPrivacyInfoSheet = true }
                        )
                        .testTag("private_session_info_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Private Session privacy details",
                        tint = textSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Conversation or calm empty state
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportHeightPx = it.height }
            ) {
                if (state.messages.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = emptyHeroAlpha
                                translationY = (1f - emptyHeroAlpha) * (-12).dp.toPx()
                            }
                            .padding(horizontal = 32.dp)
                            .testTag("private_session_empty_state"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(surfaceBg)
                                .border(0.75.dp, borderCol, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SparkIncognitoIcon(tint = accentCol, size = 22.dp)
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Private Session",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 20.sp,
                            color = textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Not saved to your Spark history",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.5.sp,
                            color = textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val lastUserMessageId = remember(state.messages) {
                        state.messages.lastOrNull { it.isUser }?.id
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("private_session_message_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(
                            items = state.messages,
                            key = { _, msg -> msg.id }
                        ) { index, msg ->
                            if (msg.isUser) {
                                val isLastUser = msg.id == lastUserMessageId
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 310.dp)
                                            .onGloballyPositioned { coords ->
                                                if (isLastUser && coords.isAttached) {
                                                    sendFlightController.bindTargetBubble(
                                                        messageId = msg.id,
                                                        messageText = msg.text,
                                                        rectInRoot = coords.boundsInWindow().translate(
                                                            -overlayRootTopLeft.x,
                                                            -overlayRootTopLeft.y
                                                        )
                                                    )
                                                }
                                            }
                                            .graphicsLayer {
                                                alpha = sendFlightController.realBubbleAlpha(
                                                    messageId = msg.id,
                                                    messageText = msg.text,
                                                    isLastUserMessage = isLastUser
                                                )
                                            }
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(bubbleUserBg)
                                            .border(0.75.dp, borderCol, RoundedCornerShape(22.dp))
                                            .padding(horizontal = 16.dp, vertical = 11.dp)
                                            .testTag("private_user_bubble")
                                    ) {
                                        Text(
                                            text = msg.text,
                                            fontFamily = InterFont,
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp,
                                            color = textPrimary
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("private_ai_message"),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (msg.text.isNotBlank()) {
                                        val batched = rememberBatchedStreamingText(
                                            rawText = msg.text,
                                            isStreaming = msg.isStreaming,
                                            batchMs = SparkChatMotion.STREAM_BATCH_WINDOW_MS
                                        )
                                        MarkdownTextContent(
                                            markdown = batched,
                                            isStreaming = msg.isStreaming,
                                            enhancedAnimation = !reduceMotion,
                                            isLightTheme = false,
                                            textColor = textPrimary,
                                            messageId = "priv_${state.sessionId.orEmpty()}_${msg.id}",
                                            revealState = revealState
                                        )
                                    } else if (msg.isStreaming && msg.errorText == null) {
                                        Text(
                                            text = "Thinking…",
                                            fontFamily = InterFont,
                                            fontSize = 13.5.sp,
                                            color = textSecondary
                                        )
                                    }

                                    msg.errorText?.let { err ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(surfaceBg)
                                                .border(0.85.dp, dangerCol.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                                .testTag("private_error_banner"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = err,
                                                fontFamily = InterFont,
                                                fontSize = 13.sp,
                                                color = dangerCol,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 10.dp)
                                            )
                                            if (index == state.messages.lastIndex) {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(bubbleUserBg)
                                                        .border(0.75.dp, borderCol, RoundedCornerShape(10.dp))
                                                        .clickable(onClick = onRetryLast)
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                        .testTag("private_retry_button"),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Refresh,
                                                        contentDescription = "Retry",
                                                        tint = textPrimary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = "Retry",
                                                        fontFamily = InterFont,
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 12.sp,
                                                        color = textPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Minimal OLED Composer: ONLY input ("Ask anything") + Send/Stop button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp, max = 140.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(surfaceBg)
                        .border(0.85.dp, borderCol, RoundedCornerShape(24.dp))
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "Ask anything",
                            fontFamily = InterFont,
                            fontSize = 15.sp,
                            color = textSecondary
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(
                            fontFamily = InterFont,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            color = textPrimary
                        ),
                        cursorBrush = SolidColor(accentCol),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Send,
                            platformImeOptions = PlatformImeOptions(privateImeOptions = "nm")
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { submitDraft() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    composerTextRect = coords.boundsInWindow().translate(
                                        -overlayRootTopLeft.x,
                                        -overlayRootTopLeft.y
                                    )
                                }
                            }
                            .testTag("private_session_input"),
                        onTextLayout = { layoutResult ->
                            composerBaselinePx = layoutResult.firstBaseline
                        }
                    )
                }

                val canSend = draft.trim().isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.isGenerating -> textPrimary
                                canSend -> accentCol
                                else -> bubbleUserBg
                            }
                        )
                        .border(
                            width = 0.75.dp,
                            color = if (state.isGenerating || canSend) Color.Transparent else borderCol,
                            shape = CircleShape
                        )
                        .clickable(
                            enabled = state.isGenerating || canSend,
                            indication = ripple(bounded = true),
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = {
                                if (state.isGenerating) {
                                    onStopGeneration()
                                } else {
                                    submitDraft()
                                }
                            }
                        )
                        .testTag(if (state.isGenerating) "private_session_stop_button" else "private_session_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.isGenerating) Icons.Outlined.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (state.isGenerating) "Stop response" else "Send private message",
                        tint = if (state.isGenerating || canSend) canvasBg else textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Send-flight shared-element transition inside Private Session
        val widthDp = with(density) {
            (if (containerWidthPx > 0) containerWidthPx else 1080).toDp()
        }
        val fallbackTarget = remember(containerWidthPx, viewportHeightPx, sendFlightController.activeFlight?.flightId) {
            val wPx = (if (containerWidthPx > 0) containerWidthPx else 1080).toFloat()
            val topPx = with(density) { 64.dp.toPx() }
            val estBubbleW = (wPx * 0.56f).coerceIn(with(density) { 120.dp.toPx() }, wPx * 0.82f)
            val marginPx = with(density) { 16.dp.toPx() }
            SparkSendFlightChoreography.computeDynamicFallbackTarget(
                containerWidthPx = wPx,
                topClearancePx = topPx,
                estimatedBubbleWidthPx = estBubbleW,
                horizontalMarginPx = marginPx,
                isFromEmptyHome = state.messages.size <= 2,
                viewportBottomY = if (viewportHeightPx > 0) viewportHeightPx.toFloat() else with(density) { 640.dp.toPx() }
            )
        }
        SparkSendFlyingBubbleOverlay(
            controller = sendFlightController,
            isDark = true,
            reduceMotion = reduceMotion,
            fallbackTargetTopLeft = fallbackTarget,
            containerWidthDp = widthDp
        )
    }

    if (state.showExitConfirmation) {
        AlertDialog(
            onDismissRequest = onDismissExitConfirmation,
            containerColor = surfaceBg,
            titleContentColor = textPrimary,
            textContentColor = textSecondary,
            title = {
                Text(
                    text = "End private session?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = textPrimary
                )
            },
            text = {
                Text(
                    text = "This conversation will be erased.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    color = textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmExit,
                    modifier = Modifier.testTag("private_exit_confirm_button")
                ) {
                    Text(
                        text = "End session",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        color = dangerCol
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissExitConfirmation,
                    modifier = Modifier.testTag("private_exit_cancel_button")
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        color = textPrimary
                    )
                }
            }
        )
    }

    if (showPrivacyInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPrivacyInfoSheet = false },
            containerColor = Color(0xFF0E0E10),
            contentColor = textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
                    .testTag("private_session_info_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SparkIncognitoIcon(tint = accentCol, size = 20.dp)
                    Text(
                        text = "Private Session",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = textPrimary
                    )
                }
                Text(
                    text = "• Not saved to your Spark chat history, Room database, or cloud sync.\n" +
                        "• Memory, Personas, Custom Instructions, and Web Search are turned off.\n" +
                        "• Prompts are sent encrypted over HTTPS directly to Google Gemini (or Firebase AI) to generate replies, with retention governed by the API provider's tier policy.\n" +
                        "• Closing Private Session immediately clears all messages from device memory.",
                    fontFamily = InterFont,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = textSecondary
                )
            }
        }
    }
}
