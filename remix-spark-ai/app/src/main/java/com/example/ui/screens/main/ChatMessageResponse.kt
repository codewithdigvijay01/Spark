package com.example.ui.screens.main

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.CleanSourcesResult
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.imagegen.GeneratedImageItem
import com.example.data.smartinput.SmartInputEngine
import com.example.data.study.HomeworkSolutionPayload
import com.example.ui.components.HomeworkStepperCard
import com.example.ui.components.LinkThreadCard
import com.example.ui.components.SparkChatMotion
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.screens.main.output.SparkRichMessageContent
import com.example.ui.screens.main.output.SparkSourcesAndSummarySheetV2
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.util.SparkHaptics
import com.example.util.UiPrefsState
import java.io.File
import kotlinx.coroutines.launch

@Composable
internal fun ChatMessageResponse(
    message: ChatMessage,
    isLatestMessage: Boolean,
    isThinkingState: Boolean,
    bubbleChatTier: ResolvedMotionTier,
    uiPrefs: UiPrefsState,
    cleanedSourcesResult: CleanSourcesResult,
    markdownRevealState: SparkMarkdownRevealState?,
    selectionClearNonce: Int,
    isUserTyping: Boolean,
    lastUserPrompt: String,
    allowCodeToggleInUiPreview: Boolean,
    onAskQuotedSelection: (String) -> Unit,
    onSendStructuredReply: (visible: String, wire: String) -> Unit,
    onFocusComposerWithPrompt: (String) -> Unit,
    onOpenBuildWorkspace: (String) -> Unit,
    onFollowUpChipClick: (String) -> Unit,
    onRetry: () -> Unit,
    onToast: (String) -> Unit,
    onRelay: () -> Unit = {}
) {
    val tokens = LocalSparkTokens.current
    val rowContext = LocalContext.current
    val cleanedSources = cleanedSourcesResult.cleaned
    val hiddenJunkSources = cleanedSourcesResult.hiddenJunk
    var showMessageSourcesSheet by remember(message.id) { mutableStateOf(false) }
    var sourcesSheetHighlightIndex by remember(message.id) { mutableStateOf<Int?>(null) }

    if (showMessageSourcesSheet && cleanedSources.isNotEmpty()) {
        val (sheetTitle, _) = SparkSourceFilter.buildToolStateActivityTitle(
            isRunning = message.isStreaming,
            sourceCount = cleanedSources.size,
            stepCount = 0,
            usedWebSearch = message.usedWebSearch || cleanedSources.isNotEmpty()
        )
        SparkSourcesAndSummarySheetV2(
            title = sheetTitle,
            answerText = message.text,
            steps = emptyList(),
            sources = cleanedSources,
            hiddenJunkSources = hiddenJunkSources,
            initialTab = 2,
            highlightedSourceIndex = sourcesSheetHighlightIndex,
            onDismiss = { showMessageSourcesSheet = false },
            onOpenUrl = { url ->
                try {
                    rowContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {}
            }
        )
    }

    if (message.errorText != null) {
        // Preserve any partial streamed response above the error banner so zero content is lost
        if (message.text.isNotBlank()) {
            SparkRichMessageContent(
                rawText = message.text,
                isStreaming = false,
                enhancedAnimation = false,
                isLightTheme = !tokens.isDark,
                textColor = if (tokens.isDark) Color(0xFFF2F4F8) else Color(0xFF252525),
                selectionClearNonce = selectionClearNonce,
                sources = cleanedSources,
                applyInternalTextPadding = true,
                isLastMessage = isLatestMessage,
                isUserTyping = isUserTyping,
                lastUserPrompt = lastUserPrompt,
                messageId = message.id,
                revealState = markdownRevealState,
                allowCodeToggleInUiPreview = allowCodeToggleInUiPreview,
                onAskSelection = onAskQuotedSelection,
                onSendStructuredReply = onSendStructuredReply,
                onOpenUrl = { url ->
                    try {
                        rowContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {}
                },
                onOpenSourcesSheet = { highlightIdx ->
                    sourcesSheetHighlightIndex = highlightIdx
                    showMessageSourcesSheet = true
                },
                onFocusComposerWithPrompt = onFocusComposerWithPrompt,
                onRetryMessage = onRetry,
                onToast = onToast
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        // Error banner: Clean card with red dot and Retry button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(SquircleShape(16.dp))
                .sparkHomeGlass(tokens = tokens, shape = SquircleShape(16.dp))
                .border(1.dp, tokens.danger.copy(alpha = 0.25f), SquircleShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("ai_message_error_banner"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tokens.danger)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message.errorText,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                color = tokens.danger,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            PressScaleBox(
                onClick = onRetry,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("retry_message_button")
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (tokens.isDark) tokens.danger.copy(alpha = 0.14f) else Color.White)
                        .border(1.dp, tokens.danger.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Retry",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = tokens.danger
                    )
                }
            }
        }
        if (isLatestMessage && message.text.isBlank() && !message.usedWebSearch &&
            message.selectedTool == null && com.example.data.gemini.SparkChatRelay.eligible(message.errorText)) {
            var offered by remember(message.id) { mutableStateOf(false) }
            var confirm by remember(message.id) { mutableStateOf(false) }
            LaunchedEffect(message.id) {
                offered = runCatching { com.example.data.gemini.SparkChatRelay.available() }.getOrDefault(false)
            }
            if (offered) androidx.compose.material3.TextButton(onClick = { confirm = true }) {
                Text("Retry with Gemini via OpenRouter", color = tokens.text)
            }
            if (confirm) androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Send this message once?") },
                text = { Text("Only the last text message will be sent to Gemini 2.5 Flash-Lite through OpenRouter. This can cost the server owner up to USD 0.01. Do not send personal or confidential information.") },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { confirm = false; onRelay() }) { Text("Send once") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancel") } }
            )
        }
    } else if (!isThinkingState) {
        val parsedGeneratedImage = remember(message.messageType, message.attachmentsMetaJson) {
            if (message.messageType == "generated_image") {
                parseGeneratedImageFromMeta(message.attachmentsMetaJson)
            } else null
        }
        if (parsedGeneratedImage != null) {
            ChatInlineGeneratedImageCard(
                item = parsedGeneratedImage,
                onRegenerate = onRetry,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }

        // Suite 1 Part B: Render Link Card in thread if present
        val parsedLinkCard = remember(message.attachmentsMetaJson) {
            SmartInputEngine.parseLinkCardFromMeta(message.attachmentsMetaJson)
        }
        if (parsedLinkCard != null) {
            LinkThreadCard(
                linkEntry = parsedLinkCard,
                onActionChipClick = { chipPrompt -> onFollowUpChipClick(chipPrompt) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }

        // Suite 2 Part A: Render Step Reveal Homework Stepper Card if messageType == "homework_stepper"
        val parsedHomeworkPayload = remember(message.messageType, message.variantsJson) {
            if (message.messageType == "homework_stepper") {
                HomeworkSolutionPayload.fromJsonString(message.variantsJson)
            } else null
        }
        if (parsedHomeworkPayload != null && parsedHomeworkPayload.steps.isNotEmpty()) {
            HomeworkStepperCard(
                payload = parsedHomeworkPayload,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        } else if (message.text.isNotBlank() && parsedGeneratedImage == null) {
            if (message.structuredPayload != null && !message.isStreaming) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HorizontalProductImageCarousel(
                        payload = message.structuredPayload
                    )
                }
            }
            // Streaming text appears smoothly in batched 28ms chunks (zero per-character recomposition)
            val batchedMarkdownText = com.example.ui.screens.customize.rememberBatchedStreamingText(
                rawText = message.text,
                isStreaming = message.isStreaming,
                batchMs = SparkChatMotion.STREAM_BATCH_WINDOW_MS
            )
            Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                SparkRichMessageContent(
                    rawText = batchedMarkdownText,
                    isStreaming = message.isStreaming,
                    enhancedAnimation = bubbleChatTier != ResolvedMotionTier.OFF &&
                        uiPrefs.enhancedResponseAnimation && !uiPrefs.reduceMotion && !uiPrefs.batteryFriendlyMode,
                    isLightTheme = !tokens.isDark,
                    textColor = if (tokens.isDark) Color(0xFFF2F4F8) else Color(0xFF252525),
                    selectionClearNonce = selectionClearNonce,
                    sources = cleanedSources,
                    applyInternalTextPadding = true,
                    isLastMessage = isLatestMessage,
                    isUserTyping = isUserTyping,
                    lastUserPrompt = lastUserPrompt,
                    messageId = message.id,
                    revealState = markdownRevealState,
                    allowCodeToggleInUiPreview = allowCodeToggleInUiPreview,
                    onAskSelection = onAskQuotedSelection,
                    onSendStructuredReply = onSendStructuredReply,
                    onOpenUrl = { url ->
                        try {
                            rowContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {}
                    },
                    onOpenSourcesSheet = { highlightIdx ->
                        sourcesSheetHighlightIndex = highlightIdx
                        showMessageSourcesSheet = true
                    },
                    onFocusComposerWithPrompt = onFocusComposerWithPrompt,
                    onRetryMessage = onRetry,
                    onToast = onToast
                )
            }
        }

        // Build handoff CTA ("Open in Build") for full multi-file project prompts
        if (message.messageType == "build_handoff" && !message.isStreaming) {
            val handoffPrompt = remember(message.variantsJson) {
                runCatching {
                    org.json.JSONObject(message.variantsJson).optString("handoffPrompt").trim()
                }.getOrDefault("")
            }
            if (handoffPrompt.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PressScaleBox(
                        onClick = {
                            SparkHaptics.confirm(null, rowContext)
                            onOpenBuildWorkspace(handoffPrompt)
                        },
                        shape = SquircleShape(14.dp),
                        modifier = Modifier.testTag("open_in_build_handoff_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(SquircleShape(14.dp))
                                .background(tokens.accentStart)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open in Build",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Open in Build",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // 4, 5, 6, 7 & 8. STRUCTURED RESPONSE CARDS (Product, Comparison, Statistics, Chart, Timeline, Progress, Info, Sources)
        if (message.structuredPayload != null && !message.isStreaming) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                StructuredResponseCardsSection(
                    payload = message.structuredPayload,
                    onDevicePrompt = onFollowUpChipClick
                )
            }
        }

        if (message.status == "interrupted") {
            if (message.text.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(SquircleShape(14.dp))
                    .sparkHomeGlass(tokens = tokens, shape = SquircleShape(14.dp))
                    .border(1.dp, tokens.hairline, SquircleShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("ai_message_interrupted_banner"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Interrupted",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = tokens.secondary,
                    modifier = Modifier.weight(1f)
                )
                PressScaleBox(
                    onClick = onRetry,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("regenerate_interrupted_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (tokens.isDark) Color(0xFF1C1C20) else Color.White)
                            .border(
                                1.dp,
                                if (tokens.isDark) Color.White.copy(alpha = 0.16f) else Color(0xFFE5E7EB),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Regenerate",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (tokens.isDark) Color.White else Color(0xFF111827)
                        )
                    }
                }
            }
        }
    }
}

private fun parseGeneratedImageFromMeta(metaJson: String): GeneratedImageItem? {
    if (metaJson.isBlank() || metaJson == "[]") return null
    return try {
        val arr = org.json.JSONArray(metaJson)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("type") == "generated_image") {
                val filePath = obj.optString("filePath")
                if (filePath.isNotBlank()) {
                    return GeneratedImageItem(
                        id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                        prompt = obj.optString("prompt", "Created image"),
                        styleName = obj.optString("style", "Custom"),
                        aspectRatio = obj.optString("aspectRatio", "1:1"),
                        filePath = filePath,
                        createdAt = obj.optLong("timestamp", System.currentTimeMillis()),
                        width = obj.optInt("width", 1024),
                        height = obj.optInt("height", 1024)
                    )
                }
            }
        }
        null
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun ChatInlineGeneratedImageCard(
    item: GeneratedImageItem,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var bitmap by remember(item.filePath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var showFullscreen by remember { mutableStateOf(false) }
    val ratioFloat = remember(item.aspectRatio) {
        com.example.ui.screens.imagegen.resolveAspectRatioFloat(item.aspectRatio)
    }

    LaunchedEffect(item.filePath) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val file = File(item.filePath)
            if (file.exists()) {
                val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                android.graphics.BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
                var sampleSize = 1
                val maxDim = 1024
                while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                    sampleSize *= 2
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sampleSize.coerceAtLeast(1)
                }
                bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            }
        }
    }

    val saveImageToDevice = {
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val srcFile = File(item.filePath)
                if (srcFile.exists()) {
                    val fileName = "spark_imagine_${item.timestamp}.jpg"
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        val values = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fileName)
                            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(
                                android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                                android.os.Environment.DIRECTORY_PICTURES + "/SparkAI"
                            )
                            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val resolver = context.contentResolver
                        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            resolver.openOutputStream(uri)?.use { out ->
                                java.io.FileInputStream(srcFile).use { input -> input.copyTo(out) }
                            }
                            values.clear()
                            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                        }
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context,
                            "Saved to Pictures/SparkAI/$fileName",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    val shareImage = {
        com.example.data.imagegen.ImageGalleryRepository(context).shareImage(item)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_inline_generated_image_card")
    ) {
        val cardShape = RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratioFloat)
                .clip(cardShape)
                .background(com.example.ui.components.SparkTokens.secondaryBg(), cardShape)
                .border(1.dp, com.example.ui.components.SparkTokens.border(), cardShape)
                .clickable { showFullscreen = true }
        ) {
            bitmap?.let { bmp ->
                androidx.compose.foundation.Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.prompt,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.SparkPillButton(
                text = "Save",
                onClick = { saveImageToDevice() },
                style = com.example.ui.components.SparkPillStyle.Secondary,
                visualHeight = 34.dp,
                testTag = "chat_image_save_button"
            )
            com.example.ui.components.SparkPillButton(
                text = "Share",
                onClick = { shareImage() },
                style = com.example.ui.components.SparkPillStyle.Secondary,
                visualHeight = 34.dp,
                testTag = "chat_image_share_button"
            )
            com.example.ui.components.SparkPillButton(
                text = "Regenerate",
                onClick = onRegenerate,
                style = com.example.ui.components.SparkPillStyle.Secondary,
                visualHeight = 34.dp,
                testTag = "chat_image_regenerate_button"
            )
        }
    }

    if (showFullscreen) {
        com.example.ui.screens.imagegen.ImageDetailDialog(
            item = item,
            onDismiss = { showFullscreen = false },
            onSave = { saveImageToDevice() },
            onShare = { shareImage() },
            onDelete = { showFullscreen = false },
            onAskInChat = { showFullscreen = false }
        )
    }
}
