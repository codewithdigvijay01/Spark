package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.memory.MemoryCategory
import com.example.data.memory.SparkMemory
import com.example.data.memory.SparkMemoryEngine
import com.example.data.memory.SparkPersona
import com.example.ui.theme.InterFont
import com.example.ui.theme.SquirclePill
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.surface
import com.example.util.SparkHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkMemoryVaultSheet(
    onDismiss: () -> Unit,
    isDark: Boolean = false
) {
    val context = LocalContext.current
    val memories by SparkMemoryEngine.memories.collectAsState()
    val isPaused by SparkMemoryEngine.isMemoryPaused.collectAsState()
    val customInstructions by SparkMemoryEngine.customInstructions.collectAsState()
    val isGuest = remember { SparkMemoryEngine.isGuestUser() }

    var newMemoryText by remember { mutableStateOf("") }
    var addErrorText by remember { mutableStateOf<String?>(null) }
    var isAdding by remember { mutableStateOf(false) }

    var editingMemoryId by remember { mutableStateOf<String?>(null) }
    var editingMemoryText by remember { mutableStateOf("") }

    var showCustomInstructions by remember { mutableStateOf(false) }
    var knowAboutYouDraft by remember(customInstructions.knowAboutYou) {
        mutableStateOf(customInstructions.knowAboutYou)
    }
    var howToRespondDraft by remember(customInstructions.howToRespond) {
        mutableStateOf(customInstructions.howToRespond)
    }
    var instructionsSavedBanner by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val sheetBg = if (isDark) Color(0xFF121215) else Color(0xFFF5F5F7)
    val cardFill = if (isDark) Color(0xFF18181C).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFF0F172A).copy(alpha = 0.07f)
    val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accentBlue = Color(0xFF2563EB)

    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .surface(
                                shape = CircleShape,
                                fill = accentBlue.copy(alpha = 0.12f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Spark Memory",
                            tint = accentBlue,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Spark Memory",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = textPrimary
                        )
                        Text(
                            text = when {
                                isGuest -> "Off for guests — sign in to save memories"
                                isPaused -> "Memory is currently paused"
                                else -> "${memories.count { it.isActive }} saved facts"
                            },
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = textSecondary
                        )
                    }
                }

                if (!isGuest) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .surface(
                                    shape = SquirclePill,
                                    fill = accentBlue.copy(alpha = 0.12f),
                                    border = BorderStroke(0.5.dp, accentBlue.copy(alpha = 0.25f))
                                )
                                .clickable {
                                    isAdding = !isAdding
                                    addErrorText = null
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("add_memory_toggle_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isAdding) Icons.Default.Close else Icons.Default.Add,
                                    contentDescription = "Add memory",
                                    tint = accentBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isAdding) "Close" else "Add memory",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = accentBlue
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isGuest) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(18.dp),
                            fill = cardFill,
                            border = BorderStroke(0.8.dp, cardBorder),
                            shadowElevation = 2.dp
                        )
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Memory and custom personas are disabled in Guest mode. Sign in with Google in Account to save durable preferences and sync across devices.",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = textSecondary,
                        lineHeight = 19.sp
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            } else {
                // Pause Switch + Clear All Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(18.dp),
                            fill = cardFill,
                            border = BorderStroke(0.8.dp, cardBorder),
                            shadowElevation = 2.dp
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pause Memory",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = textPrimary
                        )
                        Text(
                            text = "Stop injecting or suggesting memories in chats",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = textSecondary
                        )
                    }
                    com.example.ui.components.SparkSwitch(
                        checked = isPaused,
                        onCheckedChange = { paused ->
                            SparkMemoryEngine.setMemoryPaused(context, paused)
                            SparkHaptics.tick(context)
                        },
                        modifier = Modifier.testTag("pause_memory_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Custom Instructions Card (2 fields, max 400 chars each)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(18.dp),
                            fill = cardFill,
                            border = BorderStroke(0.8.dp, cardBorder),
                            shadowElevation = 2.dp
                        )
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCustomInstructions = !showCustomInstructions },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Custom Instructions",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = textPrimary
                            )
                            Text(
                                text = if (customInstructions.knowAboutYou.isNotBlank() || customInstructions.howToRespond.isNotBlank()) {
                                    "Active — shaping how Spark responds"
                                } else {
                                    "Tell Spark about yourself & how to respond"
                                },
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = textSecondary
                            )
                        }
                        Text(
                            text = if (showCustomInstructions) "Hide" else "Edit",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = accentBlue
                        )
                    }

                    AnimatedVisibility(visible = showCustomInstructions) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "What should Spark know about you",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = textPrimary
                                )
                                Text(
                                    text = "${knowAboutYouDraft.length}/${SparkMemoryEngine.MAX_CUSTOM_INSTRUCTION_CHARS}",
                                    fontFamily = InterFont,
                                    fontSize = 11.sp,
                                    color = textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = knowAboutYouDraft,
                                onValueChange = {
                                    knowAboutYouDraft = it.take(SparkMemoryEngine.MAX_CUSTOM_INSTRUCTION_CHARS)
                                    instructionsSavedBanner = false
                                },
                                placeholder = {
                                    Text(
                                        "e.g., I'm an Android developer based in Bengaluru...",
                                        fontSize = 13.sp,
                                        fontFamily = InterFont
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_instruction_know_input"),
                                maxLines = 3,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentBlue,
                                    unfocusedBorderColor = cardBorder,
                                    focusedTextColor = textPrimary,
                                    unfocusedTextColor = textPrimary
                                )
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "How should Spark respond",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = textPrimary
                                )
                                Text(
                                    text = "${howToRespondDraft.length}/${SparkMemoryEngine.MAX_CUSTOM_INSTRUCTION_CHARS}",
                                    fontFamily = InterFont,
                                    fontSize = 11.sp,
                                    color = textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = howToRespondDraft,
                                onValueChange = {
                                    howToRespondDraft = it.take(SparkMemoryEngine.MAX_CUSTOM_INSTRUCTION_CHARS)
                                    instructionsSavedBanner = false
                                },
                                placeholder = {
                                    Text(
                                        "e.g., Keep answers concise and show Kotlin code examples first...",
                                        fontSize = 13.sp,
                                        fontFamily = InterFont
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_instruction_respond_input"),
                                maxLines = 3,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentBlue,
                                    unfocusedBorderColor = cardBorder,
                                    focusedTextColor = textPrimary,
                                    unfocusedTextColor = textPrimary
                                )
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (instructionsSavedBanner) "Saved" else "",
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF10B981)
                                )
                                Box(
                                    modifier = Modifier
                                        .surface(
                                            shape = SquirclePill,
                                            fill = accentBlue
                                        )
                                        .clickable {
                                            SparkMemoryEngine.saveCustomInstructions(
                                                context = context,
                                                knowAboutYou = knowAboutYouDraft,
                                                howToRespond = howToRespondDraft
                                            )
                                            instructionsSavedBanner = true
                                            SparkHaptics.success(context)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("save_custom_instructions_button")
                                ) {
                                    Text(
                                        text = "Save Instructions",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Add Memory Form
                AnimatedVisibility(visible = isAdding) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .surface(
                                shape = SquircleShape(18.dp),
                                fill = cardFill,
                                border = BorderStroke(0.8.dp, cardBorder),
                                shadowElevation = 2.dp
                            )
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "Add a Memory Fact",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = textPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = newMemoryText,
                            onValueChange = {
                                newMemoryText = it.take(240)
                                addErrorText = null
                            },
                            placeholder = {
                                Text(
                                    "e.g., I prefer TypeScript and dark mode UIs",
                                    fontSize = 13.sp,
                                    fontFamily = InterFont
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_memory_input"),
                            maxLines = 3,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentBlue,
                                unfocusedBorderColor = cardBorder,
                                focusedTextColor = textPrimary,
                                unfocusedTextColor = textPrimary
                            )
                        )
                        if (addErrorText != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = addErrorText.orEmpty(),
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = Color(0xFFEF4444)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .surface(
                                        shape = SquirclePill,
                                        fill = accentBlue
                                    )
                                    .clickable {
                                        val cleaned = newMemoryText.trim()
                                        if (cleaned.isNotEmpty()) {
                                            if (SparkMemoryEngine.isSensitiveMemoryTopic(cleaned)) {
                                                addErrorText = "Sensitive topics (health, money, politics, religion, sexuality, minors) cannot be saved."
                                            } else {
                                                SparkMemoryEngine.addMemory(
                                                    context = context,
                                                    content = cleaned,
                                                    category = MemoryCategory.PREFERENCE,
                                                    sourceChatId = "",
                                                    sourceChatTitle = "Added manually"
                                                )
                                                SparkHaptics.success(context)
                                                newMemoryText = ""
                                                addErrorText = null
                                                isAdding = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("save_new_memory_button")
                            ) {
                                Text(
                                    text = "Save",
                                    fontFamily = InterFont,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                // Memories Section Header + Clear All
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SAVED FACTS (${memories.size})",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = textSecondary
                    )
                    if (memories.isNotEmpty()) {
                        Text(
                            text = "Clear all",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color(0xFFEF4444),
                            modifier = Modifier
                                .clickable {
                                    SparkMemoryEngine.clearAllMemories(context)
                                    SparkHaptics.warning(context)
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("clear_all_memories_button")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (memories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .surface(
                                shape = SquircleShape(18.dp),
                                fill = cardFill,
                                border = BorderStroke(0.8.dp, cardBorder)
                            )
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No memories saved yet. Spark will suggest saving preferences when you share them in chat, or you can tap 'Add memory' above.",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = textSecondary,
                            lineHeight = 18.sp
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        memories.forEach { mem ->
                            val isEditingThis = editingMemoryId == mem.id
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .surface(
                                        shape = SquircleShape(16.dp),
                                        fill = cardFill,
                                        border = BorderStroke(0.8.dp, cardBorder),
                                        shadowElevation = 1.dp
                                    )
                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                            ) {
                                if (isEditingThis) {
                                    OutlinedTextField(
                                        value = editingMemoryText,
                                        onValueChange = { editingMemoryText = it.take(240) },
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 3,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = accentBlue,
                                            unfocusedBorderColor = cardBorder,
                                            focusedTextColor = textPrimary,
                                            unfocusedTextColor = textPrimary
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Cancel",
                                            fontFamily = InterFont,
                                            fontSize = 12.sp,
                                            color = textSecondary,
                                            modifier = Modifier
                                                .clickable { editingMemoryId = null }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .surface(shape = SquirclePill, fill = accentBlue)
                                                .clickable {
                                                    SparkMemoryEngine.editMemory(context, mem.id, editingMemoryText)
                                                    editingMemoryId = null
                                                    SparkHaptics.success(context)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "Save",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = Color.White
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mem.content,
                                                fontFamily = InterFont,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = textPrimary
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            val dateStr = remember(mem.createdAt) {
                                                dateFormatter.format(Date(mem.createdAt))
                                            }
                                            val sourceLabel = mem.sourceChatTitle.ifBlank { "Chat" }
                                            Text(
                                                text = "$dateStr • Source: $sourceLabel",
                                                fontFamily = InterFont,
                                                fontSize = 11.sp,
                                                color = textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    editingMemoryId = mem.id
                                                    editingMemoryText = mem.content
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = "Edit memory",
                                                    tint = textSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    SparkMemoryEngine.deleteMemory(context, mem.id)
                                                    SparkHaptics.warning(context)
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Delete memory",
                                                    tint = Color(0xFFEF4444),
                                                    modifier = Modifier.size(16.dp)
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
    }
}

/**
 * PART A: Persona selector & Custom Persona creator/editor bottom sheet.
 * Used in:
 * - Chat More (`•••`) menu & header persona pill (per-chat persona)
 * - New Chat sidebar sheet
 * - Account -> Default Persona
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SparkPersonaSheet(
    selectedPersonaId: String,
    isDefaultSelectorMode: Boolean = false,
    isDark: Boolean = false,
    onSelectPersona: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val customPersonas by SparkMemoryEngine.customPersonas.collectAsState()
    val isGuest = remember { SparkMemoryEngine.isGuestUser() }

    var isEditingCustom by remember { mutableStateOf(false) }
    var editingPersonaId by remember { mutableStateOf<String?>(null) }
    var customName by remember { mutableStateOf("") }
    var customIconName by remember { mutableStateOf("spark") }
    var customInstruction by remember { mutableStateOf("") }
    val selectedTones = remember { mutableStateListOf<String>() }
    var customLanguage by remember { mutableStateOf("Auto") }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Unified Design System Tokens (#FFFFFF, #F8F8FA, #111114, #777780, #E8E8ED, #F3F3F6)
    val sheetBg = if (isDark) Color(0xFF11131A) else Color(0xFFFFFFFF)
    val cardFill = if (isDark) Color(0xFF181C26) else Color(0xFFFFFFFF)
    val selectedCardFill = if (isDark) Color(0xFF1E2536) else Color(0xFFF8F8FA)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE8E8ED)
    val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF111114)
    val textSecondary = if (isDark) Color(0xFF94A3B8) else Color(0xFF777780)
    val subtleSurface = if (isDark) Color(0xFF222836) else Color(0xFFF3F3F6)
    val accentBlue = Color(0xFF2563EB)

    val availableToneChips = remember {
        listOf(
            "Step by step",
            "With examples",
            "Casual",
            "Hinglish",
            "Short",
            "Code first",
            "Creative",
            "Formal",
            "One by one",
            "Motivating"
        )
    }
    val availableLanguages = remember { listOf("Auto", "English", "Hinglish", "Hindi") }
    val availableIcons = remember {
        listOf("spark", "school", "chat", "code", "edit", "smart_toy", "quiz", "bolt")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = sheetBg,
        tonalElevation = 0.dp,
        dragHandle = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.22f) else Color(0xFFE8E8ED))
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 490.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            // Compact title section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEditingCustom) {
                            if (editingPersonaId == null) "Create Custom Persona" else "Edit Custom Persona"
                        } else if (isDefaultSelectorMode) {
                            "Default Persona"
                        } else {
                            "Persona"
                        },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.5.sp,
                        letterSpacing = (-0.2).sp,
                        color = textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isDefaultSelectorMode) {
                            "Used automatically when starting new chats"
                        } else {
                            "Shapes assistant tone and response style"
                        },
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = textSecondary
                    )
                }

                if (!isEditingCustom && !isGuest) {
                    Box(
                        modifier = Modifier
                            .surface(
                                shape = SquirclePill,
                                fill = subtleSurface,
                                border = BorderStroke(1.dp, cardBorder)
                            )
                            .clickable {
                                editingPersonaId = null
                                customName = ""
                                customIconName = "spark"
                                customInstruction = ""
                                selectedTones.clear()
                                customLanguage = "Auto"
                                isEditingCustom = true
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("create_custom_persona_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Create Persona",
                                tint = textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Custom",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = textPrimary
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (isEditingCustom) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .surface(
                                shape = SquircleShape(16.dp),
                                fill = selectedCardFill,
                                border = BorderStroke(1.dp, cardBorder)
                            )
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "Persona Name",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it.take(40) },
                            placeholder = { Text("e.g., Physics Mentor", fontSize = 13.sp, fontFamily = InterFont, color = textSecondary) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentBlue,
                                unfocusedBorderColor = cardBorder,
                                focusedTextColor = textPrimary,
                                unfocusedTextColor = textPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Icon",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableIcons.forEach { iconKey ->
                                val isSelected = customIconName == iconKey
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .surface(
                                            shape = SquircleShape(10.dp),
                                            fill = if (isSelected) accentBlue.copy(alpha = 0.12f) else subtleSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) accentBlue else cardBorder
                                            )
                                        )
                                        .clickable { customIconName = iconKey },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = personaIconForName(iconKey),
                                        contentDescription = iconKey,
                                        tint = if (isSelected) accentBlue else textSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "System Instruction",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = textPrimary
                            )
                            Text(
                                text = "${customInstruction.length}/${SparkMemoryEngine.MAX_PERSONA_INSTRUCTION_CHARS}",
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customInstruction,
                            onValueChange = {
                                customInstruction = it.take(SparkMemoryEngine.MAX_PERSONA_INSTRUCTION_CHARS)
                            },
                            placeholder = {
                                Text(
                                    "Describe how this persona thinks, structures answers, and speaks...",
                                    fontSize = 13.sp,
                                    fontFamily = InterFont,
                                    color = textSecondary
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 5,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentBlue,
                                unfocusedBorderColor = cardBorder,
                                focusedTextColor = textPrimary,
                                unfocusedTextColor = textPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tone Chips",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableToneChips.forEach { chip ->
                                val isSelected = selectedTones.contains(chip)
                                Box(
                                    modifier = Modifier
                                        .surface(
                                            shape = SquirclePill,
                                            fill = if (isSelected) accentBlue.copy(alpha = 0.12f) else subtleSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) accentBlue else cardBorder
                                            )
                                        )
                                        .clickable {
                                            if (isSelected) selectedTones.remove(chip) else selectedTones.add(chip)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = chip,
                                        fontFamily = InterFont,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) accentBlue else textSecondary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Language Preference",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableLanguages.forEach { lang ->
                                val isSelected = customLanguage.equals(lang, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .surface(
                                            shape = SquirclePill,
                                            fill = if (isSelected) accentBlue.copy(alpha = 0.12f) else subtleSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) accentBlue else cardBorder
                                            )
                                        )
                                        .clickable { customLanguage = lang }
                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = lang,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) accentBlue else textSecondary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cancel",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = textSecondary,
                                modifier = Modifier
                                    .clickable { isEditingCustom = false }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .surface(shape = SquirclePill, fill = textPrimary)
                                    .clickable {
                                        if (customName.isNotBlank()) {
                                            val saved = SparkMemoryEngine.saveCustomPersona(
                                                context = context,
                                                existingId = editingPersonaId,
                                                name = customName,
                                                iconName = customIconName,
                                                instruction = customInstruction,
                                                toneChips = selectedTones.toList(),
                                                languagePreference = customLanguage
                                            )
                                            isEditingCustom = false
                                            if (saved != null) {
                                                SparkHaptics.success(context)
                                                onSelectPersona(saved.id)
                                                onDismiss()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("save_custom_persona_button")
                            ) {
                                Text(
                                    text = "Save Persona",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (isDark) Color(0xFF111114) else Color.White
                                )
                            }
                        }
                    }
                } else {
                    // Built-in Personas List
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SparkMemoryEngine.BUILT_IN_PERSONAS.forEach { persona ->
                            PersonaRowCard(
                                persona = persona,
                                isSelected = selectedPersonaId == persona.id,
                                isDark = isDark,
                                cardFill = cardFill,
                                selectedCardFill = selectedCardFill,
                                subtleSurface = subtleSurface,
                                cardBorder = cardBorder,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accentBlue = accentBlue,
                                onSelect = {
                                    SparkHaptics.tick(context)
                                    onSelectPersona(persona.id)
                                    onDismiss()
                                }
                            )
                        }
                    }

                    if (!isGuest && customPersonas.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "CUSTOM PERSONAS",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp,
                            color = textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            customPersonas.forEach { persona ->
                                PersonaRowCard(
                                    persona = persona,
                                    isSelected = selectedPersonaId == persona.id,
                                    isDark = isDark,
                                    cardFill = cardFill,
                                    selectedCardFill = selectedCardFill,
                                    subtleSurface = subtleSurface,
                                    cardBorder = cardBorder,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    accentBlue = accentBlue,
                                    onSelect = {
                                        SparkHaptics.tick(context)
                                        onSelectPersona(persona.id)
                                        onDismiss()
                                    },
                                    onEdit = {
                                        editingPersonaId = persona.id
                                        customName = persona.name
                                        customIconName = persona.iconName
                                        customInstruction = persona.instruction
                                        selectedTones.clear()
                                        selectedTones.addAll(persona.toneChips)
                                        customLanguage = persona.languagePreference
                                        isEditingCustom = true
                                    },
                                    onDelete = {
                                        SparkMemoryEngine.deleteCustomPersona(context, persona.id)
                                        SparkHaptics.warning(context)
                                    }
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
private fun PersonaRowCard(
    persona: SparkPersona,
    isSelected: Boolean,
    isDark: Boolean,
    cardFill: Color,
    selectedCardFill: Color = cardFill,
    subtleSurface: Color = Color(0xFFF3F3F6),
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    onSelect: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val activeBorderColor = if (isSelected) {
        if (isDark) accentBlue else Color(0xFF111114)
    } else {
        cardBorder
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .surface(
                shape = SquircleShape(14.dp),
                fill = if (isSelected) selectedCardFill else cardFill,
                border = BorderStroke(
                    width = if (isSelected) 1.2.dp else 1.dp,
                    color = activeBorderColor
                ),
                shadowElevation = 0.dp
            )
            .clickable { onSelect() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("persona_item_${persona.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .surface(
                        shape = SquircleShape(10.dp),
                        fill = if (isSelected) {
                            if (isDark) accentBlue.copy(alpha = 0.2f) else Color(0xFF111114)
                        } else {
                            subtleSurface
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = personaIconForName(persona.iconName),
                    contentDescription = persona.name,
                    tint = if (isSelected) {
                        if (isDark) accentBlue else Color.White
                    } else {
                        textPrimary
                    },
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = persona.name,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = textPrimary
                    )
                    if (persona.toneChips.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(SquirclePill)
                                .background(subtleSurface)
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = persona.toneChips.first(),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                color = textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                val summaryText = if (persona.instruction.isNotBlank()) {
                    persona.instruction
                } else {
                    "Balanced, helpful everyday responses"
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summaryText,
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onEdit != null) {
                IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit Persona",
                        tint = textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Persona",
                        tint = Color(0xFFDC2626),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            if (isSelected) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = if (isDark) accentBlue else textPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

/**
 * PART B: Bottom sheet shown when the user taps the "Memory used" chip under an answer.
 * Lists the memory items used and lets the user remove any of them so they immediately stop being used.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryUsedDetailSheet(
    usedMemoryIds: List<String>,
    isDark: Boolean = false,
    onRemoveMemory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val allMemories by SparkMemoryEngine.memories.collectAsState()
    val usedMemories: List<SparkMemory> = remember(usedMemoryIds, allMemories) {
        val byId = allMemories.associateBy { it.id }
        usedMemoryIds.mapNotNull { byId[it] }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetBg = if (isDark) Color(0xFF121215) else Color(0xFFF5F5F7)
    val cardFill = if (isDark) Color(0xFF18181C).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFF0F172A).copy(alpha = 0.07f)
    val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accentBlue = Color(0xFF2563EB)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Memory used in this answer",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Remove any item below to delete it from Spark Memory and stop using it in future answers.",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = textSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (usedMemories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .surface(
                            shape = SquircleShape(16.dp),
                            fill = cardFill,
                            border = BorderStroke(0.8.dp, cardBorder)
                        )
                        .padding(16.dp)
                ) {
                    Text(
                        text = "All referenced memories have been removed.",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = textSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(usedMemories, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .surface(
                                    shape = SquircleShape(15.dp),
                                    fill = cardFill,
                                    border = BorderStroke(0.8.dp, cardBorder)
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.content,
                                    fontFamily = InterFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = textPrimary
                                )
                                if (item.sourceChatTitle.isNotBlank()) {
                                    Text(
                                        text = "Source: ${item.sourceChatTitle}",
                                        fontFamily = InterFont,
                                        fontSize = 11.sp,
                                        color = textSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .surface(
                                        shape = SquirclePill,
                                        fill = Color(0xFFEF4444).copy(alpha = 0.12f)
                                    )
                                    .clickable {
                                        onRemoveMemory(item.id)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("remove_used_memory_${item.id}")
                            ) {
                                Text(
                                    text = "Remove",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Color(0xFFEF4444)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun cardBgChip(isDark: Boolean): Color =
    if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)

fun personaIconForName(iconName: String): ImageVector = when (iconName.lowercase(Locale.ROOT)) {
    "school" -> Icons.Default.School
    "chat" -> Icons.Default.Forum
    "code" -> Icons.Default.Code
    "edit" -> Icons.Default.Edit
    "smart_toy" -> Icons.Default.SmartToy
    "quiz" -> Icons.Default.Quiz
    "bolt" -> Icons.Default.Bolt
    "person" -> Icons.Default.Person
    else -> Icons.Default.AutoAwesome
}
