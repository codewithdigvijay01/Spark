package com.example.ui.screens.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.components.SparkCircleAction
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.data.projects.SparkProjectIconCatalog
import com.example.data.projects.SparkProjectStatus
import com.example.data.projects.SparkProjectValidation
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SparkProjectFormScreen(
    existingProject: ProjectEntity?,
    isSubmitting: Boolean,
    onBack: () -> Unit,
    onSubmit: (
        name: String,
        description: String,
        iconId: String,
        status: SparkProjectStatus?,
        onError: (String) -> Unit
    ) -> Unit
) {
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }
    val errorColor = if (isDark) Color(0xFFFF6B6B) else Color(0xFFC62828)

    val isEditMode = existingProject != null
    val formKey = existingProject?.id ?: "new_project"

    var name by rememberSaveable(formKey) { mutableStateOf(existingProject?.name.orEmpty()) }
    var description by rememberSaveable(formKey) { mutableStateOf(existingProject?.description.orEmpty()) }
    var selectedIconId by rememberSaveable(formKey) {
        mutableStateOf(SparkProjectIconCatalog.sanitizeId(existingProject?.iconName))
    }
    var selectedStatusName by rememberSaveable(formKey) {
        mutableStateOf(
            SparkProjectStatus.fromStorage(existingProject?.projectStatus).storageKey
        )
    }
    var validationError by rememberSaveable(formKey) { mutableStateOf<String?>(null) }
    var submissionError by rememberSaveable(formKey) { mutableStateOf<String?>(null) }

    val selectedStatus = remember(selectedStatusName) {
        SparkProjectStatus.fromStorage(selectedStatusName)
    }

    val handleSubmit = {
        val nameErr = SparkProjectValidation.validateName(name)
        val descErr = SparkProjectValidation.validateDescription(description)
        when {
            nameErr != null -> {
                validationError = nameErr
                submissionError = null
            }
            descErr != null -> {
                validationError = descErr
                submissionError = null
            }
            !isSubmitting -> {
                validationError = null
                submissionError = null
                onSubmit(
                    name,
                    description,
                    selectedIconId,
                    if (isEditMode) selectedStatus else null
                ) { err ->
                    submissionError = err
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.primaryText,
        unfocusedTextColor = palette.primaryText,
        focusedContainerColor = palette.composerSurface,
        unfocusedContainerColor = palette.composerSurface,
        focusedBorderColor = palette.focusedBorder,
        unfocusedBorderColor = palette.hairlineBorder,
        cursorColor = palette.primaryText,
        focusedPlaceholderColor = palette.secondaryText,
        unfocusedPlaceholderColor = palette.secondaryText
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag(if (isEditMode) "project_edit_screen" else "project_create_screen")
    ) {
        // Full-area top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SparkCircleAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back",
                Modifier.testTag("project_form_back"), enabled = !isSubmitting, onClick = onBack)
            Text(if (isEditMode) "Edit project" else "New project", fontFamily = InterFont,
                fontWeight = FontWeight.Medium, fontSize = 18.sp, color = palette.primaryText,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(start = 24.dp))

            val canTapSubmit = !isSubmitting && name.trim().isNotEmpty()
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .defaultMinSize(minWidth = 76.dp, minHeight = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (canTapSubmit) palette.sendButtonBg else palette.controlSurface
                    )
                    .clickable(enabled = !isSubmitting, onClick = handleSubmit)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("project_form_submit"),
                contentAlignment = Alignment.Center
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = palette.primaryText,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text(
                        text = if (isEditMode) "Save" else "Create",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = if (canTapSubmit) palette.sendButtonContent else palette.secondaryText
                    )
                }
            }
        }



        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Error banner (preserves all user-entered text)
            val activeError = submissionError ?: validationError
            if (activeError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(errorColor.copy(alpha = 0.10f))
                        .border(1.dp, errorColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("project_form_error")
                ) {
                    Text(
                        text = activeError,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = errorColor
                    )
                }
            }

            // Project Name
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Project name",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = palette.primaryText
                    )
                    Text(
                        text = "${name.trim().length}/${SparkProjectValidation.MAX_NAME_LENGTH}",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = if (name.trim().length > SparkProjectValidation.MAX_NAME_LENGTH) errorColor else palette.secondaryText
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { next ->
                        name = next
                        validationError = null
                        submissionError = null
                    },
                    placeholder = {
                        Text(
                            text = "e.g., Product Roadmap, Exam Prep",
                            fontFamily = InterFont,
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { handleSubmit() }),
                    shape = RoundedCornerShape(20.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_form_name_input")
                )
            }

            var details by rememberSaveable(formKey) { mutableStateOf(isEditMode) }
            if (!isEditMode) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose a starting icon. Chats and sources stay together in this project.",
                        color = palette.secondaryText, fontSize = 14.sp, lineHeight = 20.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SparkProjectIconCatalog.options.filter { it.id in listOf("code","book","lightbulb") }.forEach { option ->
                            val active = selectedIconId == option.id
                            Row(Modifier.clip(RoundedCornerShape(50))
                                .background(if (active) palette.sendButtonBg else palette.controlSurface)
                                .clickable { selectedIconId = if (active) "folder" else option.id }
                                .defaultMinSize(minHeight = 48.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val tint = if (active) palette.sendButtonContent else palette.primaryText
                                Icon(option.icon, null, Modifier.size(18.dp), tint)
                                Text(option.label, color = tint, fontSize = 14.sp)
                            }
                        }
                    }
                    TextButton({ details = !details }, modifier = Modifier.testTag("project_details_toggle")) {
                        Text(if (details) "Hide options" else "Description and more icons", color = palette.secondaryText)
                    }
                }
            }
            AnimatedVisibility(details || (validationError != null && description.isNotEmpty())) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // Optional Description
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Description (optional)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = palette.primaryText
                    )
                    Text(
                        text = "${description.trim().length}/${SparkProjectValidation.MAX_DESCRIPTION_LENGTH}",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = if (description.trim().length > SparkProjectValidation.MAX_DESCRIPTION_LENGTH) errorColor else palette.secondaryText
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { next ->
                        description = next
                        validationError = null
                        submissionError = null
                    },
                    placeholder = {
                        Text(
                            text = "Briefly describe what you are working on in this project",
                            fontFamily = InterFont,
                            fontSize = 14.sp
                        )
                    },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_form_description_input")
                )
            }

            // Minimal Spark Icon Picker
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Icon",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = palette.primaryText
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SparkProjectIconCatalog.options.forEach { option ->
                        val isSelected = selectedIconId == option.id
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) palette.controlActiveSurface else palette.composerSurface
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.75.dp,
                                    color = if (isSelected) palette.primaryText else palette.hairlineBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedIconId = option.id }
                                .testTag("project_icon_option_${option.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = SparkProjectIconHelper.resolveVector(option.id),
                                contentDescription = option.label,
                                tint = if (isSelected) palette.primaryText else palette.iconMuted,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }

            }
            }
            // Project Status selector (Edit Mode)
            if (isEditMode) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Project status",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = palette.primaryText
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SparkProjectStatus.entries.forEach { status ->
                            val isSelected = selectedStatus == status
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (isSelected) palette.controlActiveSurface else palette.composerSurface
                                    )
                                    .border(
                                        width = if (isSelected) 1.25.dp else 0.75.dp,
                                        color = if (isSelected) palette.primaryText else palette.hairlineBorder,
                                        shape = RoundedCornerShape(11.dp)
                                    )
                                    .clickable { selectedStatusName = status.storageKey }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .testTag("project_status_option_${status.storageKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = status.displayLabel,
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) palette.primaryText else palette.secondaryText
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Full-width bottom CTA button for comfortable thumb reach
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (!isSubmitting && name.trim().isNotEmpty()) palette.sendButtonBg else palette.controlSurface
                    )
                    .clickable(enabled = !isSubmitting, onClick = handleSubmit)
                    .padding(vertical = 14.dp)
                    .testTag("project_form_primary_cta"),
                contentAlignment = Alignment.Center
            ) {
                if (isSubmitting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = palette.primaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isEditMode) "Saving…" else "Creating…",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = palette.primaryText
                        )
                    }
                } else {
                    Text(
                        text = if (isEditMode) "Save changes" else "Create project",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = if (name.trim().isNotEmpty()) palette.sendButtonContent else palette.secondaryText
                    )
                }
            }
        }
    }
}
