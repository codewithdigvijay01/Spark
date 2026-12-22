package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.study.FlashcardItem
import com.example.data.study.HomeworkSolutionPayload
import com.example.data.study.QuizQuestionItem
import com.example.data.study.StudyDeckModel
import com.example.data.study.StudyNoteModel
import com.example.data.study.StudyToolsEngine
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import com.example.ui.screens.main.ChatMessage
import com.example.util.ExportManager
import kotlinx.coroutines.launch

/**
 * PART A1: HOMEWORK SOLVER INPUT SHEET
 * Supports taking a photo or choosing from Photo Picker with a simple Crop & Rotate step,
 * or typing text, plus Subject chips (Math, Physics, Chemistry, Biology, Other) and
 * Language chips (English, Hindi, Hinglish).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkSolverSheet(
    onDismiss: () -> Unit,
    onSolutionReady: (userPrompt: String, payload: HomeworkSolutionPayload) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedSubject by remember { mutableStateOf("Math") }
    var selectedLanguage by remember { mutableStateOf("English") }
    var problemText by remember { mutableStateOf("") }
    var rawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rotationDegrees by remember { mutableFloatStateOf(0f) }
    var cropMarginFraction by remember { mutableFloatStateOf(0f) } // 0f = full image, up to 0.25f center crop
    var isSolving by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) {
            rawBitmap = bmp
            rotationDegrees = 0f
            cropMarginFraction = 0f
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val decoded = BitmapFactory.decodeStream(stream)
                    if (decoded != null) {
                        rawBitmap = decoded
                        rotationDegrees = 0f
                        cropMarginFraction = 0f
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    val previewBitmap = remember(rawBitmap, rotationDegrees, cropMarginFraction) {
        val src = rawBitmap ?: return@remember null
        StudyToolsEngine.cropAndRotateBitmap(
            source = src,
            rotationDegrees = rotationDegrees,
            cropLeftFraction = cropMarginFraction,
            cropTopFraction = cropMarginFraction,
            cropRightFraction = 1f - cropMarginFraction,
            cropBottomFraction = 1f - cropMarginFraction
        )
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
                .verticalScroll(rememberScrollState())
                .testTag("homework_solver_sheet"),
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2563EB).copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.School,
                            contentDescription = "Homework Solver",
                            tint = Color(0xFF2563EB),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Step Reveal Homework Solver",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = tokens.text
                        )
                        Text(
                            text = "Snap or type a problem • Hints & 'Why?' at every step",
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

            // Subject chips: Math, Physics, Chemistry, Biology, Other
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SUBJECT",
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
                    StudyToolsEngine.SUBJECT_CHIPS.forEach { subject ->
                        val selected = selectedSubject == subject
                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = if (selected) Color(0xFF2563EB) else cardFill,
                                    borderColor = if (selected) Color(0xFF2563EB) else borderCol,
                                    shadowElevation = if (selected) 2.dp else 0.dp
                                )
                                .clickable { selectedSubject = subject }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("solver_subject_${subject.lowercase()}")
                        ) {
                            Text(
                                text = subject,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (selected) Color.White else tokens.text
                            )
                        }
                    }
                }
            }

            // Language chips: English, Hindi, Hinglish
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "EXPLANATION LANGUAGE",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyToolsEngine.LANGUAGE_CHIPS.forEach { lang ->
                        val selected = selectedLanguage == lang
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = if (selected) Color(0xFF2563EB) else cardFill,
                                    borderColor = if (selected) Color(0xFF2563EB) else borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable { selectedLanguage = lang }
                                .padding(vertical = 8.dp)
                                .testTag("solver_lang_${lang.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lang,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (selected) Color.White else tokens.text
                            )
                        }
                    }
                }
            }

            // Photo input & Crop/Rotate controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                        .clickable { cameraLauncher.launch(null) }
                        .testTag("solver_camera_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddAPhoto,
                            contentDescription = "Camera",
                            tint = Color(0xFF2563EB),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Take photo",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = tokens.text
                        )
                    }
                }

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
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .testTag("solver_gallery_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = "Photo Picker",
                            tint = Color(0xFF2563EB),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Choose photo",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = tokens.text
                        )
                    }
                }
            }

            // Crop and Rotate step when a photo is selected
            if (previewBitmap != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(16.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 2.dp
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Problem photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(SquircleShape(12.dp))
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Rotate 90° button
                        Row(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(10.dp),
                                    backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F5F9),
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable { rotationDegrees = (rotationDegrees + 90f) % 360f }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("solver_rotate_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RotateRight,
                                contentDescription = "Rotate 90 degrees",
                                tint = tokens.text,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Rotate 90°",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = tokens.text
                            )
                        }

                        // Remove photo
                        Text(
                            text = "Remove photo",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = Color(0xFFEF4444),
                            modifier = Modifier.clickable { rawBitmap = null }
                        )
                    }

                    // Simple Crop slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Crop,
                            contentDescription = "Crop",
                            tint = tokens.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Tighten crop",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = tokens.secondary
                        )
                        com.example.ui.components.SparkSlider(
                            value = cropMarginFraction,
                            onValueChange = { cropMarginFraction = it },
                            valueRange = 0f..0.30f,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("solver_crop_slider")
                        )
                    }
                }
            }

            // Typed problem field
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
                    text = "PROBLEM TEXT (OR EXTRA DETAILS)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                BasicTextField(
                    value = problemText,
                    onValueChange = { problemText = it },
                    textStyle = TextStyle(
                        fontFamily = InterFont,
                        fontSize = 14.5.sp,
                        color = tokens.text
                    ),
                    cursorBrush = SolidColor(Color(0xFF2563EB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 140.dp)
                        .testTag("solver_problem_input"),
                    decorationBox = { inner ->
                        Box {
                            if (problemText.isEmpty()) {
                                Text(
                                    text = "Type your math, physics, or chemistry problem (e.g., Solve 2x² - 8 = 0)...",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = tokens.secondary.copy(alpha = 0.65f)
                                )
                            }
                            inner()
                        }
                    }
                )
            }

            // Solve Step-by-Step button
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
                    .clickable(enabled = !isSolving && (problemText.isNotBlank() || previewBitmap != null)) {
                        isSolving = true
                        val promptSummary = problemText.trim().ifBlank { "Solve attached $selectedSubject photo problem" }
                        scope.launch {
                            val payload = StudyToolsEngine.solveHomeworkStepByStep(
                                context = context,
                                problemText = problemText.trim(),
                                subject = selectedSubject,
                                language = selectedLanguage,
                                problemBitmap = previewBitmap
                            )
                            isSolving = false
                            onSolutionReady("[$selectedSubject • $selectedLanguage] $promptSummary", payload)
                        }
                    }
                    .testTag("solver_submit_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isSolving) {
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
                            text = "Building step-by-step solution...",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = Color.White
                        )
                    }
                } else {
                    Text(
                        text = "Solve Step by Step",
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

/**
 * PART A2: STEPPER CARD IN THE CHAT THREAD
 * Reveals steps one at a time with a "Next step" button (spring animation).
 * Each step has a "Hint" (shown before the solution) and a "Why?" explanation,
 * with progress dots, a highlighted final answer, and "Show all".
 */
@Composable
fun HomeworkStepperCard(
    payload: HomeworkSolutionPayload,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val totalSteps = payload.steps.size.coerceAtLeast(1)
    var revealedCount by remember(payload) { mutableIntStateOf(1) }
    var showAll by remember(payload) { mutableStateOf(false) }
    val expandedHints = remember(payload) { mutableStateMapOf<Int, Boolean>() }
    val expandedSolutions = remember(payload) { mutableStateMapOf<Int, Boolean>().apply { put(0, true) } }
    val expandedWhy = remember(payload) { mutableStateMapOf<Int, Boolean>() }

    val visibleStepsCount = if (showAll) totalSteps else revealedCount.coerceIn(1, totalSteps)
    val cardFill = if (tokens.isDark) Color(0xFF131C2E).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.96f)
    val borderCol = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .surface(
                shape = SquircleShape(22.dp),
                backgroundColor = cardFill,
                borderColor = borderCol,
                shadowElevation = 4.dp
            )
            .padding(16.dp)
            .testTag("homework_stepper_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Progress dots + "Show all"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2563EB).copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = Color(0xFF2563EB),
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = "${payload.subject} • ${payload.language}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF2563EB)
                )
            }

            // Progress dots
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (i in 0 until totalSteps) {
                    val active = i < visibleStepsCount
                    Box(
                        modifier = Modifier
                            .size(if (active) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) Color(0xFF2563EB) else tokens.secondary.copy(alpha = 0.30f)
                            )
                    )
                }
            }

            if (!showAll && visibleStepsCount < totalSteps) {
                Text(
                    text = "Show all",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = Color(0xFF2563EB),
                    modifier = Modifier
                        .clickable {
                            showAll = true
                            revealedCount = totalSteps
                            for (i in 0 until totalSteps) expandedSolutions[i] = true
                        }
                        .testTag("stepper_show_all_button")
                )
            }
        }

        // Steps list with spring reveal
        payload.steps.take(visibleStepsCount).forEachIndexed { idx, step ->
            val hintVisible = expandedHints[idx] == true
            val solutionVisible = expandedSolutions[idx] ?: true
            val whyVisible = expandedWhy[idx] == true

            AnimatedVisibility(
                visible = true,
                enter = fadeIn() + expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(16.dp),
                            backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFF7F9FC),
                            borderColor = borderCol,
                            shadowElevation = 0.dp
                        )
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = step.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = tokens.text
                    )

                    // "Hint" toggle (shown before the solution) and "Why?" toggle
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(10.dp),
                                    backgroundColor = if (hintVisible) {
                                        Color(0xFFD97706).copy(alpha = 0.14f)
                                    } else {
                                        cardFill
                                    },
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable { expandedHints[idx] = !hintVisible }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("stepper_hint_button_$idx")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lightbulb,
                                    contentDescription = "Hint",
                                    tint = Color(0xFFD97706),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Hint",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFD97706)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(10.dp),
                                    backgroundColor = if (whyVisible) {
                                        Color(0xFF2563EB).copy(alpha = 0.14f)
                                    } else {
                                        cardFill
                                    },
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable { expandedWhy[idx] = !whyVisible }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("stepper_why_button_$idx")
                        ) {
                            Text(
                                text = "Why?",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = Color(0xFF2563EB)
                            )
                        }
                    }

                    if (hintVisible) {
                        Text(
                            text = "Hint: ${step.hint}",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = Color(0xFFB45309),
                            modifier = Modifier.testTag("stepper_hint_text_$idx")
                        )
                    }

                    if (solutionVisible) {
                        Text(
                            text = step.explanation,
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = tokens.text
                        )
                    } else {
                        Text(
                            text = "Tap to reveal step solution",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color(0xFF2563EB),
                            modifier = Modifier.clickable { expandedSolutions[idx] = true }
                        )
                    }

                    if (whyVisible) {
                        Text(
                            text = "Why: ${step.why}",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = tokens.secondary,
                            modifier = Modifier.testTag("stepper_why_text_$idx")
                        )
                    }
                }
            }
        }

        // "Next step" button OR highlighted Final Answer
        if (!showAll && visibleStepsCount < totalSteps) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .surface(
                        shape = SquircleShape(14.dp),
                        backgroundColor = Color(0xFF2563EB),
                        borderColor = Color(0xFF2563EB),
                        shadowElevation = 2.dp
                    )
                    .clickable {
                        val nextIdx = revealedCount
                        // Show hint first option available, and reveal step
                        expandedSolutions[nextIdx] = true
                        revealedCount = (revealedCount + 1).coerceAtMost(totalSteps)
                    }
                    .testTag("stepper_next_step_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Next step (${visibleStepsCount}/$totalSteps)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = Color.White
                )
            }
        } else if (payload.finalAnswer.isNotBlank()) {
            // Highlighted Final Answer box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = Color(0xFF10B981).copy(alpha = 0.12f),
                        borderColor = Color(0xFF10B981).copy(alpha = 0.35f),
                        shadowElevation = 0.dp
                    )
                    .padding(14.dp)
                    .testTag("stepper_final_answer_box"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "FINAL ANSWER",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = Color(0xFF059669)
                )
                Text(
                    text = payload.finalAnswer,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = tokens.text
                )
            }
        }
    }
}

/**
 * PART B1: FLASHCARDS SWIPE & FLIP DECK SHEET (with Leitner Boxes 1..5)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardDeckSheet(
    deck: StudyDeckModel,
    onDismiss: () -> Unit,
    onDeckUpdated: (StudyDeckModel) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var cards by remember(deck) { mutableStateOf(deck.flashcards) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    val flipRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "flashcardFlipY"
    )

    val currentCard: FlashcardItem? = cards.getOrNull(currentIndex)
    val sheetBg = if (tokens.isDark) Color(0xFF0D0D0F) else Color(0xFFFFFFFF)
    val cardFill = if (tokens.isDark) Color(0xFF141417) else Color.White
    val borderCol = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    fun handleAnswer(known: Boolean) {
        val card = currentCard ?: return
        val updatedCard = StudyToolsEngine.reviewFlashcardLeitner(card, known = known)
        val updatedList = cards.toMutableList().also { it[currentIndex] = updatedCard }
        cards = updatedList
        val updatedDeck = deck.copy(
            flashcards = updatedList,
            lastStudiedAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        StudyToolsEngine.saveDeck(context, updatedDeck)
        StudyToolsEngine.recordStudyActivity(context)
        onDeckUpdated(updatedDeck)
        isFlipped = false
        dragOffsetX = 0f
        if (currentIndex < updatedList.lastIndex) {
            currentIndex++
        } else {
            currentIndex = 0
        }
    }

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
                .testTag("flashcard_deck_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deck.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Card ${currentIndex + 1} of ${cards.size.coerceAtLeast(1)} • Box ${currentCard?.box ?: 1}/5",
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = tokens.secondary
                    )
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

            // Leitner Box 1-5 pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (boxNum in 1..5) {
                    val countInBox = cards.count { it.box == boxNum }
                    val isCurrentBox = currentCard?.box == boxNum
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .surface(
                                shape = SquircleShape(10.dp),
                                backgroundColor = if (isCurrentBox) {
                                    Color(0xFF2563EB).copy(alpha = 0.14f)
                                } else {
                                    cardFill
                                },
                                borderColor = if (isCurrentBox) Color(0xFF2563EB) else borderCol,
                                shadowElevation = 0.dp
                            )
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Box $boxNum ($countInBox)",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = if (isCurrentBox) Color(0xFF2563EB) else tokens.secondary
                        )
                    }
                }
            }

            // Flip & Swipe Card
            if (currentCard != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .graphicsLayer {
                            rotationY = flipRotation
                            translationX = dragOffsetX
                            cameraDistance = 12f * density
                        }
                        .pointerInput(currentIndex) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetX > 140f) {
                                        handleAnswer(known = true)
                                    } else if (dragOffsetX < -140f) {
                                        handleAnswer(known = false)
                                    } else {
                                        dragOffsetX = 0f
                                    }
                                },
                                onHorizontalDrag = { _, dragAmount ->
                                    dragOffsetX += dragAmount
                                }
                            )
                        }
                        .surface(
                            shape = SquircleShape(22.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 4.dp
                        )
                        .clickable { isFlipped = !isFlipped }
                        .padding(22.dp)
                        .testTag("flashcard_flip_card"),
                    contentAlignment = Alignment.Center
                ) {
                    val showingBack = flipRotation > 90f
                    Column(
                        modifier = Modifier.graphicsLayer {
                            if (showingBack) rotationY = 180f
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (showingBack) "ANSWER" else "QUESTION (TAP TO FLIP)",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (showingBack) Color(0xFF10B981) else Color(0xFF2563EB)
                        )
                        Text(
                            text = if (showingBack) currentCard.back else currentCard.front,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            color = tokens.text,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // "Again" and "Know" buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = Color(0xFFEF4444).copy(alpha = 0.12f),
                            borderColor = Color(0xFFEF4444).copy(alpha = 0.35f),
                            shadowElevation = 0.dp
                        )
                        .clickable { handleAnswer(known = false) }
                        .testTag("flashcard_again_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Again (Box 1)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color(0xFFEF4444)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = Color(0xFF10B981),
                            borderColor = Color(0xFF10B981),
                            shadowElevation = 2.dp
                        )
                        .clickable { handleAnswer(known = true) }
                        .testTag("flashcard_know_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Know (+1 Box)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * PART B2: QUIZ RUNNER SHEET
 * Shows one multiple-choice question at a time with instant feedback & explanation,
 * a score summary at the end, and "Retry wrong ones".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizRunnerSheet(
    deck: StudyDeckModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var activeQuestions by remember(deck) { mutableStateOf(deck.quizQuestions) }
    var currentIdx by remember { mutableIntStateOf(0) }
    val selectedAnswers = remember { mutableStateMapOf<String, Int>() }
    var isFinished by remember { mutableStateOf(false) }

    val currentQuestion: QuizQuestionItem? = activeQuestions.getOrNull(currentIdx)
    val chosenIdx: Int? = currentQuestion?.let { selectedAnswers[it.id] }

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
                .verticalScroll(rememberScrollState())
                .testTag("quiz_runner_sheet"),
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
                            imageVector = Icons.Filled.Quiz,
                            contentDescription = "Quiz",
                            tint = Color(0xFF2563EB),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = deck.title,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                            color = tokens.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isFinished) {
                                "Quiz Summary"
                            } else {
                                "Question ${currentIdx + 1} of ${activeQuestions.size.coerceAtLeast(1)} • ${deck.difficulty}"
                            },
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

            if (isFinished || currentQuestion == null) {
                val (score, wrongList) = StudyToolsEngine.evaluateQuizAttempt(activeQuestions, selectedAnswers)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(20.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 2.dp
                        )
                        .padding(20.dp)
                        .testTag("quiz_score_summary"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "You scored $score / ${activeQuestions.size}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = tokens.text
                    )
                    Text(
                        text = if (wrongList.isEmpty()) {
                            "Perfect score! You mastered every question in this set."
                        } else {
                            "${wrongList.size} question${if (wrongList.size == 1) "" else "s"} to review."
                        },
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        color = tokens.secondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (wrongList.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .surface(
                                        shape = SquircleShape(14.dp),
                                        backgroundColor = Color(0xFF2563EB),
                                        borderColor = Color(0xFF2563EB),
                                        shadowElevation = 2.dp
                                    )
                                    .clickable {
                                        selectedAnswers.clear()
                                        activeQuestions = wrongList
                                        currentIdx = 0
                                        isFinished = false
                                    }
                                    .testTag("quiz_retry_wrong_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Retry wrong ones (${wrongList.size})",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = cardFill,
                                    borderColor = borderCol,
                                    shadowElevation = 1.dp
                                )
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Done",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = tokens.text
                            )
                        }
                    }
                }
            } else {
                // Question Text
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(18.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 2.dp
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = currentQuestion.question,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp,
                        color = tokens.text
                    )

                    currentQuestion.options.forEachIndexed { optIdx, optionText ->
                        val isAnswered = chosenIdx != null
                        val isSelected = chosenIdx == optIdx
                        val isCorrect = optIdx == currentQuestion.correctIndex

                        val optBg = when {
                            !isAnswered -> if (tokens.isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFF6F8FC)
                            isCorrect -> Color(0xFF10B981).copy(alpha = 0.16f)
                            isSelected -> Color(0xFFEF4444).copy(alpha = 0.16f)
                            else -> if (tokens.isDark) Color.White.copy(alpha = 0.03f) else Color(0xFFF9FAFB)
                        }
                        val optBorder = when {
                            !isAnswered -> borderCol
                            isCorrect -> Color(0xFF10B981)
                            isSelected -> Color(0xFFEF4444)
                            else -> borderCol
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = optBg,
                                    borderColor = optBorder,
                                    shadowElevation = 0.dp
                                )
                                .clickable(enabled = !isAnswered) {
                                    selectedAnswers[currentQuestion.id] = optIdx
                                    StudyToolsEngine.recordStudyActivity(context)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("quiz_option_$optIdx")
                        ) {
                            Text(
                                text = optionText,
                                fontFamily = InterFont,
                                fontWeight = if (isSelected || (isAnswered && isCorrect)) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 14.sp,
                                color = tokens.text
                            )
                        }
                    }

                    // Instant feedback & explanation
                    if (chosenIdx != null) {
                        val wasRight = chosenIdx == currentQuestion.correctIndex
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = if (wasRight) {
                                        Color(0xFF10B981).copy(alpha = 0.10f)
                                    } else {
                                        Color(0xFFEF4444).copy(alpha = 0.10f)
                                    },
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .padding(12.dp)
                                .testTag("quiz_instant_explanation"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (wasRight) "Correct!" else "Not quite",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (wasRight) Color(0xFF059669) else Color(0xFFDC2626)
                            )
                            Text(
                                text = currentQuestion.explanation,
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = tokens.text
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .surface(
                                    shape = SquircleShape(14.dp),
                                    backgroundColor = Color(0xFF2563EB),
                                    borderColor = Color(0xFF2563EB),
                                    shadowElevation = 2.dp
                                )
                                .clickable {
                                    if (currentIdx < activeQuestions.lastIndex) {
                                        currentIdx++
                                    } else {
                                        isFinished = true
                                    }
                                }
                                .testTag("quiz_next_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (currentIdx < activeQuestions.lastIndex) "Next question" else "See score summary",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * PART C: STUDY NOTES VIEWER & EXPORT PDF / SAVE TO NOTES SHEET
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyNoteViewerSheet(
    note: StudyNoteModel,
    onDismiss: () -> Unit,
    onSavedToNotes: (StudyNoteModel) -> Unit,
    onStatusToast: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .testTag("study_note_viewer_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = note.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Structured Study Notes • ${note.subject}",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = tokens.secondary
                    )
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 360.dp)
                    .surface(
                        shape = SquircleShape(18.dp),
                        backgroundColor = cardFill,
                        borderColor = borderCol,
                        shadowElevation = 2.dp
                    )
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = note.markdownContent,
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.text
                )
            }

            // Export PDF and Save to Notes buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 1.dp
                        )
                        .clickable {
                            val pdfRes = ExportManager.exportToPdf(
                                context = context,
                                chatTitle = note.title,
                                messages = listOf(
                                    ChatMessage(
                                        text = note.markdownContent,
                                        isUser = false
                                    )
                                ),
                                isSingleAnswer = true
                            ).getOrNull()
                            if (pdfRes != null) {
                                onStatusToast("Exported PDF: ${pdfRes.fileName}")
                                ExportManager.shareFile(context, pdfRes)
                            } else {
                                onStatusToast("Could not export PDF")
                            }
                        }
                        .testTag("study_note_export_pdf_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = "Export PDF",
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Export PDF",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = tokens.text
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = Color(0xFF2563EB),
                            borderColor = Color(0xFF2563EB),
                            shadowElevation = 2.dp
                        )
                        .clickable {
                            StudyToolsEngine.saveStudyNote(context, note)
                            onSavedToNotes(note)
                            onStatusToast("Saved to Study Notes")
                        }
                        .testTag("study_note_save_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save to Notes",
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
