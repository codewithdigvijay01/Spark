package com.example.ui.screens.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.projects.ProjectChatSummary
import com.example.data.projects.SparkProjectStatus
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont

@Composable
fun SparkProjectWorkspaceScreen(
    project: ProjectEntity?,
    isProjectLoaded: Boolean,
    selectedSection: SparkProjectWorkspaceSection,
    projectChats: List<ProjectChatSummary>,
    projectFiles: List<ProjectFileEntity>,
    onBack: () -> Unit,
    onSelectSection: (SparkProjectWorkspaceSection) -> Unit,
    onStartNewProjectChat: (ProjectEntity) -> Unit,
    onOpenExistingProjectChat: (ProjectEntity, String) -> Unit,
    onOpenSettings: (ProjectEntity) -> Unit,
    onEditProject: (ProjectEntity) -> Unit,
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

    var overflowExpanded by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val status = remember(project.projectStatus) {
        SparkProjectStatus.fromStorage(project.projectStatus)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("project_workspace_screen")
    ) {
        // Minimal Project Workspace Header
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
                    .testTag("project_workspace_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Projects",
                    tint = palette.primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.controlSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SparkProjectIconHelper.resolveVector(project.iconName),
                    contentDescription = null,
                    tint = palette.primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("project_workspace_title")
                )
                val subtitleMeta = buildString {
                    append(status.displayLabel)
                    if (project.isPinnedToHome && !project.isArchived) {
                        append(" · Pinned to Home")
                    }
                    if (project.isArchived) {
                        append(" · Archived")
                    }
                }
                Text(
                    text = subtitleMeta,
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!project.isArchived) {
                IconButton(
                    onClick = { onStartNewProjectChat(project) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("project_workspace_new_chat")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddComment,
                        contentDescription = "New project chat",
                        tint = palette.primaryText,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { overflowExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("project_workspace_menu")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Project options",
                        tint = palette.primaryText,
                        modifier = Modifier.size(21.dp)
                    )
                }

                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false },
                    containerColor = palette.composerSurface
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Project settings",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                tint = palette.iconMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            onOpenSettings(project)
                        },
                        modifier = Modifier.testTag("workspace_menu_settings")
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Edit project",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                tint = palette.iconMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            onEditProject(project)
                        },
                        modifier = Modifier.testTag("workspace_menu_edit")
                    )

                    if (!project.isArchived || project.isPinnedToHome) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (project.isPinnedToHome) "Remove from Home" else "Add to Home",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = palette.primaryText
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (project.isPinnedToHome) Icons.Outlined.Home else Icons.Outlined.PushPin,
                                    contentDescription = null,
                                    tint = palette.iconMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                overflowExpanded = false
                                onTogglePinToHome(project)
                            },
                            modifier = Modifier.testTag("workspace_menu_pin")
                        )
                    }

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (project.isArchived) "Restore project" else "Archive project",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                contentDescription = null,
                                tint = palette.iconMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            onToggleArchive(project)
                        },
                        modifier = Modifier.testTag("workspace_menu_archive")
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete project",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = destructiveColor
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = destructiveColor,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            showDeleteDialog = true
                        },
                        modifier = Modifier.testTag("workspace_menu_delete")
                    )
                }
            }
        }

        if (project.description.isNotBlank()) {
            Text(
                text = project.description,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = palette.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 10.dp)
                    .testTag("project_workspace_description")
            )
        }

        if (project.isArchived) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.controlSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "This project is archived. Restore it to start new chats.",
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = palette.secondaryText,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Restore",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = palette.primaryText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleArchive(project) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("workspace_restore_button")
                )
            }
        }

        // Two primary workspace sections (Chats & Knowledge) with project-specific route IDs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(palette.controlSurface)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SparkProjectWorkspaceSection.entries.forEach { section ->
                val isSelected = selectedSection == section
                val count = when (section) {
                    SparkProjectWorkspaceSection.CHATS -> projectChats.size
                    SparkProjectWorkspaceSection.KNOWLEDGE -> projectFiles.size
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (isSelected) palette.composerSurface else Color.Transparent)
                        .clickable { onSelectSection(section) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("workspace_tab_${section.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (count > 0) "${section.label} ($count)" else section.label,
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) palette.primaryText else palette.secondaryText
                    )
                }
            }
        }

        if (selectedSection == SparkProjectWorkspaceSection.KNOWLEDGE) {
            androidx.compose.runtime.key(project.userId, project.id) { SourcePicker(project) }
        }

        // Section body backed strictly by real persisted project data
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(selectedSection.routeId(project.id))
        ) {
            when (selectedSection) {
                SparkProjectWorkspaceSection.CHATS -> {
                    if (projectChats.isEmpty()) {
                        SparkProjectsEmptyState(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            title = "No project chats yet",
                            subtitle = "Start a dedicated conversation inside ${project.name}. Chats created here stay linked to this project.",
                            actionLabel = if (!project.isArchived) "Start project chat" else null,
                            palette = palette,
                            containerTag = "workspace_chats_empty_state",
                            actionTag = "workspace_chats_start_button",
                            onAction = if (!project.isArchived) {
                                { onStartNewProjectChat(project) }
                            } else null
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("workspace_chats_list"),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = projectChats,
                                key = { it.chatId }
                            ) { chat ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 64.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.composerSurface)
                                        .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(14.dp))
                                        .clickable { onOpenExistingProjectChat(project, chat.chatId) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                        .testTag("workspace_chat_row_${chat.chatId}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.controlSurface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = palette.iconMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chat.title,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            color = palette.primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (chat.previewSnippet.isNotBlank()) {
                                            Text(
                                                text = chat.previewSnippet,
                                                fontFamily = InterFont,
                                                fontSize = 12.5.sp,
                                                color = palette.secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = SparkProjectTimestampFormatter.formatRelative(chat.updatedAt),
                                            fontFamily = InterFont,
                                            fontSize = 11.5.sp,
                                            color = palette.secondaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SparkProjectWorkspaceSection.KNOWLEDGE -> {
                    if (projectFiles.isEmpty()) {
                        SparkProjectsEmptyState(
                            icon = Icons.Outlined.FolderCopy,
                            title = "Add a source",
                            subtitle = "Choose a document or image up to 20 MB. Project chats can use extracted text or image details.",
                            actionLabel = null,
                            palette = palette,
                            containerTag = "workspace_knowledge_empty_state",
                            actionTag = null,
                            onAction = null
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("workspace_knowledge_list"),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = projectFiles,
                                key = { it.id }
                            ) { file ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 60.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.composerSurface)
                                        .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                        .testTag("workspace_file_row_${file.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.controlSurface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = palette.iconMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.fileName,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp,
                                            color = palette.primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val typeLabel = file.fileName.substringAfterLast('.', "").uppercase().ifBlank {
                                            file.mimeType.substringAfterLast('/').uppercase().ifBlank { "FILE" }
                                        }
                                        Text(
                                            text = "$typeLabel · On device · " + when (file.extractionStatus) {
                                                "IMAGE_READY" -> "Image details"
                                                "EXTRACTED" -> "Imported"
                                                else -> "Check extraction"
                                            },
                                            fontFamily = InterFont,
                                            fontSize = 12.sp,
                                            color = palette.secondaryText
                                        )
                                    }
                                    SourceOptions(file)
                                }
                            }
                        }
                    }
                }
            }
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
fun SparkProjectUnavailableScreen(
    palette: SparkChatSurfacePalette,
    onBackToProjects: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("project_unavailable_state")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackToProjects,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Projects",
                    tint = palette.primaryText
                )
            }
            Text(
                text = "Project",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = palette.primaryText
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairlineBorder)
        SparkProjectsEmptyState(
            icon = Icons.Outlined.ErrorOutline,
            title = "Project unavailable",
            subtitle = "This project may have been deleted or belongs to a different account.",
            actionLabel = "Back to Projects",
            palette = palette,
            containerTag = "project_unavailable_content",
            actionTag = "project_unavailable_back_button",
            onAction = onBackToProjects
        )
    }
}
