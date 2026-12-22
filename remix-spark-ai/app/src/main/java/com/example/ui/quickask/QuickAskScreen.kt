package com.example.ui.quickask

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.assistant.SparkBackHandler
import com.example.ui.components.GlassLevel
import com.example.ui.components.GlassSurface
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.screens.main.MarkdownTextContent
import com.example.ui.screens.main.PressScaleBox
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics

/**
 * Core Quick Ask Bottom Sheet UI:
 * - Slides up over dimmed / blurred background
 * - Content card (selected text, link preview, or attachment thumbnails)
 * - Chips by content type
 * - "Ask something else..." input field
 * - Full-width markdown streaming answer area (max 60% screen height)
 * - Copy, Open in chat, Close, and Replace buttons
 */
@Composable
fun QuickAskScreen(
    viewModel: QuickAskViewModel,
    onClose: () -> Unit,
    onOpenInChat: (sessionId: String?, prompt: String?, answer: String?) -> Unit,
    onReplaceText: (replacementText: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val maxAnswerHeight = (configuration.screenHeightDp * 0.60f).dp

    SparkBackHandler(enabled = true, onBack = onClose)

    val contentType by viewModel.contentType.collectAsStateWithLifecycle()
    val materialText by viewModel.materialText.collectAsStateWithLifecycle()
    val materialUrls by viewModel.materialUrls.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val isReadOnly by viewModel.isReadOnly.collectAsStateWithLifecycle()
    val lastSelectedAction by viewModel.lastSelectedAction.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val savedSessionId by viewModel.savedSessionId.collectAsStateWithLifecycle()

    var customInputText by remember { mutableStateOf("") }
    var copiedRecently by remember { mutableStateOf(false) }

    val docImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addImportedUris(uris)
        }
    }

    val chips = remember(contentType) {
        viewModel.getChipsForCurrentContent()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .testTag("quick_ask_root"),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Single Thick Glass Bottom Sheet
        GlassSurface(
            level = GlassLevel.THICK,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // Consume taps inside sheet
                )
                .testTag("quick_ask_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.35f))
                        .align(Alignment.CenterHorizontally)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Header: Mini Orb + "Ask Spark" + Close Ghost Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OrbView(size = 30.dp, style = OrbStyle.CHAT)
                        Column {
                            Text(
                                text = "Ask Spark",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.5.sp,
                                color = Color.White
                            )
                            Text(
                                text = when (contentType) {
                                    QuickAskContentType.LINK -> "Web Link Analysis"
                                    QuickAskContentType.IMAGE -> "Visual Intelligence"
                                    QuickAskContentType.DOCUMENT -> "Document Analysis"
                                    QuickAskContentType.TEXT -> if (!isReadOnly) "Editable Text Assistant" else "Instant Text Assistant"
                                },
                                fontFamily = PlusJakartaSans,
                                fontSize = 11.5.sp,
                                color = Color(0xFF7DD3FC)
                            )
                        }
                    }

                    PressScaleBox(
                        onClick = {
                            SparkHaptics.tick(context)
                            onClose()
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Content Card: Preview of incoming material
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x280E273E))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    when {
                        attachments.isNotEmpty() -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                attachments.forEach { attachment ->
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                    ) {
                                        if (attachment.isImage) {
                                            AsyncImage(
                                                model = attachment.uri,
                                                contentDescription = attachment.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier.fillMaxSize().padding(4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = "DOC",
                                                    fontFamily = PlusJakartaSans,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = Color(0xFF38BDF8)
                                                )
                                                Text(
                                                    text = attachment.name,
                                                    fontFamily = PlusJakartaSans,
                                                    fontSize = 8.sp,
                                                    color = Color.White.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (materialText.isNotBlank()) {
                                    Text(
                                        text = materialText,
                                        fontFamily = PlusJakartaSans,
                                        fontSize = 12.5.sp,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                }
                            }
                        }
                        contentType == QuickAskContentType.LINK && materialUrls.isNotEmpty() -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = materialUrls.first(),
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = Color(0xFF93C5FD),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = materialText.ifBlank { "Ask a question..." },
                                fontFamily = PlusJakartaSans,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Chips Row by Content Type
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    chips.forEach { chipTitle ->
                        val isSelected = chipTitle == lastSelectedAction
                        PressScaleBox(
                            onClick = {
                                SparkHaptics.tick(context)
                                viewModel.executeAction(chipTitle)
                            },
                            pressedScale = 0.95f,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("quick_chip_${chipTitle.lowercase().replace(" ", "_")}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        if (isSelected) {
                                            Brush.horizontalGradient(listOf(Color(0xFF0284C7), Color(0xFF2563EB)))
                                        } else {
                                            Brush.linearGradient(listOf(Color(0x330E273E), Color(0x221E3A8A)))
                                        }
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color(0xFF7DD3FC) else Color.White.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = chipTitle,
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = if (isSelected) Color.White else Color(0xFFE2E8F0)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // "Ask something else..." input field + [+] import doc/image button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xD9141417))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PressScaleBox(
                        onClick = {
                            SparkHaptics.tick(context)
                            docImagePicker.launch(
                                arrayOf("image/*", "application/pdf", "text/plain")
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("quick_ask_import_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Import document or image",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    BasicTextField(
                        value = customInputText,
                        onValueChange = { customInputText = it },
                        textStyle = TextStyle(
                            fontFamily = PlusJakartaSans,
                            fontSize = 13.5.sp,
                            color = Color.White
                        ),
                        cursorBrush = SolidColor(Color(0xFF38BDF8)),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_ask_custom_input"),
                        decorationBox = { innerTextField ->
                            if (customInputText.isEmpty()) {
                                Text(
                                    text = "Ask something else…",
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 13.sp,
                                    color = Color.White.copy(alpha = 0.45f)
                                )
                            }
                            innerTextField()
                        }
                    )

                    if (customInputText.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        PressScaleBox(
                            onClick = {
                                SparkHaptics.soft(context)
                                viewModel.executeAction("Custom", customInputText)
                                customInputText = ""
                            },
                            shape = CircleShape,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Color(0xFF0284C7)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Send",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Answer Area: max 60% of screen height, scrollable
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxAnswerHeight)
                ) {
                    when (val state = uiState) {
                        QuickAskState.Idle -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tap any action above to analyze instantly",
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 13.sp,
                                    color = Color.White.copy(alpha = 0.50f)
                                )
                            }
                        }
                        QuickAskState.Thinking -> {
                            QuickAskLoadingSkeleton()
                        }
                        is QuickAskState.Streaming -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                MarkdownTextContent(
                                    markdown = state.text,
                                    isStreaming = true
                                )
                            }
                        }
                        is QuickAskState.Success -> {
                            val answerText = state.text
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                MarkdownTextContent(
                                    markdown = answerText,
                                    isStreaming = false
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Bottom Action Buttons: Copy, Open in chat, Close, and Replace
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Copy Button
                                        PressScaleBox(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(ClipData.newPlainText("Spark AI Answer", answerText))
                                                SparkHaptics.success(context)
                                                copiedRecently = true
                                            },
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (copiedRecently) Icons.Default.Check else Icons.Default.ContentCopy,
                                                    contentDescription = "Copy",
                                                    tint = if (copiedRecently) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = if (copiedRecently) "Copied" else "Copy",
                                                    fontFamily = PlusJakartaSans,
                                                    fontSize = 12.sp,
                                                    color = Color.White
                                                )
                                            }
                                        }

                                        // Open in Chat Button
                                        PressScaleBox(
                                            onClick = {
                                                SparkHaptics.tick(context)
                                                onOpenInChat(
                                                    savedSessionId,
                                                    materialText,
                                                    answerText
                                                )
                                            },
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                                    contentDescription = "Open in chat",
                                                    tint = Color(0xFF38BDF8),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Open in chat",
                                                    fontFamily = PlusJakartaSans,
                                                    fontSize = 12.sp,
                                                    color = Color(0xFFBAE6FD)
                                                )
                                            }
                                        }
                                    }

                                    // Replace Button (Shown only if came from editable field and action was Rewrite or Fix grammar)
                                    val canReplace = !isReadOnly && (lastSelectedAction == "Rewrite" || lastSelectedAction == "Fix grammar")
                                    if (canReplace) {
                                        PressScaleBox(
                                            onClick = {
                                                SparkHaptics.success(context)
                                                onReplaceText(answerText)
                                            },
                                            isPrimaryGradient = true,
                                            shape = RoundedCornerShape(18.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(
                                                        Brush.horizontalGradient(listOf(Color(0xFF0284C7), Color(0xFF2563EB)))
                                                    )
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.FindReplace,
                                                    contentDescription = "Replace",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Replace",
                                                    fontFamily = PlusJakartaSans,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.5.sp,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is QuickAskState.Error -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Error",
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = state.message,
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 13.sp,
                                    color = Color(0xFFFCA5A5),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAskLoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "quick_ask_skeleton")
    val shimmerAlpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.70f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = shimmerAlpha))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = shimmerAlpha * 0.8f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.65f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = shimmerAlpha * 0.6f))
        )
    }
}
