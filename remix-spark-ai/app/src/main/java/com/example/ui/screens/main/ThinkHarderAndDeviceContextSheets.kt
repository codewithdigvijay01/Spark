package com.example.ui.screens.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.example.data.context.DeviceContextItem
import com.example.data.context.DeviceContextManager
import com.example.data.context.DeviceContextScope
import com.example.data.context.DeviceContextSourceType
import com.example.data.context.SparkThinkHarderStore
import com.example.data.context.ThinkHarderPersistenceMode
import com.example.data.gemini.SparkAiModel
import com.example.data.local.ProjectEntity
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics

/**
 * Part 9 — Think Harder configuration sheet:
 * Explains provider reasoning token effort & usage impact, supports Persistent vs One-Message-Only,
 * verifies actual model support, and never pretends deeper reasoning is enabled when unsupported.
 */
@Composable
fun ThinkHarderConfigSheetContent(
    selectedModel: SparkAiModel,
    onDone: () -> Unit,
    tokens: SparkTokens = LocalSparkTokens.current
) {
    val context = LocalContext.current
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    LaunchedEffect(context) { SparkThinkHarderStore.init(context) }

    val state by SparkThinkHarderStore.state.collectAsState()
    val supported = state.isActuallySupportedBy(selectedModel)
    val isDark = tokens.isDark
    val cardBg = if (isDark) Color.White.copy(alpha = 0.055f) else Color(0xFFF6F7FA)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E7EF)
    val violet = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val accentFill = accent.fillColor(isDark)
    val onAccent = accent.onFillColor(isDark)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("think_harder_config_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(violet.copy(alpha = if (isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Psychology,
                    contentDescription = "Think Harder",
                    tint = violet,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Think Harder",
                    style = typo.subHeading,
                    color = tokens.text
                )
                Text(
                    text = "Active model: ${selectedModel.displayName} · ${if (supported) "Deeper reasoning supported" else "Standard fallback only"}",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            }
            Switch(
                checked = state.enabled && supported,
                enabled = supported,
                onCheckedChange = { wantEnable ->
                    SparkHaptics.tick(context)
                    if (wantEnable) {
                        SparkThinkHarderStore.enable(context, state.persistenceMode, acknowledgeCost = true)
                    } else {
                        SparkThinkHarderStore.disable(context)
                    }
                },
                modifier = Modifier.testTag("think_harder_master_switch")
            )
        }

        // Honest provider cost, latency & reasoning transparency notice
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                text = if (supported) {
                    SparkThinkHarderStore.COST_AND_USAGE_DISCLOSURE
                } else {
                    "${selectedModel.displayName} does not support adjustable reasoning budgets. Switch to Spark Pro or Spark Core to use Think Harder."
                },
                style = typo.uiSecondary,
                color = tokens.secondary
            )
        }

        Text(
            text = "PERSISTENCE",
            style = typo.sectionLabel,
            color = tokens.secondary
        )

        ThinkHarderPersistenceMode.entries.forEach { mode ->
            val selected = state.persistenceMode == mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) violet.copy(alpha = if (isDark) 0.16f else 0.10f) else cardBg)
                    .border(
                        width = if (selected) 1.dp else 0.75.dp,
                        color = if (selected) violet.copy(alpha = 0.55f) else borderColor,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable(enabled = supported) {
                        SparkHaptics.tick(context)
                        SparkThinkHarderStore.setPersistenceMode(context, mode)
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("think_harder_mode_${mode.storageKey}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .border(2.dp, if (selected) violet else tokens.secondary, CircleShape)
                        .padding(3.dp)
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(violet)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = mode.label,
                        style = typo.uiBody.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.text
                    )
                    Text(
                        text = mode.description,
                        style = typo.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.enabled) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(0.8.dp, borderColor, RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkThinkHarderStore.disable(context)
                            onDone()
                        }
                        .testTag("think_harder_disable_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Turn off",
                        style = typo.uiBody.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.text
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (supported) accentFill else cardBg)
                    .clickable(enabled = supported) {
                        SparkHaptics.tick(context)
                        SparkThinkHarderStore.enable(context, state.persistenceMode, acknowledgeCost = true)
                        onDone()
                    }
                    .testTag("think_harder_confirm_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.enabled) "Keep active" else "Enable Think Harder",
                    style = typo.uiBody.copy(fontWeight = FontWeight.SemiBold),
                    color = if (supported) onAccent else tokens.secondary
                )
            }
        }
    }
}

/**
 * Part 10 — Scoped Device Context permission & source picker sheet.
 * Strictly separated from Web Search; uses zero-permission Android Photo Picker, SAF OpenDocument,
 * app-owned Projects, and explicit PickContact without ever scanning the device.
 */
@Composable
fun DeviceContextPermissionSheetContent(
    availableProjects: List<ProjectEntity>,
    onDone: () -> Unit,
    tokens: SparkTokens = LocalSparkTokens.current
) {
    val context = LocalContext.current
    val typo = LocalSparkTypography.current
    LaunchedEffect(context) { DeviceContextManager.init(context) }

    val state by DeviceContextManager.state.collectAsState()
    var showProjectPicker by remember { mutableStateOf(false) }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            DeviceContextManager.addDocumentFromUri(context, uri, state.defaultScope)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            DeviceContextManager.addImageFromUri(context, uri, state.defaultScope)
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri: Uri? ->
        if (contactUri != null) {
            DeviceContextManager.addContactFromUri(context, contactUri, state.defaultScope)
        }
    }

    val isDark = tokens.isDark
    val cardBg = if (isDark) Color.White.copy(alpha = 0.055f) else Color(0xFFF6F7FA)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E7EF)
    val cyan = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val redAccent = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_context_permission_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cyan.copy(alpha = if (isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhoneAndroid,
                    contentDescription = "Device Context",
                    tint = cyan,
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Device Context",
                    style = typo.subHeading,
                    color = tokens.text
                )
                Text(
                    text = "Only sources you explicitly pick are shared. Separate from Web Search.",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            }
        }

        // Transparency & privacy guard box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Security,
                contentDescription = null,
                tint = cyan,
                modifier = Modifier.size(16.dp).padding(top = 2.dp)
            )
            Text(
                text = "Spark never scans your phone, SMS, call logs, clipboard, mic, or location. Uses Android system pickers for scoped access.",
                style = typo.uiSecondary,
                color = tokens.secondary
            )
        }

        // Scope selector: Temporary vs Until Revoked
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DeviceContextScope.entries.forEach { scopeOption ->
                val selected = state.defaultScope == scopeOption
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) cyan.copy(alpha = if (isDark) 0.18f else 0.12f) else cardBg)
                        .border(
                            width = if (selected) 1.dp else 0.75.dp,
                            color = if (selected) cyan.copy(alpha = 0.55f) else borderColor,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            SparkHaptics.tick(context)
                            DeviceContextManager.setDefaultScope(context, scopeOption)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("device_context_scope_${scopeOption.storageKey}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = scopeOption.label,
                        style = typo.uiLabel,
                        color = if (selected) cyan else tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Source Pickers Grid (2x2)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeviceContextPickerTile(
                icon = Icons.Outlined.Description,
                label = "Pick Files",
                accent = cyan,
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = tokens.text,
                testTag = "device_context_pick_files",
                modifier = Modifier.weight(1f),
                onClick = {
                    SparkHaptics.tick(context)
                    docPickerLauncher.launch(arrayOf("text/*", "application/pdf", "application/json"))
                }
            )
            DeviceContextPickerTile(
                icon = Icons.Outlined.Image,
                label = "Pick Photos",
                accent = Color(0xFF4ADE80),
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = tokens.text,
                testTag = "device_context_pick_photos",
                modifier = Modifier.weight(1f),
                onClick = {
                    SparkHaptics.tick(context)
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeviceContextPickerTile(
                icon = Icons.Outlined.Folder,
                label = "Spark Projects",
                accent = Color(0xFFA78BFA),
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = tokens.text,
                testTag = "device_context_pick_project",
                modifier = Modifier.weight(1f),
                onClick = {
                    SparkHaptics.tick(context)
                    showProjectPicker = !showProjectPicker
                }
            )
            DeviceContextPickerTile(
                icon = Icons.Outlined.Contacts,
                label = "Pick Contact",
                accent = Color(0xFFFB923C),
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = tokens.text,
                testTag = "device_context_pick_contact",
                modifier = Modifier.weight(1f),
                onClick = {
                    SparkHaptics.tick(context)
                    contactPickerLauncher.launch(null)
                }
            )
        }

        if (showProjectPicker) {
            val activeProjects = availableProjects.filterNot { it.isArchived }
            if (activeProjects.isEmpty()) {
                Text(
                    text = "No active Spark projects yet. Create one in the Projects tab.",
                    style = typo.uiSecondary,
                    color = tokens.secondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeProjects.take(4).forEach { proj ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(cardBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    DeviceContextManager.addProject(context, proj, state.defaultScope)
                                    showProjectPicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = cyan, modifier = Modifier.size(16.dp))
                            Text(
                                text = proj.name,
                                style = typo.uiBody,
                                color = tokens.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Attach", style = typo.uiLabel, color = cyan)
                        }
                    }
                }
            }
        }

        if (state.items.isNotEmpty()) {
            HorizontalDivider(thickness = 0.6.dp, color = borderColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AUTHORIZED SOURCES (${state.items.size})",
                    style = typo.sectionLabel,
                    color = tokens.secondary
                )
                Text(
                    text = "Revoke all",
                    style = typo.uiLabel.copy(fontWeight = FontWeight.SemiBold),
                    color = redAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            DeviceContextManager.revokeAll(context)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("device_context_revoke_all_button")
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.items.forEach { item ->
                    DeviceContextItemRow(
                        item = item,
                        cardBg = cardBg,
                        borderColor = borderColor,
                        textColor = tokens.text,
                        secondaryColor = tokens.secondary,
                        onRemove = {
                            SparkHaptics.tick(context)
                            DeviceContextManager.removeItem(context, item.id)
                        }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFF111216))
                .clickable(onClick = onDone)
                .testTag("device_context_done_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Done",
                style = typo.uiBody.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
    }
}

@Composable
private fun DeviceContextPickerTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    cardBg: Color,
    borderColor: Color,
    textColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = LocalSparkTypography.current.uiLabel,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeviceContextItemRow(
    item: DeviceContextItem,
    cardBg: Color,
    borderColor: Color,
    textColor: Color,
    secondaryColor: Color,
    onRemove: () -> Unit
) {
    val icon = when (item.sourceType) {
        DeviceContextSourceType.DOCUMENT -> Icons.Outlined.Description
        DeviceContextSourceType.IMAGE -> Icons.Outlined.Image
        DeviceContextSourceType.PROJECT -> Icons.Outlined.Folder
        DeviceContextSourceType.CONTACT -> Icons.Outlined.Contacts
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = secondaryColor, modifier = Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = LocalSparkTypography.current.uiLabel,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.sourceType.label} · ${item.scope.label}",
                style = LocalSparkTypography.current.uiSecondary.copy(fontSize = 11.sp),
                color = secondaryColor
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Remove ${item.displayName}",
                tint = secondaryColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Compact status strip shown directly above the composer showing active Think Harder,
 * Device Context, Web Search state, and quick Coding Workspace launcher (Parts 9, 10, 11).
 */
@Composable
fun ComposerContextStatusStrip(
    isThinkHarderEnabled: Boolean,
    thinkHarderLabel: String,
    deviceContextBadge: String?,
    isWebSearchEnabled: Boolean,
    onClickThinkHarder: () -> Unit,
    onDisableThinkHarder: () -> Unit,
    onClickDeviceContext: () -> Unit,
    onRevokeDeviceContext: () -> Unit,
    onToggleWebSearch: () -> Unit,
    onOpenCodingWorkspace: () -> Unit,
    modifier: Modifier = Modifier,
    tokens: SparkTokens = LocalSparkTokens.current
) {
    val showAny = isThinkHarderEnabled || deviceContextBadge != null
    if (!showAny && !isWebSearchEnabled) return

    val isDark = tokens.isDark
    val pillBg = if (isDark) Color(0xFF17181E) else Color(0xFFF3F4F8)
    val border = if (isDark) Color.White.copy(alpha = 0.11f) else Color(0xFFE3E5EE)
    val violet = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val cyan = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("composer_context_status_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isThinkHarderEnabled) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(violet.copy(alpha = if (isDark) 0.18f else 0.12f))
                    .border(0.85.dp, violet.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable(onClick = onClickThinkHarder)
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("composer_think_harder_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.Psychology, contentDescription = null, tint = violet, modifier = Modifier.size(14.dp))
                Text(
                    text = thinkHarderLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = violet
                )
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Disable Think Harder",
                    tint = violet,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDisableThinkHarder)
                        .padding(1.dp)
                )
            }
        }

        if (deviceContextBadge != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(cyan.copy(alpha = if (isDark) 0.18f else 0.12f))
                    .border(0.85.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable(onClick = onClickDeviceContext)
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("composer_device_context_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, tint = cyan, modifier = Modifier.size(14.dp))
                Text(
                    text = deviceContextBadge,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cyan
                )
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove Device Context",
                    tint = cyan,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRevokeDeviceContext)
                        .padding(1.dp)
                )
            }
        }

        // Explicit Web Search transparency pill whenever Device Context or Think Harder is active
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (isWebSearchEnabled) cyan.copy(alpha = if (isDark) 0.14f else 0.10f) else pillBg)
                .border(0.75.dp, if (isWebSearchEnabled) cyan.copy(alpha = 0.4f) else border, RoundedCornerShape(999.dp))
                .clickable(onClick = onToggleWebSearch)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("composer_web_search_status_chip"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = null,
                tint = if (isWebSearchEnabled) cyan else tokens.secondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (isWebSearchEnabled) "Web Search · On" else "Web Search · Off",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isWebSearchEnabled) cyan else tokens.secondary
            )
        }
    }
}
