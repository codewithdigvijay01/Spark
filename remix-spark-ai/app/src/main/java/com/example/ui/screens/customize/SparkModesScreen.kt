package com.example.ui.screens.customize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.customize.PersonalityStyle
import com.example.data.customize.SparkMode
import com.example.data.customize.SparkModesManager
import com.example.util.SparkHaptics
import com.example.voice.VoiceCatalog
import com.example.voice.VoiceToneOption
import java.util.Calendar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SparkModesScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        SparkModesManager.initializeIfNeeded(context)
    }

    CustomizeFrameMonitorEffect()

    val modes by SparkModesManager.modes.collectAsState()
    val activeState by SparkModesManager.activeState.collectAsState()

    var editingMode by remember { mutableStateOf<SparkMode?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var schedulingMode by remember { mutableStateOf<SparkMode?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successTriggerKey by remember { mutableStateOf(0L) }

    val listState = rememberLazyListState()
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 130f).coerceIn(0f, 1f)
        }
    }

    CustomizePredictiveBackWrapper(onBack = onBack) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("spark_modes_screen"),
            containerColor = CustomizePalette.Background,
            topBar = {
                CustomizeCollapsibleLargeTitleBar(
                    title = "Spark Modes",
                    collapseFractionProvider = { collapseFraction },
                    onBack = onBack,
                    trailingContent = {
                        DrawOnCheckmarkBadge(triggerKey = successTriggerKey)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = CustomizePalette.PrimaryText,
                            modifier = Modifier
                                .customizePressScale097()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.lightTap(view)
                                    isCreatingNew = true
                                    editingMode = SparkMode(
                                        name = "",
                                        subtitle = "Custom personality, voice & device setup"
                                    )
                                }
                                .testTag("modes_create_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "New",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CustomizeMorphingHeaderIcon(
                            icon = Icons.Default.Bolt,
                            tint = Color(0xFF2563EB),
                            containerColor = Color(0xFFDBEAFE)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            CustomizeLargeTitleHeaderItem(
                                title = "Spark Modes",
                                subtitle = "Bundle personality, voice & real phone controls in one tap, voice command, or schedule.",
                                collapseFractionProvider = { collapseFraction }
                            )
                        }
                    }
                }

                // Active Mode Banner
                if (activeState.isActive && activeState.activeMode != null) {
                    item(key = "active_mode_banner") {
                        val active = activeState.activeMode!!
                        val timerLabel = activeState.formattedRemainingTimer()
                        CustomizeGroupCard(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .customizeUltraLiquidMorphPill()
                                .border(
                                    width = 1.5.dp,
                                    color = CustomizePalette.AccentBlue.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .testTag("active_mode_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFEFF6FF))
                                    .padding(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF16A34A))
                                        )
                                        Text(
                                            text = "${active.name} Mode Active",
                                            color = CustomizePalette.PrimaryText,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (timerLabel != null) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color.White
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AccessTime,
                                                    contentDescription = null,
                                                    tint = CustomizePalette.AccentBlue,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                SlideCrossfadeValueText(
                                                    text = timerLabel,
                                                    color = CustomizePalette.AccentBlue,
                                                    fontSizeSp = 12,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                if (activeState.appliedActions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = activeState.appliedActions.joinToString(" · "),
                                        color = CustomizePalette.SecondaryText,
                                        fontSize = 13.sp
                                    )
                                }

                                if (activeState.missingPermissions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFFEF3C7),
                                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.WarningAmber,
                                                contentDescription = null,
                                                tint = Color(0xFFD97706),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Permission required for: ${activeState.missingPermissions.joinToString(", ")}",
                                                color = Color(0xFF92400E),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Button(
                                    onClick = {
                                        SparkHaptics.selectionTick(view)
                                        scope.launch {
                                            val res = SparkModesManager.endActiveMode(context)
                                            bannerMessage = res.message
                                            successTriggerKey = System.currentTimeMillis()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CustomizePalette.PrimaryText,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("active_mode_end_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "End mode & restore previous state",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                if (!bannerMessage.isNullOrBlank() || !errorMessage.isNullOrBlank()) {
                    item(key = "status_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (errorMessage != null) Color(0xFFFEF2F2) else Color(0xFFF0FDF4),
                            border = BorderStroke(
                                1.dp,
                                if (errorMessage != null) Color(0xFFFECACA) else Color(0xFFBBF7D0)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .customizeErrorShakeAndBorder(errorMessage)
                        ) {
                            Text(
                                text = errorMessage ?: bannerMessage.orEmpty(),
                                color = if (errorMessage != null) Color(0xFFB91C1C) else Color(0xFF15803D),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                // Modes list
                itemsIndexed(modes, key = { _, m -> m.id }) { index, mode ->
                    val isCurrentlyActive = activeState.activeMode?.id == mode.id
                    SparkModeItemCard(
                        mode = mode,
                        index = index,
                        isActive = isCurrentlyActive,
                        onStartOrEnd = {
                            SparkHaptics.selectionTick(view)
                            errorMessage = null
                            scope.launch {
                                if (isCurrentlyActive) {
                                    val ended = SparkModesManager.endActiveMode(context)
                                    bannerMessage = ended.message
                                    successTriggerKey = System.currentTimeMillis()
                                } else {
                                    val started = SparkModesManager.activateMode(context, mode)
                                    bannerMessage = started.summaryMessage
                                    successTriggerKey = System.currentTimeMillis()
                                }
                            }
                        },
                        onSchedule = {
                            SparkHaptics.lightTap(view)
                            schedulingMode = mode
                        },
                        onEdit = {
                            SparkHaptics.lightTap(view)
                            isCreatingNew = false
                            editingMode = mode
                        },
                        onDelete = {
                            SparkHaptics.lightTap(view)
                            scope.launch {
                                SparkModesManager.deleteMode(context, mode.id)
                                bannerMessage = "Deleted ${mode.name} Mode."
                            }
                        }
                    )
                }

                // Restore starter modes footer
                item(key = "restore_starters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Say \"start study mode\" or \"end mode\" in any chat or voice session.",
                            color = CustomizePalette.SecondaryText,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Reset starters",
                            color = CustomizePalette.AccentBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    SparkHaptics.lightTap(view)
                                    scope.launch {
                                        SparkModesManager.resetAllModesToStarters(context, deleteCloud = false)
                                        bannerMessage = "Starter modes restored."
                                        successTriggerKey = System.currentTimeMillis()
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("modes_reset_starters_button")
                        )
                    }
                }
            }
        }
    }

    if (editingMode != null) {
        SparkModeEditorBottomSheet(
            initialMode = editingMode!!,
            isNew = isCreatingNew,
            onDismiss = { editingMode = null },
            onSave = { updated ->
                scope.launch {
                    SparkModesManager.saveMode(context, updated)
                    editingMode = null
                    bannerMessage = "Saved ${updated.name} Mode."
                    successTriggerKey = System.currentTimeMillis()
                }
            }
        )
    }

    if (schedulingMode != null) {
        SparkModeScheduleSheet(
            mode = schedulingMode!!,
            onDismiss = { schedulingMode = null },
            onScheduled = { msg ->
                schedulingMode = null
                bannerMessage = msg
                successTriggerKey = System.currentTimeMillis()
            },
            onError = { err ->
                errorMessage = err
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SparkModeItemCard(
    mode: SparkMode,
    index: Int,
    isActive: Boolean,
    onStartOrEnd: () -> Unit,
    onSchedule: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val accentColor = remember(mode.colorHex) {
        try {
            Color(android.graphics.Color.parseColor(mode.colorHex))
        } catch (_: Exception) {
            Color(0xFF2563EB)
        }
    }
    val iconVector = remember(mode.iconName) { modeIconVector(mode.iconName) }
    val badges = remember(mode) { mode.buildSummaryBadges() }

    CustomizeGroupCard(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .customizeStaggeredEntry(index = index, playOncePerOpen = false)
            .testTag("spark_mode_card_${mode.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = mode.name,
                            color = CustomizePalette.PrimaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (mode.isStarter) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFF1F5F9)
                            ) {
                                Text(
                                    text = "Starter",
                                    color = CustomizePalette.SecondaryText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = mode.subtitle.ifBlank { badges.joinToString(" · ") },
                        color = CustomizePalette.SecondaryText,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("mode_edit_${mode.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit ${mode.name}",
                        tint = CustomizePalette.SecondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("mode_delete_${mode.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete ${mode.name}",
                        tint = Color(0xFFDC2626),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                badges.forEach { badge ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CustomizePalette.Background,
                        border = BorderStroke(1.dp, CustomizePalette.CardBorder)
                    ) {
                        Text(
                            text = badge,
                            color = CustomizePalette.PrimaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartOrEnd,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive) Color(0xFFDC2626) else CustomizePalette.PrimaryText,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("mode_toggle_${mode.id}")
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isActive) "End mode" else "Start mode",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onSchedule,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CustomizePalette.CardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = CustomizePalette.PrimaryText
                    ),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("mode_schedule_${mode.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Schedule",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SparkModeEditorBottomSheet(
    initialMode: SparkMode,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (SparkMode) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val view = LocalView.current

    var name by remember { mutableStateOf(initialMode.name) }
    var subtitle by remember { mutableStateOf(initialMode.subtitle) }
    var iconName by remember { mutableStateOf(initialMode.iconName) }
    var styleTone by remember { mutableStateOf(initialMode.styleTone) }
    var warmth by remember { mutableIntStateOf(initialMode.warmth) }
    var enthusiasm by remember { mutableIntStateOf(initialMode.enthusiasm) }
    var headersAndLists by remember { mutableIntStateOf(initialMode.headersAndLists) }
    var emoji by remember { mutableIntStateOf(initialMode.emoji) }
    var customInstructions by remember { mutableStateOf(initialMode.customInstructions) }
    var voiceId by remember { mutableStateOf(initialMode.voiceId) }
    var voiceTone by remember { mutableStateOf(initialMode.voiceTone) }
    var dndEnabled by remember { mutableStateOf(initialMode.dndEnabled) }
    var brightnessPercent by remember { mutableStateOf(initialMode.brightnessPercent) }
    var volumePercent by remember { mutableStateOf(initialMode.volumePercent) }
    var torchEnabled by remember { mutableStateOf(initialMode.torchEnabled) }
    var timerMinutes by remember { mutableStateOf(initialMode.timerMinutes) }
    var openAlarm by remember { mutableStateOf(initialMode.openAlarm) }
    var workspaceContext by remember { mutableStateOf(initialMode.workspaceContextEnabled) }
    var openAppName by remember { mutableStateOf(initialMode.openAppName) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        VelocityRubberBandSheetContent(onDismissRequest = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (isNew) "Create Spark Mode" else "Edit ${initialMode.name} Mode",
                    color = CustomizePalette.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = { Text("Mode name (e.g. Study, Deep Work, Night)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CustomizePalette.AccentBlue,
                        unfocusedBorderColor = CustomizePalette.CardBorder,
                        focusedTextColor = CustomizePalette.PrimaryText,
                        unfocusedTextColor = CustomizePalette.PrimaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mode_editor_name_input")
                )

                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it.take(120) },
                    label = { Text("Short description") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CustomizePalette.AccentBlue,
                        unfocusedBorderColor = CustomizePalette.CardBorder,
                        focusedTextColor = CustomizePalette.PrimaryText,
                        unfocusedTextColor = CustomizePalette.PrimaryText
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Icon selector
                Text(
                    text = "Icon",
                    color = CustomizePalette.SecondaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "school" to "Study",
                        "bedtime" to "Sleep",
                        "work" to "Work",
                        "bolt" to "Focus",
                        "auto_awesome" to "Creative",
                        "fitness_center" to "Workout"
                    ).forEach { (key, label) ->
                        val selected = iconName == key
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) CustomizePalette.PrimaryText else CustomizePalette.Background,
                            border = BorderStroke(1.dp, if (selected) CustomizePalette.PrimaryText else CustomizePalette.CardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.selectionTick(view)
                                    iconName = key
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = modeIconVector(key),
                                    contentDescription = null,
                                    tint = if (selected) Color.White else CustomizePalette.PrimaryText,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else CustomizePalette.PrimaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = CustomizePalette.Divider)

                // Personality section
                Text(
                    text = "Personality Preset",
                    color = CustomizePalette.PrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.example.data.customize.PersonalityStyle.entries.forEach { option ->
                        val selected = styleTone.equals(option.id, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) CustomizePalette.AccentBlue else CustomizePalette.Background,
                            border = BorderStroke(1.dp, if (selected) CustomizePalette.AccentBlue else CustomizePalette.CardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.selectionTick(view)
                                    styleTone = option.id
                                }
                        ) {
                            Text(
                                text = option.label,
                                color = if (selected) Color.White else CustomizePalette.PrimaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                DetentStepSliderWithBubble(
                    label = "Warmth",
                    stepValue = warmth,
                    onStepChange = { warmth = it },
                    testTag = "mode_slider_warmth"
                )
                DetentStepSliderWithBubble(
                    label = "Enthusiasm",
                    stepValue = enthusiasm,
                    onStepChange = { enthusiasm = it },
                    testTag = "mode_slider_enthusiasm"
                )
                DetentStepSliderWithBubble(
                    label = "Headers and lists",
                    stepValue = headersAndLists,
                    onStepChange = { headersAndLists = it },
                    testTag = "mode_slider_headers"
                )
                DetentStepSliderWithBubble(
                    label = "Emoji",
                    stepValue = emoji,
                    onStepChange = { emoji = it },
                    testTag = "mode_slider_emoji"
                )

                OutlinedTextField(
                    value = customInstructions,
                    onValueChange = { customInstructions = it.take(600) },
                    label = { Text("Mode custom instructions") },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CustomizePalette.AccentBlue,
                        unfocusedBorderColor = CustomizePalette.CardBorder,
                        focusedTextColor = CustomizePalette.PrimaryText,
                        unfocusedTextColor = CustomizePalette.PrimaryText
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = CustomizePalette.Divider)

                // Voice Preset
                Text(
                    text = "Voice Preset",
                    color = CustomizePalette.PrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceCatalog.voices.forEach { v ->
                        val selected = voiceId.equals(v.id, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) CustomizePalette.PrimaryText else CustomizePalette.Background,
                            border = BorderStroke(1.dp, if (selected) CustomizePalette.PrimaryText else CustomizePalette.CardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    SparkHaptics.selectionTick(view)
                                    voiceId = v.id
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = v.displayName,
                                    color = if (selected) Color.White else CustomizePalette.PrimaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = v.description,
                                    color = if (selected) Color.White.copy(alpha = 0.8f) else CustomizePalette.SecondaryText,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceToneOption.entries.forEach { toneOpt ->
                        val selected = voiceTone.equals(toneOpt.id, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) CustomizePalette.AccentBlue else CustomizePalette.Background,
                            border = BorderStroke(1.dp, if (selected) CustomizePalette.AccentBlue else CustomizePalette.CardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.selectionTick(view)
                                    voiceTone = toneOpt.id
                                }
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = toneOpt.label,
                                    color = if (selected) Color.White else CustomizePalette.PrimaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = CustomizePalette.Divider)

                // Device Actions
                Text(
                    text = "Device Actions (Real Phone Controls)",
                    color = CustomizePalette.PrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )

                // DND
                ModeOptionSelectorRow(
                    title = "Do Not Disturb",
                    options = listOf(null to "No change", true to "Turn On", false to "Turn Off"),
                    selected = dndEnabled,
                    onSelect = { dndEnabled = it }
                )

                // Brightness
                ModeOptionSelectorRow(
                    title = "Brightness",
                    options = listOf(null to "No change", 15 to "15% Low", 50 to "50%", 85 to "85%"),
                    selected = brightnessPercent,
                    onSelect = { brightnessPercent = it }
                )

                // Volume
                ModeOptionSelectorRow(
                    title = "Media Volume",
                    options = listOf(null to "No change", 0 to "0% Mute", 35 to "35%", 70 to "70%"),
                    selected = volumePercent,
                    onSelect = { volumePercent = it }
                )

                // Session Timer
                ModeOptionSelectorRow(
                    title = "Session Timer (auto-restores on end)",
                    options = listOf(null to "Off", 15 to "15m", 25 to "25m", 45 to "45m", 60 to "60m"),
                    selected = timerMinutes,
                    onSelect = { timerMinutes = it }
                )

                // Torch
                ModeOptionSelectorRow(
                    title = "Flashlight / Torch",
                    options = listOf(null to "No change", true to "On", false to "Off"),
                    selected = torchEnabled,
                    onSelect = { torchEnabled = it }
                )

                // Open Alarm switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Open Alarm clock when mode starts",
                            color = CustomizePalette.PrimaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Helpful for Sleep mode wake-up check",
                            color = CustomizePalette.SecondaryText,
                            fontSize = 12.sp
                        )
                    }
                    StretchGlassSwitch(
                        checked = openAlarm,
                        onCheckedChange = { openAlarm = it }
                    )
                }

                // Workspace Context switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gmail & Calendar context",
                            color = CustomizePalette.PrimaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Prioritize inbox and schedule context in answers",
                            color = CustomizePalette.SecondaryText,
                            fontSize = 12.sp
                        )
                    }
                    StretchGlassSwitch(
                        checked = workspaceContext,
                        onCheckedChange = { workspaceContext = it }
                    )
                }

                OutlinedTextField(
                    value = openAppName,
                    onValueChange = { openAppName = it.take(60) },
                    label = { Text("Launch app on start (optional, e.g. Clock, Docs)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CustomizePalette.AccentBlue,
                        unfocusedBorderColor = CustomizePalette.CardBorder,
                        focusedTextColor = CustomizePalette.PrimaryText,
                        unfocusedTextColor = CustomizePalette.PrimaryText
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = {
                        SparkHaptics.selectionTick(view)
                        val updated = initialMode.copy(
                            name = name.trim().ifBlank { "Custom Mode" },
                            subtitle = subtitle.trim(),
                            iconName = iconName,
                            styleTone = styleTone,
                            warmth = warmth,
                            enthusiasm = enthusiasm,
                            headersAndLists = headersAndLists,
                            emoji = emoji,
                            customInstructions = customInstructions.trim(),
                            voiceId = voiceId,
                            voiceTone = voiceTone,
                            dndEnabled = dndEnabled,
                            brightnessPercent = brightnessPercent,
                            volumePercent = volumePercent,
                            torchEnabled = torchEnabled,
                            timerMinutes = timerMinutes,
                            openAlarm = openAlarm,
                            workspaceContextEnabled = workspaceContext,
                            openAppName = openAppName.trim()
                        ).normalized()
                        onSave(updated)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomizePalette.PrimaryText,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("mode_editor_save_button")
                ) {
                    Text(
                        text = "Save mode",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun <T> ModeOptionSelectorRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val view = LocalView.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = CustomizePalette.SecondaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = selected == value
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelected) CustomizePalette.PrimaryText else CustomizePalette.Background,
                    border = BorderStroke(1.dp, if (isSelected) CustomizePalette.PrimaryText else CustomizePalette.CardBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            SparkHaptics.selectionTick(view)
                            onSelect(value)
                        }
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.White else CustomizePalette.PrimaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SparkModeScheduleSheet(
    mode: SparkMode,
    onDismiss: () -> Unit,
    onScheduled: (String) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedPresetMinutes by remember { mutableIntStateOf(60) }
    var repeatDaily by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        VelocityRubberBandSheetContent(onDismissRequest = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Schedule ${mode.name} Mode",
                    color = CustomizePalette.PrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Spark will automatically activate ${mode.name} Mode at the scheduled time using your Schedule engine.",
                    color = CustomizePalette.SecondaryText,
                    fontSize = 13.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        15 to "In 15 min",
                        60 to "In 1 hour",
                        240 to "Tonight (9 PM)",
                        480 to "Tomorrow (9 AM)"
                    ).forEach { (mins, label) ->
                        val selected = selectedPresetMinutes == mins
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) CustomizePalette.AccentBlue else CustomizePalette.Background,
                            border = BorderStroke(1.dp, if (selected) CustomizePalette.AccentBlue else CustomizePalette.CardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    SparkHaptics.selectionTick(view)
                                    selectedPresetMinutes = mins
                                }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else CustomizePalette.PrimaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Repeat every day",
                        color = CustomizePalette.PrimaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    StretchGlassSwitch(
                        checked = repeatDaily,
                        onCheckedChange = { repeatDaily = it }
                    )
                }

                Button(
                    onClick = {
                        SparkHaptics.selectionTick(view)
                        val targetMs = computeScheduleTargetMillis(selectedPresetMinutes)
                        scope.launch {
                            val res = SparkModesManager.scheduleModeActivation(
                                context = context,
                                mode = mode,
                                scheduledAtMillis = targetMs,
                                repeatDaily = repeatDaily
                            )
                            res.fold(
                                onSuccess = {
                                    onScheduled("Scheduled ${mode.name} Mode (${if (repeatDaily) "Daily" else "One-time"}).")
                                },
                                onFailure = { err ->
                                    onError(err.localizedMessage ?: "Could not schedule mode.")
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomizePalette.PrimaryText,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("confirm_schedule_mode_button")
                ) {
                    Text(
                        text = "Add to Schedule",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

private fun computeScheduleTargetMillis(presetMinutes: Int): Long {
    val now = System.currentTimeMillis()
    val cal = Calendar.getInstance()
    return when (presetMinutes) {
        240 -> {
            cal.set(Calendar.HOUR_OF_DAY, 21)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.timeInMillis
        }
        480 -> {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.timeInMillis
        }
        else -> now + (presetMinutes * 60_000L)
    }
}

internal fun modeIconVector(iconName: String): ImageVector {
    return when (iconName.lowercase()) {
        "school" -> Icons.Default.School
        "bedtime" -> Icons.Default.Bedtime
        "work" -> Icons.Default.Work
        "auto_awesome" -> Icons.Default.AutoAwesome
        "fitness_center" -> Icons.Default.FitnessCenter
        else -> Icons.Default.Bolt
    }
}
