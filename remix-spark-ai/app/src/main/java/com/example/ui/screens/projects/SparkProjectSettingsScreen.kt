package com.example.ui.screens.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.data.projects.SparkProjectStatus
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont

@Composable
fun SparkProjectSettingsScreen(
    project: ProjectEntity?,
    isProjectLoaded: Boolean,
    onBack: () -> Unit,
    onEditDetails: (ProjectEntity) -> Unit,
    onUpdateStatus: (ProjectEntity, SparkProjectStatus) -> Unit,
    onTogglePinToHome: (ProjectEntity) -> Unit,
    onToggleArchive: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit
) {
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }
    val destructiveColor = if (isDark) Color(0xFFFF6B6B) else Color(0xFFC62828)

    if (project == null) {
        if (isProjectLoaded) {
            SparkProjectUnavailableScreen(
                palette = palette,
                onBackToProjects = onBack
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.canvasBackground)
                    .statusBarsPadding()
            )
        }
        return
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    val currentStatus = remember(project.projectStatus) {
        SparkProjectStatus.fromStorage(project.projectStatus)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("project_settings_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("project_settings_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to workspace",
                    tint = palette.primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "Project settings",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = palette.primaryText
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Project Overview & Edit Details
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.composerSurface)
                    .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditDetails(project) }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .testTag("project_settings_edit_details"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(palette.controlSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SparkProjectIconHelper.resolveVector(project.iconName),
                            contentDescription = null,
                            tint = palette.primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = project.name,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = project.description.ifBlank { "Tap to edit name, description, or icon" },
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            color = palette.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit project details",
                        tint = palette.iconMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)

                // Project Status selector
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Status",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SparkProjectStatus.entries.forEach { status ->
                            val isSelected = currentStatus == status
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) palette.controlActiveSurface else palette.canvasBackground)
                                    .border(
                                        width = if (isSelected) 1.25.dp else 0.75.dp,
                                        color = if (isSelected) palette.primaryText else palette.hairlineBorder,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        if (!isSelected) onUpdateStatus(project, status)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("project_settings_status_${status.storageKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = status.displayLabel,
                                    fontFamily = InterFont,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) palette.primaryText else palette.secondaryText
                                )
                            }
                        }
                    }
                }
            }

            // Home & Lifecycle Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.composerSurface)
                    .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(enabled = !project.isArchived || project.isPinnedToHome) {
                            onTogglePinToHome(project)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = null,
                        tint = palette.iconMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pin to Spark Home",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.5.sp,
                            color = palette.primaryText
                        )
                        Text(
                            text = if (project.isArchived) {
                                "Restore this project to pin it to Home"
                            } else {
                                "Show a quick shortcut on Spark Home"
                            },
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                    Switch(
                        checked = project.isPinnedToHome && !project.isArchived,
                        onCheckedChange = {
                            if (!project.isArchived || project.isPinnedToHome) {
                                onTogglePinToHome(project)
                            }
                        },
                        enabled = !project.isArchived || project.isPinnedToHome,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.sendButtonContent,
                            checkedTrackColor = palette.sendButtonBg,
                            uncheckedThumbColor = palette.secondaryText,
                            uncheckedTrackColor = palette.controlSurface
                        ),
                        modifier = Modifier.testTag("project_settings_pin_switch")
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onToggleArchive(project) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("project_settings_archive_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        contentDescription = null,
                        tint = palette.iconMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (project.isArchived) "Restore project" else "Archive project",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.5.sp,
                            color = palette.primaryText
                        )
                        Text(
                            text = if (project.isArchived) {
                                "Move back to active projects"
                            } else {
                                "Hide from active list while keeping chats and files saved"
                            },
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Honest Modular Extension Slots (Future Phase 3.2+ capabilities — no fake toggles)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Workspace extensions",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = palette.secondaryText,
                    modifier = Modifier.padding(start = 2.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.composerSurface)
                        .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(14.dp))
                        .testTag("project_settings_future_modules")
                ) {
                    SparkProjectFutureModuleRow(
                        icon = Icons.AutoMirrored.Outlined.Subject,
                        title = "Project instructions",
                        subtitle = "Dedicated system instructions scoped to this project",
                        badge = "Coming next",
                        palette = palette
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)
                    SparkProjectFutureModuleRow(
                        icon = Icons.Outlined.Memory,
                        title = "Project memory",
                        subtitle = "Isolated facts and decisions remembered across project chats",
                        badge = "Coming next",
                        palette = palette
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)
                    SparkProjectFutureModuleRow(
                        icon = Icons.Outlined.Tune,
                        title = "Model preferences",
                        subtitle = "Default reasoning behavior and response preferences",
                        badge = "Planned",
                        palette = palette
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)
                    SparkProjectFutureModuleRow(
                        icon = Icons.Outlined.FolderCopy,
                        title = "Knowledge management",
                        subtitle = "Structured indexing and retrieval for project documents",
                        badge = "Coming next",
                        palette = palette
                    )
                }
            }

            // Danger Zone
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.composerSurface)
                    .border(0.75.dp, destructiveColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { showDeleteDialog = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("project_settings_delete_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = destructiveColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Delete project",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = destructiveColor
                        )
                        Text(
                            text = "Permanently remove this project and its linked chats and files",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteDialog) {
        SparkProjectDeleteConfirmationDialog(
            projectName = project.name,
            palette = palette,
            destructiveColor = destructiveColor,
            onDismiss = { showDeleteDialog = false },
            onConfirmDelete = {
                showDeleteDialog = false
                onDeleteProject(project)
            }
        )
    }
}

@Composable
private fun SparkProjectFutureModuleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    palette: SparkChatSurfacePalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.iconMuted.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = palette.primaryText.copy(alpha = 0.8f)
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = palette.secondaryText
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.controlSurface)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = badge,
                fontFamily = InterFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
        }
    }
}
