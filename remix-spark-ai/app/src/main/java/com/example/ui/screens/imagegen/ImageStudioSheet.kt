package com.example.ui.screens.imagegen

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.imagegen.AspectRatio
import com.example.data.imagegen.GeneratedImageItem
import com.example.data.imagegen.ImagineCategory
import com.example.data.imagegen.PromptComposer
import com.example.ui.components.SparkBackButton
import com.example.ui.components.SparkCloseButton
import com.example.ui.components.SparkPillButton
import com.example.ui.components.SparkPillStyle
import com.example.ui.components.SparkSegmented
import com.example.ui.components.SparkTokens
import com.example.ui.components.sparkClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageStudioSheet(
    onDismiss: () -> Unit,
    initialPrompt: String = "",
    onAskInChat: (GeneratedImageItem) -> Unit,
    viewModel: ImageStudioViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    val canvasListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    val activeTab by viewModel.activeTab.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val selectedTemplate by viewModel.selectedTemplate.collectAsState()
    val prompt by viewModel.prompt.collectAsState()
    val selectedAspectRatio by viewModel.selectedAspectRatio.collectAsState()
    val inputImageUri by viewModel.inputImageUri.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val latestGeneratedItem by viewModel.latestGeneratedItem.collectAsState()
    val gallery by viewModel.gallery.collectAsState()
    val selectedDetailItem by viewModel.selectedDetailItem.collectAsState()
    val statusNotice by viewModel.statusNotice.collectAsState()

    LaunchedEffect(initialPrompt) {
        if (initialPrompt.isNotBlank() && prompt.isBlank()) {
            viewModel.setPrompt(initialPrompt)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setInputImageUri(uri)
        }
    }

    var referenceThumbnailBitmap by remember(inputImageUri) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }

    LaunchedEffect(inputImageUri) {
        val uri = inputImageUri
        if (uri == null) {
            referenceThumbnailBitmap = null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        referenceThumbnailBitmap = BitmapFactory.decodeStream(stream, null, opts)
                    }
                } catch (_: Exception) {
                    referenceThumbnailBitmap = null
                }
            }
        }
    }

    LaunchedEffect(statusNotice) {
        if (statusNotice != null) {
            delay(2800)
            viewModel.clearStatusNotice()
        }
    }

    val filteredTemplates = remember(selectedCategory) {
        PromptComposer.templatesForCategory(selectedCategory)
    }
    val templateRows = remember(filteredTemplates) {
        filteredTemplates.chunked(2)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SparkTokens.primaryBg(),
        contentColor = SparkTokens.primaryText(),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(SparkTokens.border())
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // 1. Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Imagine Studio",
                        color = SparkTokens.primaryText(),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when (activeTab) {
                            ImagineStudioTab.STUDIO -> "Pick a style, choose format & create"
                            ImagineStudioTab.CREATE_CANVAS -> if (isGenerating) "Creating your image…" else "Creation workspace"
                            ImagineStudioTab.CREATIONS -> "Your saved creations (${gallery.size})"
                        },
                        color = SparkTokens.secondaryText(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal
                    )
                }

                SparkCloseButton(
                    onClick = onDismiss,
                    visualSize = 36.dp,
                    contentDescription = "Close Imagine Studio",
                    testTag = "image_studio_close"
                )
            }

            // 2. Top Tab Bar (Studio | Create Tab | Saved)
            val tabs = ImagineStudioTab.entries
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                SparkSegmented(
                    options = tabs.map { tab ->
                        when (tab) {
                            ImagineStudioTab.STUDIO -> "Studio"
                            ImagineStudioTab.CREATE_CANVAS -> if (isGenerating) "Creating…" else "Create Tab"
                            ImagineStudioTab.CREATIONS -> if (gallery.isNotEmpty()) "Saved (${gallery.size})" else "Saved"
                        }
                    },
                    selectedIndex = tabs.indexOf(activeTab).coerceAtLeast(0),
                    onOptionSelected = { index ->
                        tabs.getOrNull(index)?.let { viewModel.selectTab(it) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("imagine_studio_tab_bar")
                )
            }

            // Subtle inline status notice
            AnimatedVisibility(
                visible = statusNotice != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                statusNotice?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SparkTokens.secondaryBg(),
                        border = androidx.compose.foundation.BorderStroke(1.dp, SparkTokens.border()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = msg,
                            color = SparkTokens.primaryText(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            when (activeTab) {
                // =========================================================================
                // TAB 2: DEDICATED CREATE TAB (Opened automatically when user taps Create!)
                // =========================================================================
                ImagineStudioTab.CREATE_CANVAS -> {
                    LazyColumn(
                        state = canvasListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("imagine_create_canvas_tab"),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(key = "canvas_top_nav_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SparkBackButton(
                                    label = "Styles & Prompt",
                                    onClick = { viewModel.selectTab(ImagineStudioTab.STUDIO) },
                                    contentDescription = "Back to Studio styles",
                                    testTag = "canvas_back_to_studio_button"
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    selectedTemplate?.let { tpl ->
                                        SparkPillButton(
                                            text = tpl.title,
                                            onClick = { viewModel.selectTab(ImagineStudioTab.STUDIO) },
                                            style = SparkPillStyle.Selected,
                                            visualHeight = 32.dp,
                                            testTag = "canvas_active_style_badge"
                                        )
                                    }
                                    SparkPillButton(
                                        text = "Format $selectedAspectRatio",
                                        onClick = {},
                                        style = SparkPillStyle.Secondary,
                                        visualHeight = 32.dp,
                                        testTag = "canvas_active_format_badge"
                                    )
                                }
                            }
                        }

                        item(key = "canvas_generation_stage") {
                            when {
                                isGenerating -> {
                                    ImagineGenerationShimmerCard(
                                        aspectRatio = selectedAspectRatio,
                                        onCancel = { viewModel.cancelGeneration() }
                                    )
                                }
                                errorMessage != null -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        ImagineErrorCard(
                                            errorMessage = errorMessage ?: "Couldn't create your image. Please try again.",
                                            aspectRatio = selectedAspectRatio,
                                            onRetry = { viewModel.generateImage() }
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            SparkPillButton(
                                                text = "Edit Prompt or Style",
                                                onClick = { viewModel.selectTab(ImagineStudioTab.STUDIO) },
                                                style = SparkPillStyle.Secondary,
                                                visualHeight = 40.dp,
                                                testTag = "canvas_error_edit_prompt_button"
                                            )
                                        }
                                    }
                                }
                                latestGeneratedItem != null -> {
                                    val item = latestGeneratedItem!!
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        GeneratedImageResultCard(
                                            item = item,
                                            onOpenFull = { viewModel.selectDetailItem(item) },
                                            onSave = { viewModel.exportImage(item) },
                                            onShare = { viewModel.shareImage(item) },
                                            onAskInChat = {
                                                onAskInChat(item)
                                                onDismiss()
                                            },
                                            onRegenerate = { viewModel.generateImage() },
                                            onEdit = {
                                                viewModel.editGeneratedImage(item)
                                            }
                                        )

                                        // Quick Format switcher + Create New button inside Create Tab
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(SparkTokens.secondaryBg(), RoundedCornerShape(16.dp))
                                                .border(1.dp, SparkTokens.border(), RoundedCornerShape(16.dp))
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "Switch Format & Recreate",
                                                color = SparkTokens.secondaryText(),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                items(AspectRatio.entries) { ratio ->
                                                    val isSelected = selectedAspectRatio == ratio.ratioString
                                                    SparkPillButton(
                                                        text = ratio.ratioString,
                                                        onClick = {
                                                            viewModel.setAspectRatio(ratio.ratioString)
                                                            viewModel.generateImage()
                                                        },
                                                        style = if (isSelected) SparkPillStyle.Selected else SparkPillStyle.Secondary,
                                                        selected = isSelected,
                                                        visualHeight = 36.dp,
                                                        contentDescription = "Recreate in ${ratio.ratioString}",
                                                        testTag = "canvas_ratio_chip_${ratio.ratioString}"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    // Ready state when user switches to Create Tab before generating
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(SparkTokens.secondaryBg(), RoundedCornerShape(18.dp))
                                            .border(1.dp, SparkTokens.border(), RoundedCornerShape(18.dp))
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = SparkTokens.sparkBlue(),
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = selectedTemplate?.let { "Ready to create with ${it.title}" }
                                                ?: "Select a style or enter a prompt",
                                            color = SparkTokens.primaryText(),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Format: $selectedAspectRatio",
                                            color = SparkTokens.secondaryText(),
                                            fontSize = 13.sp
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            SparkPillButton(
                                                text = "Choose Style",
                                                onClick = { viewModel.selectTab(ImagineStudioTab.STUDIO) },
                                                style = SparkPillStyle.Secondary,
                                                visualHeight = 42.dp
                                            )
                                            if (viewModel.canCreate()) {
                                                SparkPillButton(
                                                    text = "Create Now",
                                                    leadingIcon = Icons.Default.AutoAwesome,
                                                    onClick = { viewModel.generateImage() },
                                                    style = SparkPillStyle.Primary,
                                                    visualHeight = 42.dp,
                                                    testTag = "canvas_create_now_button"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "canvas_bottom_spacer") {
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }

                // =========================================================================
                // TAB 3: SAVED CREATIONS GALLERY TAB
                // =========================================================================
                ImagineStudioTab.CREATIONS -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("imagine_creations_tab"),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (gallery.isEmpty()) {
                            item(key = "saved_creations_empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(SparkTokens.secondaryBg(), RoundedCornerShape(16.dp))
                                        .border(1.dp, SparkTokens.border(), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 18.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Image,
                                        contentDescription = null,
                                        tint = SparkTokens.secondaryText(),
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Text(
                                        text = "Your created images will appear here.",
                                        color = SparkTokens.secondaryText(),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    SparkPillButton(
                                        text = "Create an Image",
                                        onClick = { viewModel.selectTab(ImagineStudioTab.STUDIO) },
                                        style = SparkPillStyle.Primary,
                                        visualHeight = 40.dp
                                    )
                                }
                            }
                        } else {
                            val galleryRows = gallery.chunked(2)
                            items(
                                items = galleryRows,
                                key = { row -> "saved_row_${row.joinToString("_") { it.id }}" }
                            ) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        GalleryImageCard(
                                            item = item,
                                            onClick = { viewModel.selectDetailItem(item) },
                                            onDelete = { viewModel.deleteImage(item.id) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        item(key = "saved_bottom_spacer") {
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }

                // =========================================================================
                // TAB 1: STUDIO (Pick Style, Format, Photo & Prompt -> Click Create opens Create Tab)
                // =========================================================================
                ImagineStudioTab.STUDIO -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Composer & Format Selector
                        item(key = "composer_section") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Active Style Chip + Reference Photo Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    selectedTemplate?.let { activeTemplate ->
                                        SparkPillButton(
                                            text = "Style: ${activeTemplate.title}",
                                            trailingIcon = Icons.Default.Close,
                                            onClick = { viewModel.clearTemplate() },
                                            style = SparkPillStyle.Selected,
                                            visualHeight = 34.dp,
                                            contentDescription = "Remove style ${activeTemplate.title}",
                                            testTag = "active_style_chip"
                                        )
                                    }

                                    SparkPillButton(
                                        text = if (inputImageUri != null) "Change Photo" else "+ Photo",
                                        leadingIcon = Icons.Default.AddPhotoAlternate,
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        style = if (inputImageUri != null) SparkPillStyle.Selected else SparkPillStyle.Secondary,
                                        visualHeight = 34.dp,
                                        contentDescription = "Attach reference photo",
                                        testTag = "imagine_add_photo_button"
                                    )
                                }

                                // Attached Reference Photo 56dp × 56dp thumbnail preview with remove ✕ badge
                                if (inputImageUri != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(SparkTokens.secondaryBg(), RoundedCornerShape(14.dp))
                                            .border(1.dp, SparkTokens.border(), RoundedCornerShape(14.dp))
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(SparkTokens.border())
                                            ) {
                                                referenceThumbnailBitmap?.let { bmp ->
                                                    Image(
                                                        bitmap = bmp.asImageBitmap(),
                                                        contentDescription = "Reference photo",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = "Reference photo attached",
                                                    color = SparkTokens.primaryText(),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = selectedTemplate?.let { "Ready for ${it.title}" }
                                                        ?: "Describe how to restyle or edit this photo",
                                                    color = SparkTokens.secondaryText(),
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        SparkCloseButton(
                                            onClick = { viewModel.setInputImageUri(null) },
                                            visualSize = 30.dp,
                                            contentDescription = "Remove reference photo",
                                            testTag = "imagine_remove_photo_button"
                                        )
                                    }
                                }

                                // Prompt Field: clean #F5F5F7 card (16dp radius, 1dp #E5E5EA border), 1-4 lines
                                val placeholderText = if (selectedTemplate != null) {
                                    "Add details (optional) — or tap Create"
                                } else {
                                    "Describe what to create — or pick a style below…"
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(SparkTokens.secondaryBg(), RoundedCornerShape(16.dp))
                                        .border(1.dp, SparkTokens.border(), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            if (prompt.isEmpty()) {
                                                Text(
                                                    text = placeholderText,
                                                    color = SparkTokens.secondaryText(),
                                                    fontSize = 15.sp,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                            BasicTextField(
                                                value = prompt,
                                                onValueChange = { viewModel.setPrompt(it) },
                                                maxLines = 4,
                                                textStyle = TextStyle(
                                                    color = SparkTokens.primaryText(),
                                                    fontSize = 15.sp,
                                                    lineHeight = 20.sp,
                                                    fontWeight = FontWeight.Normal
                                                ),
                                                cursorBrush = SolidColor(SparkTokens.sparkBlue()),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 44.dp)
                                                    .testTag("image_prompt_input")
                                            )
                                        }

                                        if (prompt.isNotEmpty()) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(SparkTokens.border(), CircleShape)
                                                    .sparkClickable(
                                                        enforceMinTouchTarget = false,
                                                        pressedScale = 0.9f,
                                                        contentDescription = "Clear prompt",
                                                        traceTag = "ImagineClearPrompt",
                                                        onClick = { viewModel.setPrompt("") }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = null,
                                                    tint = SparkTokens.primaryText(),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Format / Aspect Ratio Row: compact pills (1:1, 3:4, 4:3, 9:16, 16:9)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Format (Aspect Ratio)",
                                        color = SparkTokens.secondaryText(),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(AspectRatio.entries) { ratio ->
                                            val isSelected = selectedAspectRatio == ratio.ratioString
                                            SparkPillButton(
                                                text = ratio.ratioString,
                                                onClick = { viewModel.setAspectRatio(ratio.ratioString) },
                                                style = if (isSelected) SparkPillStyle.Selected else SparkPillStyle.Secondary,
                                                selected = isSelected,
                                                visualHeight = 36.dp,
                                                contentDescription = "${ratio.label} ${ratio.ratioString}",
                                                testTag = "ratio_chip_${ratio.ratioString}"
                                            )
                                        }
                                    }
                                }

                                // Action Row: Surprise me secondary pill + Create primary button (opens Create Tab!)
                                val createEnabled = !isGenerating && viewModel.canCreate()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SparkPillButton(
                                        text = "Surprise me",
                                        leadingIcon = Icons.Default.AutoAwesome,
                                        onClick = { viewModel.surpriseMe() },
                                        enabled = !isGenerating,
                                        style = SparkPillStyle.Secondary,
                                        visualHeight = 46.dp,
                                        testTag = "surprise_me_button"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("generate_image_button")
                                            .clip(CircleShape)
                                            .background(
                                                color = if (createEnabled) SparkTokens.PrimaryText else SparkTokens.border(),
                                                shape = CircleShape
                                            )
                                            .sparkClickable(
                                                enabled = createEnabled,
                                                pressedScale = 0.97f,
                                                contentDescription = "Create image in Create Tab",
                                                traceTag = "ImagineCreateButton",
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    viewModel.generateImage()
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isGenerating) "Creating your image…" else "Create",
                                            color = if (createEnabled) Color.White else SparkTokens.secondaryText(),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // Category Chips Row (horizontal scroll)
                        item(key = "category_chips_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Style Templates",
                                    color = SparkTokens.primaryText(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(ImagineCategory.entries) { category ->
                                        val isSelected = selectedCategory == category
                                        SparkPillButton(
                                            text = category.label,
                                            onClick = { viewModel.selectCategory(category) },
                                            style = if (isSelected) SparkPillStyle.Selected else SparkPillStyle.Secondary,
                                            selected = isSelected,
                                            visualHeight = 36.dp,
                                            contentDescription = category.label,
                                            testTag = "imagine_category_${category.id}"
                                        )
                                    }
                                }
                            }
                        }

                        // Style Template Grid (2-column grid, 12dp spacing)
                        items(
                            items = templateRows,
                            key = { row -> "template_row_${row.joinToString("_") { it.id }}" }
                        ) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowItems.forEach { template ->
                                    val isSelected = selectedTemplate?.id == template.id
                                    ImagineStyleTemplateCard(
                                        template = template,
                                        selected = isSelected,
                                        onClick = {
                                            viewModel.selectTemplate(template)
                                            if (template.requiresPhoto && inputImageUri == null) {
                                                photoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                            coroutineScope.launch {
                                                listState.animateScrollToItem(0)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    // 6. Fullscreen Image Viewer
    selectedDetailItem?.let { detailItem ->
        ImageDetailDialog(
            item = detailItem,
            onDismiss = { viewModel.selectDetailItem(null) },
            onSave = { viewModel.exportImage(detailItem) },
            onShare = { viewModel.shareImage(detailItem) },
            onDelete = { viewModel.deleteImage(detailItem.id) },
            onAskInChat = {
                viewModel.selectDetailItem(null)
                onAskInChat(detailItem)
                onDismiss()
            }
        )
    }
}
