package com.example.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import com.example.data.smartinput.SmartInputEngine
import com.example.ui.components.PromptWandSheet
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Build
import android.view.RoundedCorner
import androidx.compose.ui.platform.LocalView
import coil.compose.SubcomposeAsyncImage
import com.example.data.gemini.WebSourceChip
import com.example.ui.quickask.QuickAskState
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.SparkFourDotThinkingIndicator
import com.example.ui.screens.main.SparkListenPill
import com.example.ui.theme.InterFont
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.concentricInnerRadius
import com.example.ui.theme.sparkLayeredShadow
import com.example.ui.theme.surface
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.glassPress
import com.example.util.rememberIsReduceMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Hardware screen corner geometry read from `WindowInsets.getRoundedCorner` on API 31+
 * with a clean 28dp fallback.
 */
data class ScreenShape(
    val topLeftRadius: Dp = 28.dp,
    val topRightRadius: Dp = 28.dp,
    val bottomLeftRadius: Dp = 28.dp,
    val bottomRightRadius: Dp = 28.dp,
    val margin: Dp = 16.dp
) {
    val concentricCardRadius: Dp
        get() {
            val avgBottom = (bottomLeftRadius.value + bottomRightRadius.value) * 0.5f
            return (avgBottom - margin.value).coerceIn(20f, 36f).dp
        }
}

@Composable
fun rememberScreenShape(margin: Dp = 16.dp): ScreenShape {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view, density, margin) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val rootInsets = view.rootWindowInsets
            if (rootInsets != null) {
                val tl = rootInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
                val tr = rootInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius
                val bl = rootInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius
                val br = rootInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius
                with(density) {
                    ScreenShape(
                        topLeftRadius = tl?.toDp() ?: 28.dp,
                        topRightRadius = tr?.toDp() ?: 28.dp,
                        bottomLeftRadius = bl?.toDp() ?: 28.dp,
                        bottomRightRadius = br?.toDp() ?: 28.dp,
                        margin = margin
                    )
                }
            } else {
                ScreenShape(margin = margin)
            }
        } else {
            ScreenShape(margin = margin)
        }
    }
}

/**
 * Design constants for Spark Everywhere (iOS White Card + Concentric Radii + 10% Uniform Dim).
 */
object SparkOverlayDesignConstants {
    val CARD_OUTER_RADIUS_DP: Dp = 26.dp
    val CARD_INNER_PADDING_DP: Dp = 14.dp
    val CARD_INNER_RADIUS_DP: Dp = concentricInnerRadius(
        outerRadius = CARD_OUTER_RADIUS_DP,
        padding = CARD_INNER_PADDING_DP
    ) // 12.dp
    val CHIP_RADIUS_DP: Dp = 18.dp
    val SEND_BUTTON_SIZE_DP: Dp = 36.dp
    const val UNIFORM_DIM_ALPHA: Float = 0.10f
    const val CARD_WHITE_ALPHA: Float = 0.96f
    const val CARD_DARK_ALPHA: Float = 0.92f
}

/**
 * Spark Everywhere Assistant Overlay:
 * - Part A: No background blur by default; uniform 10% dim (no vignette). Light RGB edge canvas on screen edge ONLY.
 *   Nothing colorful inside the card (no watercolor wash, no outer aura, no colored fills).
 * - Part B: iOS white card (white 96%; Dark: blue surface 92%), radius 26dp using SquircleShape + Modifier.surface
 *   so nothing leaks outside corners, hairline border, layered soft shadow, 16dp margins, 14dp inner padding, docked above keyboard.
 *   Only what is needed:
 *   1) Above the card: ONE chip row (never cut off, single line, horizontal scroll with edge fade mask):
 *      - Screen thumbnail chip (`x` removes it, long-press retakes it; no separate Retake button)
 *      - Up to 3 smart chips chosen by the foreground app (default: Explain, Summarize, Translate)
 *      - "More" chip opening a popover with `Read screen`, `Find actions`, and `Circle`
 *   2) Inside the card:
 *      - Answer section (when active) with the `Listen` pill at the top (paused by default, tap play/pause, long-press cycles 1x/1.25x/1.5x)
 *      - Input row: placeholder "Ask Spark...", grows to 5 lines; while listening shows a live waveform in the field (no idle orb, no drag handle)
 *      - Button row: `[+]` on the left; on the right `[Live pill]` `[mic]` `[send]`
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkAssistantOverlayUI(
    viewModel: SparkAssistantViewModel,
    isTemporarilyHiddenForSnap: Boolean = false,
    onDismiss: () -> Unit,
    onRequestAttachmentPicker: () -> Unit,
    onSnapScreenRequested: (forceRetake: Boolean) -> Unit,
    onToggleVoiceInput: () -> Unit,
    onGoLiveClick: () -> Unit,
    onOpenInChat: (sessionId: String?, prompt: String?, answer: String?) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val isSystemNightMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val isDark = when (uiPrefs.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemNightMode
    }

    val screenText by viewModel.screenText.collectAsState()
    val screenshot by viewModel.screenshot.collectAsState()
    val isScreenContextDismissed by viewModel.isScreenContextDismissed.collectAsState()
    val importedAttachments by viewModel.importedAttachments.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val visualState by viewModel.visualState.collectAsState()
    val savedSessionId by viewModel.savedSessionId.collectAsState()
    val pendingDeviceCard by viewModel.pendingDeviceCard.collectAsState()
    val lastAnswerMessageId by viewModel.lastAnswerMessageId.collectAsState()
    val smartChips by viewModel.smartChips.collectAsState()
    val lastUserPrompt by viewModel.lastUserPrompt.collectAsState()
    val lastAiAnswer by viewModel.lastAiAnswer.collectAsState()
    val statusToast by viewModel.statusToast.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val voiceAmplitude by viewModel.voiceAmplitude.collectAsState()
    val liveVoiceDraft by viewModel.liveVoiceDraft.collectAsState()
    val launchSessionId by viewModel.launchSessionId.collectAsState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var isCircleOverlayActive by remember { mutableStateOf(false) }
    var showMorePopover by remember { mutableStateOf(false) }
    var showPromptWandSheet by remember { mutableStateOf(false) }
    val smartInputToolsEnabled by UiPrefs.smartInputToolsEnabledFlow.collectAsState()
    val showOverlayPromptWand = remember(inputText, smartInputToolsEnabled) {
        smartInputToolsEnabled && SmartInputEngine.shouldShowPromptWand(inputText)
    }
    val detectedOverlayUrl = remember(inputText, smartInputToolsEnabled) {
        if (smartInputToolsEnabled) SmartInputEngine.extractFirstUrl(inputText) else null
    }

    val screenShape = rememberScreenShape()

    var cardCenterOffset by remember { mutableStateOf(Offset.Unspecified) }
    var sendButtonCenterOffset by remember { mutableStateOf(Offset.Unspecified) }

    // Entrance & exit animation
    val isReduceMotion = rememberIsReduceMotion()
    val sheetOffsetY = remember {
        Animatable(if (isReduceMotion) 0f else with(density) { 48.dp.toPx() })
    }
    val sheetScale = remember { Animatable(if (isReduceMotion) 1f else 0.96f) }
    val sheetAlpha = remember { Animatable(if (isReduceMotion) 1f else 0f) }
    val dimProgress = remember { Animatable(if (isReduceMotion) 1f else 0f) }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(launchSessionId) {
        isClosing = false
        if (isReduceMotion) {
            sheetOffsetY.snapTo(0f)
            sheetScale.snapTo(1f)
            sheetAlpha.snapTo(1f)
            dimProgress.snapTo(1f)
        } else {
            sheetOffsetY.snapTo(with(density) { 48.dp.toPx() })
            sheetScale.snapTo(0.96f)
            sheetAlpha.snapTo(0f)
            dimProgress.snapTo(0f)
            launch {
                dimProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                )
            }
            launch {
                sheetAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                )
            }
            launch {
                sheetOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                )
            }
            launch {
                sheetScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                )
            }
        }
    }

    fun triggerAnimatedDismiss() {
        if (isClosing) return
        isClosing = true
        keyboardController?.hide()
        viewModel.stopSpeaking()
        if (isReduceMotion) {
            onDismiss()
            return
        }
        coroutineScope.launch {
            val slideDownPx = with(density) { 48.dp.toPx() }
            launch {
                dimProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing)
                )
            }
            launch {
                sheetAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing)
                )
            }
            sheetOffsetY.animateTo(
                targetValue = slideDownPx,
                animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing)
            )
            onDismiss()
        }
    }

    // Back button closes Circle overlay first, then popover, then dismisses overlay
    SparkBackHandler(enabled = true) {
        when {
            isCircleOverlayActive -> isCircleOverlayActive = false
            showMorePopover -> showMorePopover = false
            else -> triggerAnimatedDismiss()
        }
    }

    LaunchedEffect(liveVoiceDraft) {
        if (!liveVoiceDraft.isNullOrBlank()) {
            inputText = liveVoiceDraft.orEmpty()
        }
    }

    val hasScreenContext = !isScreenContextDismissed && (screenText.isNotEmpty() || screenshot != null)

    if (isTemporarilyHiddenForSnap) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    // PART B Card Colors & Shapes:
    // White card (white 96%; Dark: blue surface 92%), radius 26dp using SquircleShape + Modifier.surface
    val cardOuterShape = remember {
        SquircleShape(
            cornerRadius = SparkOverlayDesignConstants.CARD_OUTER_RADIUS_DP,
            smoothing = 0.6f
        )
    }
    val cardInnerShape = remember {
        SquircleShape(
            cornerRadius = SparkOverlayDesignConstants.CARD_INNER_RADIUS_DP,
            smoothing = 0.6f
        )
    }
    val pillShape = remember {
        SquircleShape(percent = 50, smoothing = 0.6f)
    }

    val cardFillColor = if (isDark) {
        Color(0xEB0B1120) // Dark: blue surface 92%
    } else {
        Color.White.copy(alpha = SparkOverlayDesignConstants.CARD_WHITE_ALPHA) // White 96%
    }
    val cardBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color(0x140F172A) // Hairline border
    }
    val primaryTextColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0B0B0F)
    val secondaryTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF6B7280)
    val chipFillColor = if (isDark) {
        Color(0xEB0F172A)
    } else {
        Color.White.copy(alpha = 0.96f)
    }

    // Full-screen root with uniform 10% dim (no vignette, no blur by default)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Color.Black.copy(
                    alpha = (SparkOverlayDesignConstants.UNIFORM_DIM_ALPHA * dimProgress.value).coerceIn(0f, 1f)
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { triggerAnimatedDismiss() }
            )
            .testTag("spark_assistant_overlay_root")
    ) {
        // PART A: Edge light — RGB on the screen edge ONLY (Light version by default, pauses after 5s idle)
        SparkEdgeWaterRippleCanvas(
            visualState = visualState,
            screenShape = screenShape,
            rippleController = viewModel.rippleController,
            launchSessionId = launchSessionId,
            cardCenterOffset = cardCenterOffset,
            isHidden = isTemporarilyHiddenForSnap,
            modifier = Modifier.fillMaxSize()
        )

        // Optional status toast at top
        AnimatedVisibility(
            visible = !statusToast.isNullOrBlank(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 52.dp)
        ) {
            Box(
                modifier = Modifier
                    .sparkLayeredShadow(shape = pillShape, isDark = isDark)
                    .surface(
                        shape = pillShape,
                        fill = cardFillColor,
                        border = BorderStroke(1.dp, cardBorderColor)
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = statusToast.orEmpty(),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = primaryTextColor
                )
            }
        }

        // Bottom container docked above the keyboard with 16dp margins
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .graphicsLayer {
                    translationY = sheetOffsetY.value
                    scaleX = sheetScale.value
                    scaleY = sheetScale.value
                    alpha = sheetAlpha.value
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { /* Consume taps on card/chip area */ }
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // =========================================================================
            // PART B: ABOVE THE CARD — ONE CHIP ROW (Never cut off, single line, fade mask)
            // 1) Screen thumbnail chip (`x` removes it; long-press retakes it; no separate Retake button)
            // 2) Up to 3 smart chips chosen by the foreground app (default: Explain, Summarize, Translate)
            // 3) "More" chip opening a popover with Read screen, Find actions, and Circle
            // =========================================================================
            SparkSingleChipRowAboveCard(
                hasScreenContext = hasScreenContext,
                screenshot = screenshot,
                smartChips = smartChips.take(3),
                showMorePopover = showMorePopover,
                isDark = isDark,
                chipFillColor = chipFillColor,
                chipBorderColor = cardBorderColor,
                primaryTextColor = primaryTextColor,
                secondaryTextColor = secondaryTextColor,
                onScreenChipClick = {
                    SparkHaptics.tick(context)
                    if (hasScreenContext) {
                        viewModel.submitQuery(
                            chipLabel = "This screen",
                            customInput = null,
                            sendOrigin = sendButtonCenterOffset
                        )
                    } else {
                        onSnapScreenRequested(false)
                    }
                },
                onScreenChipLongPressRetake = {
                    SparkHaptics.tick(context)
                    onSnapScreenRequested(true)
                },
                onDismissScreenContext = {
                    SparkHaptics.tick(context)
                    viewModel.dismissScreenContext()
                },
                onSmartChipClick = { chipLabel ->
                    SparkHaptics.tick(context)
                    keyboardController?.hide()
                    viewModel.submitQuery(
                        chipLabel = chipLabel,
                        customInput = null,
                        sendOrigin = sendButtonCenterOffset
                    )
                },
                onMoreChipClick = {
                    SparkHaptics.tick(context)
                    showMorePopover = !showMorePopover
                },
                onDismissMorePopover = { showMorePopover = false },
                onReadScreenClick = {
                    showMorePopover = false
                    SparkHaptics.tick(context)
                    viewModel.readThisScreen()
                },
                onFindActionsClick = {
                    showMorePopover = false
                    SparkHaptics.tick(context)
                    keyboardController?.hide()
                    viewModel.findScreenActions()
                },
                onCircleClick = {
                    showMorePopover = false
                    SparkHaptics.tick(context)
                    if (screenshot != null) {
                        isCircleOverlayActive = true
                    } else {
                        onSnapScreenRequested(true)
                    }
                }
            )

            // =========================================================================
            // PART B: THE CARD (iOS white, 96% white / 92% dark blue, radius 26dp,
            // hairline border, layered soft shadow, 14dp inner padding, nothing colorful inside)
            // =========================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val pos = coords.positionInRoot()
                            cardCenterOffset = Offset(
                                x = pos.x + coords.size.width * 0.5f,
                                y = pos.y + coords.size.height * 0.5f
                            )
                        }
                    }
                    .sparkLayeredShadow(
                        shape = cardOuterShape,
                        isDark = isDark
                    )
                    .surface(
                        shape = cardOuterShape,
                        fill = cardFillColor,
                        border = BorderStroke(1.dp, cardBorderColor)
                    )
                    .padding(SparkOverlayDesignConstants.CARD_INNER_PADDING_DP)
                    .testTag("spark_assistant_main_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Imported file/image attachment chips (only when user added files via [+])
                if (importedAttachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        importedAttachments.forEach { att ->
                            ImportedAttachmentChip(
                                attachment = att,
                                innerShape = cardInnerShape,
                                isDark = isDark,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                onRemove = { viewModel.removeImportedAttachment(att.id) }
                            )
                        }
                    }
                }

                // =====================================================================
                // PART C & D: ANSWER SECTION (Listen pill at top, Open in chat, Copy)
                // =====================================================================
                AnimatedVisibility(
                    visible = uiState !is QuickAskState.Idle || pendingDeviceCard != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120))
                ) {
                    SparkCleanAnswerSection(
                        uiState = uiState,
                        answerMessageId = lastAnswerMessageId,
                        isDark = isDark,
                        innerShape = cardInnerShape,
                        primaryTextColor = primaryTextColor,
                        secondaryTextColor = secondaryTextColor,
                        deviceCard = pendingDeviceCard,
                        onDevicePrompt = { promptText ->
                            viewModel.submitQuery(
                                chipLabel = null,
                                customInput = promptText,
                                sendOrigin = sendButtonCenterOffset
                            )
                        },
                        onCopyAnswer = { textToCopy ->
                            copyToClipboard(context, textToCopy)
                            SparkHaptics.success(context)
                            viewModel.showStatusToast("Copied to clipboard")
                        },
                        onOpenInChatClick = {
                            SparkHaptics.tick(context)
                            onOpenInChat(
                                savedSessionId,
                                lastUserPrompt.ifBlank { inputText },
                                lastAiAnswer
                            )
                        },
                        onClearAnswer = {
                            SparkHaptics.tick(context)
                            viewModel.clearAnswer()
                        }
                    )
                }

                // =====================================================================
                // PART B: INPUT ROW
                // Placeholder "Ask Spark...", grows to 5 lines; while listening show a
                // live waveform in the field (no idle orb, no drag handle).
                // =====================================================================
                if (detectedOverlayUrl != null) {
                    Row(
                        modifier = Modifier
                            .surface(
                                shape = pillShape,
                                fill = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.25f) else Color(0xFFEFF6FF),
                                border = BorderStroke(1.dp, Color(0xFF2563EB).copy(alpha = 0.32f))
                            )
                            .glassPress(
                                onClick = {
                                    val urlToRead = detectedOverlayUrl
                                    inputText = ""
                                    keyboardController?.hide()
                                    viewModel.submitQuery(
                                        chipLabel = null,
                                        customInput = "Read and summarize this link: $urlToRead",
                                        sendOrigin = sendButtonCenterOffset
                                    )
                                }
                            )
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                            .testTag("spark_assistant_read_link_chip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Read this link",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color(0xFF2563EB)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (isListening && inputText.isEmpty()) {
                        // Live waveform inside the field while listening
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("spark_assistant_listening_waveform_field"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiveFieldWaveformBars(
                                amplitude = voiceAmplitude,
                                barColor = primaryTextColor,
                                modifier = Modifier.size(width = 64.dp, height = 22.dp)
                            )
                            Text(
                                text = "Listening...",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.5.sp,
                                color = secondaryTextColor,
                                maxLines = 1
                            )
                        }
                    } else {
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                color = primaryTextColor
                            ),
                            cursorBrush = SolidColor(primaryTextColor),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank() || importedAttachments.isNotEmpty()) {
                                        val q = inputText.trim()
                                        inputText = ""
                                        keyboardController?.hide()
                                        viewModel.submitQuery(
                                            chipLabel = null,
                                            customInput = q,
                                            sendOrigin = sendButtonCenterOffset
                                        )
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("spark_assistant_input_field"),
                            decorationBox = { innerTextField ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (inputText.isEmpty()) {
                                            Text(
                                                text = "Ask Spark...",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 16.sp,
                                                color = secondaryTextColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                    if (isListening) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        LiveFieldWaveformBars(
                                            amplitude = voiceAmplitude,
                                            barColor = primaryTextColor,
                                            modifier = Modifier.size(width = 44.dp, height = 20.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }

                // =====================================================================
                // PART B: BUTTON ROW
                // `[+]` on the left; on the right `[Live pill]` `[mic]` `[send]`
                // =====================================================================
                val canSend = inputText.isNotBlank() || importedAttachments.isNotEmpty()
                val isStreaming = uiState is QuickAskState.Thinking || uiState is QuickAskState.Streaming

                val sendPopScale by animateFloatAsState(
                    targetValue = if (canSend || isStreaming) 1f else 0.92f,
                    animationSpec = if (isReduceMotion) tween(0) else spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "sendPopScale"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: [+] button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .surface(
                                shape = CircleShape,
                                fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
                                border = BorderStroke(1.dp, cardBorderColor)
                            )
                            .glassPress(
                                onClick = { onRequestAttachmentPicker() }
                            )
                            .semantics { contentDescription = "Add attachment" }
                            .testTag("spark_assistant_add_attachment_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add attachment",
                            tint = primaryTextColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Right: [wand (when >= 8 chars)] [Live pill] [mic] [send]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Suite 1 Part A: Prompt Wand button when >= 8 chars
                        AnimatedVisibility(visible = showOverlayPromptWand) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .surface(
                                        shape = CircleShape,
                                        fill = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.28f) else Color(0xFFEEF4FF),
                                        border = BorderStroke(1.dp, Color(0xFF2563EB).copy(alpha = 0.34f))
                                    )
                                    .glassPress(
                                        onClick = { showPromptWandSheet = true }
                                    )
                                    .semantics { contentDescription = "Prompt Wand" }
                                    .testTag("spark_assistant_prompt_wand_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Prompt Wand",
                                    tint = Color(0xFF2563EB),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // [Live pill]
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .surface(
                                    shape = pillShape,
                                    fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
                                    border = BorderStroke(1.dp, cardBorderColor)
                                )
                                .glassPress(
                                    onClick = { onGoLiveClick() }
                                )
                                .padding(horizontal = 12.dp)
                                .semantics { contentDescription = "Go Live" }
                                .testTag("spark_assistant_go_live_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = primaryTextColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Live",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = primaryTextColor,
                                maxLines = 1
                            )
                        }

                        // [mic] button
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .surface(
                                    shape = CircleShape,
                                    fill = if (isListening) {
                                        if (isDark) Color.White else Color(0xFF0B0B0F)
                                    } else {
                                        if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6)
                                    },
                                    border = BorderStroke(1.dp, cardBorderColor)
                                )
                                .glassPress(
                                    onClick = { onToggleVoiceInput() }
                                )
                                .semantics {
                                    contentDescription = if (isListening) "Stop voice input" else "Start voice input"
                                }
                                .testTag("spark_assistant_mic_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = if (isListening) "Stop voice input" else "Start voice input",
                                tint = if (isListening) {
                                    if (isDark) Color(0xFF0B0B0F) else Color.White
                                } else {
                                    primaryTextColor
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // [send] button (or stop when streaming)
                        Box(
                            modifier = Modifier
                                .size(SparkOverlayDesignConstants.SEND_BUTTON_SIZE_DP)
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached) {
                                        val pos = coords.positionInRoot()
                                        sendButtonCenterOffset = Offset(
                                            x = pos.x + coords.size.width * 0.5f,
                                            y = pos.y + coords.size.height * 0.5f
                                        )
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = sendPopScale
                                    scaleY = sendPopScale
                                }
                                .surface(
                                    shape = CircleShape,
                                    fill = when {
                                        isStreaming -> if (isDark) Color.White else Color(0xFF0B0B0F)
                                        canSend -> if (isDark) Color.White else Color(0xFF0B0B0F)
                                        else -> if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E7EB)
                                    }
                                )
                                .glassPress(
                                    enabled = canSend || isStreaming,
                                    onClick = {
                                        if (isStreaming) {
                                            viewModel.cancelStreaming()
                                        } else if (canSend) {
                                            val q = inputText.trim()
                                            inputText = ""
                                            keyboardController?.hide()
                                            viewModel.submitQuery(
                                                chipLabel = null,
                                                customInput = q,
                                                sendOrigin = sendButtonCenterOffset
                                            )
                                        }
                                    }
                                )
                                .semantics {
                                    contentDescription = if (isStreaming) "Stop generation" else "Send"
                                }
                                .testTag(
                                    if (isStreaming) "spark_assistant_stop_button" else "spark_assistant_send_button"
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isStreaming) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = "Stop generation",
                                    tint = if (isDark) Color(0xFF0B0B0F) else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = "Send",
                                    tint = if (canSend) {
                                        if (isDark) Color(0xFF0B0B0F) else Color.White
                                    } else {
                                        secondaryTextColor.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Circle to Ask Interactive Screen Selection Overlay (triggered from More -> Circle)
        if (isCircleOverlayActive && screenshot != null) {
            ScreenToSelectOverlay(
                screenshot = screenshot!!,
                onRegionSelected = { promptForRegion ->
                    isCircleOverlayActive = false
                    viewModel.submitQuery(
                        chipLabel = null,
                        customInput = promptForRegion,
                        sendOrigin = sendButtonCenterOffset
                    )
                },
                onDismiss = { isCircleOverlayActive = false }
            )
        }

        // Suite 1 Part A: Prompt Wand Before & After Sheet inside Spark Everywhere
        if (showPromptWandSheet) {
            PromptWandSheet(
                originalDraft = inputText,
                onDismiss = { showPromptWandSheet = false },
                onApplyPrompt = { improved ->
                    showPromptWandSheet = false
                    inputText = improved
                }
            )
        }
    }
}

/**
 * PART B: Above the card, ONE chip row:
 * 1) Screen thumbnail chip (`x` removes it; long-press retakes it; no separate Retake button)
 * 2) Up to 3 smart chips chosen by the foreground app (default: Explain, Summarize, Translate)
 * 3) "More" chip that opens a popover with Read screen, Find actions, and Circle
 * Chips are never cut off: single line, horizontal scroll with a fade mask on the edges.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SparkSingleChipRowAboveCard(
    hasScreenContext: Boolean,
    screenshot: InMemoryScreenshot?,
    smartChips: List<String>,
    showMorePopover: Boolean,
    isDark: Boolean,
    chipFillColor: Color,
    chipBorderColor: Color,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    onScreenChipClick: () -> Unit,
    onScreenChipLongPressRetake: () -> Unit,
    onDismissScreenContext: () -> Unit,
    onSmartChipClick: (String) -> Unit,
    onMoreChipClick: () -> Unit,
    onDismissMorePopover: () -> Unit,
    onReadScreenClick: () -> Unit,
    onFindActionsClick: () -> Unit,
    onCircleClick: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val pillShape = remember { SquircleShape(percent = 50, smoothing = 0.6f) }
    val popoverShape = remember { SquircleShape(cornerRadius = 18.dp, smoothing = 0.6f) }

    val canScrollLeft = scrollState.value > 4
    val canScrollRight = scrollState.value < (scrollState.maxValue - 4)

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val fadeWidthPx = 24.dp.toPx()
                    if (canScrollLeft && size.width > fadeWidthPx * 2f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = 0f,
                                endX = fadeWidthPx
                            ),
                            size = Size(fadeWidthPx, size.height),
                            blendMode = BlendMode.DstIn
                        )
                    }
                    if (canScrollRight && size.width > fadeWidthPx * 2f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = size.width - fadeWidthPx,
                                endX = size.width
                            ),
                            topLeft = Offset(size.width - fadeWidthPx, 0f),
                            size = Size(fadeWidthPx, size.height),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
                .horizontalScroll(scrollState)
                .padding(vertical = 2.dp)
                .testTag("spark_assistant_chip_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1) Screen thumbnail chip (`x` removes it, long-press retakes it; no separate Retake button)
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .sparkLayeredShadow(shape = pillShape, isDark = isDark)
                    .surface(
                        shape = pillShape,
                        fill = chipFillColor,
                        border = BorderStroke(1.dp, chipBorderColor)
                    )
                    .combinedClickable(
                        onClick = onScreenChipClick,
                        onLongClick = onScreenChipLongPressRetake
                    )
                    .padding(start = if (screenshot != null && hasScreenContext) 6.dp else 12.dp, end = if (hasScreenContext) 8.dp else 12.dp)
                    .testTag("spark_assistant_screen_context_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (screenshot != null && hasScreenContext && !screenshot.previewBitmap.isRecycled) {
                    Image(
                        bitmap = screenshot.previewBitmap.asImageBitmap(),
                        contentDescription = "Screen thumbnail (long-press to retake)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 20.dp, height = 24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(0.5.dp, chipBorderColor, RoundedCornerShape(6.dp))
                    )
                }
                Text(
                    text = if (hasScreenContext) "This screen" else "Attach screen",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = primaryTextColor,
                    maxLines = 1,
                    softWrap = false
                )
                if (hasScreenContext) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismissScreenContext)
                            .semantics { contentDescription = "Remove screen context" }
                            .testTag("spark_assistant_dismiss_screen_context"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove screen context",
                            tint = secondaryTextColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // 2) Up to 3 smart chips chosen by the foreground app (default: Explain, Summarize, Translate)
            smartChips.forEach { label ->
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .sparkLayeredShadow(shape = pillShape, isDark = isDark)
                        .surface(
                            shape = pillShape,
                            fill = chipFillColor,
                            border = BorderStroke(1.dp, chipBorderColor)
                        )
                        .glassPress(onClick = { onSmartChipClick(label) })
                        .padding(horizontal = 14.dp)
                        .testTag("spark_assistant_chip_${label.lowercase().replace(' ', '_')}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = primaryTextColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // 3) "More" chip that opens a popover with Read screen, Find actions, and Circle
            Box {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .sparkLayeredShadow(shape = pillShape, isDark = isDark)
                        .surface(
                            shape = pillShape,
                            fill = chipFillColor,
                            border = BorderStroke(1.dp, chipBorderColor)
                        )
                        .glassPress(onClick = onMoreChipClick)
                        .padding(horizontal = 13.dp)
                        .testTag("spark_assistant_chip_more"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = null,
                        tint = primaryTextColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "More",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = primaryTextColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                DropdownMenu(
                    expanded = showMorePopover,
                    onDismissRequest = onDismissMorePopover,
                    shape = popoverShape,
                    containerColor = chipFillColor,
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, chipBorderColor),
                    modifier = Modifier.testTag("spark_assistant_more_popover")
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Read screen",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                                color = primaryTextColor
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.RecordVoiceOver,
                                contentDescription = null,
                                tint = primaryTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = onReadScreenClick,
                        modifier = Modifier.testTag("more_popover_read_screen")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Find actions",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                                color = primaryTextColor
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.FindInPage,
                                contentDescription = null,
                                tint = primaryTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = onFindActionsClick,
                        modifier = Modifier.testTag("more_popover_find_actions")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Circle",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                                color = primaryTextColor
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.CenterFocusStrong,
                                contentDescription = null,
                                tint = primaryTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = onCircleClick,
                        modifier = Modifier.testTag("more_popover_circle")
                    )
                }
            }
        }
    }
}

/**
 * Live waveform rendered directly inside the input field while listening (no idle orb, no drag handle).
 */
@Composable
private fun LiveFieldWaveformBars(
    amplitude: Float,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liveFieldWave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283185f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liveWavePhase"
    )

    Canvas(modifier = modifier) {
        val barCount = 9
        val spacingPx = 3.dp.toPx()
        val totalSpacing = spacingPx * (barCount - 1)
        val barWidthPx = ((size.width - totalSpacing) / barCount).coerceAtLeast(2.dp.toPx())
        val centerY = size.height * 0.5f
        val effectiveAmp = amplitude.coerceIn(0.12f, 1f)

        for (i in 0 until barCount) {
            val wave = 0.35f + 0.65f * abs(sin(phase + i * 0.65f))
            val frac = (0.22f + 0.78f * effectiveAmp * wave).coerceIn(0.18f, 1f)
            val barH = (size.height * frac).coerceAtLeast(4.dp.toPx())
            val x = i * (barWidthPx + spacingPx)
            drawRoundRect(
                color = barColor.copy(alpha = 0.85f),
                topLeft = Offset(x, centerY - barH * 0.5f),
                size = Size(barWidthPx, barH),
                cornerRadius = CornerRadius(barWidthPx * 0.5f, barWidthPx * 0.5f)
            )
        }
    }
}

/**
 * PART C & D: Answer section inside the white card:
 * - Listen pill at the top of each answer (paused by default; tap toggles play/pause; long-press cycles speed 1x, 1.25x, 1.5x)
 * - "Open in chat" button that opens the saved conversation in Chats
 * - Copy & Clear buttons
 */
@Composable
private fun SparkCleanAnswerSection(
    uiState: QuickAskState,
    answerMessageId: String,
    isDark: Boolean,
    innerShape: SquircleShape,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    deviceCard: com.example.data.engine.StructuredCard.DeviceControlCard? = null,
    onDevicePrompt: ((String) -> Unit)? = null,
    onCopyAnswer: (String) -> Unit,
    onOpenInChatClick: () -> Unit,
    onClearAnswer: () -> Unit
) {
    val scrollState = rememberScrollState()
    val pillShape = remember { SquircleShape(percent = 50, smoothing = 0.6f) }
    val innerFill = if (isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFF8FAFC)
    val innerBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E7EB)

    val answerText = when (uiState) {
        is QuickAskState.Streaming -> uiState.text
        is QuickAskState.Success -> uiState.text
        else -> ""
    }
    val sources: List<WebSourceChip> = when (uiState) {
        is QuickAskState.Streaming -> uiState.sources
        is QuickAskState.Success -> uiState.sources
        else -> emptyList()
    }
    val isAnswerComplete = uiState is QuickAskState.Success

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
            .surface(
                shape = innerShape,
                fill = innerFill,
                border = BorderStroke(1.dp, innerBorder)
            )
            .padding(12.dp)
            .testTag("spark_assistant_answer_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top header of the answer: Listen pill on the left; Open in chat, Copy, Close on the right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (answerText.isNotBlank()) {
                SparkListenPill(
                    messageId = answerMessageId,
                    fullText = answerText,
                    isAnswerComplete = isAnswerComplete,
                    isDark = isDark
                )
            } else {
                Text(
                    text = if (uiState is QuickAskState.Error) "Spark" else "Thinking...",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = secondaryTextColor
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (answerText.isNotBlank()) {
                    // Open in chat pill
                    Row(
                        modifier = Modifier
                            .height(28.dp)
                            .surface(
                                shape = pillShape,
                                fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
                                border = BorderStroke(1.dp, innerBorder)
                            )
                            .glassPress(onClick = onOpenInChatClick)
                            .padding(horizontal = 10.dp)
                            .testTag("spark_assistant_open_in_chat_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open in chat",
                            tint = primaryTextColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Open in chat",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = primaryTextColor,
                            maxLines = 1
                        )
                    }

                    // Copy button
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .surface(
                                shape = CircleShape,
                                fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
                                border = BorderStroke(1.dp, innerBorder)
                            )
                            .glassPress(onClick = { onCopyAnswer(answerText) })
                            .semantics { contentDescription = "Copy answer" }
                            .testTag("spark_assistant_copy_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy answer",
                            tint = primaryTextColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                // Clear / close answer button
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .surface(
                            shape = CircleShape,
                            fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
                            border = BorderStroke(1.dp, innerBorder)
                        )
                        .glassPress(onClick = onClearAnswer)
                        .semantics { contentDescription = "Clear answer" }
                        .testTag("spark_assistant_clear_answer_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear answer",
                        tint = secondaryTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Body content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (uiState) {
                is QuickAskState.Thinking -> {
                    SparkFourDotThinkingIndicator(
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                is QuickAskState.Streaming, is QuickAskState.Success -> {
                    MarkdownTextContent(
                        markdown = answerText,
                        isStreaming = uiState is QuickAskState.Streaming,
                        isLightTheme = !isDark,
                        textColor = primaryTextColor
                    )
                    if (sources.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sources.take(4).forEach { src ->
                                Box(
                                    modifier = Modifier
                                        .surface(
                                            shape = pillShape,
                                            fill = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White,
                                            border = BorderStroke(1.dp, innerBorder)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = src.title.ifBlank { src.domain }.take(28),
                                        fontFamily = InterFont,
                                        fontSize = 11.sp,
                                        color = secondaryTextColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                is QuickAskState.Error -> {
                    Text(
                        text = uiState.message,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = Color(0xFFDC2626)
                    )
                }
                QuickAskState.Idle -> {}
            }

            if (deviceCard != null) {
                com.example.ui.screens.main.DeviceControlCardUi(
                    card = deviceCard,
                    onActionPrompt = onDevicePrompt
                )
            }
        }
    }
}

@Composable
private fun ImportedAttachmentChip(
    attachment: HomeAttachment,
    innerShape: SquircleShape,
    isDark: Boolean,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    onRemove: () -> Unit
) {
    val borderColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E7EB)
    Row(
        modifier = Modifier
            .height(34.dp)
            .surface(
                shape = innerShape,
                fill = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F4F6),
                border = BorderStroke(1.dp, borderColor)
            )
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (attachment.isImage) {
            SubcomposeAsyncImage(
                model = attachment.uri,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(5.dp))
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = null,
                tint = secondaryTextColor,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = attachment.name.take(18),
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = primaryTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove attachment",
                tint = secondaryTextColor,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Spark AI Answer", text))
    } catch (_: Exception) {
    }
}

/**
 * Interactive "Circle" region selector triggered from the "More" chip popover.
 */
@Composable
fun ScreenToSelectOverlay(
    screenshot: InMemoryScreenshot,
    onRegionSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var canvasWidth by remember { mutableFloatStateOf(1f) }
    var canvasHeight by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onDismiss() })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        dragStart = offset
                        dragEnd = offset
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragEnd = change.position
                    },
                    onDragEnd = {
                        val s = dragStart
                        val e = dragEnd
                        if (s != null && e != null) {
                            val leftPct = ((min(s.x, e.x) / canvasWidth) * 100).toInt().coerceIn(0, 100)
                            val topPct = ((min(s.y, e.y) / canvasHeight) * 100).toInt().coerceIn(0, 100)
                            val rightPct = ((max(s.x, e.x) / canvasWidth) * 100).toInt().coerceIn(0, 100)
                            val bottomPct = ((max(s.y, e.y) / canvasHeight) * 100).toInt().coerceIn(0, 100)
                            onRegionSelected(
                                "Focus on the selected screen region ($leftPct%..$rightPct% horizontal, $topPct%..$bottomPct% vertical): explain or identify what is inside this area."
                            )
                        }
                    }
                )
            }
            .testTag("spark_circle_to_select_overlay")
    ) {
        if (!screenshot.previewBitmap.isRecycled) {
            Image(
                bitmap = screenshot.previewBitmap.asImageBitmap(),
                contentDescription = "Drag to select screen area",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            canvasWidth = size.width.coerceAtLeast(1f)
            canvasHeight = size.height.coerceAtLeast(1f)
            val s = dragStart
            val e = dragEnd
            if (s != null && e != null) {
                val topLeft = Offset(min(s.x, e.x), min(s.y, e.y))
                val rectSize = Size(abs(e.x - s.x).coerceAtLeast(8f), abs(e.y - s.y).coerceAtLeast(8f))
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .surface(
                    shape = SquircleShape(percent = 50, smoothing = 0.6f),
                    fill = Color.White.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, Color(0x140F172A))
                )
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Drag over any area on screen to ask Spark",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Color(0xFF0B0B0F)
            )
        }
    }
}
