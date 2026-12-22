package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.tools.BuiltInGuidedTool
import com.example.data.tools.CustomToolField
import com.example.data.tools.CustomToolModel
import com.example.data.tools.CustomToolsEngine
import com.example.data.tools.ToolFieldType
import com.example.data.tools.ToolOutputFormat
import com.example.ui.screens.main.SelectedTool
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import kotlinx.coroutines.launch

fun parseColorHexSafe(hex: String, fallback: Color = Color(0xFF2563EB)): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

/**
 * PART A: GUIDED FORM SHEET FOR BUILT-IN TOOLS (2 to 5 fields with defaults + "Advanced" free-text option)
 * AND SAVED CUSTOM TOOLS.
 * When submitted, launches normal streaming chat under the tool chip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuidedToolFormSheet(
    builtInTool: BuiltInGuidedTool? = null,
    customTool: CustomToolModel? = null,
    onDismiss: () -> Unit,
    onRunToolInChat: (promptText: String, selectedTool: SelectedTool) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val title = builtInTool?.name ?: customTool?.name ?: "Tool"
    val description = builtInTool?.description ?: customTool?.description ?: ""
    val accentColor = parseColorHexSafe(builtInTool?.colorHex ?: customTool?.colorHex ?: "#2563EB")
    val fields = builtInTool?.fields ?: customTool?.fields.orEmpty()

    val fieldValues = remember(builtInTool?.id, customTool?.id) {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { f -> put(f.id, f.defaultValue) }
        }
    }
    var showAdvanced by remember { mutableStateOf(false) }
    var advancedFreeText by remember { mutableStateOf("") }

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
                .testTag("guided_tool_form_sheet"),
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = tokens.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (description.isNotBlank()) {
                            Text(
                                text = description,
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = tokens.secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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

            // Guided fields (2 to 5 fields with defaults)
            fields.forEach { field ->
                val currentValue = fieldValues[field.id] ?: field.defaultValue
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = field.label.uppercase(),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )

                    if (field.type == ToolFieldType.CHOICE && field.options.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            field.options.forEach { option ->
                                val selected = currentValue == option
                                Box(
                                    modifier = Modifier
                                        .surface(
                                            shape = SquircleShape(12.dp),
                                            backgroundColor = if (selected) accentColor else if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F5F9),
                                            borderColor = if (selected) accentColor else borderCol,
                                            shadowElevation = 0.dp
                                        )
                                        .clickable { fieldValues[field.id] = option }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = option,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = if (selected) Color.White else tokens.text
                                    )
                                }
                            }
                        }
                    } else {
                        BasicTextField(
                            value = currentValue,
                            onValueChange = { fieldValues[field.id] = it },
                            textStyle = TextStyle(
                                fontFamily = InterFont,
                                fontSize = 14.5.sp,
                                color = tokens.text
                            ),
                            cursorBrush = SolidColor(accentColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(
                                    min = if (field.type == ToolFieldType.LONG_TEXT) 68.dp else 28.dp,
                                    max = 140.dp
                                )
                                .testTag("guided_field_${field.id}"),
                            decorationBox = { inner ->
                                Box {
                                    if (currentValue.isEmpty()) {
                                        Text(
                                            text = field.placeholder.ifBlank { "Enter ${field.label.lowercase()}..." },
                                            fontFamily = InterFont,
                                            fontSize = 14.sp,
                                            color = tokens.secondary.copy(alpha = 0.6f)
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                }
            }

            // "Advanced" free-text option toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp)
                    .testTag("guided_tool_advanced_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showAdvanced) "Hide Advanced free-text option" else "+ Advanced free-text instructions",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = accentColor
                )
            }

            if (showAdvanced) {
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
                        text = "ADVANCED FREE-TEXT INSTRUCTIONS",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                    BasicTextField(
                        value = advancedFreeText,
                        onValueChange = { advancedFreeText = it },
                        textStyle = TextStyle(
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            color = tokens.text
                        ),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp, max = 120.dp)
                            .testTag("guided_tool_advanced_input"),
                        decorationBox = { inner ->
                            Box {
                                if (advancedFreeText.isEmpty()) {
                                    Text(
                                        text = "Add custom constraints, language, or formatting details...",
                                        fontFamily = InterFont,
                                        fontSize = 13.5.sp,
                                        color = tokens.secondary.copy(alpha = 0.6f)
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
            }

            // Run Tool button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = accentColor,
                        borderColor = accentColor,
                        shadowElevation = 3.dp
                    )
                    .clickable {
                        if (builtInTool != null) {
                            val prompt = builtInTool.buildPrompt(fieldValues, advancedFreeText)
                            val sel = builtInTool.toSelectedTool(fieldValues, advancedFreeText)
                            onRunToolInChat(prompt, sel)
                        } else if (customTool != null) {
                            val prompt = customTool.buildPrompt(fieldValues, advancedFreeText)
                            val sel = SelectedTool(
                                id = "custom_tool_${customTool.id}",
                                label = customTool.name,
                                prompt = "${customTool.buildSystemInstruction()}\n\n$prompt"
                            )
                            onRunToolInChat(prompt, sel)
                        }
                    }
                    .testTag("guided_tool_run_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Run $title",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * PART B1: CUSTOM TOOL BUILDER SHEET ("My Tools")
 * Includes:
 * - AI helper: "Describe the tool you want" and Gemini creates the whole definition
 * - Name, icon & color, description, instruction (max 1500 chars)
 * - Up to 5 input fields (text, long text, choice, number, image)
 * - Output format (markdown, bullet list, table) & sample input
 * - Live Test Panel before saving
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomToolBuilderSheet(
    initialTool: CustomToolModel? = null,
    onDismiss: () -> Unit,
    onSaved: (CustomToolModel) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var aiHelperSentence by remember { mutableStateOf("") }
    var isGeneratingFromAi by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf(initialTool?.name.orEmpty()) }
    var iconName by remember { mutableStateOf(initialTool?.iconName ?: "sparkles") }
    var colorHex by remember { mutableStateOf(initialTool?.colorHex ?: "#2563EB") }
    var description by remember { mutableStateOf(initialTool?.description.orEmpty()) }
    var instruction by remember { mutableStateOf(initialTool?.instruction.orEmpty()) }
    var outputFormat by remember { mutableStateOf(initialTool?.outputFormat ?: ToolOutputFormat.MARKDOWN) }
    var sampleInput by remember { mutableStateOf(initialTool?.sampleInput.orEmpty()) }
    val fields = remember {
        mutableStateListOf<CustomToolField>().apply {
            if (initialTool != null && initialTool.fields.isNotEmpty()) {
                addAll(initialTool.fields.take(5))
            } else {
                add(CustomToolField(label = "Topic or input", type = ToolFieldType.TEXT, defaultValue = ""))
            }
        }
    }

    var testInput by remember { mutableStateOf(initialTool?.sampleInput.orEmpty()) }
    var testOutput by remember { mutableStateOf("") }
    var isTesting by remember { mutableStateOf(false) }

    val accentColor = parseColorHexSafe(colorHex)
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
                .testTag("custom_tool_builder_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (initialTool == null) "Create Custom Tool" else "Edit Custom Tool",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = tokens.text
                )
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

            // AI Helper: "Describe the tool you want"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = if (tokens.isDark) Color(0xFF172542) else Color(0xFFF4F7FF),
                        borderColor = Color(0xFF2563EB).copy(alpha = 0.28f),
                        shadowElevation = 1.dp
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF2563EB),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "AI HELPER — DESCRIBE THE TOOL YOU WANT",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color(0xFF2563EB)
                    )
                }
                BasicTextField(
                    value = aiHelperSentence,
                    onValueChange = { aiHelperSentence = it },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = tokens.text),
                    cursorBrush = SolidColor(Color(0xFF2563EB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_ai_helper_input"),
                    decorationBox = { inner ->
                        Box {
                            if (aiHelperSentence.isEmpty()) {
                                Text(
                                    text = "e.g., Turn messy lecture notes into a 5-row comparison table...",
                                    fontFamily = InterFont,
                                    fontSize = 13.5.sp,
                                    color = tokens.secondary.copy(alpha = 0.65f)
                                )
                            }
                            inner()
                        }
                    }
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .surface(
                            shape = SquircleShape(11.dp),
                            backgroundColor = Color(0xFF2563EB),
                            borderColor = Color(0xFF2563EB),
                            shadowElevation = 1.dp
                        )
                        .clickable(enabled = !isGeneratingFromAi && aiHelperSentence.isNotBlank()) {
                            isGeneratingFromAi = true
                            scope.launch {
                                val generated = CustomToolsEngine.generateToolFromSentence(
                                    context = context,
                                    descriptionSentence = aiHelperSentence
                                )
                                name = generated.name
                                iconName = generated.iconName
                                colorHex = generated.colorHex
                                description = generated.description
                                instruction = generated.instruction
                                outputFormat = generated.outputFormat
                                sampleInput = generated.sampleInput
                                testInput = generated.sampleInput
                                fields.clear()
                                fields.addAll(generated.fields.take(5))
                                isGeneratingFromAi = false
                            }
                        }
                        .padding(horizontal = 14.dp)
                        .testTag("custom_tool_ai_helper_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isGeneratingFromAi) "Building definition..." else "Auto-fill with Gemini",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = Color.White
                    )
                }
            }

            // Name & Description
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "TOOL NAME & COLOR",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    textStyle = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = tokens.text
                    ),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_name_input"),
                    decorationBox = { inner ->
                        Box {
                            if (name.isEmpty()) {
                                Text(
                                    text = "Tool name (e.g., Code Reviewer)",
                                    fontFamily = InterFont,
                                    fontSize = 14.5.sp,
                                    color = tokens.secondary.copy(alpha = 0.6f)
                                )
                            }
                            inner()
                        }
                    }
                )

                // Color picker row
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomToolsEngine.TOOL_COLOR_OPTIONS.forEach { hex ->
                        val col = parseColorHexSafe(hex)
                        val isSelected = colorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 30.dp else 26.dp)
                                .clip(CircleShape)
                                .background(col)
                                .clickable { colorHex = hex }
                        )
                    }
                }

                BasicTextField(
                    value = description,
                    onValueChange = { description = it.take(300) },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = tokens.text),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (description.isEmpty()) {
                                Text(
                                    text = "Short description...",
                                    fontFamily = InterFont,
                                    fontSize = 13.5.sp,
                                    color = tokens.secondary.copy(alpha = 0.6f)
                                )
                            }
                            inner()
                        }
                    }
                )
            }

            // System Instruction (max 1500 chars)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SYSTEM INSTRUCTION",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                    Text(
                        text = "${instruction.length}/${CustomToolsEngine.MAX_INSTRUCTION_LENGTH}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                }
                BasicTextField(
                    value = instruction,
                    onValueChange = { instruction = it.take(CustomToolsEngine.MAX_INSTRUCTION_LENGTH) },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = tokens.text),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp, max = 160.dp)
                        .testTag("custom_tool_instruction_input"),
                    decorationBox = { inner ->
                        Box {
                            if (instruction.isEmpty()) {
                                Text(
                                    text = "System prompt telling Spark how this tool should analyze and respond...",
                                    fontFamily = InterFont,
                                    fontSize = 13.5.sp,
                                    color = tokens.secondary.copy(alpha = 0.6f)
                                )
                            }
                            inner()
                        }
                    }
                )
            }

            // Up to 5 Input Fields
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "INPUT FIELDS (${fields.size}/5)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                    if (fields.size < 5) {
                        Row(
                            modifier = Modifier
                                .clickable {
                                    fields.add(
                                        CustomToolField(
                                            label = "Field ${fields.size + 1}",
                                            type = ToolFieldType.TEXT
                                        )
                                    )
                                }
                                .testTag("custom_tool_add_field_button"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add field",
                                tint = accentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Add field",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = accentColor
                            )
                        }
                    }
                }

                fields.forEachIndexed { idx, field ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BasicTextField(
                            value = field.label,
                            onValueChange = { newLabel ->
                                fields[idx] = field.copy(label = newLabel.take(40))
                            },
                            textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = tokens.text),
                            cursorBrush = SolidColor(accentColor),
                            modifier = Modifier
                                .weight(1f)
                                .surface(
                                    shape = SquircleShape(10.dp),
                                    backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFF3F5F9),
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )

                        // Cycle field type: text -> long text -> choice -> number -> image
                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquircleShape(10.dp),
                                    backgroundColor = accentColor.copy(alpha = 0.12f),
                                    borderColor = borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable {
                                    val nextOrd = (field.type.ordinal + 1) % ToolFieldType.entries.size
                                    fields[idx] = field.copy(type = ToolFieldType.entries[nextOrd])
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = field.type.label,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = accentColor
                            )
                        }

                        if (fields.size > 1) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove field",
                                tint = tokens.secondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { fields.removeAt(idx) }
                            )
                        }
                    }
                }
            }

            // Output Format (Markdown, Bullet list, Table)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "OUTPUT FORMAT",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tokens.secondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ToolOutputFormat.entries.forEach { fmt ->
                        val selected = outputFormat == fmt
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .surface(
                                    shape = SquircleShape(12.dp),
                                    backgroundColor = if (selected) accentColor else cardFill,
                                    borderColor = if (selected) accentColor else borderCol,
                                    shadowElevation = 0.dp
                                )
                                .clickable { outputFormat = fmt }
                                .padding(vertical = 9.dp)
                                .testTag("custom_tool_format_${fmt.storageKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fmt.label,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = if (selected) Color.White else tokens.text
                            )
                        }
                    }
                }
            }

            // Test Panel before saving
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "TEST PANEL (TRY BEFORE SAVING)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                    Row(
                        modifier = Modifier
                            .surface(
                                shape = SquircleShape(10.dp),
                                backgroundColor = accentColor.copy(alpha = 0.14f),
                                borderColor = borderCol,
                                shadowElevation = 0.dp
                            )
                            .clickable(enabled = !isTesting) {
                                isTesting = true
                                val draft = CustomToolModel(
                                    name = name.ifBlank { "Draft Tool" },
                                    iconName = iconName,
                                    colorHex = colorHex,
                                    description = description,
                                    instruction = instruction.ifBlank { "Provide a clear response." },
                                    fields = fields.toList(),
                                    outputFormat = outputFormat,
                                    sampleInput = testInput
                                )
                                scope.launch {
                                    testOutput = CustomToolsEngine.testCustomToolBeforeSave(
                                        context = context,
                                        toolDraft = draft,
                                        testInput = testInput
                                    )
                                    isTesting = false
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("custom_tool_test_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Test tool",
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isTesting) "Testing..." else "Run test",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = accentColor
                        )
                    }
                }

                BasicTextField(
                    value = testInput,
                    onValueChange = {
                        testInput = it
                        sampleInput = it
                    },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = tokens.text),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_sample_input"),
                    decorationBox = { inner ->
                        Box {
                            if (testInput.isEmpty()) {
                                Text(
                                    text = "Sample input to test this tool...",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    color = tokens.secondary.copy(alpha = 0.6f)
                                )
                            }
                            inner()
                        }
                    }
                )

                if (testOutput.isNotBlank()) {
                    Text(
                        text = testOutput,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = tokens.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .surface(
                                shape = SquircleShape(12.dp),
                                backgroundColor = if (tokens.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFF6F8FC),
                                borderColor = borderCol,
                                shadowElevation = 0.dp
                            )
                            .padding(10.dp)
                            .testTag("custom_tool_test_output")
                    )
                }
            }

            // Save Tool Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .surface(
                        shape = SquircleShape(16.dp),
                        backgroundColor = accentColor,
                        borderColor = accentColor,
                        shadowElevation = 3.dp
                    )
                    .clickable(enabled = name.isNotBlank() && instruction.isNotBlank()) {
                        val model = CustomToolModel(
                            id = initialTool?.id ?: java.util.UUID.randomUUID().toString(),
                            name = name.trim(),
                            iconName = iconName,
                            colorHex = colorHex,
                            description = description.trim(),
                            instruction = instruction.trim(),
                            fields = fields.toList(),
                            outputFormat = outputFormat,
                            sampleInput = sampleInput.trim(),
                            isImported = initialTool?.isImported ?: false,
                            isTrusted = initialTool?.isTrusted ?: true,
                            allowMemoryAccess = initialTool?.allowMemoryAccess ?: false
                        )
                        val saved = CustomToolsEngine.saveCustomTool(context, model)
                        onSaved(saved)
                    }
                    .testTag("custom_tool_save_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Save to My Tools",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * PART B2: SHARE CUSTOM TOOL SHEET (Link `spark://tool?...`, QR Code, or JSON)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomToolShareSheet(
    tool: CustomToolModel,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val shareLink = remember(tool) { tool.toDeepLinkUri() }
    val shareJson = remember(tool) { tool.toShareJson() }
    val qrMatrix = remember(shareLink) { CustomToolsEngine.generateQrMatrix(shareLink) }

    val sheetBg = if (tokens.isDark) Color(0xFF0D0D0F) else Color(0xFFFFFFFF)
    val cardFill = if (tokens.isDark) Color(0xFF141417) else Color.White
    val borderCol = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    fun copyToClipboard(label: String, value: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, value))
            onToast("$label copied to clipboard")
        } catch (_: Exception) {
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
                .testTag("custom_tool_share_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Share \"${tool.name}\"",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = tokens.text
                )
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

            // QR Code Canvas
            Box(
                modifier = Modifier
                    .size(176.dp)
                    .surface(
                        shape = SquircleShape(20.dp),
                        backgroundColor = Color.White,
                        borderColor = borderCol,
                        shadowElevation = 2.dp
                    )
                    .padding(16.dp)
                    .testTag("custom_tool_qr_canvas"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(144.dp)) {
                    val gridCount = qrMatrix.size
                    val cellSize = size.width / gridCount
                    for (r in 0 until gridCount) {
                        for (c in 0 until gridCount) {
                            if (qrMatrix[r][c]) {
                                drawRect(
                                    color = Color(0xFF0B0B0F),
                                    topLeft = Offset(c * cellSize, r * cellSize),
                                    size = Size(cellSize, cellSize)
                                )
                            }
                        }
                    }
                }
            }

            // Copy Link (`spark://tool?...`) and Copy JSON buttons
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
                            backgroundColor = Color(0xFF2563EB),
                            borderColor = Color(0xFF2563EB),
                            shadowElevation = 2.dp
                        )
                        .clickable { copyToClipboard("Tool Link", shareLink) }
                        .testTag("share_tool_copy_link_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Copy spark:// link",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color.White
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
                        .clickable { copyToClipboard("Tool JSON", shareJson) }
                        .testTag("share_tool_copy_json_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = tokens.text,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Copy JSON",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = tokens.text
                        )
                    }
                }
            }
        }
    }
}

/**
 * PART B3: IMPORT & "TRUST THIS TOOL" CONFIRMATION SHEET
 * Shows the imported tool's instruction first before allowing its first run,
 * and keeps Spark Memory access OFF by default unless the user explicitly enables it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomToolImportTrustSheet(
    initialPayload: String = "",
    preParsedTool: CustomToolModel? = null,
    onDismiss: () -> Unit,
    onToolTrustedAndImported: (CustomToolModel) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var rawInput by remember { mutableStateOf(initialPayload) }
    val parsedTool = remember(rawInput, preParsedTool) {
        preParsedTool ?: CustomToolModel.fromSharePayload(rawInput)
    }
    var allowMemoryAccess by remember { mutableStateOf(false) }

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
                .testTag("custom_tool_import_trust_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Review & Trust Imported Tool",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = tokens.text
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

            if (preParsedTool == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(14.dp),
                            backgroundColor = cardFill,
                            borderColor = borderCol,
                            shadowElevation = 1.dp
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "PASTE SPARK:// LINK OR JSON",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = tokens.secondary
                    )
                    BasicTextField(
                        value = rawInput,
                        onValueChange = { rawInput = it },
                        textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = tokens.text),
                        cursorBrush = SolidColor(Color(0xFF2563EB)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp, max = 110.dp)
                            .testTag("import_tool_payload_input"),
                        decorationBox = { inner ->
                            Box {
                                if (rawInput.isEmpty()) {
                                    Text(
                                        text = "Paste spark://tool?data=... or JSON...",
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        color = tokens.secondary.copy(alpha = 0.6f)
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
            }

            if (parsedTool != null) {
                // Inspect system instruction before trusting
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(16.dp),
                            backgroundColor = cardFill,
                            borderColor = Color(0xFFD97706).copy(alpha = 0.35f),
                            shadowElevation = 2.dp
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = parsedTool.name,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = tokens.text
                    )
                    if (parsedTool.description.isNotBlank()) {
                        Text(
                            text = parsedTool.description,
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = tokens.secondary
                        )
                    }
                    Text(
                        text = "SYSTEM INSTRUCTION (INSPECT BEFORE RUNNING)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color(0xFFD97706)
                    )
                    Text(
                        text = parsedTool.instruction,
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = tokens.text,
                        modifier = Modifier.testTag("import_tool_instruction_preview")
                    )
                }

                // Memory access opt-in (OFF by default for imported tools)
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
                            text = "Allow Spark Memory access",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = tokens.text
                        )
                        Text(
                            text = "Imported tools never get memory access unless you allow it",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = tokens.secondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    com.example.ui.components.SparkSwitch(
                        checked = allowMemoryAccess,
                        onCheckedChange = { allowMemoryAccess = it },
                        modifier = Modifier.testTag("import_tool_memory_switch")
                    )
                }

                // "Trust this tool" confirm button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .surface(
                            shape = SquircleShape(16.dp),
                            backgroundColor = Color(0xFF007AFF),
                            borderColor = Color(0xFF007AFF),
                            shadowElevation = 3.dp
                        )
                        .clickable {
                            val trustedModel = parsedTool.copy(
                                isImported = true,
                                isTrusted = true,
                                allowMemoryAccess = allowMemoryAccess
                            )
                            val saved = CustomToolsEngine.saveCustomTool(context, trustedModel)
                            onToolTrustedAndImported(saved)
                        }
                        .testTag("import_tool_trust_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Trust this tool",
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
