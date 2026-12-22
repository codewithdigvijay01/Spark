package com.example.ui.screens.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.SparkSearchField
import com.example.ui.theme.SparkStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.data.projects.SparkProjectSortOrder
import com.example.data.projects.SparkProjectStatus
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkProjectsHomeScreen(
    activeProjects: List<ProjectEntity>,
    archivedProjects: List<ProjectEntity>,
    pinnedProjects: List<ProjectEntity>,
    showArchived: Boolean,
    sortOrder: SparkProjectSortOrder,
    isSearchOpen: Boolean,
    searchQuery: String,
    searchResults: List<ProjectEntity>?,
    isSearching: Boolean,
    bottomNavClearanceDp: Dp = 80.dp,
    onOpenSidebar: (() -> Unit)? = null,
    onCreateProjectClick: () -> Unit,
    onOpenProject: (ProjectEntity) -> Unit,
    onEditProject: (ProjectEntity) -> Unit,
    onTogglePinToHome: (ProjectEntity) -> Unit,
    onToggleArchive: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    onToggleSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectArchivedFilter: (Boolean) -> Unit,
    onSelectSortOrder: (SparkProjectSortOrder) -> Unit,
    loading: Boolean = false,
    failed: Boolean = false,
    onRetry: () -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }
    val destructiveColor = if (isDark) Color(0xFFFF6B6B) else Color(0xFFC62828)

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var actionSheetProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var deleteConfirmProject by remember { mutableStateOf<ProjectEntity?>(null) }

    val isQueryActive = searchQuery.isNotBlank()
    val displayedProjects: List<ProjectEntity> = remember(
        isQueryActive,
        searchResults,
        showArchived,
        activeProjects,
        archivedProjects
    ) {
        if (isQueryActive) {
            searchResults ?: emptyList()
        } else if (showArchived) {
            archivedProjects
        } else {
            activeProjects
        }
    }

    // Strict non-duplication between Pinned section and Projects section
    val pinnedIds = remember(pinnedProjects) { pinnedProjects.map { it.id }.toSet() }
    val unpinnedActiveProjects = remember(activeProjects, pinnedIds) {
        activeProjects.filter { it.id !in pinnedIds }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
            .statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(bottom = bottomNavClearanceDp)
            .testTag("projects_home_screen")
    ) {
        com.example.ui.components.TopChrome("Projects", leading = {
            if (onOpenSidebar != null) com.example.ui.components.SparkSidebarMenuButton(
                isDark = isDark, testTag = "projects_sidebar_button",
                contentDescription = "Open menu", onClick = onOpenSidebar
            )
        }, trailing = {
            SparkCircleAction(Icons.Outlined.Add, "Create new project", Modifier.testTag("projects_create_button"),
                onClick = onCreateProjectClick)
        })

        // Clean Active / Archived Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SparkProjectFilterChip(
                label = "Active",
                selected = !showArchived,
                palette = palette,
                testTag = "projects_filter_active",
                onClick = { onSelectArchivedFilter(false) }
            )
            SparkProjectFilterChip(
                label = if (archivedProjects.isNotEmpty()) "Archived (${archivedProjects.size})" else "Archived",
                selected = showArchived,
                palette = palette,
                testTag = "projects_filter_archived",
                onClick = { onSelectArchivedFilter(true) }
            )
            }
            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("projects_sort_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapVert,
                        contentDescription = "Sort projects",
                        tint = palette.primaryText,
                        modifier = Modifier.size(21.dp)
                    )
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = palette.composerSurface
                ) {
                    SparkProjectSortOrder.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.displayLabel,
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    fontWeight = if (sortOrder == option) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.primaryText
                                )
                            },
                            trailingIcon = if (sortOrder == option) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = palette.primaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                sortMenuExpanded = false
                                onSelectSortOrder(option)
                            },
                            modifier = Modifier.testTag("projects_sort_option_${option.name.lowercase()}")
                        )
                    }
                }
            }

        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
        // Content List / Empty States
        when {
            loading || failed -> ProjectLoading(failed, onRetry)
            isQueryActive && isSearching && displayedProjects.isEmpty() -> ProjectLoading(false, onRetry)
            isQueryActive && !isSearching && displayedProjects.isEmpty() -> {
                SparkProjectsEmptyState(
                    icon = Icons.Outlined.Search,
                    title = "No matching projects",
                    subtitle = "No ${if (showArchived) "archived " else ""}projects matched \"$searchQuery\".",
                    actionLabel = "Clear search",
                    palette = palette,
                    containerTag = "projects_search_empty_state",
                    actionTag = "projects_search_empty_clear",
                    onAction = { onSearchQueryChange("") }
                )
            }

            !isQueryActive && showArchived && archivedProjects.isEmpty() -> {
                SparkProjectsEmptyState(
                    icon = Icons.Outlined.Archive,
                    title = "No archived projects",
                    subtitle = "Archived projects stay saved here with their chats and files intact.",
                    actionLabel = null,
                    palette = palette,
                    containerTag = "projects_archived_empty_state",
                    actionTag = null,
                    onAction = null
                )
            }

            !isQueryActive && !showArchived && activeProjects.isEmpty() -> {
                SparkProjectsEmptyState(
                    icon = Icons.Outlined.FolderOpen,
                    title = "Create your first project",
                    subtitle = "Keep related chats, files and instructions together.",
                    actionLabel = "New project",
                    palette = palette,
                    containerTag = "projects_empty_state",
                    actionTag = "projects_empty_create_button",
                    onAction = onCreateProjectClick
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("projects_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 15.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!isQueryActive && !showArchived) {
                        if (pinnedProjects.isNotEmpty()) {
                            item(key = "section_pinned_header") {
                                SparkProjectsSectionLabel(
                                    title = "Pinned to Home",
                                    palette = palette
                                )
                            }
                            items(
                                items = pinnedProjects,
                                key = { it.id }
                            ) { project ->
                                SparkProjectListRow(
                                    project = project,
                                    palette = palette,
                                    onClick = { onOpenProject(project) },
                                    onMenuClick = { actionSheetProject = project }
                                )
                            }
                        }

                        if (unpinnedActiveProjects.isNotEmpty()) {
                            if (pinnedProjects.isNotEmpty()) item(key = "section_projects_header") {
                                SparkProjectsSectionLabel(
                                    title = "Other projects",
                                    palette = palette,
                                    modifier = Modifier.padding(top = if (pinnedProjects.isNotEmpty()) 8.dp else 0.dp)
                                )
                            }
                            items(
                                items = unpinnedActiveProjects,
                                key = { it.id }
                            ) { project ->
                                SparkProjectListRow(
                                    project = project,
                                    palette = palette,
                                    onClick = { onOpenProject(project) },
                                    onMenuClick = { actionSheetProject = project }
                                )
                            }
                        }
                    } else {
                        if (isQueryActive) {
                            item(key = "section_search_results") {
                                SparkProjectsSectionLabel(
                                    title = if (isSearching) "Searching…" else "${displayedProjects.size} result${if (displayedProjects.size == 1) "" else "s"}",
                                    palette = palette
                                )
                            }
                        }
                        items(
                            items = displayedProjects,
                            key = { it.id }
                        ) { project ->
                            SparkProjectListRow(
                                project = project,
                                palette = palette,
                                onClick = { onOpenProject(project) },
                                onMenuClick = { actionSheetProject = project }
                            )
                        }
                    }
                }
            }
        }
        }
        SparkSearchField(searchQuery, { value ->
            if (value.isNotBlank() && !isSearchOpen) onToggleSearch()
            if (value.isEmpty() && isSearchOpen) onCloseSearch() else onSearchQueryChange(value)
        }, if (showArchived) "Search archived projects" else "Search projects",
            Modifier.padding(com.example.ui.components.BottomInputDock.insets), inputTag = "projects_search_input")
    }

    // Project Management Action Sheet
    val targetProject = actionSheetProject
    if (targetProject != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionSheetProject = null },
            sheetState = sheetState,
            containerColor = palette.composerSurface,
            contentColor = palette.primaryText
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
                    .testTag("project_action_sheet")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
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
                            imageVector = SparkProjectIconHelper.resolveVector(targetProject.iconName),
                            contentDescription = null,
                            tint = palette.primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = targetProject.name,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (targetProject.description.isNotBlank()) {
                            Text(
                                text = targetProject.description,
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = palette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = palette.hairlineBorder,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                SparkProjectActionSheetRow(
                    icon = Icons.Outlined.FolderOpen,
                    label = "Open workspace",
                    palette = palette,
                    testTag = "project_action_open",
                    onClick = {
                        actionSheetProject = null
                        onOpenProject(targetProject)
                    }
                )

                SparkProjectActionSheetRow(
                    icon = Icons.Outlined.Edit,
                    label = "Edit project",
                    palette = palette,
                    testTag = "project_action_edit",
                    onClick = {
                        actionSheetProject = null
                        onEditProject(targetProject)
                    }
                )

                if (!targetProject.isArchived || targetProject.isPinnedToHome) {
                    SparkProjectActionSheetRow(
                        icon = if (targetProject.isPinnedToHome) Icons.Outlined.Home else Icons.Outlined.PushPin,
                        label = if (targetProject.isPinnedToHome) "Remove from Home" else "Add to Home",
                        palette = palette,
                        testTag = "project_action_pin_toggle",
                        onClick = {
                            actionSheetProject = null
                            onTogglePinToHome(targetProject)
                        }
                    )
                }

                SparkProjectActionSheetRow(
                    icon = if (targetProject.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    label = if (targetProject.isArchived) "Restore project" else "Archive project",
                    palette = palette,
                    testTag = "project_action_archive_toggle",
                    onClick = {
                        actionSheetProject = null
                        onToggleArchive(targetProject)
                    }
                )

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = palette.hairlineBorder,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                SparkProjectActionSheetRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Delete project",
                    palette = palette,
                    tint = destructiveColor,
                    testTag = "project_action_delete",
                    onClick = {
                        actionSheetProject = null
                        deleteConfirmProject = targetProject
                    }
                )
            }
        }
    }

    // Explicit destructive delete confirmation
    val pendingDelete = deleteConfirmProject
    if (pendingDelete != null) {
        SparkProjectDeleteConfirmationDialog(
            projectName = pendingDelete.name,
            palette = palette,
            destructiveColor = destructiveColor,
            onDismiss = { deleteConfirmProject = null },
            onConfirmDelete = {
                deleteConfirmProject = null
                onDeleteProject(pendingDelete)
            }
        )
    }
}

@Composable
private fun SparkProjectFilterChip(
    label: String,
    selected: Boolean,
    palette: SparkChatSurfacePalette,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 46.dp)
            .clip(SparkStyle.pill)
            .background(if (selected) palette.controlActiveSurface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.primaryText else palette.secondaryText
        )
    }
}

@Composable
private fun SparkProjectsSectionLabel(
    title: String,
    palette: SparkChatSurfacePalette,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        color = palette.secondaryText,
        modifier = modifier.padding(start = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun SparkProjectListRow(
    project: ProjectEntity,
    palette: SparkChatSurfacePalette,
    onClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val status = remember(project.projectStatus) {
        SparkProjectStatus.fromStorage(project.projectStatus)
    }
    val relativeTime = remember(project.lastActivityAt, project.updatedAt) {
        val ts = if (project.lastActivityAt > 0L) project.lastActivityAt else project.updatedAt
        SparkProjectTimestampFormatter.formatRelative(ts)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 6.dp)
            .testTag("project_row_${project.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(palette.controlSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SparkProjectIconHelper.resolveVector(project.iconName),
                contentDescription = null,
                tint = palette.primaryText,
                modifier = Modifier.size(23.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = project.name,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (project.isPinnedToHome && !project.isArchived) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "Pinned to Home",
                        tint = palette.secondaryText,
                        modifier = Modifier
                            .size(13.dp)
                            .testTag("project_pinned_badge_${project.id}")
                    )
                }
            }

            if (project.description.isNotBlank()) {
                Text(
                    text = project.description,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = relativeTime,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = palette.secondaryText
                )
                if (status != SparkProjectStatus.ACTIVE) {
                    Text(
                        text = "· ${status.displayLabel}",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                }
            }
        }

        IconButton(
            onClick = onMenuClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("project_menu_${project.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = "Project options for ${project.name}",
                tint = palette.iconMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SparkProjectActionSheetRow(
    icon: ImageVector,
    label: String,
    palette: SparkChatSurfacePalette,
    tint: Color = palette.primaryText,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            fontFamily = InterFont,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = tint
        )
    }
}

@Composable
fun SparkProjectsEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String?,
    palette: SparkChatSurfacePalette,
    containerTag: String,
    actionTag: String?,
    onAction: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 12.dp)
            .testTag(containerTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.controlSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.iconMuted,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = title,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            color = palette.primaryText
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = subtitle,
            fontFamily = InterFont,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = palette.secondaryText,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.sendButtonBg)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .let { mod -> if (actionTag != null) mod.testTag(actionTag) else mod },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = palette.sendButtonContent
                )
            }
        }
    }
}

@Composable
fun SparkProjectDeleteConfirmationDialog(
    projectName: String,
    palette: SparkChatSurfacePalette,
    destructiveColor: Color,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.composerSurface,
        titleContentColor = palette.primaryText,
        textContentColor = palette.secondaryText,
        title = {
            Text(
                text = "Delete \"$projectName\"?",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp
            )
        },
        text = {
            Text(
                text = "This permanently deletes this project along with its project-linked chats and files. Your normal Spark chats outside this project will remain untouched.",
                fontFamily = InterFont,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmDelete,
                modifier = Modifier.testTag("project_delete_confirm_button")
            ) {
                Text(
                    text = "Delete",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    color = destructiveColor
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("project_delete_cancel_button")
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = InterFont,
                    color = palette.primaryText
                )
            }
        }
    )
}
