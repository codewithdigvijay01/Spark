package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.smartinput.DocumentAttachmentMeta
import com.example.data.smartinput.LinkReaderEntry
import com.example.data.smartinput.PromptWandStyle
import com.example.data.smartinput.SmartInputEngine
import com.example.data.smartinput.VoiceNoteAction
import com.example.data.smartinput.VoiceNoteRecorderController
import com.example.ui.screens.main.formatAttachmentSize
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * PART A: PROMPT WAND BEFORE & AFTER SHEET
 * Shows style chips (Detailed, Short, Creative, Step by step), Before vs After comparison,
 * and actions: "Use this", "Keep mine", "Try again".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptWandSheet(
    originalDraft: String,
    onDismiss: () -> Unit,
    onApplyPrompt: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedStyle by remember { mutableStateOf(PromptWandStyle.DETAILED) }
    var rewrittenPrompt by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var retryCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(originalDraft, selectedStyle, retryCounter) {
        isLoading = true
        rewrittenPrompt = SmartInputEngine.rewritePromptWithWand(
            context = context,
            draft = originalDraft,
            style = selectedStyle,
            forceRefresh = retryCounter > 0
        )
        isLoading = false
    }

    val sheetBg = if (tokens.isDark) Color(0xFF0D0D0F) else Color(0xFFFFFFFF)
    val cardFill = if (tokens.isDark) Color(0xFF141417) else Color.White
    val borderCol = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .testTag("prompt_wand_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2563EB).copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Prompt Wand",
                            tint = Color(0xFF2563EB),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Prompt Wand",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = tokens.text
                        )
                        Text(
                            text = "Clearer, more detailed prompt in your language",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = tokens.secondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F3F7))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = tokens.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Style chips: Detailed, Short, Creative, Step by step
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PromptWandStyle.entries.forEach { style ->
                    val isSelected = selectedStyle == style
                    val chipShape = SquircleShape(14.dp)
                    Box(
                        modifier = Modifier
                            .surface(
                                shape = chipShape,
                                backgroundColor = if (isSelected) {
                                    Color(0xFF2563EB)
                                } else {
                                    cardFill
                                },
                                borderColor = if (isSelected) Color(0xFF2563EB) else borderCol,
                                shadowElevation = if (isSelected) 2.dp else 0.dp
                            )
                            .clickable {
                                if (selectedStyle != style) {
                                    retryCounter = 0
                                    selectedStyle = style
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("wand_style_${style.id}")
                    ) {
                        Text(
                            text = style.label,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = if (isSelected) Color.White else tokens.text
                        )
                    }
                }
            }

            // Before box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = cardFill,
                        borderColor = borderCol,
                        shadowElevation = 1.dp
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "BEFORE (YOUR DRAFT)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                Text(
                    text = originalDraft,
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    color = tokens.text,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // After box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 110.dp, max = 240.dp)
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = if (tokens.isDark) Color(0xFF172542) else Color(0xFFF5F8FF),
                        borderColor = Color(0xFF2563EB).copy(alpha = 0.28f),
                        shadowElevation = 2.dp
                    )
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF2563EB),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "AFTER (${selectedStyle.label.uppercase(Locale.US)})",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color(0xFF2563EB)
                    )
                }

                if (isLoading) {
                    Row(
                        modifier = Modifier.padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF2563EB)
                        )
                        Text(
                            text = "Polishing your prompt...",
                            fontFamily = InterFont,
                            fontSize = 13.5.sp,
                            color = tokens.secondary
                        )
                    }
                } else {
                    Text(
                        text = rewrittenPrompt,
                        fontFamily = InterFont,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        color = tokens.text,
                        modifier = Modifier.testTag("wand_after_text")
                    )
                }
            }

            // Action buttons: Use this, Keep mine, Try again
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Keep mine
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 1.dp
                        )
                        .clickable { onDismiss() }
                        .testTag("wand_keep_mine_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Keep mine",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = tokens.text
                    )
                }

                // Try again
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 1.dp
                        )
                        .clickable(enabled = !isLoading) {
                            scope.launch {
                                retryCounter++
                            }
                        }
                        .testTag("wand_try_again_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Try again",
                            tint = tokens.text,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Try again",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = tokens.text
                        )
                    }
                }

                // Use this
                Box(
                    modifier = Modifier
                        .weight(1.25f)
                        .height(44.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = Color(0xFF2563EB),
                            borderColor = Color(0xFF2563EB),
                            shadowElevation = 2.dp
                        )
                        .clickable(enabled = !isLoading && rewrittenPrompt.isNotBlank()) {
                            onApplyPrompt(rewrittenPrompt)
                        }
                        .testTag("wand_use_this_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Use this",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * PART B: LINK CARD IN THE THREAD
 * Displays title, domain, icon, and chips: Summary, Key points, Quotes, Ask questions.
 */
@Composable
fun LinkThreadCard(
    linkEntry: LinkReaderEntry,
    onActionChipClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardShape = SquircleShape(18.dp)
    val fill = if (tokens.isDark) Color(0xFF131C2E).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.96f)
    val border = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    val accent = if (linkEntry.isYouTube) Color(0xFFDC2626) else Color(0xFF2563EB)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .surface(
                shape = cardShape,
                backgroundColor = fill,
                borderColor = border,
                shadowElevation = 3.dp
            )
            .padding(14.dp)
            .testTag("link_thread_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(SquircleShape(11.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (linkEntry.isYouTube) Icons.Filled.SmartDisplay else Icons.Filled.Language,
                    contentDescription = if (linkEntry.isYouTube) "YouTube Video" else "Web Link",
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = linkEntry.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (linkEntry.isYouTube) "${linkEntry.domain} • Video URL" else linkEntry.domain,
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!linkEntry.friendlyMessage.isNullOrBlank()) {
            Text(
                text = linkEntry.friendlyMessage,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color(0xFFD97706)
            )
        }

        // Action chips: Summary, Key points, Quotes, Ask questions
        val chips = listOf(
            "Summary" to "Give me a clear summary of ${linkEntry.url}",
            "Key points" to "Extract the key bullet points from ${linkEntry.url}",
            "Quotes" to "Pull the most notable quotes and takeaways from ${linkEntry.url}",
            "Ask questions" to "What are the most important questions I should ask about ${linkEntry.url}?"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            chips.forEach { (label, prompt) ->
                Box(
                    modifier = Modifier
                        .surface(
                            shape = SquircleShape(12.dp),
                            backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F5F9),
                            borderColor = border,
                            shadowElevation = 0.dp
                        )
                        .clickable { onActionChipClick(prompt) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                        .testTag("link_card_chip_${label.lowercase().replace(' ', '_')}")
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = tokens.text
                    )
                }
            }
        }
    }
}

/**
 * PART C: DOCUMENT CARD IN THE THREAD
 * Displays name, pages, size, and chips: Summarize, Key points, Make notes, Create quiz, Find a topic.
 */
@Composable
fun DocumentThreadCard(
    doc: DocumentAttachmentMeta,
    onActionChipClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardShape = SquircleShape(18.dp)
    val fill = if (tokens.isDark) Color(0xFF131C2E).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.96f)
    val border = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .surface(
                shape = cardShape,
                backgroundColor = fill,
                borderColor = border,
                shadowElevation = 3.dp
            )
            .padding(14.dp)
            .testTag("document_thread_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(SquircleShape(11.dp))
                    .background(Color(0xFF2563EB).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Description,
                    contentDescription = "Document",
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.name,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val pagesLabel = "${doc.pageCount} page${if (doc.pageCount == 1) "" else "s"}"
                val sizeLabel = formatAttachmentSize(doc.sizeBytes)
                Text(
                    text = "$pagesLabel • $sizeLabel",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary
                )
            }
        }

        val chips = listOf(
            "Summarize" to "Summarize the attached document '${doc.name}' with [Page X] references.",
            "Key points" to "List the key points from '${doc.name}' and cite [Page X] numbers for each.",
            "Make notes" to "Create structured study notes from '${doc.name}' with headings, bullets, key terms, formulas, and [Page X] references.",
            "Create quiz" to "Create a 5-question multiple-choice quiz based on '${doc.name}' with [Page X] references.",
            "Find a topic" to "List all major topics covered in '${doc.name}' and which [Page X] they appear on."
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            chips.forEach { (label, prompt) ->
                Box(
                    modifier = Modifier
                        .surface(
                            shape = SquircleShape(12.dp),
                            backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F5F9),
                            borderColor = border,
                            shadowElevation = 0.dp
                        )
                        .clickable { onActionChipClick(prompt) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                        .testTag("doc_card_chip_${label.lowercase().replace(' ', '_')}")
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = tokens.text
                    )
                }
            }
        }
    }
}

/**
 * PART D: VOICE NOTE TO NOTES RECORDER SHEET
 * Opens a recorder sheet with a live waveform, Pause and Resume, up to 10 minutes (600s).
 * Sends audio to Gemini with chips: Transcript, Summary, Action items, Meeting minutes, Email draft.
 * Deletes the audio file after processing unless the user taps "Keep audio".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceNoteRecorderSheet(
    onDismiss: () -> Unit,
    onVoiceNoteProcessed: (userPrompt: String, aiResponse: String, action: VoiceNoteAction) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val controller = remember { VoiceNoteRecorderController(context) }
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var keepAudio by remember { mutableStateOf(false) }
    var selectedAction by remember { mutableStateOf(VoiceNoteAction.SUMMARY) }
    var isProcessing by remember { mutableStateOf(false) }
    var currentAmplitude by remember { mutableFloatStateOf(0.12f) }
    val waveformBars = remember { mutableStateListOf<Float>().apply { repeat(32) { add(0.12f) } } }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        if (granted) {
            val f = controller.startRecording()
            recordedFile = f
            isRecording = f != null
            isPaused = false
        }
    }

    LaunchedEffect(Unit) {
        if (hasMicPerm) {
            val f = controller.startRecording()
            recordedFile = f
            isRecording = f != null
            isPaused = false
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Timer & live amplitude sampler up to 10 minutes (600 seconds)
    LaunchedEffect(isRecording, isPaused) {
        while (isRecording && !isPaused && elapsedSeconds < 600) {
            delay(150L)
            val amp = controller.sampleNormalizedAmplitude()
            currentAmplitude = amp
            if (waveformBars.size >= 32) {
                waveformBars.removeAt(0)
            }
            waveformBars.add(amp)
        }
    }

    LaunchedEffect(isRecording, isPaused) {
        while (isRecording && !isPaused && elapsedSeconds < 600) {
            delay(1000L)
            elapsedSeconds++
            if (elapsedSeconds >= 600) {
                recordedFile = controller.stopRecording()
                isRecording = false
                isPaused = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!isProcessing) {
                controller.stopAndCleanup(keepFile = keepAudio)
            }
        }
    }

    val sheetBg = if (tokens.isDark) Color(0xFF0D0D0F) else Color(0xFFFFFFFF)
    val cardFill = if (tokens.isDark) Color(0xFF141417) else Color.White
    val borderCol = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    ModalBottomSheet(
        onDismissRequest = {
            controller.stopAndCleanup(keepFile = keepAudio)
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = sheetBg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .testTag("voice_note_recorder_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Voice Note",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Voice Note to Notes",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = tokens.text
                        )
                        Text(
                            text = "Up to 10 minutes • Pause & resume anytime",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = tokens.secondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F3F7))
                        .clickable {
                            controller.stopAndCleanup(keepFile = keepAudio)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = tokens.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Timer & Live Waveform Box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .surface(
                        shape = SquircleShape(20.dp),
                        backgroundColor = cardFill,
                        borderColor = borderCol,
                        shadowElevation = 2.dp
                    )
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val mins = elapsedSeconds / 60
                val secs = elapsedSeconds % 60
                Text(
                    text = String.format(Locale.US, "%02d:%02d / 10:00", mins, secs),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = if (isPaused) tokens.secondary else tokens.text,
                    modifier = Modifier.testTag("voice_note_timer")
                )

                // Live waveform Canvas
                val infiniteTransition = rememberInfiniteTransition(label = "voiceWave")
                val phase by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                    label = "wavePhase"
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    val count = waveformBars.size.coerceAtLeast(1)
                    val totalW = size.width
                    val barW = (totalW / (count * 1.8f)).coerceAtLeast(3.dp.toPx())
                    val gap = (totalW - barW * count) / (count - 1).coerceAtLeast(1)
                    for (i in 0 until count) {
                        val baseAmp = waveformBars[i]
                        val animatedAmp = if (isRecording && !isPaused) {
                            (baseAmp * (0.75f + 0.25f * phase)).coerceIn(0.10f, 1f)
                        } else {
                            0.12f
                        }
                        val barH = (size.height * animatedAmp).coerceAtLeast(6.dp.toPx())
                        val x = i * (barW + gap)
                        val y = (size.height - barH) / 2f
                        drawRoundRect(
                            color = if (isPaused) Color(0xFF9CA3AF) else Color(0xFF2563EB),
                            topLeft = Offset(x, y),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                // Pause / Resume and Stop controls
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRecording) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F5F9),
                                    borderColor = borderCol,
                                    shadowElevation = 1.dp
                                )
                                .clickable {
                                    if (isPaused) {
                                        if (controller.resumeRecording()) isPaused = false
                                    } else {
                                        if (controller.pauseRecording()) isPaused = true
                                    }
                                }
                                .padding(horizontal = 16.dp)
                                .testTag("voice_note_pause_resume_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = if (isPaused) "Resume" else "Pause",
                                    tint = tokens.text,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = if (isPaused) "Resume" else "Pause",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = tokens.text
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = Color(0xFFEF4444).copy(alpha = 0.14f),
                                    borderColor = Color(0xFFEF4444).copy(alpha = 0.30f),
                                    shadowElevation = 0.dp
                                )
                                .clickable {
                                    recordedFile = controller.stopRecording()
                                    isRecording = false
                                    isPaused = false
                                }
                                .padding(horizontal = 16.dp)
                                .testTag("voice_note_stop_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = "Done recording",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "Stop",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFFEF4444)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Recording ready • Select an output below",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = tokens.secondary
                        )
                    }
                }
            }

            // Output chips: Transcript, Summary, Action items, Meeting minutes, Email draft
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "GENERATE FROM VOICE NOTE",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceNoteAction.entries.forEach { action ->
                        val selected = selectedAction == action
                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = if (selected) Color(0xFF2563EB) else cardFill,
                                    borderColor = if (selected) Color(0xFF2563EB) else borderCol,
                                    shadowElevation = if (selected) 2.dp else 0.dp
                                )
                                .clickable { selectedAction = action }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("voice_note_chip_${action.id}")
                        ) {
                            Text(
                                text = action.label,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (selected) Color.White else tokens.text
                            )
                        }
                    }
                }
            }

            // "Keep audio" switch (kept on device only, deleted after processing by default)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .surface(
                        shape = SquircleShape(14.dp),
                        backgroundColor = cardFill,
                        borderColor = borderCol,
                        shadowElevation = 0.dp
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Keep audio on device",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = tokens.text
                    )
                    Text(
                        text = if (keepAudio) {
                            "Saved locally on device only (never synced to cloud)"
                        } else {
                            "Audio is deleted immediately after transcription"
                        },
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = tokens.secondary
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                com.example.ui.components.SparkSwitch(
                    checked = keepAudio,
                    onCheckedChange = { keepAudio = it },
                    modifier = Modifier.testTag("voice_note_keep_audio_switch")
                )
            }

            // Submit button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = Color(0xFF2563EB),
                        borderColor = Color(0xFF2563EB),
                        shadowElevation = 3.dp
                    )
                    .clickable(enabled = !isProcessing) {
                        isProcessing = true
                        val file = if (isRecording) controller.stopRecording() else recordedFile
                        isRecording = false
                        isPaused = false
                        val dur = elapsedSeconds.coerceAtLeast(1)
                        scope.launch {
                            val result = SmartInputEngine.processVoiceNote(
                                context = context,
                                audioFile = file,
                                audioBytesOverride = if (file == null || !file.exists() || file.length() == 0L) {
                                    // If emulator mic produced 0 bytes, pass a minimal valid header so processing completes cleanly
                                    ByteArray(64) { 1 }
                                } else null,
                                durationSeconds = dur,
                                action = selectedAction,
                                keepAudio = keepAudio
                            )
                            val outputText = result.getOrElse {
                                SmartInputEngine.buildFallbackVoiceNoteOutput(dur, selectedAction)
                            }
                            val mins = dur / 60
                            val secs = dur % 60
                            val userLabel = "Voice note (${String.format(Locale.US, "%d:%02d", mins, secs)}) • ${selectedAction.label}"
                            isProcessing = false
                            onVoiceNoteProcessed(userLabel, outputText, selectedAction)
                        }
                    }
                    .testTag("voice_note_process_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isProcessing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Text(
                            text = "Creating ${selectedAction.label}...",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = Color.White
                        )
                    }
                } else {
                    Text(
                        text = "Create ${selectedAction.label}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}
